package com.linepuppy.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Guards the v1.3.1 hand-drawn sticker palette so a colour cannot silently
 *  drift from docs/RIG_SPEC.md. */
class PuppyRigTest {

    @Test
    fun `palette matches the hand-drawn sticker references`() {
        assertEquals(0xFFFFFFFF.toInt(), PuppyPalette.MALTESE)
        assertEquals(0xFFE8C89A.toInt(), PuppyPalette.RETRIEVER)
        assertEquals(0xFFE86E7A.toInt(), PuppyPalette.COLLAR)
        assertEquals(0xFFF4A9AE.toInt(), PuppyPalette.HEART)
        assertEquals(0xFFF2D65C.toInt(), PuppyPalette.FLOWER)
        assertEquals(0xFFC84B4B.toInt(), PuppyPalette.TONGUE)
    }

    @Test
    fun `shared bone rig keeps its design-space pivots`() {
        assertEquals(56f, PuppyProportions.HEAD_WIDTH, 0f)
        assertEquals(126f, PuppyProportions.GROUND_Y, 0f)
        assertEquals(70f, PuppyProportions.HEAD_CENTER_X, 0f)
    }

    @Test
    fun `character colours follow the shared palette`() {
        assertEquals(PuppyPalette.MALTESE, PuppyCharacter.MALTESE.bodyColor.toInt())
        assertEquals(PuppyPalette.RETRIEVER, PuppyCharacter.GOLDEN_RETRIEVER.bodyColor.toInt())
        assertEquals(PuppyPalette.FLOWER, PuppyCharacter.MALTESE.signatureColor.toInt())
        assertEquals(PuppyPalette.HEART, PuppyCharacter.GOLDEN_RETRIEVER.signatureColor.toInt())
    }

    @Test
    fun `every bone has a pivot and only the root has no parent`() {
        PuppyBone.entries.forEach { bone ->
            PuppyRig.pivot(bone)
            assertEquals(bone == PuppyBone.C_Root, bone.parent == null)
        }
        assertEquals(PuppyBone.entries.size, PuppyRig.hierarchy().size)
    }
}
