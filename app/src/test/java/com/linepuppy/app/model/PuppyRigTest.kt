package com.linepuppy.app.model

import org.junit.Assert.assertEquals
import org.junit.Test

/** Guards the v1.2 three-view transcription so a colour or proportion
 *  change cannot silently drift from docs/RIG_SPEC.md. */
class PuppyRigTest {

    @Test
    fun `palette matches the concept sheet`() {
        assertEquals(0xFFFFFFFF.toInt(), PuppyPalette.MALTESE)
        assertEquals(0xFFE5C298.toInt(), PuppyPalette.RETRIEVER)
        assertEquals(0xFFE85D5D.toInt(), PuppyPalette.COLLAR)
        assertEquals(0xFFE8563F.toInt(), PuppyPalette.HEART)
        assertEquals(0xFFF2A6A6.toInt(), PuppyPalette.ROSE)
    }

    @Test
    fun `two short legs and a ball tail`() {
        assertEquals(16f, PuppyProportions.LEG_WIDTH, 0f)
        assertEquals(6f, PuppyProportions.TAIL_RADIUS, 0f)
        assertEquals(56f, PuppyProportions.HEAD_WIDTH, 0f)
        assertEquals(126f, PuppyProportions.GROUND_Y, 0f)
    }

    @Test
    fun `character colours follow the shared palette`() {
        assertEquals(PuppyPalette.MALTESE, PuppyCharacter.MALTESE.bodyColor.toInt())
        assertEquals(PuppyPalette.RETRIEVER, PuppyCharacter.GOLDEN_RETRIEVER.bodyColor.toInt())
        assertEquals(PuppyPalette.HEART, PuppyCharacter.MALTESE.signatureColor.toInt())
        assertEquals(PuppyPalette.ROSE, PuppyCharacter.GOLDEN_RETRIEVER.signatureColor.toInt())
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
