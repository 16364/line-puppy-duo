# 第三阶段完整代码（无省略）

版本：0.4.0-phase3 / versionCode 5


## app/src/main/assets/puppy_phrases.json

```json
{
  "MALTESE": {
    "switch_in": [
      "汪呜！本小狗登场，主人快看我♡",
      "哼哼~ 换我来陪你啦，U・x・U",
      "云朵马尔济斯，闪亮登场！",
      "主人主人，我比刚才那只更可爱对不对？"
    ],
    "head_pat": [
      "呜哇…再摸一下嘛，就一下！",
      "哼，本小狗才没有很享受呢…♡",
      "主人的手好暖，汪呜~",
      "摸头可以，但不能摸太久哦，哼哼~",
      "U・x・U 本小狗今天也被主人治愈啦。"
    ],
    "low_battery": [
      "汪呜…主人，我快没电啦，记得充电！",
      "电量见底啦，本小狗要省电卖萌了…",
      "哼，再不充电，我就不摇尾巴了！",
      "主人，手机和我都需要补充能量啦~"
    ],
    "sedentary_reminder": [
      "主人坐太久啦！起来喝口水，顺便摸摸我嘛~",
      "哼哼，再不动一动，本小狗要生气了！",
      "站起来伸个懒腰吧，本小狗陪你一起~",
      "坐太久会变成小蘑菇的，快起来走走！"
    ],
    "greeting": [
      "汪呜！今天也要和主人黏在一起♡",
      "早上好呀主人，本小狗已经准备好卖萌啦！",
      "晚上好~ 今天也辛苦啦，贴贴！",
      "主人回来啦，本小狗等你好久哦。",
      "新的一天，也要先摸摸本小狗再开始！"
    ]
  },
  "GOLDEN_RETRIEVER": {
    "switch_in": [
      "汪~ 小金毛来啦，主人贴贴！",
      "嘿嘿，今天也让我陪着你吧~",
      "暖黄大暖男报到，汪！",
      "主人别忙啦，先摸摸我的长耳朵嘛~"
    ],
    "head_pat": [
      "嘿嘿…主人的手好舒服~",
      "汪~ 再摸一会儿嘛，我乖乖的。",
      "贴贴~ 我最喜欢主人啦。",
      "被摸头啦，今天也是幸福的小狗。",
      "(・ω・) 主人的手有阳光的味道~"
    ],
    "low_battery": [
      "呜…电量快见底了，主人记得充电哦。",
      "汪~ 我有点饿电了，充一下好不好？",
      "主人，手机没电的话我就不能陪你啦。",
      "嘿嘿…充电线在等你，我也在等你。"
    ],
    "sedentary_reminder": [
      "主人，坐太久啦，起来走两步、喝口水吧~",
      "嘿嘿，我陪主人一起伸个懒腰！",
      "汪~ 休息一下眼睛，看看窗外的云吧。",
      "主人辛苦啦，站起来活动一下好不好？"
    ],
    "greeting": [
      "汪~ 今天也一起慢慢过吧。",
      "早上好，主人！我给你留了满满的好心情。",
      "晚上好~ 辛苦一天啦，靠着我休息一下。",
      "主人回来啦，嘿嘿，我一直在等你。",
      "新的一天，也要记得好好吃饭哦。"
    ]
  }
}
```


## app/src/main/java/com/linepuppy/app/data/model/ApiConfig.kt

```kotlin
package com.linepuppy.app.data.model

/**
 * OpenAI-compatible endpoint configuration.
 *
 * Phase 3 ships a read-only placeholder source; Phase 4 will implement
 * [ApiConfigProvider] on top of DataStore without touching ChatRepository.
 */
data class ApiConfig(
    val baseUrl: String = "https://api.openai.com/v1",
    val apiKey: String = "",
    val model: String = "gpt-4o-mini",
    val temperature: Double = 0.8,
    val maxTokens: Int = 180,
    val timeoutSeconds: Long = 30L,
    val malteseSystemPrompt: String? = null,
    val goldenSystemPrompt: String? = null,
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && apiKey.isNotBlank() && model.isNotBlank()
}

/** Implemented by the Phase 4 DataStore settings layer. */
interface ApiConfigProvider {
    fun load(): ApiConfig
}

/** Placeholder used until the settings page exists. */
object DefaultApiConfigProvider : ApiConfigProvider {
    override fun load(): ApiConfig = ApiConfig()
}

/** Useful for tests and for a future settings preview. */
class InMemoryApiConfigProvider(
    @Volatile var config: ApiConfig = ApiConfig(),
) : ApiConfigProvider {
    override fun load(): ApiConfig = config
}
```


