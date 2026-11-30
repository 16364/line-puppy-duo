package com.linepuppy.app.data

import com.linepuppy.app.data.model.DEFAULT_GOLDEN_PROMPT
import com.linepuppy.app.data.model.DEFAULT_MALTESE_PROMPT
import com.linepuppy.app.model.PuppyCharacter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultPersonasTest {

    @Test
    fun `default personas keep placeholders and tag rules`() {
        for (prompt in listOf(DEFAULT_MALTESE_PROMPT, DEFAULT_GOLDEN_PROMPT)) {
            assertTrue(prompt.contains("{time}"))
            assertTrue(prompt.contains("{battery}"))
            assertTrue(prompt.contains("15~45"))
            assertTrue(prompt.contains("[SIGNATURE]"))
        }
        assertTrue(DEFAULT_MALTESE_PROMPT.contains("马尔济斯"))
        assertTrue(DEFAULT_GOLDEN_PROMPT.contains("小金毛"))
    }

    @Test
    fun `settings map to api config`() {
        val settings = AppSettings(
            selectedCharacter = PuppyCharacter.GOLDEN_RETRIEVER,
            baseUrl = "https://api.deepseek.com/v1",
            apiKey = "sk-test",
            modelName = "deepseek-chat",
        )
        val config = settings.toApiConfig()
        assertEquals("https://api.deepseek.com/v1", config.baseUrl)
        assertEquals("sk-test", config.apiKey)
        assertEquals("deepseek-chat", config.model)
        assertTrue(config.malteseSystemPrompt!!.contains("马尔济斯"))
        assertTrue(config.goldenSystemPrompt!!.contains("小金毛"))
    }
}
