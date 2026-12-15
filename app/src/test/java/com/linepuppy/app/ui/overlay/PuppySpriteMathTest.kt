package com.linepuppy.app.ui.overlay

import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class PuppySpriteMathTest {

    @Test
    fun `frame index starts at zero`() {
        assertEquals(0, PuppySpriteMath.frameIndexFor(0.0, 24, 3.4))
    }

    @Test
    fun `frame index advances through the loop`() {
        // 1.7s is exactly half of the Idle 3.4s loop -> frame 12 of 24.
        assertEquals(12, PuppySpriteMath.frameIndexFor(1.7, 24, 3.4))
        assertEquals(1, PuppySpriteMath.frameIndexFor(0.15, 24, 3.4))
    }

    @Test
    fun `frame index wraps at loop boundary`() {
        assertEquals(0, PuppySpriteMath.frameIndexFor(3.4, 24, 3.4))
        assertEquals(0, PuppySpriteMath.frameIndexFor(6.8, 24, 3.4))
        assertEquals(23, PuppySpriteMath.frameIndexFor(3.3999, 24, 3.4))
    }

    @Test
    fun `negative time wraps into the loop`() {
        assertEquals(22, PuppySpriteMath.frameIndexFor(-0.15, 24, 3.4))
    }

    @Test
    fun `single frame always returns zero`() {
        assertEquals(0, PuppySpriteMath.frameIndexFor(1.2, 1, 1.2))
    }

    @Test
    fun `non positive loop falls back to one second`() {
        assertEquals(6, PuppySpriteMath.frameIndexFor(0.5, 12, 0.0))
    }

    @Test
    fun `frame boundary does not drop to previous frame`() {
        val frameTime = 1.2 / 12.0
        assertEquals(1, PuppySpriteMath.frameIndexFor(frameTime, 12, 1.2))
    }

    @Test
    fun `sprite placement matches desktop ArtworkLayout`() {
        assertEquals(114f / 144f, PuppySpriteMath.unitsPerPixel, 1e-6f)
        assertEquals(152f, PuppySpriteMath.spriteWidthUnits, 1e-4f)
        assertEquals(152f, PuppySpriteMath.spriteHeightUnits, 1e-4f)
        assertEquals(-6f, PuppySpriteMath.spriteLeftUnits, 1e-4f)
        assertEquals(-19.6667f, PuppySpriteMath.spriteTopUnits, 1e-3f)
        // The character is 144 px tall with 8 px below its feet, so it lands
        // at y = 12..126 in the 140 unit design space, just like the 2D art.
        val top = PuppySpriteMath.spriteTopUnits + 40 * PuppySpriteMath.unitsPerPixel
        val bottom = PuppySpriteMath.spriteTopUnits + 184 * PuppySpriteMath.unitsPerPixel
        assertEquals(12f, top, 1e-3f)
        assertEquals(126f, bottom, 1e-3f)
    }

    @Test
    fun `manifest character names map to enum entries`() {
        assertEquals(PuppyCharacter.MALTESE, PuppySpriteMath.parseCharacter("Maltese"))
        assertEquals(
            PuppyCharacter.GOLDEN_RETRIEVER,
            PuppySpriteMath.parseCharacter("GoldenRetriever"),
        )
        assertNull(PuppySpriteMath.parseCharacter("Unknown"))
    }

    @Test
    fun `manifest state names map to enum entries`() {
        for (state in PuppyState.entries) {
            val manifestName = state.name.lowercase().replaceFirstChar { it.uppercase() }
            assertEquals(state, PuppySpriteMath.parseState(manifestName))
        }
        assertNull(PuppySpriteMath.parseState("Dance"))
    }
}