## app/src/main/java/com/linepuppy/app/data/model/ChatMessage.kt

```kotlin
package com.linepuppy.app.data.model

enum class ChatRole(val wireName: String) {
    SYSTEM("system"),
    USER("user"),
    ASSISTANT("assistant"),
}

data class ChatMessage(
    val role: ChatRole,
    val content: String,
)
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
        return JSONObject()
            .put("model", config.model)
            .put("stream", true)
            .put("temperature", config.temperature)
            .put("max_tokens", config.maxTokens)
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
            return if (trimmed.endsWith("/chat/completions")) {
                trimmed
            } else {
                "$trimmed/chat/completions"
            }
        }

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }
}
```


## app/src/main/java/com/linepuppy/app/data/repository/ChatRepository.kt

```kotlin
package com.linepuppy.app.data.repository

import com.linepuppy.app.data.model.ApiConfig
import com.linepuppy.app.data.model.ApiConfigProvider
import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.data.model.ChatRole
import com.linepuppy.app.data.model.DefaultApiConfigProvider
import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.data.network.ChatStreamEvent
import com.linepuppy.app.data.network.OpenAiSseClient
import com.linepuppy.app.model.PuppyCharacter
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow

/**
 * Owns the two personas, the last six rounds of context, and the mapping from
 * technical failures to in-character bubbles.
 */
class ChatRepository(
    private val client: OpenAiSseClient = OpenAiSseClient(),
    private val configProvider: ApiConfigProvider = DefaultApiConfigProvider,
    private val batteryLevelProvider: () -> Int = { 100 },
    private val timeProvider: () -> String = {
        SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
    },
) {
    private val history = ArrayDeque<ChatMessage>()

    fun send(userText: String, character: PuppyCharacter): Flow<ChatStreamEvent> = flow {
        val clean = userText.trim()
        if (clean.isEmpty()) return@flow

        val config = runCatching { configProvider.load() }.getOrElse { ApiConfig() }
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
        val persona = when (character) {
            PuppyCharacter.MALTESE -> config.malteseSystemPrompt
                ?.takeIf { it.isNotBlank() }
                ?: MALTESE_PERSONA
            PuppyCharacter.GOLDEN_RETRIEVER -> config.goldenSystemPrompt
                ?.takeIf { it.isNotBlank() }
                ?: GOLDEN_PERSONA
        }
        val battery = batteryLevel.coerceIn(0, 100)
        return buildString {
            append(persona)
            append("\n\n当前时间：")
            append(time)
            append("，设备电量：")
            append(battery)
            append("%。\n")
            append(
                "回复要求：\n" +
                    "1. 全文控制在 15~45 个汉字，口语化、短句、可爱，不要长篇解释。\n" +
                    "2. 必须以动作标签开头，标签只能是 [HAPPY] [TALKING] [EAT] [SLEEP] [DIZZY] [SIGNATURE] 之一。\n" +
                    "3. 标签后直接写正文，不要解释标签，不要换行、列表或 Markdown。",
            )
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

        val MALTESE_PERSONA = """
            你是“线条小狗”里的马尔济斯：率真活泼、有点小傲娇、爱比心和撒娇的白色小云朵。
            自称“本小狗”或“我”，称呼用户“主人”。常用“汪呜！”“哼哼~”“U・x・U”“♡”。
        """.trimIndent()

        val GOLDEN_PERSONA = """
            你是“线条小狗”里的金色寻回犬：温顺敦厚、包容力满分的暖黄大暖男，憨憨的、有点天然呆。
            常用“汪~”“嘿嘿”“贴贴~”“(・ω・)”“^ ^”。
        """.trimIndent()
    }
}
```


## app/src/main/java/com/linepuppy/app/data/repository/PhraseRepository.kt

