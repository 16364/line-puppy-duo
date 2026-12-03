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
    /** One line that tells the user what kind of companion this is. */
    @StringRes val personaRes: Int,
    /** Personality keywords shown as chips on the character card. */
    val traitRes: List<Int>,
    /** The character's signature move, which is also its marketing hook. */
    @StringRes val signatureRes: Int,
    /** What the character likes to do. */
    @StringRes val likeRes: Int,
    /** How the character sounds when it talks. */
    @StringRes val voiceRes: Int,
    val bodyColor: Long,
    val signatureColor: Long,
    val visualScale: Float,
) {
    // v1.3.1 hand-drawn sticker palette mirrors PuppyPalette: pure white /
    // cream-beige, signature colour matches the prop each dog holds (flower / heart).
    MALTESE(
        labelRes = R.string.character_maltese,
        taglineRes = R.string.character_maltese_tagline,
        personaRes = R.string.character_maltese_persona,
        traitRes = listOf(
            R.string.character_maltese_traits,
            R.string.character_maltese_trait_2,
            R.string.character_maltese_trait_3,
        ),
        signatureRes = R.string.character_maltese_signature,
        likeRes = R.string.character_maltese_like,
        voiceRes = R.string.character_maltese_voice,
        bodyColor = 0xFFFFFFFF,
        signatureColor = 0xFFF2D65C,
        visualScale = 1.0f,
    ),
    GOLDEN_RETRIEVER(
        labelRes = R.string.character_golden_retriever,
        taglineRes = R.string.character_golden_retriever_tagline,
        personaRes = R.string.character_golden_persona,
        traitRes = listOf(
            R.string.character_golden_traits,
            R.string.character_golden_trait_2,
            R.string.character_golden_trait_3,
        ),
        signatureRes = R.string.character_golden_signature,
        likeRes = R.string.character_golden_like,
        voiceRes = R.string.character_golden_voice,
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
