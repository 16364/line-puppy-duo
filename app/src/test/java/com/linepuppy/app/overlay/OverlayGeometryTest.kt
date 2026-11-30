package com.linepuppy.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Test

class OverlayGeometryTest {

    @Test
    fun `pet left of center snaps left`() {
        assertEquals(0, OverlayGeometry.snapXToNearestEdge(10, 300, 1080))
    }

    @Test
    fun `pet right of center snaps right`() {
        assertEquals(780, OverlayGeometry.snapXToNearestEdge(700, 300, 1080))
    }

    @Test
    fun `pet exactly centered snaps right`() {
        assertEquals(780, OverlayGeometry.snapXToNearestEdge(390, 300, 1080))
    }

    @Test
    fun `screen narrower than pet returns zero`() {
        assertEquals(0, OverlayGeometry.snapXToNearestEdge(10, 500, 400))
    }

    @Test
    fun `drag position is clamped inside screen`() {
        assertEquals(0, OverlayGeometry.clampXToScreen(-80, 300, 1080))
        assertEquals(780, OverlayGeometry.clampXToScreen(1000, 300, 1080))
        assertEquals(500, OverlayGeometry.clampXToScreen(500, 300, 1080))
    }
}