```kotlin
package com.linepuppy.app.data.repository

import android.content.Context
import com.linepuppy.app.model.PuppyCharacter
import java.io.IOException
import kotlin.random.Random
import org.json.JSONException
import org.json.JSONObject

enum class PhraseCategory(val key: String) {
    SWITCH_IN("switch_in"),
    HEAD_PAT("head_pat"),
    LOW_BATTERY("low_battery"),
    SEDENTARY("sedentary_reminder"),
    GREETING("greeting"),
}

/**
 * Reads the bundled phrase library once, then answers synchronously from memory.
 * A small code fallback keeps taps working even if the asset is unreadable.
 */
class PhraseRepository(context: Context) {
    private val appContext = context.applicationContext
    private val random = Random.Default

    @Volatile
    private var loaded: Map<String, Map<String, List<String>>>? = null

    /** Call from Dispatchers.IO during service startup. */
    fun preload() {
        if (loaded != null) return
        loaded = runCatching { parseAsset() }.getOrElse { emptyMap() }
    }

    fun randomPhrase(character: PuppyCharacter, category: PhraseCategory): String {
        val byCategory = loaded?.get(character.name)
        val fromAsset = byCategory?.get(category.key)
        val pool = fromAsset?.takeIf { it.isNotEmpty() }
            ?: FALLBACK[character.name]?.get(category.key)
            ?: listOf("汪呜…")
        return pool[random.nextInt(pool.size)]
    }

    private fun parseAsset(): Map<String, Map<String, List<String>>> {
        val text = try {
            appContext.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (exception: IOException) {
            return emptyMap()
        }
        val root = try {
            JSONObject(text)
        } catch (exception: JSONException) {
            return emptyMap()
        }
        val result = HashMap<String, Map<String, List<String>>>()
        for (character in PuppyCharacter.entries) {
            val role = root.optJSONObject(character.name) ?: continue
            val categories = HashMap<String, List<String>>()
            for (category in PhraseCategory.entries) {
                val array = role.optJSONArray(category.key) ?: continue
                val phrases = ArrayList<String>(array.length())
                for (index in 0 until array.length()) {
                    val phrase = array.optString(index).trim()
                    if (phrase.isNotEmpty()) phrases.add(phrase)
                }
                if (phrases.isNotEmpty()) categories[category.key] = phrases
            }
            if (categories.isNotEmpty()) result[character.name] = categories
        }
        return result
    }

    private companion object {
        const val ASSET_NAME = "puppy_phrases.json"

        val FALLBACK: Map<String, Map<String, List<String>>> = mapOf(
            PuppyCharacter.MALTESE.name to mapOf(
                PhraseCategory.SWITCH_IN.key to listOf("汪呜！本小狗登场♡", "哼哼~ 换我来陪你啦！"),
                PhraseCategory.HEAD_PAT.key to listOf("呜哇…再摸一下嘛！", "本小狗才没有很享受呢…♡"),
                PhraseCategory.LOW_BATTERY.key to listOf("汪呜…我快没电啦，主人记得充电！"),
                PhraseCategory.SEDENTARY.key to listOf("主人坐太久啦，起来喝口水嘛~"),
                PhraseCategory.GREETING.key to listOf("汪呜！今天也要和主人黏在一起♡"),
            ),
            PuppyCharacter.GOLDEN_RETRIEVER.name to mapOf(
                PhraseCategory.SWITCH_IN.key to listOf("汪~ 小金毛来啦，主人贴贴！"),
                PhraseCategory.HEAD_PAT.key to listOf("嘿嘿…主人的手好舒服~", "汪~ 再摸一会儿嘛。"),
                PhraseCategory.LOW_BATTERY.key to listOf("呜…电量快见底了，主人记得充电哦。"),
                PhraseCategory.SEDENTARY.key to listOf("主人，坐太久啦，起来走两步吧~"),
                PhraseCategory.GREETING.key to listOf("汪~ 今天也一起慢慢过吧。"),
            ),
        )
    }
}
```


## app/src/main/java/com/linepuppy/app/service/DeviceStateMonitor.kt

