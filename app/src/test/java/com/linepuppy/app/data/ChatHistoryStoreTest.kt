package com.linepuppy.app.data

import com.linepuppy.app.data.model.ChatMessage
import com.linepuppy.app.data.model.ChatRole
import org.junit.Assert.assertEquals
import org.junit.Test

/** v1.5.2: guards the pure persistence codec (no Android dependencies). */
class ChatHistoryStoreTest {

    @Test
    fun `round trip preserves roles and content`() {
        val messages = listOf(
            ChatMessage(ChatRole.USER, "主人你好"),
            ChatMessage(ChatRole.ASSISTANT, "[HAPPY] 汪呜！今天也要开心♡"),
        )
        assertEquals(messages, ChatHistoryStore.decode(ChatHistoryStore.encode(messages)))
    }

    @Test
    fun `delimiters inside content survive round trip`() {
        val tricky = "a\u0001b\u0003c\u0002d"
        val messages = listOf(ChatMessage(ChatRole.ASSISTANT, tricky))
        assertEquals(tricky, ChatHistoryStore.decode(ChatHistoryStore.encode(messages)).first().content)
    }

    @Test
    fun `empty and malformed input are safe`() {
        assertEquals(emptyList<ChatMessage>(), ChatHistoryStore.decode(""))
        assertEquals(emptyList<ChatMessage>(), ChatHistoryStore.decode("garbage"))
    }
}
