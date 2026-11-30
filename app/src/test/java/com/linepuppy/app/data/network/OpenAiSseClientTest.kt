package com.linepuppy.app.data.network

import com.linepuppy.app.model.PuppyState
import org.junit.Assert.assertEquals
import org.junit.Test

class OpenAiSseClientTest {

    @Test
    fun `split action tag is buffered until closing bracket`() {
        val parser = TagHeaderBuffer()
        assertEquals(null, parser.feed("[").state)
        assertEquals(null, parser.feed("SIG").state)
        assertEquals(null, parser.feed("NATURE").state)
        val close = parser.feed("]")
        assertEquals(PuppyState.SIGNATURE, close.state)
        assertEquals("", close.text)
        assertEquals("汪呜！", parser.feed("汪呜！").text)
    }

    @Test
    fun `plain text defaults to talking`() {
        val parser = TagHeaderBuffer()
        val result = parser.feed("今天也要开心")
        assertEquals(PuppyState.TALKING, result.state)
        assertEquals("今天也要开心", result.text)
    }

    @Test
    fun `leading whitespace before a tag is tolerated`() {
        val parser = TagHeaderBuffer()
        val result = parser.feed("  \n[HAPPY] 主人好呀")
        assertEquals(PuppyState.HAPPY, result.state)
        assertEquals("主人好呀", result.text)
    }

    @Test
    fun `v1 5 0 tags map to the four new animations`() {
        val parser = TagHeaderBuffer()
        assertEquals(PuppyState.JUMP, parser.feed("[JUMP] 蹦").state)
        val spin = TagHeaderBuffer()
        assertEquals(PuppyState.SPIN, spin.feed("[SPIN] 转").state)
        val wave = TagHeaderBuffer()
        assertEquals(PuppyState.WAVE, wave.feed("[WAVE] 嗨").state)
        val laugh = TagHeaderBuffer()
        assertEquals(PuppyState.LAUGH, laugh.feed("[LAUGH] 哈").state)
    }

    @Test
    fun `unknown tag degrades to talking and strips the tag`() {
        val parser = TagHeaderBuffer()
        val result = parser.feed("[SMILE] 嘿嘿")
        assertEquals(PuppyState.TALKING, result.state)
        assertEquals("嘿嘿", result.text)
    }

    @Test
    fun `unclosed long prefix becomes ordinary text`() {
        val parser = TagHeaderBuffer()
        val result = parser.feed("[THIS_IS_NOT_A_VALID_TAG")
        assertEquals(PuppyState.TALKING, result.state)
        assertEquals("[THIS_IS_NOT_A_VALID_TAG", result.text)
    }

    @Test
    fun `finish flushes a short unclosed buffer`() {
        val parser = TagHeaderBuffer()
        parser.feed("[HAPPY")
        val result = parser.finish()
        assertEquals(PuppyState.TALKING, result.state)
        assertEquals("[HAPPY", result.text)
    }

    @Test
    fun `endpoint accepts base with or without trailing slash`() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiSseClient.endpointFor("https://api.openai.com/v1/"),
        )
        assertEquals(
            "https://api.deepseek.com/v1/chat/completions",
            OpenAiSseClient.endpointFor("https://api.deepseek.com/v1"),
        )
        assertEquals(
            "https://example.com/chat/completions",
            OpenAiSseClient.endpointFor("https://example.com/chat/completions"),
        )
    }

    @Test
    fun `host-only OpenAI and Ollama URLs get v1`() {
        assertEquals(
            "https://api.openai.com/v1/chat/completions",
            OpenAiSseClient.endpointFor("https://api.openai.com"),
        )
        assertEquals(
            "http://192.168.1.20:11434/v1/chat/completions",
            OpenAiSseClient.endpointFor("http://192.168.1.20:11434"),
        )
    }

    @Test
    fun `host-only OpenRouter gets api v1`() {
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenAiSseClient.endpointFor("https://openrouter.ai"),
        )
    }
}