```kotlin
package com.linepuppy.app.service

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.BatteryManager
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Battery + screen-on monitor for proactive bubbles.
 *
 * Low battery fires once per "below 20% and unplugged" episode.
 * Sedentary fires once per continuous 45-minute screen-on period.
 */
class DeviceStateMonitor(
    context: Context,
    private val scope: CoroutineScope,
    private val onLowBattery: () -> Unit,
    private val onSedentaryReminder: () -> Unit,
) {
    private val appContext = context.applicationContext
    private val powerManager = appContext.getSystemService(PowerManager::class.java)
    private var ticker: Job? = null
    private var registered = false

    private var screenOn = false
    private var screenOnStartMs = 0L
    private var lowBatteryNotified = false
    private var started = false

    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_BATTERY_CHANGED -> handleBattery(intent)
                Intent.ACTION_SCREEN_ON -> {
                    screenOn = true
                    screenOnStartMs = SystemClock.elapsedRealtime()
                }
                Intent.ACTION_SCREEN_OFF -> {
                    screenOn = false
                    screenOnStartMs = 0L
                }
            }
        }
    }

    fun start() {
        if (started) return
        started = true

        runCatching {
            val sticky = appContext.registerReceiver(
                null,
                IntentFilter(Intent.ACTION_BATTERY_CHANGED),
            )
            if (sticky != null) handleBattery(sticky)
        }

        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_BATTERY_CHANGED)
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_SCREEN_OFF)
        }
        // These are protected system broadcasts; EXPORTED is required for
        // system UID delivery on recent Android versions.
        registered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                receiver,
                filter,
                ContextCompat.RECEIVER_EXPORTED,
            )
            true
        }.getOrDefault(false)

        screenOn = powerManager?.isInteractive == true
        screenOnStartMs = SystemClock.elapsedRealtime()

        ticker = scope.launch {
            while (isActive) {
                delay(TICK_MS)
                if (!screenOn) continue
                val elapsed = SystemClock.elapsedRealtime() - screenOnStartMs
                if (elapsed >= SEDENTARY_MS) {
                    // Reset the window so the reminder repeats every 45 minutes
                    // while the screen stays continuously on.
                    screenOnStartMs = SystemClock.elapsedRealtime()
                    onSedentaryReminder()
                }
            }
        }
    }

    fun stop() {
        ticker?.cancel()
        ticker = null
        if (registered) {
            runCatching { appContext.unregisterReceiver(receiver) }
            registered = false
        }
        started = false
    }

    private fun handleBattery(intent: Intent) {
        val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
        val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100)
        if (level < 0 || scale <= 0) return
        val percent = level * 100 / scale
        val status = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        if (percent < LOW_BATTERY_THRESHOLD && !charging) {
            if (!lowBatteryNotified) {
                lowBatteryNotified = true
                onLowBattery()
            }
        } else if (percent >= LOW_BATTERY_THRESHOLD || charging) {
            lowBatteryNotified = false
        }
    }

    private companion object {
        const val LOW_BATTERY_THRESHOLD = 20
        const val SEDENTARY_MS = 45L * 60L * 1000L
        const val TICK_MS = 60L * 1000L
    }
}
```


## app/src/main/java/com/linepuppy/app/ui/overlay/SpeechBubbleView.kt

