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
