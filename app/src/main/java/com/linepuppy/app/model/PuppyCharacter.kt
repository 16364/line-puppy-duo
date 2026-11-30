package com.linepuppy.app.model

import androidx.annotation.StringRes
import com.linepuppy.app.R

/**
 * The two original characters. Persisted by enum name, never by ordinal:
 * reordering this enum must not silently change a returning user's pet.
 *
 * Drawing-specific constants live here so LinePuppyView never hard-codes a
 * breed branch just to find a color or a scale.
 */
enum class PuppyCharacter(
    @StringRes val labelRes: Int,
    @StringRes val taglineRes: Int,
    val bodyColor: Long,
    val signatureColor: Long,
    val visualScale: Float,
) {
    // v1.3.1 hand-drawn sticker palette mirrors PuppyPalette: pure white /
    // cream-beige, signature colour matches the prop each dog holds (flower / heart).
    MALTESE(
        labelRes = R.string.character_maltese,
        taglineRes = R.string.character_maltese_tagline,
        bodyColor = 0xFFFFFFFF,
        signatureColor = 0xFFF2D65C,
        visualScale = 1.0f,
    ),
    GOLDEN_RETRIEVER(
        labelRes = R.string.character_golden_retriever,
        taglineRes = R.string.character_golden_retriever_tagline,
        bodyColor = 0xFFE8C89A,
        signatureColor = 0xFFF4A9AE,
        visualScale = 1.06f,
    );

    fun other(): PuppyCharacter = if (this == MALTESE) GOLDEN_RETRIEVER else MALTESE

    companion object {
        fun fromStored(value: String?): PuppyCharacter =
            PuppyCharacter.entries.firstOrNull { it.name == value } ?: MALTESE
    }
}
