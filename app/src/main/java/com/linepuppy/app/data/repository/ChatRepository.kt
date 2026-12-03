package com.linepuppy.app.data.repository

import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.ChatHistoryStore
import com.linepuppy.app.data.model.ApiConfig
import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.data.model.ChatRole
import com.linepuppy.app.data.model.DEFAULT_GOLDEN_PROMPT
import com.linepuppy.app.data.model.DEFAULT_MALTESE_PROMPT
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.network.OpenAiSseClient
import com.linepuppy.app.model.PuppyCharacter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf

/**
 * Owns the two personas, the last six rounds of context, and the mapping from
 * technical failures to in-character bubbles.
 */
class ChatRepository(
    private val settings: StateFlow<AppSettings> = MutableStateFlow(AppSettings()),
    private val client: OpenAiSseClient = OpenAiSseClient(),
    private val batteryLevelProvider: () -> Int = { 100 },
    private val timeProvider: () -> String = {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    },
    private val historyStore: ChatHistoryStore? = null,
) {
    private val history = ArrayDeque<ChatMessage>()

    /** Snapshot of persisted history for the settings screen. */
    fun persistedHistory(): Flow<List<ChatMessage>> =
        historyStore?.history ?: kotlinx.coroutines.flow.flowOf(emptyList())

    /** Load persisted messages into the in-memory request window on startup. */
    suspend fun restoreHistory() {
        val store = historyStore ?: return
        val saved = store.history.first()
        history.clear()
        saved.takeLast(MAX_HISTORY_MESSAGES).forEach { history.addLast(it) }
    }

    suspend fun clearHistory() {
        history.clear()
        historyStore?.clear()
    }

    /**
     * v1.5.2: one-shot streaming used by the proactive reminder. Unlike
     * [send] it never touches the chat history and ignores memory mode.
     */
    fun streamOnce(
        config: ApiConfig,
        messages: List<ChatMessage>,
    ): Flow<String> = flow {
        client.stream(config, messages).collect { event ->
            when (event) {
                is ChatStreamEvent.Delta -> emit(event.text)
                else -> Unit
            }
        }
    }

    fun send(userText: String, character: PuppyCharacter): Flow<ChatStreamEvent> = flow {
        val clean = userText.trim()
        if (clean.isEmpty()) return@flow

        val config = settings.value.toApiConfig()
        if (!config.isConfigured) {
            emit(
                ChatStreamEvent.Error(
                    kind = ChatErrorKind.MISSING_API_KEY,
                    message = friendlyError(character, ChatErrorKind.MISSING_API_KEY),
                ),
            )
            return@flow
        }

        val systemPrompt = buildSystemPrompt(
            character = character,
            config = config,
            batteryLevel = batteryLevelProvider(),
            time = timeProvider(),
        )
        // Memory mode off => stateless: only system prompt + current message.
        val memoryOn = settings.value.memoryEnabled
        val requestMessages = ArrayList<ChatMessage>(history.size + 2)
        requestMessages.add(ChatMessage(ChatRole.SYSTEM, systemPrompt))
        if (memoryOn) requestMessages.addAll(history)
        requestMessages.add(ChatMessage(ChatRole.USER, clean))

        val assistantText = StringBuilder()
        var sawText = false
        var sawDone = false
        var hadError = false

        client.stream(config, requestMessages).collect { event ->
            when (event) {
                is ChatStreamEvent.Tag -> emit(event)
                is ChatStreamEvent.Delta -> {
                    sawText = true
                    assistantText.append(event.text)
                    emit(event)
                }
                is ChatStreamEvent.Done -> {
                    sawDone = true
                    if (sawText) {
                        commit(clean, assistantText.toString())
                        emit(ChatStreamEvent.Done)
                    } else {
                        emit(
                            ChatStreamEvent.Error(
                                kind = ChatErrorKind.EMPTY_RESPONSE,
                                message = friendlyError(character, ChatErrorKind.EMPTY_RESPONSE),
                            ),
                        )
                    }
                }
                is ChatStreamEvent.Error -> {
                    hadError = true
                    emit(
                        event.copy(
                            message = event.message ?: friendlyError(
                                character = character,
                                kind = event.kind,
                                detail = event.detail,
                            ),
                        ),
                    )
                }
            }
        }

        // Defensive: a proxy may close the stream without a [DONE] sentinel.
        if (!sawDone && sawText && !hadError) {
            commit(clean, assistantText.toString())
            emit(ChatStreamEvent.Done)
        }
    }

    fun buildSystemPrompt(
        character: PuppyCharacter,
        config: ApiConfig = ApiConfig(),
        batteryLevel: Int = batteryLevelProvider(),
        time: String = timeProvider(),
    ): String {
        val template = when (character) {
            PuppyCharacter.MALTESE -> config.malteseSystemPrompt
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_MALTESE_PROMPT
            PuppyCharacter.GOLDEN_RETRIEVER -> config.goldenSystemPrompt
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_GOLDEN_PROMPT
        }
        val battery = batteryLevel.coerceIn(0, 100)
        val filled = template
            .replace("{time}", time)
            .replace("{battery}", battery.toString())

        // Default personas already contain the full rules and Context block.
        // Only append a guard when a user-edited prompt removed essential pieces.
        val needsContext = !filled.contains(time)
        val needsRules = !filled.contains("[HAPPY]") || !filled.contains("15~45")
        return buildString {
            append(filled)
            if (needsContext || needsRules) {
                append("\n\n")
                if (needsContext) {
                    append("当前时间：")
                    append(time)
                    append("，手机电量：")
                    append(battery)
                    append("%。\n")
                }
                if (needsRules) append(OUTPUT_RULES)
            }
        }
    }

    fun friendlyError(
        character: PuppyCharacter,
        kind: ChatErrorKind,
        detail: String = "",
    ): String {
        // Deliberately never surface a raw stack trace or HTTP body to the pet bubble.
        return when (character) {
            PuppyCharacter.MALTESE -> when (kind) {
                ChatErrorKind.MISSING_API_KEY,
                ChatErrorKind.INVALID_URL -> "哼，主人还没给我接好信号线啦，快去设置里填 API 配置！"
                ChatErrorKind.UNAUTHORIZED -> "呜…钥匙好像不对，主人再检查一下 API Key 好不好？"
                ChatErrorKind.RATE_LIMITED -> "哼哼，问得太快啦，让我喘口气再聊嘛～"
                ChatErrorKind.TIMEOUT,
                ChatErrorKind.NETWORK -> "汪呜！信号被外星人抓走啦，主人快看看网络～"
                ChatErrorKind.HTTP -> "呜…服务器打喷嚏了，等一会儿再试嘛。"
                ChatErrorKind.EMPTY_RESPONSE -> "哼，这次居然没憋出一句话，再问一次嘛！"
            }
            PuppyCharacter.GOLDEN_RETRIEVER -> when (kind) {
                ChatErrorKind.MISSING_API_KEY,
                ChatErrorKind.INVALID_URL -> "嘿嘿…主人还没配置 API 呢，填好就能和我聊天啦～"
                ChatErrorKind.UNAUTHORIZED -> "呜…钥匙好像不太对，主人帮我看看好不好？"
                ChatErrorKind.RATE_LIMITED -> "汪~ 消息太多啦，等我慢慢回你…"
                ChatErrorKind.TIMEOUT,
                ChatErrorKind.NETWORK -> "信号好像走丢了，主人检查一下网络嘛～"
                ChatErrorKind.HTTP -> "服务器有点忙，我们等会儿再聊～"
                ChatErrorKind.EMPTY_RESPONSE -> "嘿嘿…这次脑子空白了，再和我说一次嘛。"
            }
        }
    }

    private suspend fun commit(userText: String, assistantText: String) {
        if (assistantText.isBlank()) return
        val userMessage = ChatMessage(ChatRole.USER, userText)
        val assistantMessage = ChatMessage(ChatRole.ASSISTANT, assistantText)
        history.addLast(userMessage)
        history.addLast(assistantMessage)
        while (history.size > MAX_HISTORY_MESSAGES) {
            history.removeFirst()
        }
        // Persist every round so "chat history" survives an app restart.
        historyStore?.appendAll(listOf(userMessage, assistantMessage))
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 12

        val OUTPUT_RULES = """
            回复要求：
            1. 全文控制在 15~45 个汉字，口语化、短句、可爱，不要长篇解释。
            2. 必须以动作标签开头，标签只能是 [HAPPY] [TALKING] [EAT] [SLEEP] [DIZZY] [SIGNATURE] [JUMP] [SPIN] [WAVE] [LAUGH] 之一。
            3. 标签后直接写正文，不要解释标签，不要换行、列表或 Markdown。
        """.trimIndent()
    }
}
