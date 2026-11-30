package com.linepuppy.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

class PuppyCharacterTest {

    @Test
    fun `stored enum names round-trip`() {
        PuppyCharacter.entries.forEach { character ->
            assertEquals(character, PuppyCharacter.fromStored(character.name))
        }
    }

    @Test
    fun `missing or unknown value falls back to maltese`() {
        assertEquals(PuppyCharacter.MALTESE, PuppyCharacter.fromStored(null))
        assertEquals(PuppyCharacter.MALTESE, PuppyCharacter.fromStored(""))
        assertEquals(PuppyCharacter.MALTESE, PuppyCharacter.fromStored("SIBERIAN_HUSKY"))
    }

    @Test
    fun `persisted name remains stable after reordering`() {
        // DataStore persists by name, so this contract must never depend on ordinal.
        assertEquals(PuppyCharacter.GOLDEN_RETRIEVER, PuppyCharacter.fromStored("GOLDEN_RETRIEVER"))
    }
}
