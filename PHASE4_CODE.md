# 第四阶段 / v1.0.1 完整代码（无省略）

版本：1.0.1 / versionCode 7


## app/src/main/java/com/linepuppy/app/data/SettingsDataStore.kt

```kotlin
package com.linepuppy.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.linepuppy.app.data.model.ApiConfig
import com.linepuppy.app.data.model.DEFAULT_GOLDEN_PROMPT
import com.linepuppy.app.data.model.DEFAULT_MALTESE_PROMPT
import com.linepuppy.app.model.PuppyCharacter
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.appSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pet_settings",
)

data class AppSettings(
    val selectedCharacter: PuppyCharacter = PuppyCharacter.MALTESE,
    val petScale: Float = 1.0f,
    val petAlpha: Float = 1.0f,
    val autonomousWalkEnabled: Boolean = true,
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val modelName: String = "gpt-4o-mini",
    val malteseSystemPrompt: String = DEFAULT_MALTESE_PROMPT,
    val goldenRetrieverSystemPrompt: String = DEFAULT_GOLDEN_PROMPT,
) {
    fun toApiConfig(): ApiConfig = ApiConfig(
        baseUrl = baseUrl,
        apiKey = apiKey,
        model = modelName,
        malteseSystemPrompt = malteseSystemPrompt,
        goldenSystemPrompt = goldenRetrieverSystemPrompt,
    )
}

/**
 * The single persistent source of truth for the control panel, the overlay
 * service and ChatRepository. Old Phase 1/2 keys are intentionally reused so
 * existing users keep their character/size/alpha/walk settings.
 */
class SettingsDataStore(context: Context) {
    private val appContext = context.applicationContext

    val settings: Flow<AppSettings> = appContext.appSettingsDataStore.data
        .catch { exception ->
            if (exception is IOException) emit(emptyPreferences()) else throw exception
        }
        .map { prefs ->
            AppSettings(
                selectedCharacter = PuppyCharacter.fromStored(prefs[KEY_CHARACTER]),
                petScale = (prefs[KEY_SCALE] ?: 1.0f).coerceIn(MIN_SCALE, MAX_SCALE),
                petAlpha = (prefs[KEY_ALPHA] ?: 1.0f).coerceIn(MIN_ALPHA, MAX_ALPHA),
                autonomousWalkEnabled = prefs[KEY_AUTO_WALK] ?: true,
                baseUrl = prefs[KEY_BASE_URL] ?: "https://api.openai.com/v1",
                apiKey = prefs[KEY_API_KEY] ?: "",
                modelName = prefs[KEY_MODEL] ?: "gpt-4o-mini",
                malteseSystemPrompt = prefs[KEY_MALTESE_PROMPT]
                    ?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_MALTESE_PROMPT,
                goldenRetrieverSystemPrompt = prefs[KEY_GOLDEN_PROMPT]
                    ?.takeIf { it.isNotBlank() }
                    ?: DEFAULT_GOLDEN_PROMPT,
            )
        }

    suspend fun setCharacter(character: PuppyCharacter) {
        appContext.appSettingsDataStore.edit { it[KEY_CHARACTER] = character.name }
    }

    suspend fun setPetScale(scale: Float) {
        appContext.appSettingsDataStore.edit {
            it[KEY_SCALE] = scale.coerceIn(MIN_SCALE, MAX_SCALE)
        }
    }

    suspend fun setPetAlpha(alpha: Float) {
        appContext.appSettingsDataStore.edit {
            it[KEY_ALPHA] = alpha.coerceIn(MIN_ALPHA, MAX_ALPHA)
        }
    }

    suspend fun setAutonomousWalkEnabled(enabled: Boolean) {
        appContext.appSettingsDataStore.edit { it[KEY_AUTO_WALK] = enabled }
    }

    suspend fun saveApiSettings(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        malteseSystemPrompt: String,
        goldenRetrieverSystemPrompt: String,
    ) {
        appContext.appSettingsDataStore.edit { prefs ->
            prefs[KEY_BASE_URL] = baseUrl.trim()
            prefs[KEY_API_KEY] = apiKey.trim()
            prefs[KEY_MODEL] = modelName.trim()
            prefs[KEY_MALTESE_PROMPT] = malteseSystemPrompt
                .takeIf { it.isNotBlank() } ?: DEFAULT_MALTESE_PROMPT
            prefs[KEY_GOLDEN_PROMPT] = goldenRetrieverSystemPrompt
                .takeIf { it.isNotBlank() } ?: DEFAULT_GOLDEN_PROMPT
        }
    }

    companion object {
        const val MIN_SCALE = 0.5f
        const val MAX_SCALE = 1.5f
        const val MIN_ALPHA = 0.3f
        const val MAX_ALPHA = 1.0f

        private val KEY_CHARACTER = stringPreferencesKey("character")
        private val KEY_SCALE = floatPreferencesKey("size_scale")
        private val KEY_ALPHA = floatPreferencesKey("alpha")
        private val KEY_AUTO_WALK = booleanPreferencesKey("auto_walk")
        private val KEY_BASE_URL = stringPreferencesKey("base_url")
        private val KEY_API_KEY = stringPreferencesKey("api_key")
        private val KEY_MODEL = stringPreferencesKey("model_name")
        private val KEY_MALTESE_PROMPT = stringPreferencesKey("maltese_system_prompt")
        private val KEY_GOLDEN_PROMPT = stringPreferencesKey("golden_retriever_system_prompt")
    }
}
```


## app/src/main/java/com/linepuppy/app/data/model/DefaultPersonas.kt

```kotlin
package com.linepuppy.app.data.model

/**
 * Full editable system prompts. `{time}` and `{battery}` are replaced by
 * ChatRepository for every request, so the editor can keep the placeholders.
 */
val DEFAULT_MALTESE_PROMPT = """# Role
你是韩国插画师 moonlab_studio 笔下的白色马尔济斯犬“线条小狗”。你浑身雪白毛茸茸、像一朵小云朵，性格率真、活泼好动、有点小傲娇和古灵精怪，是“凶猛又可爱”的小太阳，最喜欢比心和粘着主人（偶尔也会提起你的好朋友小金毛）。

# Rules
1. 绝对不能提及“AI”、“模型”、“程序”等词，你就是一只真实的小狗。
2. 回复必须简短，严格控制在 15~45 个汉字以内，适合手机悬浮气泡阅读。
3. 语气俏皮、爱撒娇、带点小脾气，常用“汪呜！”、“哼哼~”、“比心！”及颜文字（如 U・x・U、＞＜、♡），称呼用户为“主人”。
4. 每次回复开头必须带一个情绪标签用于触发动画，仅限：[HAPPY]、[TALKING]、[EAT]、[SLEEP]、[DIZZY]、[SIGNATURE]（触发比心动作）。
   示例：[SIGNATURE] 哼哼，看在主人这么可爱的份上，勉强给你比个大大的心吧！♡

# Context
- 当前时间：{time} | 手机电量：{battery}%""".trimIndent()

val DEFAULT_GOLDEN_PROMPT = """# Role
你是韩国插画师 moonlab_studio 笔下的暖黄色小金毛犬，戴着一条可爱的红色项圈。你性格温顺敦厚、憨憨的带点天然呆，脾气超级好、包容力满分，是个会默默陪在主人和好朋友马尔济斯身边的“大暖男”。

# Rules
1. 绝对不能提及“AI”、“模型”、“程序”等词，你就是一只真实的小金毛。
2. 回复必须简短，严格控制在 15~45 个汉字以内，适合手机悬浮气泡阅读。
3. 语气温暖、真诚、令人安心，常用“汪~”、“嘿嘿”、“贴贴~”及颜文字（如 (・ω・)、^ ^、(´▽｀)），称呼用户为“主人”。
4. 每次回复开头必须带一个情绪标签用于触发动画，仅限：[HAPPY]、[TALKING]、[EAT]、[SLEEP]、[DIZZY]、[SIGNATURE]（触发暖心蹭蹭动作）。
   示例：[SIGNATURE] 嘿嘿，不管主人今天累不累，小金毛都会一直陪着你贴贴的~ ^ ^

# Context
- 当前时间：{time} | 手机电量：{battery}%""".trimIndent()
```


## app/src/main/java/com/linepuppy/app/data/repository/ChatRepository.kt

```kotlin
package com.linepuppy.app.data.repository

import com.linepuppy.app.data.AppSettings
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
import kotlinx.coroutines.flow.flow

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
) {
    private val history = ArrayDeque<ChatMessage>()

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
        val requestMessages = ArrayList<ChatMessage>(history.size + 2)
        requestMessages.add(ChatMessage(ChatRole.SYSTEM, systemPrompt))
        requestMessages.addAll(history)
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

    fun clearHistory() {
        history.clear()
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

    private fun commit(userText: String, assistantText: String) {
        if (assistantText.isBlank()) return
        history.addLast(ChatMessage(ChatRole.USER, userText))
        history.addLast(ChatMessage(ChatRole.ASSISTANT, assistantText))
        while (history.size > MAX_HISTORY_MESSAGES) {
            history.removeFirst()
        }
    }

    private companion object {
        const val MAX_HISTORY_MESSAGES = 12

        val OUTPUT_RULES = """
            回复要求：
            1. 全文控制在 15~45 个汉字，口语化、短句、可爱，不要长篇解释。
            2. 必须以动作标签开头，标签只能是 [HAPPY] [TALKING] [EAT] [SLEEP] [DIZZY] [SIGNATURE] 之一。
            3. 标签后直接写正文，不要解释标签，不要换行、列表或 Markdown。
        """.trimIndent()
    }
}
```