```kotlin
package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.ViewGroup
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Hand-drawn speech bubble. It owns only text layout/typewriter behavior;
 * WindowManager placement is coordinated by PetOverlayService so the bubble
 * can follow the pet and flip above/below the screen edge.
 */
@SuppressLint("ViewConstructor")
class SpeechBubbleView(context: Context) : FrameLayout(context) {

    var onBubbleClick: (() -> Unit)? = null
    var onContentSizeChanged: (() -> Unit)? = null
    var onStreamingComplete: (() -> Unit)? = null

    private val textView = TextView(context).apply {
        setTextColor(INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        includeFontPadding = false
        setLineSpacing(0f, 1.15f)
        maxWidth = dp(MAX_WIDTH_DP) - dp(HORIZONTAL_PADDING_DP * 2)
        isClickable = true
        setOnClickListener { onBubbleClick?.invoke() }
    }
    private val bubbleDrawable = BubbleDrawable(context)
    private val handler = Handler(Looper.getMainLooper())

    private var targetText = ""
    private var displayedCount = 0
    private var streaming = false
    private var tickerRunning = false
    private var completedNotified = false
    private var tailAtTop = false

    private val ticker = object : Runnable {
        override fun run() {
            tickerRunning = false
            if (displayedCount < targetText.length) {
                displayedCount = (displayedCount + TYPEWRITER_STEP)
                    .coerceAtMost(targetText.length)
                render()
                startTicker()
            } else if (!streaming) {
                notifyComplete()
            }
        }
    }

    init {
        background = bubbleDrawable
        clipToPadding = false
        isClickable = true
        setOnClickListener { onBubbleClick?.invoke() }
        applyTailPadding()
        addView(
            textView,
            LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        render()
    }

    fun setTailAtTop(atTop: Boolean) {
        if (tailAtTop == atTop) return
        tailAtTop = atTop
        bubbleDrawable.setTailAtTop(atTop)
        applyTailPadding()
        requestLayout()
        invalidate()
    }

    fun setTailCenterX(xPx: Float) {
        bubbleDrawable.setTailCenterX(xPx)
        invalidate()
    }

    fun showText(fullText: String, isStreaming: Boolean) {
        alpha = 1f
        if (fullText != targetText) {
            completedNotified = false
        }
        if (!fullText.startsWith(targetText)) {
            displayedCount = 0
        }
        targetText = fullText
        streaming = isStreaming
        if (displayedCount > targetText.length) displayedCount = targetText.length
        render()
        if (displayedCount < targetText.length) {
            startTicker()
        } else if (!streaming) {
            notifyComplete()
        }
    }

    fun finishStreaming() {
        streaming = false
        if (displayedCount >= targetText.length) {
            notifyComplete()
        } else {
            startTicker()
        }
        render()
    }

    /**
     * Measures with the service's available width and returns the full bubble
     * height, including the tail and text padding.
     */
    fun measureBubble(maxWidthPx: Int): Int {
        measure(
            MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return measuredHeight
    }

    fun bubbleWidth(): Int = measuredWidth

    fun release() {
        handler.removeCallbacksAndMessages(null)
        tickerRunning = false
        onBubbleClick = null
        onContentSizeChanged = null
        onStreamingComplete = null
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        tickerRunning = false
        super.onDetachedFromWindow()
    }

    private fun applyTailPadding() {
        val horizontal = dp(HORIZONTAL_PADDING_DP)
        val baseVertical = dp(VERTICAL_PADDING_DP)
        val tail = dp(TAIL_HEIGHT_DP)
        setPadding(
            horizontal,
            baseVertical + if (tailAtTop) tail else 0,
            horizontal,
            baseVertical + if (tailAtTop) 0 else tail,
        )
    }

    private fun render() {
        val visible = if (displayedCount <= targetText.length) {
            targetText.substring(0, displayedCount)
        } else {
            targetText
        }
        textView.text = if (streaming) visible + CURSOR else visible
        requestLayout()
        onContentSizeChanged?.invoke()
    }

    private fun startTicker() {
        if (tickerRunning) return
        tickerRunning = true
        handler.postDelayed(ticker, TYPEWRITER_DELAY_MS)
    }

    private fun notifyComplete() {
        if (completedNotified) return
        completedNotified = true
        onStreamingComplete?.invoke()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private class BubbleDrawable(context: Context) : Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            style = Paint.Style.STROKE
            strokeWidth = dp(context, 2.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = stroke.strokeWidth
            strokeCap = Paint.Cap.ROUND
        }
        private val rect = RectF()
        private val tailPath = Path()
        private val outlinePath = Path()
        private val radius = dp(context, 18f)
        private val tailHeight = dp(context, TAIL_HEIGHT_DP.toFloat())
        private val tailHalfWidth = dp(context, TAIL_WIDTH_DP.toFloat()) / 2f

        private var tailAtTop = false
        private var tailCenterX = 0f

        fun setTailAtTop(atTop: Boolean) {
            tailAtTop = atTop
            invalidateSelf()
        }

        fun setTailCenterX(xPx: Float) {
            tailCenterX = xPx
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            if (bounds.isEmpty) return
            val half = stroke.strokeWidth / 2f
            val left = bounds.left + half
            val right = bounds.right - half
            val top = if (tailAtTop) bounds.top + tailHeight else bounds.top + half
            val bottom = if (tailAtTop) bounds.bottom - half else bounds.bottom - tailHeight
            if (right <= left || bottom <= top) return

            rect.set(left, top, right, bottom)
            canvas.drawRoundRect(rect, radius, radius, fill)

            val rawCenter = if (tailCenterX > 0f) tailCenterX else rect.centerX()
            val minCenter = minOf(left + radius, right - radius)
            val maxCenter = maxOf(left + radius, right - radius)
            val center = rawCenter.coerceIn(minCenter, maxCenter)
            val baseY = if (tailAtTop) top else bottom
            val tipY = if (tailAtTop) bounds.top.toFloat() else bounds.bottom.toFloat()

            tailPath.reset()
            tailPath.moveTo(center - tailHalfWidth, baseY)
            tailPath.lineTo(center, tipY)
            tailPath.lineTo(center + tailHalfWidth, baseY)
            tailPath.close()
            canvas.drawPath(tailPath, fill)

            canvas.drawRoundRect(rect, radius, radius, stroke)
            // Remove the rounded-rect border where the tail opens into it.
            canvas.drawLine(center - tailHalfWidth, baseY, center + tailHalfWidth, baseY, erase)

            outlinePath.reset()
            outlinePath.moveTo(center - tailHalfWidth, baseY)
            outlinePath.lineTo(center, tipY)
            outlinePath.lineTo(center + tailHalfWidth, baseY)
            canvas.drawPath(outlinePath, stroke)
        }

        override fun setAlpha(alpha: Int) {
            fill.alpha = alpha
            stroke.alpha = alpha
            erase.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            fill.colorFilter = colorFilter
            stroke.colorFilter = colorFilter
            erase.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        private fun dp(context: Context, value: Float): Float =
            value * context.resources.displayMetrics.density
    }

    private companion object {
        const val INK = 0xFF1E1E1E.toInt()
        const val MAX_WIDTH_DP = 210
        const val HORIZONTAL_PADDING_DP = 16
        const val VERTICAL_PADDING_DP = 12
        const val TAIL_HEIGHT_DP = 10
        const val TAIL_WIDTH_DP = 16
        const val CURSOR = "▍"
        const val TYPEWRITER_STEP = 2
        const val TYPEWRITER_DELAY_MS = 26L
    }
}
```


