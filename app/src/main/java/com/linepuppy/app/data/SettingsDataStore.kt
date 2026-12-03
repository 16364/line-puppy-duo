package com.linepuppy.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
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
    // v1.5.2: memory mode feeds recent chat history back into AI requests.
    val memoryEnabled: Boolean = true,
    // v1.5.2: proactive AI reminder, 0 = disabled.
    val reminderEnabled: Boolean = false,
    val reminderIntervalMinutes: Int = 30,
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
                memoryEnabled = prefs[KEY_MEMORY] ?: true,
                reminderEnabled = prefs[KEY_REMINDER_ENABLED] ?: false,
                reminderIntervalMinutes = (prefs[KEY_REMINDER_INTERVAL] ?: 30)
                    .coerceIn(MIN_REMINDER_MINUTES, MAX_REMINDER_MINUTES),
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

    suspend fun setMemoryEnabled(enabled: Boolean) {
        appContext.appSettingsDataStore.edit { it[KEY_MEMORY] = enabled }
    }

    suspend fun setReminderEnabled(enabled: Boolean) {
        appContext.appSettingsDataStore.edit { it[KEY_REMINDER_ENABLED] = enabled }
    }

    suspend fun setReminderInterval(minutes: Int) {
        appContext.appSettingsDataStore.edit {
            it[KEY_REMINDER_INTERVAL] = minutes.coerceIn(MIN_REMINDER_MINUTES, MAX_REMINDER_MINUTES)
        }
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
        const val MIN_REMINDER_MINUTES = 5
        const val MAX_REMINDER_MINUTES = 240

        private val KEY_CHARACTER = stringPreferencesKey("character")
        private val KEY_SCALE = floatPreferencesKey("size_scale")
        private val KEY_ALPHA = floatPreferencesKey("alpha")
        private val KEY_AUTO_WALK = booleanPreferencesKey("auto_walk")
        private val KEY_MEMORY = booleanPreferencesKey("memory_enabled")
        private val KEY_REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val KEY_REMINDER_INTERVAL = intPreferencesKey("reminder_interval_minutes")
        private val KEY_BASE_URL = stringPreferencesKey("base_url")
        private val KEY_API_KEY = stringPreferencesKey("api_key")
        private val KEY_MODEL = stringPreferencesKey("model_name")
        private val KEY_MALTESE_PROMPT = stringPreferencesKey("maltese_system_prompt")
        private val KEY_GOLDEN_PROMPT = stringPreferencesKey("golden_retriever_system_prompt")
    }
}