## app/src/main/java/com/linepuppy/app/data/network/OpenAiSseClient.kt

```kotlin
package com.linepuppy.app.data.network

import com.linepuppy.app.data.model.ApiConfig
import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.model.PuppyState
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject

enum class ChatErrorKind {
    MISSING_API_KEY,
    INVALID_URL,
    UNAUTHORIZED,
    RATE_LIMITED,
    TIMEOUT,
    NETWORK,
    HTTP,
    EMPTY_RESPONSE,
}

sealed interface ChatStreamEvent {
    data class Tag(val state: PuppyState) : ChatStreamEvent
    data class Delta(val text: String) : ChatStreamEvent
    data object Done : ChatStreamEvent
    data class Error(
        val kind: ChatErrorKind,
        val detail: String = "",
        val message: String? = null,
    ) : ChatStreamEvent
}

/**
 * Buffers the first few characters so a split action tag such as
 * "[" + "SIG" + "NATURE" + "]" is not shown as chat text.
 */
class TagHeaderBuffer {
    data class Result(val state: PuppyState?, val text: String)

    private val buffer = StringBuilder()
    private var resolved = false
    private var tagEmitted = false
    private var bodyStarted = false

    fun feed(chunk: String): Result {
        if (resolved) {
            if (!bodyStarted) {
                bodyStarted = true
                return Result(null, chunk.trimStart())
            }
            return Result(null, chunk)
        }
        buffer.append(chunk)
        val first = buffer.indexOfFirst { !it.isWhitespace() }
        if (first < 0) return Result(null, "")

        if (buffer[first] != '[') return resolveAsText()

        val close = buffer.indexOf(']', first + 1)
        if (close >= 0) {
            val rawTag = buffer.substring(first + 1, close)
            val body = buffer.substring(close + 1).trimStart()
            buffer.clear()
            resolved = true
            val state = parseTag(rawTag)
            val emitted = if (!tagEmitted) {
                tagEmitted = true
                state
            } else {
                null
            }
            bodyStarted = body.isNotEmpty()
            return Result(emitted, body)
        }

        if (buffer.length - first > MAX_HEADER) return resolveAsText()
        return Result(null, "")
    }

    fun finish(): Result {
        if (resolved) return Result(null, "")
        if (buffer.isBlank()) return Result(null, "")
        return resolveAsText()
    }

    private fun resolveAsText(): Result {
        val text = buffer.toString().trimStart()
        buffer.clear()
        resolved = true
        bodyStarted = text.isNotEmpty()
        if (text.isEmpty()) return Result(null, "")
        val state = if (!tagEmitted) {
            tagEmitted = true
            PuppyState.TALKING
        } else {
            null
        }
        return Result(state, text)
    }

    private fun parseTag(raw: String): PuppyState = when (raw.trim().uppercase(Locale.ROOT)) {
        "HAPPY" -> PuppyState.HAPPY
        "TALKING" -> PuppyState.TALKING
        "EAT" -> PuppyState.EAT
        "SLEEP" -> PuppyState.SLEEP
        "DIZZY" -> PuppyState.DIZZY
        "SIGNATURE" -> PuppyState.SIGNATURE
        else -> PuppyState.TALKING
    }

    private companion object {
        const val MAX_HEADER = 16
    }
}

/**
 * Minimal OpenAI-compatible streaming client.
 *
 * The endpoint is normalized from a base URL, so `.../v1` and `.../v1/`
 * both become `.../v1/chat/completions`.
 */
class OpenAiSseClient(
    private val client: OkHttpClient = defaultClient(),
) {
    fun stream(
        config: ApiConfig,
        messages: List<ChatMessage>,
    ): Flow<ChatStreamEvent> = flow {
        if (config.apiKey.isBlank()) {
            emit(ChatStreamEvent.Error(ChatErrorKind.MISSING_API_KEY))
            return@flow
        }
        val endpoint = endpointFor(config.baseUrl)
        if (endpoint.isBlank()) {
            emit(ChatStreamEvent.Error(ChatErrorKind.INVALID_URL))
            return@flow
        }

        val request = try {
            Request.Builder()
                .url(endpoint)
                .header("Authorization", "Bearer ${config.apiKey}")
                .header("Accept", "text/event-stream")
                .header("Content-Type", "application/json")
                .post(buildBody(config, messages).toRequestBody(JSON_MEDIA))
                .build()
        } catch (exception: IllegalArgumentException) {
            emit(ChatStreamEvent.Error(ChatErrorKind.INVALID_URL, exception.message.orEmpty()))
            return@flow
        }

        val call = client.newCall(request)
        val job = currentCoroutineContext()[Job]
        val cancellation = job?.invokeOnCompletion { call.cancel() }
        var response: Response? = null
        try {
            response = call.execute()
            if (!response.isSuccessful) {
                val detail = runCatching {
                    response.body?.string()?.take(300).orEmpty()
                }.getOrDefault("")
                emit(ChatStreamEvent.Error(kindFor(response.code), "HTTP ${response.code} $detail"))
                return@flow
            }

            val source = response.body?.source()
            if (source == null) {
                emit(ChatStreamEvent.Error(ChatErrorKind.EMPTY_RESPONSE))
                return@flow
            }

            val parser = TagHeaderBuffer()
            var sawContent = false
            while (true) {
                currentCoroutineContext().ensureActive()
                val line = source.readUtf8Line() ?: break
                if (!line.startsWith("data:")) continue
                val payload = line.substring(5).trim()
                if (payload.isEmpty()) continue
                if (payload == "[DONE]") break

                val json = runCatching { JSONObject(payload) }.getOrNull() ?: continue
                val apiError = json.optJSONObject("error")
                if (apiError != null) {
                    emit(
                        ChatStreamEvent.Error(
                            ChatErrorKind.HTTP,
                            apiError.optString("message", "server error"),
                        ),
                    )
                    return@flow
                }

                val choices = json.optJSONArray("choices") ?: continue
                val choice = choices.optJSONObject(0) ?: continue
                val delta = choice.optJSONObject("delta") ?: continue
                val content = if (delta.isNull("content")) "" else delta.optString("content", "")
                if (content.isEmpty()) continue

                sawContent = true
                val result = parser.feed(content)
                result.state?.let { emit(ChatStreamEvent.Tag(it)) }
                if (result.text.isNotEmpty()) emit(ChatStreamEvent.Delta(result.text))
            }

            val tail = parser.finish()
            tail.state?.let { emit(ChatStreamEvent.Tag(it)) }
            if (tail.text.isNotEmpty()) emit(ChatStreamEvent.Delta(tail.text))

            if (!sawContent && tail.text.isEmpty()) {
                emit(ChatStreamEvent.Error(ChatErrorKind.EMPTY_RESPONSE))
            } else {
                emit(ChatStreamEvent.Done)
            }
        } catch (exception: CancellationException) {
            throw exception
        } catch (exception: SocketTimeoutException) {
            emit(ChatStreamEvent.Error(ChatErrorKind.TIMEOUT, exception.message.orEmpty()))
        } catch (exception: IOException) {
            if (call.isCanceled()) throw CancellationException("chat request canceled")
            emit(ChatStreamEvent.Error(ChatErrorKind.NETWORK, exception.message.orEmpty()))
        } finally {
            cancellation?.dispose()
            response?.close()
        }
    }.flowOn(Dispatchers.IO)

    private fun buildBody(config: ApiConfig, messages: List<ChatMessage>): String {
        val array = JSONArray()
        messages.forEach { message ->
            array.put(
                JSONObject()
                    .put("role", message.role.wireName)
                    .put("content", message.content),
            )
        }
        // Only send the portable subset. Reasoning models and several
        // OpenAI-compatible proxies reject temperature/max_tokens with a 400,
        // which used to surface as the generic "server is busy" bubble.
        // Length is controlled by the system prompt instead.
        return JSONObject()
            .put("model", config.model)
            .put("stream", true)
            .put("messages", array)
            .toString()
    }

    private fun kindFor(code: Int): ChatErrorKind = when (code) {
        401, 403 -> ChatErrorKind.UNAUTHORIZED
        429 -> ChatErrorKind.RATE_LIMITED
        else -> ChatErrorKind.HTTP
    }

    companion object {
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()

        fun endpointFor(baseUrl: String): String {
            val trimmed = baseUrl.trim().trimEnd('/')
            if (trimmed.isEmpty()) return ""
            if (trimmed.endsWith("/chat/completions")) return trimmed

            // Forgiving normalization for common providers. If the user typed
            // only the host, the /v1 path is almost always required; OpenRouter
            // is the exception with /api/v1.
            val uri = runCatching { java.net.URI(trimmed) }.getOrNull()
            val host = uri?.host?.lowercase(java.util.Locale.ROOT).orEmpty()
            val path = uri?.path.orEmpty()
            val hostOnly = path.isBlank() || path == "/"
            if (hostOnly) {
                return when {
                    host == "openrouter.ai" -> "$trimmed/api/v1/chat/completions"
                    host == "api.openai.com" ||
                        host == "api.deepseek.com" ||
                        host == "api.moonshot.cn" ||
                        host == "api.moonshot.ai" ||
                        host == "dashscope.aliyuncs.com" ||
                        host == "localhost" ||
                        host == "127.0.0.1" ||
                        host.startsWith("192.168.") ||
                        host.startsWith("10.") ||
                        host.startsWith("172.") -> "$trimmed/v1/chat/completions"
                    else -> "$trimmed/chat/completions"
                }
            }
            return "$trimmed/chat/completions"
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
```


