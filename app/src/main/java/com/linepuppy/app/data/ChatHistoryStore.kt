package com.linepuppy.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.data.model.ChatRole
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map

private val Context.chatHistoryDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "chat_history",
)

/**
 * v1.5.2: persistent multi-round chat history ("memory").
 *
 * Uses a delimiter/escaping scheme encoded in pure Kotlin (no JSON / Base64)
 * so the codec is unit-testable on the JVM without Android stubs.
 */
class ChatHistoryStore(context: Context) {
    private val appContext = context.applicationContext

    val history: Flow<List<ChatMessage>> = appContext.chatHistoryDataStore.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map { prefs -> decode(prefs[KEY_MESSAGES] ?: "") }

    suspend fun append(role: ChatRole, content: String) {
        if (content.isBlank()) return
        appContext.chatHistoryDataStore.edit { prefs ->
            val current = decode(prefs[KEY_MESSAGES] ?: "").toMutableList()
            current.add(ChatMessage(role, content))
            while (current.size > MAX_STORED) current.removeAt(0)
            prefs[KEY_MESSAGES] = encode(current)
        }
    }

    suspend fun appendAll(messages: List<ChatMessage>) {
        appContext.chatHistoryDataStore.edit { prefs ->
            val current = decode(prefs[KEY_MESSAGES] ?: "").toMutableList()
            current.addAll(messages)
            while (current.size > MAX_STORED) current.removeAt(0)
            prefs[KEY_MESSAGES] = encode(current)
        }
    }

    suspend fun clear() {
        appContext.chatHistoryDataStore.edit { it.remove(KEY_MESSAGES) }
    }

    companion object {
        const val MAX_STORED = 120

        private const val RECORD_SEP = '\u0001'
        private const val FIELD_SEP = '\u0003'
        private const val ESCAPE = '\u0002'

        private val KEY_MESSAGES = stringPreferencesKey("messages")

        /** Pure codec: encode a message list to a single persisted string. */
        fun encode(messages: List<ChatMessage>): String = buildString {
            messages.forEach { message ->
                if (isNotEmpty()) append(RECORD_SEP)
                append(message.role.name)
                append(FIELD_SEP)
                append(escape(message.content))
            }
        }

        /** Pure codec counterpart of [encode]; never throws on bad input. */
        fun decode(raw: String): List<ChatMessage> {
            if (raw.isEmpty()) return emptyList()
            return raw.split(RECORD_SEP).mapNotNull { record ->
                val cut = record.indexOf(FIELD_SEP)
                if (cut < 0) return@mapNotNull null
                val role = ChatRole.entries.firstOrNull { it.name == record.substring(0, cut) }
                    ?: return@mapNotNull null
                ChatMessage(role, unescape(record.substring(cut + 1)))
            }
        }

        private fun escape(text: String): String = buildString {
            text.forEach { c ->
                when (c) {
                    ESCAPE -> append(ESCAPE).append(ESCAPE)
                    RECORD_SEP -> append(ESCAPE).append('r')
                    FIELD_SEP -> append(ESCAPE).append('f')
                    else -> append(c)
                }
            }
        }

        private fun unescape(text: String): String = buildString {
            var i = 0
            while (i < text.length) {
                val c = text[i]
                if (c == ESCAPE && i + 1 < text.length) {
                    when (text[i + 1]) {
                        'r' -> append(RECORD_SEP)
                        'f' -> append(FIELD_SEP)
                        ESCAPE -> append(ESCAPE)
                        else -> append(text[i + 1])
                    }
                    i += 2
                } else {
                    append(c)
                    i++
                }
            }
        }
    }
}