## app/src/main/java/com/linepuppy/app/ui/overlay/FloatingChatInputWindow.kt

```kotlin
package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.linepuppy.app.model.PuppyCharacter

/**
 * A separate, focusable overlay window for chat input.
 *
 * The pet window itself never gives up FLAG_NOT_FOCUSABLE. This window is
 * added only while typing and removed immediately on send/dismiss, so the
 * underlying app gets focus back.
 */
@SuppressLint("SetTextI18n", "ViewConstructor")
class FloatingChatInputWindow(
    private val context: Context,
    private val character: PuppyCharacter,
    private val onSend: (String) -> Unit,
    private val onDismiss: () -> Unit,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private var root: FrameLayout? = null
    private var editText: EditText? = null

    var isShowing: Boolean = false
        private set

    fun show() {
        if (isShowing) return

        val container = FrameLayout(context).apply {
            isClickable = true
            setBackgroundColor(Color.TRANSPARENT)
        }

        val mask = View(context).apply {
            setBackgroundColor(0x22000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        container.addView(
            mask,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBackground(
                fill = Color.WHITE,
                stroke = INK,
                strokeWidthDp = 2.5f,
                radiusDp = 20f,
            )
            elevation = dp(8).toFloat()
            isClickable = true
            setOnClickListener { /* consume taps so the card never dismisses itself */ }
        }

        val avatar = TextView(context).apply {
            text = if (character == PuppyCharacter.MALTESE) "ᐡ•ﻌ•ᐡ" else "ᐡ˘ﻌ˘ᐡ"
            setTextColor(INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(character.bodyColor.toInt())
                setStroke(dp(2f).toInt().coerceAtLeast(1), INK)
            }
        }
        card.addView(
            avatar,
            LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginEnd = dp(10)
            },
        )

        val input = EditText(context).apply {
            hint = if (character == PuppyCharacter.MALTESE) {
                "和马尔济斯说点什么…"
            } else {
                "和小金毛说点什么…"
            }
            setHintTextColor(0xFF8A8580.toInt())
            setTextColor(INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            isSingleLine = true
            maxLines = 1
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            imeOptions = EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    send()
                    true
                } else {
                    false
                }
            }
        }
        card.addView(
            input,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        val send = TextView(context).apply {
            text = "发送"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedBackground(
                fill = INK,
                stroke = INK,
                strokeWidthDp = 2f,
                radiusDp = 16f,
            )
            isClickable = true
            setOnClickListener { send() }
        }
        card.addView(
            send,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) },
        )

        container.addView(
            card,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.WRAP_CONTENT,
            ).apply {
                gravity = Gravity.BOTTOM
                setMargins(dp(16), 0, dp(16), dp(20))
            },
        )

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            title = "LinePuppyChatInput"
        }

        try {
            windowManager.addView(container, params)
        } catch (_: WindowManager.BadTokenException) {
            onDismiss()
            return
        } catch (_: SecurityException) {
            onDismiss()
            return
        }

        root = container
        editText = input
        isShowing = true
        container.post {
            if (!isShowing || editText !== input) return@post
            input.requestFocus()
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun dismiss() {
        if (!isShowing) return
        isShowing = false
        val input = editText
        if (input?.windowToken != null) {
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        }
        val container = root
        root = null
        editText = null
        if (container != null) {
            runCatching { windowManager.removeViewImmediate(container) }
        }
        onDismiss()
    }

    private fun send() {
        val text = editText?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val callback = onSend
        dismiss()
        callback(text)
    }

    private fun roundedBackground(
        fill: Int,
        stroke: Int,
        strokeWidthDp: Float,
        radiusDp: Float,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dp(radiusDp)
        setStroke(dp(strokeWidthDp).toInt().coerceAtLeast(1), stroke)
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun dp(value: Float): Float =
        value * context.resources.displayMetrics.density

    private companion object {
        const val INK = 0xFF1E1E1E.toInt()
    }
}
```


