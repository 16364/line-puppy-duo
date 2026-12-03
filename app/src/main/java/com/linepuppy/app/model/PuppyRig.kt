package com.linepuppy.app.model

/**
 * Shared bone hierarchy for both breeds. The 2D Canvas renderer uses the same
 * pivot map and part names, so one animation library drives both characters.
 * Prefixes: C_ = centre, L_ = character left, R_ = character right.
 *
 * v1.2: pivots follow the "3D character concept / three-view" sheet. Ear roots
 * moved to the temples (9/3 o'clock) and legs reduced to two short stubs so
 * the 2D pose reads as the same soft-vinyl figure from every angle.
 */
enum class PuppyBone(val parent: PuppyBone?) {
    C_Root(null),
    C_Pelvis(C_Root),
    C_Spine(C_Pelvis),
    C_Head(C_Spine),
    L_Ear_01(C_Head),
    L_Ear_02(L_Ear_01),
    R_Ear_01(C_Head),
    R_Ear_02(R_Ear_01),
    C_Face_Ctrl(C_Head),
    C_FX_HeadSocket(C_Head),
    C_Collar(C_Spine),
    C_Tail_01(C_Pelvis),
    C_Tail_02(C_Tail_01),
    L_Arm_01(C_Spine),
    L_Arm_02(L_Arm_01),
    R_Arm_01(C_Spine),
    R_Arm_02(R_Arm_01),
    L_Leg_01(C_Pelvis),
    L_Leg_02(L_Leg_01),
    R_Leg_01(C_Pelvis),
    R_Leg_02(R_Leg_01),
}

data class Pivot(val x: Float, val y: Float)

object PuppyRig {
    /** Design-space pivots for a 140-unit canvas, ground line at y = 126. */
    private val pivots: Map<PuppyBone, Pivot> = mapOf(
        PuppyBone.C_Root to Pivot(70f, 126f),
        PuppyBone.C_Pelvis to Pivot(70f, 101f),
        PuppyBone.C_Spine to Pivot(70f, 86f),
        PuppyBone.C_Head to Pivot(70f, 55f),
        // Ears now hang from the temples, not the crown.
        PuppyBone.L_Ear_01 to Pivot(46f, 40f),
        PuppyBone.L_Ear_02 to Pivot(30f, 60f),
        PuppyBone.R_Ear_01 to Pivot(94f, 40f),
        PuppyBone.R_Ear_02 to Pivot(110f, 60f),
        PuppyBone.C_Face_Ctrl to Pivot(70f, 60f),
        PuppyBone.C_FX_HeadSocket to Pivot(70f, 22f),
        PuppyBone.C_Collar to Pivot(70f, 79f),
        // Round ball tail sits low on the rump, visible as a small bump.
        PuppyBone.C_Tail_01 to Pivot(94f, 104f),
        PuppyBone.C_Tail_02 to Pivot(101f, 104f),
        PuppyBone.L_Arm_01 to Pivot(48f, 86f),
        PuppyBone.L_Arm_02 to Pivot(40f, 102f),
        PuppyBone.R_Arm_01 to Pivot(92f, 86f),
        PuppyBone.R_Arm_02 to Pivot(100f, 102f),
        // Two short legs only (front view shows a U-shaped gap between them).
        PuppyBone.L_Leg_01 to Pivot(60f, 108f),
        PuppyBone.L_Leg_02 to Pivot(60f, 126f),
        PuppyBone.R_Leg_01 to Pivot(80f, 108f),
        PuppyBone.R_Leg_02 to Pivot(80f, 126f),
    )

    fun pivot(bone: PuppyBone): Pivot = pivots.getValue(bone)

    fun hierarchy(): List<Pair<PuppyBone, PuppyBone?>> =
        PuppyBone.entries.map { it to it.parent }
}

/**
 * Proportions transcribed from the three-view sheet.
 * Total height H = 100 design units, head width 56, body width 50.
 * Keep these in sync with tools/preview_rig.py (visual QA mirror).
 */
object PuppyProportions {
    const val HEIGHT = 100f
    const val GROUND_Y = 126f
    const val TOP_Y = 26f
    const val HEAD_WIDTH = 56f
    const val HEAD_CENTER_X = 70f
    const val SHOULDER_WIDTH = 50f
    const val BODY_WIDTH = 50f
    const val EYE_Y = 55f
    const val EYE_DIAMETER = 4.8f
    const val EYE_SPACING = 12.7f
    const val EYE_OFFSET = EYE_SPACING / 2f
    const val NOSE_Y = 61f
    const val MOUTH_Y = 65.5f
    const val LEG_LENGTH = 18f
    const val LEG_WIDTH = 16f
    const val LEG_GAP = 6f
    const val TAIL_ROOT_Y = 104f
    const val TAIL_RADIUS = 6f
    const val COLLAR_Y = 79f
    const val OUTLINE_WIDTH = HEAD_WIDTH * 0.03f
}

/**
 * Palette from the v1.3.1 hand-drawn sticker references: pure white Maltese,
 * cream-beige Retriever (#E8C89A), coral-pink collar, pink hearts, yellow
 * five-petal flower, red tongue. Flat fill with an open ink outline - there is
 * no soft-vinyl gradient any more (the doodle reference is unlit flat colour).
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

enum class EyeState { DOT, HAPPY, SURPRISED, SLEEP, DIZZY }

enum class MouthState { W, TALK, BLEP }
