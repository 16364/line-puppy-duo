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
import com.linepuppy.app.secret.MASKED_SECRET
import com.linepuppy.app.secret.SecretBox
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.appSettingsDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pet_settings",
)

/**
 * v1.5.3 hardening: secrets live in a **separate** DataStore file so that a
 * single backup rule can exclude the whole file
 * (`files/datastore/pet_secret.preferences_pb`) from cloud backup and from
 * device transfer.
 *
 * The values inside are additionally encrypted with the Android Keystore
 * (AES/GCM), see [SecretBox].
 */
private val Context.appSecretDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "pet_secret",
)

data class AppSettings(
    val selectedCharacter: PuppyCharacter = PuppyCharacter.MALTESE,
    val petScale: Float = 1.0f,
    val petAlpha: Float = 1.0f,
    val autonomousWalkEnabled: Boolean = true,
    // 3D 小狗：与桌面版「使用 3D 小狗」同义，默认开启，可随时切回 2D 原画。
    val use3DArtwork: Boolean = true,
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

    /**
     * v1.5.3 hardening: the generated data-class `toString()` would print the
     * API key into logcat / crash reports. Mask it explicitly.
     */
    override fun toString(): String =
        "AppSettings(selectedCharacter=$selectedCharacter, petScale=$petScale, " +
            "petAlpha=$petAlpha, autonomousWalkEnabled=$autonomousWalkEnabled, " +
            "use3DArtwork=$use3DArtwork, " +
            "memoryEnabled=$memoryEnabled, reminderEnabled=$reminderEnabled, " +
            "reminderIntervalMinutes=$reminderIntervalMinutes, baseUrl=$baseUrl, " +
            "apiKey=$MASKED_SECRET, modelName=$modelName, " +
            "malteseSystemPrompt=${malteseSystemPrompt.length} chars, " +
            "goldenRetrieverSystemPrompt=${goldenRetrieverSystemPrompt.length} chars)"
}

/**
 * The single persistent source of truth for the control panel, the overlay
 * service and ChatRepository. Old Phase 1/2 keys are intentionally reused so
 * existing users keep their character/size/alpha/walk settings.
 *
 * v1.5.3 hardening: the API key is no longer stored as plaintext inside
 * `pet_settings.preferences_pb`. It is encrypted with the Android Keystore
 * and kept in the dedicated `pet_secret.preferences_pb` file. The public API
 * is unchanged - [AppSettings.apiKey] is still a plain `String` - so no
 * caller (MainViewModel, PetOverlayService, ChatRepository) has to change.
 */
class SettingsDataStore(context: Context) {
    private val appContext = context.applicationContext

    // One-shot migration scope (legacy plaintext key -> encrypted secret).
    private val migrationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val migrationStarted = AtomicBoolean(false)