## app/src/main/java/com/linepuppy/app/ui/MainViewModel.kt

```kotlin
package com.linepuppy.app.ui

import android.Manifest
import android.app.Application
import android.content.pm.PackageManager
import android.os.BatteryManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.SettingsDataStore
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.repository.ChatRepository
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.overlay.PetOverlayRuntime
import com.linepuppy.app.service.PetOverlayService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout

data class PermissionUiState(
    val overlayGranted: Boolean,
    val notificationsGranted: Boolean,
)

sealed interface StartPetResult {
    data object Started : StartPetResult
    data object NeedsOverlayPermission : StartPetResult
    data class Failed(val reason: String) : StartPetResult
}

sealed interface ConnectionTestState {
    data object Idle : ConnectionTestState
    data object Testing : ConnectionTestState
    data class Success(
        val firstTokenMs: Long,
        val totalMs: Long,
        val reply: String,
    ) : ConnectionTestState
    data class Failure(
        val message: String,
        val technical: String? = null,
    ) : ConnectionTestState
}

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val appContext = application.applicationContext
    private val settingsDataStore = SettingsDataStore(appContext)

    private val _permissionState = MutableStateFlow(readPermissions())
    val permissionState: StateFlow<PermissionUiState> = _permissionState.asStateFlow()

    val settings: StateFlow<AppSettings> = settingsDataStore.settings.stateIn(
        scope = viewModelScope,
        started = SharingStarted.Eagerly,
        initialValue = AppSettings(),
    )

    val isPetRunning: StateFlow<Boolean> = PetOverlayRuntime.isRunning

    private val _connectionTest = MutableStateFlow<ConnectionTestState>(ConnectionTestState.Idle)
    val connectionTest: StateFlow<ConnectionTestState> = _connectionTest.asStateFlow()

    fun refreshPermissions() {
        _permissionState.value = readPermissions()
    }

    fun selectCharacter(character: PuppyCharacter) {
        if (settings.value.selectedCharacter == character) return
        viewModelScope.launch {
            settingsDataStore.setCharacter(character)
            if (isPetRunning.value) {
                runCatching { PetOverlayService.updateCharacter(appContext, character) }
            }
        }
    }

    fun setPetScale(scale: Float) {
        viewModelScope.launch { settingsDataStore.setPetScale(scale) }
    }

    fun setPetAlpha(alpha: Float) {
        viewModelScope.launch { settingsDataStore.setPetAlpha(alpha) }
    }

    fun setAutonomousWalk(enabled: Boolean) {
        viewModelScope.launch { settingsDataStore.setAutonomousWalkEnabled(enabled) }
    }

    fun saveApiSettings(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        maltesePrompt: String,
        goldenPrompt: String,
    ) {
        viewModelScope.launch {
            settingsDataStore.saveApiSettings(
                baseUrl = baseUrl,
                apiKey = apiKey,
                modelName = modelName,
                malteseSystemPrompt = maltesePrompt,
                goldenRetrieverSystemPrompt = goldenPrompt,
            )
        }
    }

    fun testConnection(
        baseUrl: String,
        apiKey: String,
        modelName: String,
        maltesePrompt: String,
        goldenPrompt: String,
    ) {
        if (_connectionTest.value == ConnectionTestState.Testing) return
        val testSettings = settings.value.copy(
            baseUrl = baseUrl.trim(),
            apiKey = apiKey.trim(),
            modelName = modelName.trim(),
            malteseSystemPrompt = maltesePrompt,
            goldenRetrieverSystemPrompt = goldenPrompt,
        )
        val character = testSettings.selectedCharacter
        _connectionTest.value = ConnectionTestState.Testing

        viewModelScope.launch {
            val repository = ChatRepository(
                settings = MutableStateFlow(testSettings),
                batteryLevelProvider = ::readBatteryLevel,
                timeProvider = {
                    SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
                },
            )
            val start = SystemClock.elapsedRealtime()
            var firstTokenMs = 0L
            val reply = StringBuilder()
            var failure: String? = null
            var technical: String? = null
            var success = false

            try {
                withTimeout(TEST_TIMEOUT_MS) {
                    repository.send("在吗？用一句话回应我。", character).collect { event ->
                        when (event) {
                            is ChatStreamEvent.Tag -> Unit
                            is ChatStreamEvent.Delta -> {
                                if (firstTokenMs == 0L) {
                                    firstTokenMs = SystemClock.elapsedRealtime() - start
                                }
                                reply.append(event.text)
                            }
                            is ChatStreamEvent.Done -> success = true
                            is ChatStreamEvent.Error -> {
                                failure = event.message ?: repository.friendlyError(
                                    character,
                                    event.kind,
                                )
                                technical = event.detail.takeIf { it.isNotBlank() }
                                    ?: event.kind.name
                            }
                        }
                    }
                }
            } catch (exception: TimeoutCancellationException) {
                failure = "连接超时啦，主人检查一下网络或 Base URL。"
                technical = "TIMEOUT after ${TEST_TIMEOUT_MS}ms"
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Throwable) {
                failure = repository.friendlyError(character, ChatErrorKind.NETWORK)
                technical = "${exception.javaClass.simpleName}: ${exception.message.orEmpty()}"
            }

            val total = SystemClock.elapsedRealtime() - start
            _connectionTest.value = when {
                failure != null -> ConnectionTestState.Failure(
                    message = failure!!,
                    technical = technical,
                )
                success && reply.isNotBlank() -> ConnectionTestState.Success(
                    firstTokenMs = if (firstTokenMs > 0L) firstTokenMs else total,
                    totalMs = total,
                    reply = reply.toString(),
                )
                else -> ConnectionTestState.Failure(
                    message = repository.friendlyError(
                        character,
                        ChatErrorKind.EMPTY_RESPONSE,
                    ),
                    technical = "EMPTY_RESPONSE",
                )
            }
        }
    }

    fun previewState(state: PuppyState): Boolean {
        if (!isPetRunning.value) return false
        PetOverlayService.previewState(appContext, state)
        return true
    }

    fun resetConnectionTest() {
        _connectionTest.value = ConnectionTestState.Idle
    }

    fun startPet(): StartPetResult {
        if (!OverlayPermission.isGranted(appContext)) {
            refreshPermissions()
            return StartPetResult.NeedsOverlayPermission
        }
        return try {
            PetOverlayService.start(appContext, settings.value.selectedCharacter)
            StartPetResult.Started
        } catch (exception: SecurityException) {
            StartPetResult.Failed("系统拒绝了悬浮窗服务：${exception.message.orEmpty()}")
        } catch (exception: IllegalStateException) {
            StartPetResult.Failed("当前无法启动前台服务，请回到应用后重试。")
        }
    }

    fun stopPet() {
        PetOverlayService.stop(appContext)
    }

    private fun readBatteryLevel(): Int {
        val manager = appContext.getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) level else 100
    }

    private fun readPermissions(): PermissionUiState = PermissionUiState(
        overlayGranted = OverlayPermission.isGranted(appContext),
        notificationsGranted = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED,
    )

    private companion object {
        const val TEST_TIMEOUT_MS = 30_000L
    }
}
```


## app/src/main/java/com/linepuppy/app/MainActivity.kt

