package com.linepuppy.app.data.repository

import com.linepuppy.app.data.network.ChatErrorKind
import com.linepuppy.app.model.PuppyCharacter
import org.junit.Assert.assertTrue
import org.junit.Test

class ChatRepositoryTest {

    private val repository = ChatRepository(
        batteryLevelProvider = { 76 },
        timeProvider = { "21:32" },
    )

    @Test
    fun `maltese prompt contains persona device context and allowed tags`() {
        val prompt = repository.buildSystemPrompt(PuppyCharacter.MALTESE)
        assertTrue(prompt.contains("马尔济斯"))
        assertTrue(prompt.contains("21:32"))
        assertTrue(prompt.contains("76%"))
        assertTrue(prompt.contains("[SIGNATURE]"))
        assertTrue(prompt.contains("15~45"))
    }

    @Test
    fun `golden prompt uses its own voice`() {
        val prompt = repository.buildSystemPrompt(PuppyCharacter.GOLDEN_RETRIEVER)
        assertTrue(prompt.contains("暖黄色小金毛"))
        assertTrue(prompt.contains("大暖男"))
        assertTrue(prompt.contains("嘿嘿"))
    }

    @Test
    fun `custom persona overrides the default but keeps rules`() {
        val prompt = repository.buildSystemPrompt(
            character = PuppyCharacter.MALTESE,
            config = com.linepuppy.app.data.model.ApiConfig(
                malteseSystemPrompt = "你是一只测试小狗。",
            ),
        )
        assertTrue(prompt.contains("你是一只测试小狗。"))
        assertTrue(prompt.contains("[HAPPY]"))
        assertTrue(prompt.contains("15~45"))
    }

    @Test
    fun `errors are friendly and character specific`() {
        val maltese = repository.friendlyError(PuppyCharacter.MALTESE, ChatErrorKind.NETWORK)
        val golden = repository.friendlyError(PuppyCharacter.GOLDEN_RETRIEVER, ChatErrorKind.NETWORK)
        assertTrue(maltese.contains("汪呜"))
        assertTrue(golden.contains("信号"))
        assertTrue(maltese.isNotBlank())
        assertTrue(golden.isNotBlank())
    }
}