    val settings: Flow<AppSettings> = combine(
        appContext.appSettingsDataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            },
        appContext.appSecretDataStore.data
            .catch { exception ->
                if (exception is IOException) emit(emptyPreferences()) else throw exception
            },
    ) { prefs, secretPrefs ->
        AppSettings(
            selectedCharacter = PuppyCharacter.fromStored(prefs[KEY_CHARACTER]),
            petScale = (prefs[KEY_SCALE] ?: 1.0f).coerceIn(MIN_SCALE, MAX_SCALE),
            petAlpha = (prefs[KEY_ALPHA] ?: 1.0f).coerceIn(MIN_ALPHA, MAX_ALPHA),
            autonomousWalkEnabled = prefs[KEY_AUTO_WALK] ?: true,
            use3DArtwork = prefs[KEY_USE_3D_ARTWORK] ?: true,
            memoryEnabled = prefs[KEY_MEMORY] ?: true,
            reminderEnabled = prefs[KEY_REMINDER_ENABLED] ?: false,
            reminderIntervalMinutes = (prefs[KEY_REMINDER_INTERVAL] ?: 30)
                .coerceIn(MIN_REMINDER_MINUTES, MAX_REMINDER_MINUTES),
            baseUrl = prefs[KEY_BASE_URL] ?: "https://api.openai.com/v1",
            apiKey = resolveApiKey(prefs, secretPrefs),
            modelName = prefs[KEY_MODEL] ?: "gpt-4o-mini",
            malteseSystemPrompt = prefs[KEY_MALTESE_PROMPT]
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_MALTESE_PROMPT,
            goldenRetrieverSystemPrompt = prefs[KEY_GOLDEN_PROMPT]
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_GOLDEN_PROMPT,
        )
    }

    init {
        migrateLegacyApiKey()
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

    suspend fun setUse3DArtwork(enabled: Boolean) {
        appContext.appSettingsDataStore.edit { it[KEY_USE_3D_ARTWORK] = enabled }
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
        val trimmedKey = apiKey.trim()
        // v1.5.3: the key is encrypted before it ever touches the disk.
        appContext.appSecretDataStore.edit { secret ->
            val ciphertext = if (trimmedKey.isEmpty()) "" else SecretBox.encrypt(trimmedKey)
            if (ciphertext.isEmpty()) {
                // Either the key was cleared or the Keystore refused to
                // encrypt - fail closed instead of storing plaintext.
                secret.remove(KEY_API_KEY_SECRET)
            } else {
                secret[KEY_API_KEY_SECRET] = ciphertext
            }
        }
        appContext.appSettingsDataStore.edit { prefs ->
            prefs[KEY_BASE_URL] = baseUrl.trim()
            prefs[KEY_MODEL] = modelName.trim()
            prefs[KEY_MALTESE_PROMPT] = malteseSystemPrompt
                .takeIf { it.isNotBlank() } ?: DEFAULT_MALTESE_PROMPT
            prefs[KEY_GOLDEN_PROMPT] = goldenRetrieverSystemPrompt
                .takeIf { it.isNotBlank() } ?: DEFAULT_GOLDEN_PROMPT
            // The plaintext key must never come back to the settings file.
            prefs.remove(KEY_LEGACY_API_KEY)
        }
    }

    /**
     * Resolves the plaintext API key for [AppSettings].
     *
     * Preference order:
     *  1. the encrypted secret from `pet_secret.preferences_pb`,
     *  2. the legacy plaintext entry in `pet_settings.preferences_pb`
     *     (only present on installs that predate v1.5.3; it is removed by
     *     [migrateLegacyApiKey] / [saveApiSettings]).
     *
     * A secret that cannot be decrypted (rotated Keystore key, payload
     * restored from a backup onto another device) degrades to an empty
     * string - it never throws.
     */
    private fun resolveApiKey(prefs: Preferences, secretPrefs: Preferences): String {
        val ciphertext = secretPrefs[KEY_API_KEY_SECRET]
        if (ciphertext != null) {
            val decrypted = SecretBox.decrypt(ciphertext)
            if (decrypted.isNotEmpty()) return decrypted
        }
        return prefs[KEY_LEGACY_API_KEY] ?: ""
    }

    /**
     * One-shot migration for installs that stored the API key in plaintext:
     * encrypt it into `pet_secret.preferences_pb` and delete the plaintext
     * entry. Failures are swallowed - the legacy value stays readable as a
     * fallback and the user can re-save the settings at any time.
     */
    private fun migrateLegacyApiKey() {
        if (!migrationStarted.compareAndSet(false, true)) return
        migrationScope.launch {
            runCatching {
                val legacy = appContext.appSettingsDataStore.data.first()[KEY_LEGACY_API_KEY]
                    ?: return@runCatching
                if (legacy.isEmpty()) {
                    appContext.appSettingsDataStore.edit { it.remove(KEY_LEGACY_API_KEY) }
                    return@runCatching
                }
                val ciphertext = SecretBox.encrypt(legacy)
                if (ciphertext.isEmpty()) {
                    // Keystore unavailable: keep the legacy value so the user
                    // does not lose the key.
                    return@runCatching
                }
                appContext.appSecretDataStore.edit { secret ->
                    if (secret[KEY_API_KEY_SECRET] == null) {
                        secret[KEY_API_KEY_SECRET] = ciphertext
                    }
                }
                appContext.appSettingsDataStore.edit { it.remove(KEY_LEGACY_API_KEY) }
            }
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
        private val KEY_USE_3D_ARTWORK = booleanPreferencesKey("use_3d_artwork")
        private val KEY_MEMORY = booleanPreferencesKey("memory_enabled")
        private val KEY_REMINDER_ENABLED = booleanPreferencesKey("reminder_enabled")
        private val KEY_REMINDER_INTERVAL = intPreferencesKey("reminder_interval_minutes")
        private val KEY_BASE_URL = stringPreferencesKey("base_url")
        private val KEY_MODEL = stringPreferencesKey("model_name")
        private val KEY_MALTESE_PROMPT = stringPreferencesKey("maltese_system_prompt")
        private val KEY_GOLDEN_PROMPT = stringPreferencesKey("golden_retriever_system_prompt")

        /**
         * Legacy plaintext entry of `pet_settings.preferences_pb`
         * (written by versions before v1.5.3). Only read for the migration,
         * never written.
         */
        private val KEY_LEGACY_API_KEY = stringPreferencesKey("api_key")

        /** Encrypted API key, stored in `pet_secret.preferences_pb`. */
        private val KEY_API_KEY_SECRET = stringPreferencesKey("api_key_cipher")
    }
}
