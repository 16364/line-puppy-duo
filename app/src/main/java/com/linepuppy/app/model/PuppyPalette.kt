package com.linepuppy.app.model

/**
 * Palette from the v1.3.1 hand-drawn sticker references: pure white Maltese,
 * cream-beige Retriever (#E8C89A), coral-pink collar, pink hearts, yellow
 * five-petal flower, red tongue. Flat fill with an open ink outline - there is
 * no soft-vinyl gradient any more (the doodle reference is unlit flat colour).
 *
 * This used to live next to the skeleton description in `PuppyRig.kt`. The
 * skeleton itself was only used by the retired SVG renderer, so the palette
 * was moved here to keep the production code that still needs it.
 */
object PuppyPalette {
    val OUTLINE = 0xFF1E1E1E.toInt()
    val MALTESE = 0xFFFFFFFF.toInt()
    val MALTESE_SHADE = 0xFFF1F1F1.toInt()
    val MALTESE_LIGHT = 0xFFFFFFFF.toInt()
    val RETRIEVER = 0xFFE8C89A.toInt()
    val RETRIEVER_SHADE = 0xFFD9B57F.toInt()
    val RETRIEVER_LIGHT = 0xFFF2DCB4.toInt()
    val COLLAR = 0xFFE86E7A.toInt()
    val HEART = 0xFFF4A9AE.toInt()
    val HEART_SHADE = 0xFFE78A92.toInt()
    val ROSE = 0xFFF4A9AE.toInt()      // alias kept for API compatibility
    val ROSE_SHADE = 0xFFE78A92.toInt()
    val STEM = 0xFF6FA85F.toInt()
    val LEAF = 0xFF7DBE72.toInt()
    val TONGUE = 0xFFC84B4B.toInt()
    val FLOWER = 0xFFF2D65C.toInt()
    val FLOWER_CENTER = 0xFFE0A93A.toInt()
}