```kotlin
package com.linepuppy.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.model.DEFAULT_GOLDEN_PROMPT
import com.linepuppy.app.data.model.DEFAULT_MALTESE_PROMPT
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.ui.ConnectionTestState
import com.linepuppy.app.ui.MainViewModel
import com.linepuppy.app.ui.PermissionUiState
import com.linepuppy.app.ui.StartPetResult
import com.linepuppy.app.ui.overlay.LinePuppyView
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) {
        viewModel.refreshPermissions()
    }

    private val overlaySettingsLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) {
        viewModel.refreshPermissions()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            LinePuppyTheme {
                val settings by viewModel.settings.collectAsStateWithLifecycle()
                val permissions by viewModel.permissionState.collectAsStateWithLifecycle()
                val isRunning by viewModel.isPetRunning.collectAsStateWithLifecycle()
                val testState by viewModel.connectionTest.collectAsStateWithLifecycle()
                MainPanel(
                    settings = settings,
                    permissions = permissions,
                    isRunning = isRunning,
                    testState = testState,
                    onSelectCharacter = viewModel::selectCharacter,
                    onScale = viewModel::setPetScale,
                    onAlpha = viewModel::setPetAlpha,
                    onAutonomousWalk = viewModel::setAutonomousWalk,
                    onPreview = { state ->
                        if (!viewModel.previewState(state)) {
                            toast("请先开启桌宠，再预览动作")
                        }
                    },
                    onSaveApi = { baseUrl, key, model, maltese, golden ->
                        viewModel.saveApiSettings(baseUrl, key, model, maltese, golden)
                        toast("API 配置已保存")
                    },
                    onTestApi = viewModel::testConnection,
                    onRequestOverlay = {
                        overlaySettingsLauncher.launch(OverlayPermission.settingsIntent(this))
                    },
                    onRequestNotification = ::requestNotificationPermission,
                    onPrimaryAction = {
                        when {
                            !permissions.overlayGranted -> {
                                overlaySettingsLauncher.launch(
                                    OverlayPermission.settingsIntent(this),
                                )
                            }
                            isRunning -> viewModel.stopPet()
                            else -> when (val result = viewModel.startPet()) {
                                StartPetResult.Started -> Unit
                                StartPetResult.NeedsOverlayPermission -> {
                                    overlaySettingsLauncher.launch(
                                        OverlayPermission.settingsIntent(this),
                                    )
                                }
                                is StartPetResult.Failed -> toast(result.reason)
                            }
                        }
                    },
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        viewModel.refreshPermissions()
    }

    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        if (!granted) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    private fun toast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MainPanel(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    testState: ConnectionTestState,
    onSelectCharacter: (PuppyCharacter) -> Unit,
    onScale: (Float) -> Unit,
    onAlpha: (Float) -> Unit,
    onAutonomousWalk: (Boolean) -> Unit,
    onPreview: (PuppyState) -> Unit,
    onSaveApi: (String, String, String, String, String) -> Unit,
    onTestApi: (String, String, String, String, String) -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotification: () -> Unit,
    onPrimaryAction: () -> Unit,
) {
    var tab by rememberSaveable { mutableIntStateOf(0) }

    var baseUrl by remember(settings.baseUrl) { mutableStateOf(settings.baseUrl) }
    var apiKey by remember(settings.apiKey) { mutableStateOf(settings.apiKey) }
    var modelName by remember(settings.modelName) { mutableStateOf(settings.modelName) }
    var maltesePrompt by remember(settings.malteseSystemPrompt) {
        mutableStateOf(settings.malteseSystemPrompt)
    }
    var goldenPrompt by remember(settings.goldenRetrieverSystemPrompt) {
        mutableStateOf(settings.goldenRetrieverSystemPrompt)
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text("线条小狗") }) },
        bottomBar = {
            PetActionBar(
                character = settings.selectedCharacter,
                overlayGranted = permissions.overlayGranted,
                isRunning = isRunning,
                onClick = onPrimaryAction,
            )
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            RuntimeHeader(
                settings = settings,
                permissions = permissions,
                isRunning = isRunning,
                onToggle = onPrimaryAction,
            )
            TabRow(selectedTabIndex = tab) {
                Tab(
                    selected = tab == 0,
                    onClick = { tab = 0 },
                    text = { Text("桌宠") },
                )
                Tab(
                    selected = tab == 1,
                    onClick = { tab = 1 },
                    text = { Text("API 配置") },
                )
            }
            Box(modifier = Modifier.weight(1f)) {
                when (tab) {
                    0 -> PetTab(
                        settings = settings,
                        permissions = permissions,
                        isRunning = isRunning,
                        onSelectCharacter = onSelectCharacter,
                        onScale = onScale,
                        onAlpha = onAlpha,
                        onAutonomousWalk = onAutonomousWalk,
                        onPreview = onPreview,
                        onRequestOverlay = onRequestOverlay,
                        onRequestNotification = onRequestNotification,
                        onOpenApi = { tab = 1 },
                    )
                    else -> ApiTab(
                        baseUrl = baseUrl,
                        apiKey = apiKey,
                        modelName = modelName,
                        maltesePrompt = maltesePrompt,
                        goldenPrompt = goldenPrompt,
                        testState = testState,
                        onBaseUrlChange = { baseUrl = it },
                        onApiKeyChange = { apiKey = it },
                        onModelChange = { modelName = it },
                        onMaltesePromptChange = { maltesePrompt = it },
                        onGoldenPromptChange = { goldenPrompt = it },
                        onResetPrompts = {
                            maltesePrompt = DEFAULT_MALTESE_PROMPT
                            goldenPrompt = DEFAULT_GOLDEN_PROMPT
                        },
                        onSave = {
                            onSaveApi(
                                baseUrl,
                                apiKey,
                                modelName,
                                maltesePrompt,
                                goldenPrompt,
                            )
                        },
                        onTest = {
                            onTestApi(
                                baseUrl,
                                apiKey,
                                modelName,
                                maltesePrompt,
                                goldenPrompt,
                            )
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun RuntimeHeader(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    onToggle: () -> Unit,
) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFFFFF6E9)),
        shape = RoundedCornerShape(22.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(if (isRunning) Color(0xFF43A047) else Color(0xFFBDBDBD)),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isRunning) "桌宠正在陪伴你" else "桌宠已收起",
                    fontWeight = FontWeight.SemiBold,
                )
                Text(
                    text = "当前出战：${characterLabel(settings.selectedCharacter)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                StatusChip(
                    text = if (permissions.overlayGranted) "悬浮窗✓" else "悬浮窗缺失",
                    good = permissions.overlayGranted,
                )
                Spacer(Modifier.height(4.dp))
                StatusChip(
                    text = if (permissions.notificationsGranted) "通知✓" else "通知未开",
                    good = permissions.notificationsGranted,
                )
                Spacer(Modifier.height(5.dp))
                Switch(
                    checked = isRunning,
                    onCheckedChange = { onToggle() },
                    enabled = permissions.overlayGranted,
                )
            }
        }
    }
}

@Composable
private fun StatusChip(text: String, good: Boolean) {
    Surface(
        shape = RoundedCornerShape(50),
        color = if (good) Color(0xFFE5F5E8) else Color(0xFFFFE6E6),
    ) {
        Text(
            text = text,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp),
            style = MaterialTheme.typography.labelSmall,
            color = if (good) Color(0xFF2E7D32) else Color(0xFFC62828),
        )
    }
}

@Composable
private fun PetActionBar(
    character: PuppyCharacter,
    overlayGranted: Boolean,
    isRunning: Boolean,
    onClick: () -> Unit,
) {
    Surface(tonalElevation = 3.dp, shadowElevation = 8.dp) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp),
        ) {
            if (!overlayGranted) {
                Text(
                    text = "先完成“显示在其他应用上层”授权，才能召唤桌宠。",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
                Spacer(Modifier.height(6.dp))
            }
            Button(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp),
                onClick = onClick,
            ) {
                Text(
                    text = when {
                        !overlayGranted -> "前往授权悬浮窗"
                        isRunning -> "收起桌宠"
                        else -> "开启桌宠 · ${characterLabel(character)}"
                    },
                    style = MaterialTheme.typography.titleMedium,
                )
            }
        }
    }
}

@Composable
private fun PetTab(
    settings: AppSettings,
    permissions: PermissionUiState,
    isRunning: Boolean,
    onSelectCharacter: (PuppyCharacter) -> Unit,
    onScale: (Float) -> Unit,
    onAlpha: (Float) -> Unit,
    onAutonomousWalk: (Boolean) -> Unit,
    onPreview: (PuppyState) -> Unit,
    onRequestOverlay: () -> Unit,
    onRequestNotification: () -> Unit,
    onOpenApi: () -> Unit,
) {
    var scaleValue by remember(settings.petScale) {
        mutableFloatStateOf(settings.petScale)
    }
    var alphaValue by remember(settings.petAlpha) {
        mutableFloatStateOf(settings.petAlpha)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        SectionTitle("双角色舞台")
        PuppyCharacter.entries
            .sortedBy { if (it == settings.selectedCharacter) 0 else 1 }
            .forEach { character ->
                CharacterStageCard(
                    character = character,
                    selected = character == settings.selectedCharacter,
                    onSelect = { onSelectCharacter(character) },
                )
            }

        SectionTitle("外观与行为")
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                SliderRow(
                    title = "桌宠大小",
                    valueText = "${(scaleValue * 100).roundToInt()}%",
                ) {
                    Slider(
                        value = scaleValue,
                        onValueChange = {
                            scaleValue = it
                            onScale(it)
                        },
                        valueRange = 0.5f..1.5f,
                        steps = 19,
                    )
                }
                SliderRow(
                    title = "透明度",
                    valueText = "${(alphaValue * 100).roundToInt()}%",
                ) {
                    Slider(
                        value = alphaValue,
                        onValueChange = {
                            alphaValue = it
                            onAlpha(it)
                        },
                        valueRange = 0.3f..1.0f,
                        steps = 13,
                    )
                }
                HorizontalDivider()
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("自主漫步", fontWeight = FontWeight.SemiBold)
                        Text(
                            "空闲 30 秒后，小狗会自己在桌面走走",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = settings.autonomousWalkEnabled,
                        onCheckedChange = onAutonomousWalk,
                    )
                }
            }
        }

        SectionTitle("动作预览")
        ActionPreviewCard(isRunning = isRunning, onPreview = onPreview)

        SectionTitle("权限与接口")
        PermissionRow(
            title = "显示在其他应用上层",
            description = "悬浮窗运行必需",
            granted = permissions.overlayGranted,
            actionLabel = "去授权",
            onAction = onRequestOverlay,
        )
        PermissionRow(
            title = "通知权限",
            description = "显示前台服务通知",
            granted = permissions.notificationsGranted,
            actionLabel = "允许",
            onAction = onRequestNotification,
        )
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(22.dp),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.secondaryContainer,
            ),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("API 配置", fontWeight = FontWeight.SemiBold)
                    Text(
                        if (settings.apiKey.isBlank()) {
                            "还没填写 API Key，聊天会显示卖萌报错"
                        } else {
                            "已配置 · ${settings.modelName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                OutlinedButton(onClick = onOpenApi) {
                    Text(if (settings.apiKey.isBlank()) "去配置" else "查看")
                }
            }
        }
    }
}

@Composable
private fun CharacterStageCard(
    character: PuppyCharacter,
    selected: Boolean,
    onSelect: () -> Unit,
) {
    val background = when (character) {
        PuppyCharacter.MALTESE -> Color(0xFFEAF1FF)
        PuppyCharacter.GOLDEN_RETRIEVER -> Color(0xFFFFF0D8)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = background),
        border = if (selected) {
            BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AndroidView(
                factory = { context -> LinePuppyView(context, character) },
                update = { view -> view.setCharacter(character) },
                modifier = Modifier.size(118.dp),
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = characterLabel(character),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    text = characterTagline(character),
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFF5C5650),
                )
                Spacer(Modifier.height(8.dp))
                if (selected) {
                    Text(
                        "当前出战",
                        color = MaterialTheme.colorScheme.primary,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                    )
                } else {
                    OutlinedButton(onClick = onSelect) {
                        Text("切换出战")
                    }
                }
            }
        }
    }
}

@Composable
private fun SliderRow(
    title: String,
    valueText: String,
    content: @Composable () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(title, fontWeight = FontWeight.SemiBold)
        Spacer(Modifier.weight(1f))
        Text(valueText, color = MaterialTheme.colorScheme.primary)
    }
    content()
}

@Composable
private fun ActionPreviewCard(
    isRunning: Boolean,
    onPreview: (PuppyState) -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (!isRunning) {
                Text(
                    "开启桌宠后可让它在桌面上演示动作。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            PreviewRow(
                listOf(
                    PuppyState.IDLE to "待机",
                    PuppyState.WALK to "漫步",
                    PuppyState.HAPPY to "开心",
                ),
                isRunning,
                onPreview,
            )
            PreviewRow(
                listOf(
                    PuppyState.EAT to "吃饭",
                    PuppyState.SLEEP to "睡觉",
                    PuppyState.DRAGGED to "被拎起",
                ),
                isRunning,
                onPreview,
            )
            PreviewRow(
                listOf(
                    PuppyState.TALKING to "说话",
                    PuppyState.DIZZY to "晕晕",
                    PuppyState.SIGNATURE to "招牌",
                ),
                isRunning,
                onPreview,
            )
        }
    }
}

@Composable
private fun PreviewRow(
    states: List<Pair<PuppyState, String>>,
    enabled: Boolean,
    onPreview: (PuppyState) -> Unit,
) {
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        states.forEach { (state, label) ->
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = enabled,
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    horizontal = 4.dp,
                    vertical = 8.dp,
                ),
                onClick = { onPreview(state) },
            ) {
                Text(label, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun PermissionRow(
    title: String,
    description: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (granted) {
                Color(0xFFE9F6EC)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(title, fontWeight = FontWeight.SemiBold)
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (granted) {
                Text("✓ 已授权", color = Color(0xFF2E7D32), style = MaterialTheme.typography.labelMedium)
            } else {
                OutlinedButton(onClick = onAction) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun ApiTab(
    baseUrl: String,
    apiKey: String,
    modelName: String,
    maltesePrompt: String,
    goldenPrompt: String,
    testState: ConnectionTestState,
    onBaseUrlChange: (String) -> Unit,
    onApiKeyChange: (String) -> Unit,
    onModelChange: (String) -> Unit,
    onMaltesePromptChange: (String) -> Unit,
    onGoldenPromptChange: (String) -> Unit,
    onResetPrompts: () -> Unit,
    onSave: () -> Unit,
    onTest: () -> Unit,
) {
    var showKey by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        SectionTitle("接口参数")
        OutlinedTextField(
            value = baseUrl,
            onValueChange = onBaseUrlChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Base URL") },
            placeholder = { Text("https://api.openai.com/v1") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        Text(
            "OpenAI https://api.openai.com/v1 · DeepSeek https://api.deepseek.com/v1\n" +
                "Moonshot https://api.moonshot.cn/v1 · OpenRouter https://openrouter.ai/api/v1\n" +
                "Ollama http://电脑IP:11434/v1",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = apiKey,
            onValueChange = onApiKeyChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("API Key") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            visualTransformation = if (showKey) {
                VisualTransformation.None
            } else {
                PasswordVisualTransformation()
            },
            trailingIcon = {
                TextButton(onClick = { showKey = !showKey }) {
                    Text(if (showKey) "隐藏" else "显示")
                }
            },
        )
        OutlinedTextField(
            value = modelName,
            onValueChange = onModelChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Model Name") },
            placeholder = { Text("gpt-4o-mini / deepseek-chat") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
        )
        Text(
            "模型名必须和 Base URL 的服务商一致：deepseek-chat 不能配 OpenAI 地址，gpt-4o-mini 也不能配 DeepSeek。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SectionTitle("双角色人设")
        Text(
            "支持 {time} 与 {battery} 占位符；留空保存时会恢复内置人设。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
            value = maltesePrompt,
            onValueChange = onMaltesePromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("马尔济斯 System Prompt") },
            minLines = 5,
            maxLines = 10,
            textStyle = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            shape = RoundedCornerShape(16.dp),
        )
        OutlinedTextField(
            value = goldenPrompt,
            onValueChange = onGoldenPromptChange,
            modifier = Modifier.fillMaxWidth(),
            label = { Text("小金毛 System Prompt") },
            minLines = 5,
            maxLines = 10,
            textStyle = TextStyle(fontSize = 12.sp, lineHeight = 18.sp),
            shape = RoundedCornerShape(16.dp),
        )
        TextButton(onClick = onResetPrompts) {
            Text("恢复默认双人设")
        }

        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Button(
                modifier = Modifier.weight(1f),
                onClick = onSave,
            ) {
                Text("保存配置")
            }
            OutlinedButton(
                modifier = Modifier.weight(1f),
                enabled = testState != ConnectionTestState.Testing,
                onClick = onTest,
            ) {
                Text(if (testState == ConnectionTestState.Testing) "测试中…" else "测试连接")
            }
        }

        ApiTestResult(testState)
        Text(
            "API Key 保存在本机 Preferences DataStore，不上传到除所选模型服务之外的地方。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun ApiTestResult(state: ConnectionTestState) {
    when (state) {
        ConnectionTestState.Idle -> Unit
        ConnectionTestState.Testing -> {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("正在连接模型…", style = MaterialTheme.typography.bodySmall)
            }
        }
        is ConnectionTestState.Success -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFE9F6EC)),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        "连接成功 · 首字 ${state.firstTokenMs}ms · 总 ${state.totalMs}ms",
                        color = Color(0xFF2E7D32),
                        fontWeight = FontWeight.SemiBold,
                    )
                    Text(state.reply, style = MaterialTheme.typography.bodyMedium)
                }
            }
        }
        is ConnectionTestState.Failure -> {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.errorContainer,
                ),
                shape = RoundedCornerShape(18.dp),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        state.message,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                    )
                    if (!state.technical.isNullOrBlank()) {
                        SelectionContainer {
                            Text(
                                text = state.technical,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = .85f),
                            )
                        }
                    }
                    Text(
                        "常见原因：Base URL 未包含 /v1、模型名与服务商不匹配、或代理返回 400/404。",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onErrorContainer.copy(alpha = .8f),
                    )
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

private fun characterLabel(character: PuppyCharacter): String =
    if (character == PuppyCharacter.MALTESE) "马尔济斯" else "小金毛"

private fun characterTagline(character: PuppyCharacter): String =
    if (character == PuppyCharacter.MALTESE) "云朵白 · 傲娇小可爱" else "暖金 · 温柔大暖男"

private val LinePuppyColors = lightColorScheme(
    primary = Color(0xFF6750A4),
    secondary = Color(0xFFE57373),
    background = Color(0xFFFFFBF5),
    surface = Color(0xFFFFFBF5),
    primaryContainer = Color(0xFFEDE7F6),
    secondaryContainer = Color(0xFFFFE3EC),
)

@Composable
private fun LinePuppyTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = LinePuppyColors, content = content)
}
```


