package com.linepuppy.app.overlay

/** Pure window geometry, kept out of Service so it can be unit-tested. */
object OverlayGeometry {

    /**
     * Snap a pet window's left edge to the nearest horizontal screen side.
     * Returns [windowX] unchanged if the screen is too narrow to hold the pet.
     */
    fun snapXToNearestEdge(
        windowX: Int,
        petWidth: Int,
        screenWidth: Int,
    ): Int {
        if (petWidth >= screenWidth) return 0
        val maxX = screenWidth - petWidth
        val petCenter = windowX + petWidth / 2
        return if (petCenter < screenWidth / 2) 0 else maxX
    }

    /** Clamp an arbitrary drag position into the visible screen work area. */
    fun clampXToScreen(windowX: Int, petWidth: Int, screenWidth: Int): Int =
        windowX.coerceIn(0, (screenWidth - petWidth).coerceAtLeast(0))
}
