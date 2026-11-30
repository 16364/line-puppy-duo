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
        "JUMP" -> PuppyState.JUMP
        "SPIN" -> PuppyState.SPIN
        "WAVE" -> PuppyState.WAVE
        "LAUGH" -> PuppyState.LAUGH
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