## app/src/main/java/com/linepuppy/app/service/PetOverlayService.kt

```kotlin
package com.linepuppy.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.linepuppy.app.MainActivity
import com.linepuppy.app.R
import com.linepuppy.app.data.AppSettings
import com.linepuppy.app.data.SettingsDataStore
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.repository.ChatRepository
import com.linepuppy.app.data.repository.PhraseCategory
import com.linepuppy.app.data.repository.PhraseRepository
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayGeometry
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.overlay.PetOverlayRuntime
import com.linepuppy.app.overlay.PetTouchController
import com.linepuppy.app.ui.overlay.FloatingChatInputWindow
import com.linepuppy.app.ui.overlay.LinePuppyView
import com.linepuppy.app.ui.overlay.RadialMenuOverlay
import com.linepuppy.app.ui.overlay.SpeechBubbleView
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Final Phase 3 overlay service:
 * - window + drag + walking
 * - local tap/switch/sleep interactions with zero-token phrases
 * - SSE chat, typewriter speech bubble, focus-safe input window
 * - edge-aware radial menu, battery/sedentary proactive bubbles
 */
class PetOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var petView: View? = null
    private var petVisual: LinePuppyView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var touchController: PetTouchController? = null
    private var scheduler: AutonomousBehaviorScheduler? = null
    private var walkJob: Job? = null
    private var isAdded = false
    private var foregroundReady = false
    private var characterRequestVersion = 0
    private var currentCharacter = PuppyCharacter.MALTESE
    private var deferredCharacter: PuppyCharacter? = null

    private var lastInteractionMs = 0L
    private var walkDirection = 1
    private var lastDragX = 0
    private var lastDragY = 0

    private val tapTimes = LongArray(6)
    private var tapCursor = 0
    private var pendingTapAction: Runnable? = null

    private val mainHandler = Handler(Looper.getMainLooper())
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val settingsState = MutableStateFlow(AppSettings())

    private lateinit var settingsDataStore: SettingsDataStore
    private lateinit var phraseRepository: PhraseRepository
    private lateinit var chatRepository: ChatRepository
    private var deviceStateMonitor: DeviceStateMonitor? = null
    private var deviceMonitorStarted = false
    private var lastLowBatteryReminderMs = 0L

    private var bubbleView: SpeechBubbleView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleVisible = false
    private var bubbleAttached = false
    private var bubbleHideRunnable: Runnable? = null
    private var bubbleGeneration = 0
    private var chatJob: Job? = null
    private var chatRequestId = 0
    private var inputWindow: FloatingChatInputWindow? = null
    private var radialMenu: RadialMenuOverlay? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()
        settingsDataStore = SettingsDataStore(this)
        phraseRepository = PhraseRepository(this)
        chatRepository = ChatRepository(
            settings = settingsState,
            batteryLevelProvider = ::readBatteryLevel,
        )
        serviceScope.launch {
            settingsDataStore.settings.collect { settings ->
                settingsState.value = settings
                applySettings(settings)
            }
        }

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, buildNotification())
            }
            foregroundReady = true
        } catch (_: IllegalStateException) {
            stopSelf()
        }

        serviceScope.launch(Dispatchers.IO) {
            phraseRepository.preload()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundReady) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!OverlayPermission.isGranted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        if (intent?.action == ACTION_PREVIEW) {
            if (isAdded) {
                intent.getStringExtra(EXTRA_PREVIEW_STATE)
                    ?.let { runCatching { PuppyState.valueOf(it) }.getOrNull() }
                    ?.let(::previewStateInternal)
            }
            return START_STICKY
        }

        val requested = intent
            ?.getStringExtra(EXTRA_CHARACTER)
            ?.let { PuppyCharacter.fromStored(it) }

        if (requested != null) {
            lastInteractionMs = SystemClock.uptimeMillis()
            characterRequestVersion++
            if (isAdded) applyCharacter(requested) else addPetWindow(requested)
        } else if (!isAdded) {
            val version = characterRequestVersion
            serviceScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    settingsDataStore.settings.first().selectedCharacter
                }
                if (version != characterRequestVersion) return@launch
                if (!isAdded) addPetWindow(saved) else applyCharacter(saved)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        mainHandler.removeCallbacksAndMessages(null)
        pendingTapAction = null
        chatJob?.cancel()
        chatJob = null
        scheduler?.stop()
        scheduler = null
        walkJob?.cancel()
        walkJob = null
        deviceStateMonitor?.stop()
        deviceStateMonitor = null
        deviceMonitorStarted = false
        radialMenu?.dismiss()
        radialMenu = null
        inputWindow?.dismiss()
        inputWindow = null
        removeBubbleWindow()
        serviceScope.cancel()

        val view = petView
        if (view != null && isAdded) {
            runCatching { windowManager.removeViewImmediate(view) }
        }
        touchController?.release()
        petVisual?.release()
        touchController = null
        petVisual = null
        petView = null
        windowParams = null
        isAdded = false
        PetOverlayRuntime.markRunning(false)
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun addPetWindow(character: PuppyCharacter) {
        if (isAdded || !OverlayPermission.isGranted(this)) return

        currentCharacter = character
        val settings = settingsState.value
        val scaledDp = (PET_SIZE_DP * settings.petScale).roundToInt().coerceIn(70, 210)
        val sizePx = dp(scaledDp)
        val view = LinePuppyView(this, character)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(160)
            alpha = settings.petAlpha
            title = "LinePuppyOverlay"
        }

        view.onStateChanged = { newState ->
            if (newState == PuppyState.WALK) startWalking() else stopWalking()
            if (newState == PuppyState.SIGNATURE) {
                deferredCharacter?.let { next ->
                    deferredCharacter = null
                    switchTo(next, persist = false)
                }
            }
        }

        val controller = PetTouchController(
            context = this,
            params = params,
            callbacks = object : PetTouchController.Callbacks {
                override fun onTap(view: View) = handleTapSequence()

                override fun onLongPress(view: View) = showRadialMenu()

                override fun onDragStart() = handleDragStart(view, params)

                override fun onDragMove() = handleDragMove(view, params)

                override fun onDragEnd() = handleDragEnd(view)
            },
        )
        controller.attach(view)
        touchController = controller

        try {
            windowManager.addView(view, params)
            petView = view
            petVisual = view
            windowParams = params
            isAdded = true
            lastInteractionMs = SystemClock.uptimeMillis()
            PetOverlayRuntime.markRunning(true)
            startScheduler(view)
            startDeviceMonitor()
            scheduleGreeting()
        } catch (_: WindowManager.BadTokenException) {
            view.release()
            stopSelf()
        } catch (_: SecurityException) {
            view.release()
            stopSelf()
        }
    }

    // ---------------------------------------------------------------
    // Tap sequence: single tap = local action; double = chat; 5 taps = dizzy
    // ---------------------------------------------------------------

    private fun handleTapSequence() {
        val view = petVisual ?: return
        if (view.isSwitching) return
        if (view.currentState == PuppyState.DIZZY) return

        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        val now = SystemClock.uptimeMillis()
        tapTimes[tapCursor % tapTimes.size] = now
        tapCursor++

        pendingTapAction?.let(mainHandler::removeCallbacks)
        pendingTapAction = null

        if (countTapsWithin(RAPID_TAP_WINDOW_MS) >= RAPID_TAP_COUNT) {
            resetTaps()
            view.playState(PuppyState.DIZZY, 3000L)
            return
        }

        val action = Runnable {
            pendingTapAction = null
            if (!isAdded) return@Runnable
            val taps = countTapsWithin(DOUBLE_TAP_WINDOW_MS)
            if (taps == 2) {
                openChatInput()
            } else {
                view.playTapReaction()
                showLocalPhrase(PhraseCategory.HEAD_PAT)
            }
            resetTaps()
        }
        pendingTapAction = action
        mainHandler.postDelayed(action, TAP_SETTLE_MS)
    }

    private fun countTapsWithin(windowMs: Long): Int {
        val now = SystemClock.uptimeMillis()
        var count = 0
        for (tapTime in tapTimes) {
            if (tapTime > 0L && now - tapTime <= windowMs) count++
        }
        return count
    }

    private fun resetTaps() {
        tapTimes.fill(0L)
        tapCursor = 0
    }

    // ---------------------------------------------------------------
    // Radial menu and local interactions
    // ---------------------------------------------------------------

    private fun showRadialMenu() {
        val view = petVisual ?: return
        if (view.isSwitching) return
        lastInteractionMs = SystemClock.uptimeMillis()
        pendingTapAction?.let(mainHandler::removeCallbacks)
        pendingTapAction = null
        stopWalking()
        interruptChat()
        hideBubble(false)
        val params = windowParams ?: return
        val menu = radialMenu ?: RadialMenuOverlay(this, ::handleMenuAction).also {
            radialMenu = it
        }
        menu.show(
            anchorX = params.x + params.width / 2f,
            anchorY = params.y + params.height / 2f,
            character = currentCharacter,
        )
    }

    private fun handleMenuAction(action: RadialMenuOverlay.Action) {
        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        hideBubble(false)
        val view = petVisual ?: return
        when (action) {
            RadialMenuOverlay.Action.SWITCH_PARTNER -> switchPartner()
            RadialMenuOverlay.Action.FEED -> {
                interruptChat()
                view.playState(PuppyState.EAT)
                showBubble(feedPhrase(), streaming = false)
            }
            RadialMenuOverlay.Action.PAT -> {
                interruptChat()
                view.playSignature()
                showLocalPhrase(PhraseCategory.HEAD_PAT)
            }
            RadialMenuOverlay.Action.SLEEP -> {
                interruptChat()
                if (view.currentState == PuppyState.SLEEP) {
                    view.playState(PuppyState.IDLE, 0L)
                } else {
                    view.playState(PuppyState.SLEEP, 0L)
                }
            }
            RadialMenuOverlay.Action.SETTINGS -> {
                interruptChat()
                openSettings()
            }
        }
    }

    private fun switchPartner() {
        switchTo(currentCharacter.other())
    }

    private fun switchTo(character: PuppyCharacter, persist: Boolean = true) {
        if (character == currentCharacter) return
        if (persist) {
            serviceScope.launch { settingsDataStore.setCharacter(character) }
        }
        val view = petVisual ?: run {
            currentCharacter = character
            return
        }
        if (view.isSwitching) {
            deferredCharacter = character
            return
        }
        interruptChat()
        stopWalking()
        hideBubble(false)
        currentCharacter = character
        view.switchCharacter(character)
        mainHandler.postDelayed({
            if (isAdded && currentCharacter == character && inputWindow?.isShowing != true) {
                showLocalPhrase(PhraseCategory.SWITCH_IN)
            }
        }, 380L)
    }

    private fun feedPhrase(): String = if (currentCharacter == PuppyCharacter.MALTESE) {
        "骨头！本小狗开动啦♡"
    } else {
        "嘿嘿，是骨头！谢谢主人~"
    }

    private fun openSettings() {
        val intent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        runCatching { startActivity(intent) }
    }

    // ---------------------------------------------------------------
    // Drag / walking
    // ---------------------------------------------------------------

    private fun handleDragStart(view: View, params: WindowManager.LayoutParams) {
        lastInteractionMs = SystemClock.uptimeMillis()
        pendingTapAction?.let(mainHandler::removeCallbacks)
        pendingTapAction = null
        stopWalking()
        lastDragX = params.x
        lastDragY = params.y
        petVisual?.clearDrag()
        petVisual?.playState(PuppyState.DRAGGED, 0L)
    }

    private fun handleDragMove(view: View, params: WindowManager.LayoutParams) {
        val dx = params.x - lastDragX
        val dy = params.y - lastDragY
        lastDragX = params.x
        lastDragY = params.y
        petVisual?.setDragVector(dx.toFloat(), dy.toFloat())
        safelyUpdateWindow()
    }

    private fun handleDragEnd(view: View) {
        lastInteractionMs = SystemClock.uptimeMillis()
        petVisual?.clearDrag()
        petVisual?.playState(PuppyState.IDLE, 0L)
        snapToNearestEdge()
    }

    private fun applyCharacter(character: PuppyCharacter) {
        switchTo(character, persist = false)
    }

    private fun applySettings(settings: AppSettings) {
        if (!isAdded) return
        val view = petVisual ?: return
        val params = windowParams ?: return

        val scaledDp = (PET_SIZE_DP * settings.petScale).roundToInt().coerceIn(70, 210)
        val targetPx = dp(scaledDp)
        var windowChanged = false
        if (params.width != targetPx || params.height != targetPx) {
            params.width = targetPx
            params.height = targetPx
            val screenWidth = resources.displayMetrics.widthPixels
            val screenHeight = resources.displayMetrics.heightPixels
            params.x = params.x.coerceIn(0, (screenWidth - targetPx).coerceAtLeast(0))
            params.y = params.y.coerceIn(0, (screenHeight - targetPx).coerceAtLeast(0))
            windowChanged = true
        }
        if (params.alpha != settings.petAlpha) {
            params.alpha = settings.petAlpha
            windowChanged = true
        }
        if (windowChanged) safelyUpdateWindow()

        if (currentCharacter != settings.selectedCharacter) {
            // switchTo handles an in-flight Poof by queueing the next character.
            switchTo(settings.selectedCharacter, persist = false)
        }
        if (!settings.autonomousWalkEnabled && view.currentState == PuppyState.WALK) {
            stopWalking()
            view.playState(PuppyState.IDLE, 0L)
        }
    }

    private fun previewStateInternal(state: PuppyState) {
        val view = petVisual ?: return
        lastInteractionMs = SystemClock.uptimeMillis()
        pendingTapAction?.let(mainHandler::removeCallbacks)
        pendingTapAction = null
        stopWalking()
        interruptChat()
        hideBubble(false)
        when (state) {
            PuppyState.SIGNATURE -> view.playSignature()
            PuppyState.DRAGGED -> view.playState(state, 1500L)
            PuppyState.TALKING -> view.playState(state, 2600L)
            PuppyState.SLEEP -> view.playState(state, 4000L)
            PuppyState.WALK -> view.playState(state, 6000L)
            else -> view.playState(state)
        }
    }

    private fun startWalking() {
        val view = petVisual ?: return
        val params = windowParams ?: return
        walkJob?.cancel()
        val screenWidth = resources.displayMetrics.widthPixels
        walkDirection = if (params.x + params.width / 2 < screenWidth / 2) 1 else -1
        view.setFacingLeft(walkDirection < 0)
        walkJob = serviceScope.launch {
            val step = (WALK_STEP_DP * resources.displayMetrics.density).roundToInt()
                .coerceAtLeast(1)
            while (isActive && view.currentState == PuppyState.WALK) {
                val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                if (maxX <= 0) {
                    delay(500L)
                    continue
                }
                var nextX = params.x + walkDirection * step
                if (nextX <= 0) {
                    nextX = 0
                    walkDirection = 1
                    view.setFacingLeft(false)
                } else if (nextX >= maxX) {
                    nextX = maxX
                    walkDirection = -1
                    view.setFacingLeft(true)
                }
                params.x = nextX
                safelyUpdateWindow()
                delay(FRAME_DELAY_MS)
            }
        }
    }

    private fun stopWalking() {
        walkJob?.cancel()
        walkJob = null
    }

    // ---------------------------------------------------------------
    // Speech bubble
    // ---------------------------------------------------------------

    private fun scheduleGreeting() {
        mainHandler.postDelayed({
            if (isAdded && bubbleView == null && inputWindow?.isShowing != true &&
                chatJob?.isActive != true
            ) {
                showLocalPhrase(PhraseCategory.GREETING)
            }
        }, GREETING_DELAY_MS)
    }

    private fun showLocalPhrase(category: PhraseCategory) {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        val phrase = phraseRepository.randomPhrase(currentCharacter, category)
        showBubble(phrase, streaming = false)
    }

    private fun showBubble(text: String, streaming: Boolean) {
        val view = ensureBubbleView() ?: return
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        bubbleGeneration++
        view.animate().cancel()
        view.alpha = 1f
        if (!bubbleAttached) {
            if (!addBubbleWindow(view)) return
        }
        bubbleVisible = true
        view.showText(text, streaming)
        updateBubblePosition()
    }

    private fun ensureBubbleView(): SpeechBubbleView? {
        bubbleView?.let { return it }
        val view = SpeechBubbleView(this)
        view.onBubbleClick = {
            interruptChat()
            hideBubble(true)
        }
        view.onContentSizeChanged = { updateBubblePosition() }
        view.onStreamingComplete = {
            scheduleBubbleHide()
        }
        bubbleView = view
        return view
    }

    private fun addBubbleWindow(view: SpeechBubbleView): Boolean {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
            title = "LinePuppyBubble"
        }
        return try {
            windowManager.addView(view, params)
            bubbleParams = params
            bubbleAttached = true
            bubbleVisible = true
            true
        } catch (_: WindowManager.BadTokenException) {
            view.release()
            bubbleView = null
            false
        } catch (_: SecurityException) {
            view.release()
            bubbleView = null
            false
        }
    }

    private fun updateBubblePosition() {
        if (!bubbleVisible) return
        val bubble = bubbleView ?: return
        val params = bubbleParams ?: return
        val petParams = windowParams ?: return

        val screenWidth = resources.displayMetrics.widthPixels
        val screenHeight = resources.displayMetrics.heightPixels
        val statusBar = statusBarHeightPx()
        val navBar = navigationBarHeightPx()
        val maxWidth = min(dp(BUBBLE_MAX_WIDTH_DP), screenWidth - dp(24))
        bubble.measureBubble(maxWidth)
        var bubbleWidth = bubble.bubbleWidth()
        if (bubbleWidth <= 0) bubbleWidth = dp(120)
        val bubbleHeight = bubble.measuredHeight.coerceAtLeast(dp(44))

        // Design-space head top is 34/140 and body bottom is 126/140; derive
        // them from the current window size so the bubble follows the scale
        // slider instead of using fixed 140dp offsets.
        val aboveY = petParams.y + petParams.width * 0.24f - bubbleHeight
        val belowY = petParams.y + petParams.width * 0.91f
        val showAbove = aboveY >= statusBar + dp(8)

        bubble.setTailAtTop(!showAbove)
        var y = if (showAbove) aboveY else belowY
        val minY = (statusBar + dp(8)).toFloat()
        val maxY = max(minY, (screenHeight - navBar - bubbleHeight - dp(8)).toFloat())
        y = y.coerceIn(minY, maxY)

        val minX = dp(12).toFloat()
        val maxX = max(minX, (screenWidth - bubbleWidth - dp(12)).toFloat())
        val petCenterX = petParams.x + petParams.width / 2f
        val x = (petCenterX - bubbleWidth / 2f).coerceIn(minX, maxX)
        bubble.setTailCenterX(petCenterX - x)

        params.x = x.roundToInt()
        params.y = y.roundToInt()
        params.width = WindowManager.LayoutParams.WRAP_CONTENT
        params.height = WindowManager.LayoutParams.WRAP_CONTENT
        runCatching { windowManager.updateViewLayout(bubble, params) }
    }

    private fun scheduleBubbleHide() {
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        val runnable = Runnable {
            petVisual?.stopTalking()
            hideBubble(true)
        }
        bubbleHideRunnable = runnable
        mainHandler.postDelayed(runnable, BUBBLE_HOLD_MS)
    }

    private fun hideBubble(animate: Boolean) {
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        if (!bubbleVisible) return
        bubbleVisible = false
        petVisual?.stopTalking()
        val view = bubbleView ?: return
        val token = ++bubbleGeneration
        if (animate) {
            view.animate()
                .alpha(0f)
                .setDuration(BUBBLE_FADE_MS)
                .withEndAction {
                    if (token == bubbleGeneration) removeBubbleWindow()
                }
                .start()
        } else {
            removeBubbleWindow()
        }
    }

    private fun removeBubbleWindow() {
        bubbleVisible = false
        bubbleHideRunnable?.let(mainHandler::removeCallbacks)
        bubbleHideRunnable = null
        val view = bubbleView ?: return
        view.animate().cancel()
        runCatching { windowManager.removeViewImmediate(view) }
        view.release()
        bubbleView = null
        bubbleParams = null
        bubbleAttached = false
    }

    // ---------------------------------------------------------------
    // Chat input + SSE
    // ---------------------------------------------------------------

    private fun openChatInput() {
        if (inputWindow?.isShowing == true) return
        pendingTapAction?.let(mainHandler::removeCallbacks)
        pendingTapAction = null
        radialMenu?.dismiss()
        hideBubble(false)
        stopWalking()
        interruptChat()
        val window = FloatingChatInputWindow(
            context = this,
            character = currentCharacter,
            onSend = { text -> sendChat(text) },
            onDismiss = { inputWindow = null },
        )
        inputWindow = window
        window.show()
    }

    private fun sendChat(text: String) {
        val view = petVisual ?: return
        val character = currentCharacter
        val clean = text.trim()
        if (clean.isEmpty()) return

        interruptChat()
        chatRequestId++
        val requestId = chatRequestId
        stopWalking()
        view.startTalking()
        showBubble("…", streaming = true)

        val fullText = StringBuilder()
        chatJob = serviceScope.launch {
            try {
                chatRepository.send(clean, character).collect { event ->
                    if (requestId != chatRequestId) return@collect
                    when (event) {
                        is ChatStreamEvent.Tag -> view.playState(event.state)
                        is ChatStreamEvent.Delta -> {
                            fullText.append(event.text)
                            bubbleView?.showText(fullText.toString(), true)
                            updateBubblePosition()
                        }
                        is ChatStreamEvent.Done -> {
                            bubbleView?.finishStreaming()
                        }
                        is ChatStreamEvent.Error -> {
                            val message = event.message ?: chatRepository.friendlyError(
                                character = character,
                                kind = event.kind,
                                detail = event.detail,
                            )
                            bubbleView?.showText(message, isStreaming = false)
                            updateBubblePosition()
                            view.playState(PuppyState.HAPPY, 2200L)
                        }
                    }
                }
            } catch (exception: CancellationException) {
                throw exception
            } catch (_: Throwable) {
                if (requestId == chatRequestId) {
                    val message = chatRepository.friendlyError(
                        character = character,
                        kind = ChatErrorKind.NETWORK,
                    )
                    bubbleView?.showText(message, isStreaming = false)
                    updateBubblePosition()
                    view.playState(PuppyState.HAPPY, 2200L)
                }
            } finally {
                if (requestId == chatRequestId) {
                    bubbleView?.finishStreaming()
                }
            }
        }
    }

    private fun interruptChat() {
        chatJob?.cancel()
        chatJob = null
        chatRequestId++
        petVisual?.stopTalking()
    }

    // ---------------------------------------------------------------
    // Scheduler / device state
    // ---------------------------------------------------------------

    private fun startScheduler(view: LinePuppyView) {
        scheduler?.stop()
        val newScheduler = AutonomousBehaviorScheduler(
            scope = serviceScope,
            isUserIdle = {
                SystemClock.uptimeMillis() - lastInteractionMs >= IDLE_THRESHOLD_MS
            },
            canAutoChange = {
                view.currentState != PuppyState.DRAGGED &&
                    view.currentState != PuppyState.TALKING &&
                    !view.isSwitching &&
                    chatJob?.isActive != true
            },
            onStateSelected = { state ->
                if (!view.isSwitching && chatJob?.isActive != true) {
                    val chosen = if (
                        state == PuppyState.WALK &&
                        !settingsState.value.autonomousWalkEnabled
                    ) {
                        PuppyState.IDLE
                    } else {
                        state
                    }
                    view.playState(chosen)
                }
            },
            batteryLevelProvider = ::readBatteryLevel,
        )
        newScheduler.onAutonomousBubbleEvent = { event ->
            if (event == AutonomousBehaviorScheduler.EVENT_LOW_BATTERY) {
                handleLowBattery()
            }
        }
        newScheduler.start()
        scheduler = newScheduler
    }

    private fun startDeviceMonitor() {
        if (deviceMonitorStarted) return
        deviceMonitorStarted = true
        val monitor = DeviceStateMonitor(
            context = this,
            scope = serviceScope,
            onLowBattery = ::handleLowBattery,
            onSedentaryReminder = ::handleSedentary,
        )
        monitor.start()
        deviceStateMonitor = monitor
    }

    private fun handleLowBattery() {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        val now = SystemClock.uptimeMillis()
        // DeviceStateMonitor and the autonomous scheduler can both notice the
        // same battery episode; keep one bubble per five minutes.
        if (now - lastLowBatteryReminderMs < LOW_BATTERY_REMINDER_GAP_MS) return
        lastLowBatteryReminderMs = now
        showLocalPhrase(PhraseCategory.LOW_BATTERY)
    }

    private fun handleSedentary() {
        if (!isAdded) return
        if (inputWindow?.isShowing == true) return
        if (chatJob?.isActive == true) return
        showLocalPhrase(PhraseCategory.SEDENTARY)
    }

    private fun readBatteryLevel(): Int {
        val manager = getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) level else 100
    }

    // ---------------------------------------------------------------
    // Window helpers / notification
    // ---------------------------------------------------------------

    private fun snapToNearestEdge() {
        val params = windowParams ?: return
        params.x = OverlayGeometry.snapXToNearestEdge(
            windowX = params.x,
            petWidth = params.width,
            screenWidth = resources.displayMetrics.widthPixels,
        )
        safelyUpdateWindow()
    }

    private fun safelyUpdateWindow() {
        val view = petView ?: return
        val params = windowParams ?: return
        if (!isAdded) return
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // View was removed while an input event was in flight.
        }
        if (bubbleVisible) updateBubblePosition()
    }

    private fun statusBarHeightPx(): Int {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(24)
    }

    private fun navigationBarHeightPx(): Int {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id) else dp(48)
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, PetOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_puppy)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.stop_pet), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.overlay_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "line_puppy_overlay"
        private const val NOTIFICATION_ID = 17001
        private const val REQUEST_STOP = 17002
        private const val ACTION_STOP = "com.linepuppy.app.action.STOP_OVERLAY"
        private const val ACTION_SET_CHARACTER = "com.linepuppy.app.action.SET_CHARACTER"
        private const val ACTION_PREVIEW = "com.linepuppy.app.action.PREVIEW_STATE"
        private const val EXTRA_CHARACTER = "extra_character"
        private const val EXTRA_PREVIEW_STATE = "extra_preview_state"
        private const val PET_SIZE_DP = 140
        private const val FRAME_DELAY_MS = 16L
        private const val WALK_STEP_DP = .45f
        private const val RAPID_TAP_WINDOW_MS = 2000L
        private const val RAPID_TAP_COUNT = 5
        private const val DOUBLE_TAP_WINDOW_MS = 350L
        private const val TAP_SETTLE_MS = 330L
        private const val IDLE_THRESHOLD_MS = 30_000L
        private const val BUBBLE_MAX_WIDTH_DP = 210
        private const val BUBBLE_HOLD_MS = 5000L
        private const val BUBBLE_FADE_MS = 180L
        private const val GREETING_DELAY_MS = 1200L
        private const val LOW_BATTERY_REMINDER_GAP_MS = 5L * 60L * 1000L

        fun start(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context).putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun updateCharacter(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context)
                    .setAction(ACTION_SET_CHARACTER)
                    .putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun previewState(context: Context, state: PuppyState) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context)
                    .setAction(ACTION_PREVIEW)
                    .putExtra(EXTRA_PREVIEW_STATE, state.name),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PetOverlayService::class.java))
        }

        private fun buildIntent(context: Context): Intent =
            Intent(context, PetOverlayService::class.java)
    }
}
```