## app/src/main/java/com/linepuppy/app/ui/overlay/RadialMenuOverlay.kt

```kotlin
package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.linepuppy.app.model.PuppyCharacter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class RadialMenuOverlay(
    private val context: Context,
    private val onAction: (Action) -> Unit,
) {
    enum class Action {
        SWITCH_PARTNER,
        FEED,
        PAT,
        SLEEP,
        SETTINGS,
    }

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: RadialMenuView? = null

    var isShowing: Boolean = false
        private set

    fun show(anchorX: Float, anchorY: Float, character: PuppyCharacter) {
        if (isShowing) dismiss()
        val menu = RadialMenuView(
            context = context,
            character = character,
            onSelected = { action ->
                dismiss()
                onAction(action)
            },
            onDismiss = { dismiss() },
        )
        menu.setAnchor(anchorX, anchorY)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "LinePuppyRadialMenu"
        }
        try {
            windowManager.addView(menu, params)
        } catch (_: WindowManager.BadTokenException) {
            return
        } catch (_: SecurityException) {
            return
        }
        view = menu
        isShowing = true
        menu.alpha = 0f
        menu.animate().alpha(1f).setDuration(140L).start()
    }

    fun dismiss() {
        if (!isShowing) return
        isShowing = false
        val current = view
        view = null
        if (current != null) {
            runCatching { windowManager.removeViewImmediate(current) }
        }
    }
}

@SuppressLint("ViewConstructor")
private class RadialMenuView(
    context: Context,
    private val character: PuppyCharacter,
    private val onSelected: (RadialMenuOverlay.Action) -> Unit,
    private val onDismiss: () -> Unit,
) : View(context) {

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = sp(18f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4A4540.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
        textSize = sp(11f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = character.bodyColor.toInt()
        style = Paint.Style.FILL
    }

    private val labels = arrayOf("切换伙伴", "喂食骨头", "摸摸头", "睡觉/唤醒", "主设置")
    private val icons = arrayOf("换", "喂", "摸", "睡", "设")
    private val actions = arrayOf(
        RadialMenuOverlay.Action.SWITCH_PARTNER,
        RadialMenuOverlay.Action.FEED,
        RadialMenuOverlay.Action.PAT,
        RadialMenuOverlay.Action.SLEEP,
        RadialMenuOverlay.Action.SETTINGS,
    )

    private val buttonX = FloatArray(BUTTON_COUNT)
    private val buttonY = FloatArray(BUTTON_COUNT)
    private val labelY = FloatArray(BUTTON_COUNT)

    private var anchorX = 0f
    private var anchorY = 0f
    private var menuCenterX = 0f
    private var menuCenterY = 0f
    private var pressedIndex = -1

    private val buttonRadius = dp(26f)
    private val orbitRadius = dp(94f)
    private val margin = dp(16f)

    fun setAnchor(x: Float, y: Float) {
        anchorX = x
        anchorY = y
        if (width > 0 && height > 0) {
            computeLayout(width, height)
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeLayout(w, h)
    }

    private fun computeLayout(w: Int, h: Int) {
        val statusBar = statusBarHeight()
        val navBar = navigationBarHeight()
        val minX = orbitRadius + buttonRadius + margin
        val maxX = w - orbitRadius - buttonRadius - margin
        val minY = statusBar + orbitRadius + buttonRadius + margin
        val maxY = h - navBar - orbitRadius - buttonRadius - margin

        menuCenterX = if (maxX >= minX) anchorX.coerceIn(minX, maxX) else w / 2f
        menuCenterY = if (maxY >= minY) anchorY.coerceIn(minY, maxY) else h / 2f

        var direction = atan2(
            (h / 2f - menuCenterY).toDouble(),
            (w / 2f - menuCenterX).toDouble(),
        ).toFloat()
        if (abs(menuCenterX - w / 2f) < dp(2f) && abs(menuCenterY - h / 2f) < dp(2f)) {
            direction = -PI.toFloat() / 2f
        }

        for (index in 0 until BUTTON_COUNT) {
            // 40 degrees apart: five 52dp buttons need more room than a
            // 30-degree fan would give at this orbit radius.
            val angle = direction + (index - 2) * (PI.toFloat() / 4.5f)
            buttonX[index] = (menuCenterX + cos(angle) * orbitRadius).coerceIn(
                margin + buttonRadius,
                w - margin - buttonRadius,
            )
            buttonY[index] = (menuCenterY + sin(angle) * orbitRadius).coerceIn(
                statusBar + margin + buttonRadius,
                h - navBar - margin - buttonRadius,
            )
            labelY[index] = (buttonY[index] + buttonRadius + dp(15f)).coerceAtMost(
                h - navBar - dp(6f),
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

        // A quiet anchor dot keeps the menu visually tied to the pet even when
        // the orbit is pushed inward near a screen edge.
        canvas.drawCircle(anchorX, anchorY, dp(5f), dotPaint)
        canvas.drawCircle(anchorX, anchorY, dp(5f), strokePaint)

        for (index in 0 until BUTTON_COUNT) {
            fillPaint.color = if (pressedIndex == index) 0xFFFFE3EC.toInt() else Color.WHITE
            canvas.drawCircle(buttonX[index], buttonY[index], buttonRadius, fillPaint)
            canvas.drawCircle(buttonX[index], buttonY[index], buttonRadius, strokePaint)
            canvas.drawText(
                icons[index],
                buttonX[index],
                buttonY[index] + iconPaint.textSize / 3f,
                iconPaint,
            )
            canvas.drawText(labels[index], buttonX[index], labelY[index], labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedIndex = findButton(event.x, event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val next = findButton(event.x, event.y)
                if (next != pressedIndex) {
                    pressedIndex = next
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = findButton(event.x, event.y)
                if (index >= 0 && index == pressedIndex) {
                    performClick()
                    onSelected(actions[index])
                } else {
                    onDismiss()
                }
                pressedIndex = -1
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = -1
                invalidate()
                onDismiss()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun findButton(x: Float, y: Float): Int {
        for (index in 0 until BUTTON_COUNT) {
            if (hypot(x - buttonX[index], y - buttonY[index]) <= buttonRadius + dp(8f)) {
                return index
            }
        }
        return -1
    }

    private fun statusBarHeight(): Float {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id).toFloat() else dp(24f)
    }

    private fun navigationBarHeight(): Float {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id).toFloat() else dp(48f)
    }

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            value,
            resources.displayMetrics,
        )

    private companion object {
        const val BUTTON_COUNT = 5
        const val INK = 0xFF1E1E1E.toInt()
    }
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
import com.linepuppy.app.data.model.ApiConfigProvider
import com.linepuppy.app.data.model.DefaultApiConfigProvider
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
    private val apiConfigProvider: ApiConfigProvider = DefaultApiConfigProvider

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
        phraseRepository = PhraseRepository(this)
        chatRepository = ChatRepository(
            configProvider = apiConfigProvider,
            batteryLevelProvider = ::readBatteryLevel,
        )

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
                    com.linepuppy.app.data.PetPreferences(this@PetOverlayService)
                        .settings.first().character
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
        val sizePx = dp(PET_SIZE_DP)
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
            title = "LinePuppyOverlay"
        }

        view.onStateChanged = { newState ->
            if (newState == PuppyState.WALK) startWalking() else stopWalking()
            if (newState == PuppyState.SIGNATURE) {
                deferredCharacter?.let { next ->
                    deferredCharacter = null
                    switchTo(next)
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

    private fun switchTo(character: PuppyCharacter) {
        if (character == currentCharacter) return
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
        switchTo(character)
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

        val aboveY = petParams.y + dp(30) - bubbleHeight
        val belowY = petParams.y + dp(128)
        val showAbove = aboveY >= statusBar + dp(8)

        bubble.setTailAtTop(!showAbove)
        var y = if (showAbove) aboveY else belowY
        val minY = statusBar + dp(8)
        val maxY = max(minY, screenHeight - navBar - bubbleHeight - dp(8))
        y = y.coerceIn(minY, maxY)

        val minX = dp(12).toFloat()
        val maxX = max(minX, (screenWidth - bubbleWidth - dp(12)).toFloat())
        val petCenterX = petParams.x + petParams.width / 2f
        val x = (petCenterX - bubbleWidth / 2f).coerceIn(minX, maxX)
        bubble.setTailCenterX(petCenterX - x)

        params.x = x.roundToInt()
        params.y = y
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
                if (!view.isSwitching && chatJob?.isActive != true) view.playState(state)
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
        private const val EXTRA_CHARACTER = "extra_character"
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

        fun stop(context: Context) {
            context.stopService(Intent(context, PetOverlayService::class.java))
        }

        private fun buildIntent(context: Context): Intent =
            Intent(context, PetOverlayService::class.java)
    }
}
```
