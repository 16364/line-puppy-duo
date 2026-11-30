package com.linepuppy.app.model

/**
 * Shared bone hierarchy for both breeds. The 2D Canvas renderer uses the same
 * pivot map and part names, so one animation library drives both characters.
 * Prefixes: C_ = centre, L_ = character left, R_ = character right.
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
        PuppyBone.L_Ear_01 to Pivot(48f, 40f),
        PuppyBone.L_Ear_02 to Pivot(47f, 19f),
        PuppyBone.R_Ear_01 to Pivot(92f, 40f),
        PuppyBone.R_Ear_02 to Pivot(93f, 19f),
        PuppyBone.C_Face_Ctrl to Pivot(70f, 60f),
        PuppyBone.C_FX_HeadSocket to Pivot(70f, 22f),
        PuppyBone.C_Collar to Pivot(70f, 81f),
        PuppyBone.C_Tail_01 to Pivot(94f, 101f),
        PuppyBone.C_Tail_02 to Pivot(103f, 96f),
        PuppyBone.L_Arm_01 to Pivot(54f, 82f),
        PuppyBone.L_Arm_02 to Pivot(62f, 62f),
        PuppyBone.R_Arm_01 to Pivot(86f, 82f),
        PuppyBone.R_Arm_02 to Pivot(78f, 62f),
        PuppyBone.L_Leg_01 to Pivot(58f, 99f),
        PuppyBone.L_Leg_02 to Pivot(58f, 126f),
        PuppyBone.R_Leg_01 to Pivot(82f, 99f),
        PuppyBone.R_Leg_02 to Pivot(82f, 126f),
    )

    fun pivot(bone: PuppyBone): Pivot = pivots.getValue(bone)

    fun hierarchy(): List<Pair<PuppyBone, PuppyBone?>> =
        PuppyBone.entries.map { it to it.parent }
}

/** Proportions from the asset spec; total height H = 100 design units. */
object PuppyProportions {
    const val HEIGHT = 100f
    const val GROUND_Y = 126f
    const val TOP_Y = 26f
    const val HEAD_WIDTH = 56f
    const val HEAD_CENTER_X = 70f
    const val SHOULDER_WIDTH = 58.8f
    const val EYE_Y = 58f
    const val EYE_DIAMETER = 5.8f
    const val EYE_SPACING = 12.7f
    const val EYE_OFFSET = EYE_SPACING / 2f
    const val NOSE_Y = 61f
    const val MOUTH_Y = 66f
    const val LEG_LENGTH = 25f
    const val TAIL_ROOT_Y = 101f
    const val OUTLINE_WIDTH = HEAD_WIDTH * 0.03f
}

/** Exact palette from the asset spec. */
object PuppyPalette {
    val OUTLINE = 0xFF1E1E1E.toInt()
    val MALTESE = 0xFFFFFFFF.toInt()
    val MALTESE_SHADE = 0xFFF0F2F5.toInt()
    val RETRIEVER = 0xFFDEB682.toInt()
    val RETRIEVER_SHADE = 0xFFC99E67.toInt()
    val COLLAR = 0xFFE57373.toInt()
    val BLUSH = 0x99FFB6C1.toInt()
    val TONGUE = 0xFFFFB6C1.toInt()
    val HEART = 0xFFFF8FAB.toInt()
}

enum class EyeState { DOT, HAPPY, SURPRISED, SLEEP, DIZZY }

enum class MouthState { W, TALK, BLEP }
