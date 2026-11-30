package com.linepuppy.app.ui.overlay

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.linepuppy.app.model.EyeState
import com.linepuppy.app.model.MouthState
import com.linepuppy.app.model.PuppyBone
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyPalette
import com.linepuppy.app.model.PuppyProportions
import com.linepuppy.app.model.PuppyRig
import com.linepuppy.app.model.PuppyState
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * 2D transcription of the v1.3.1 hand-drawn puppy stickers.
 *
 * Style (vs the v1.2 soft-vinyl figure): open/broken ink outline, flat unlit
 * fill, two small round ears on the crown, a wide open smiling mouth with a red
 * tongue, and a short hand-drawn side tail. The DEFAULT pose already holds the
 * signature prop, so props are drawn every frame (not only in SIGNATURE):
 *   - Maltese (XiaoBai): one raised paw holding a yellow five-petal flower
 *   - Retriever (XiaoJinMao): both paws up, one pink heart in each
 *
 * All static silhouettes are parsed from assets/svg/puppy_rig.svg (the single
 * geometry source of truth) via [SvgPathLoader]. The animation engine in
 * LinePuppyView (tick / transforms / particles) and this class's draw() contract
 * are UNCHANGED: only the visual source was redrawn to match the new stickers.
 * Dynamic FX (eye states, spirals, food bowl) stay procedural.
 *
 * Every Paint / RectF is preallocated; draw() allocates nothing.
 */
class PuppyRigRenderer(private val svg: SvgPathLoader) {

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = PuppyProportions.OUTLINE_WIDTH + 1.2f // chunky doodle line
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val thinInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eyeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.FILL
    }
    private val tongueFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.TONGUE
        style = Paint.Style.FILL
    }
    private val collarBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 7.6f
        strokeCap = Paint.Cap.ROUND
    }
    private val collarPink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.COLLAR
        style = Paint.Style.STROKE
        strokeWidth = 6.0f
        strokeCap = Paint.Cap.ROUND
    }
    private val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.HEART
        style = Paint.Style.FILL
    }
    private val flowerFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.FLOWER
        style = Paint.Style.FILL
    }
    private val flowerCenterFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.FLOWER_CENTER
        style = Paint.Style.FILL
    }
    private val stemPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.STEM
        style = Paint.Style.STROKE
        strokeWidth = 3.4f
        strokeCap = Paint.Cap.ROUND
    }
    private val leafFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.LEAF
        style = Paint.Style.FILL
    }
    private val armInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 9.5f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val armFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 6.2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val bowlFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EFE4.toInt()
        style = Paint.Style.FILL
    }
    private val foodFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9A441.toInt()
        style = Paint.Style.FILL
    }

    // ---- Geometry: static silhouettes parsed from the SVG source of truth ----
    private val bodyPath: Path = svg.path("body")
    private val earLeft: Path = svg.path("ear_left")
    private val earRight: Path = svg.path("ear_right")
    private val tailLeft: Path = svg.path("tail_left")
    private val tailRight: Path = svg.path("tail_right")
    private val nosePath: Path = svg.path("nose")
    private val mouthPath: Path = svg.path("mouth")
    private val tonguePath: Path = svg.path("tongue")
    private val collarPath: Path = svg.path("collar")
    private val armFlower: Path = svg.path("arm_flower")
    private val flowerStem: Path = svg.path("flower_stem")
    private val flowerLeafLeft: Path = svg.path("flower_leaf_left")
    private val flowerLeafRight: Path = svg.path("flower_leaf_right")
    private val flowerBloom: Path = svg.path("flower_bloom")
    private val flowerCenter: Path = svg.path("flower_center")
    private val armHeartLeft: Path = svg.path("arm_heart_left")
    private val armHeartRight: Path = svg.path("arm_heart_right")
    private val heartLeft: Path = svg.path("heart_left")
    private val heartRight: Path = svg.path("heart_right")
    private val spiral = Path()

    private val eyeOval = RectF()
    private val mouthOval = RectF()
    private val bowlOval = RectF()
    private val foodOval = RectF()

    init {
        // Only animation-driven FX spirals remain procedural (their centres
        // move with state). All static silhouettes come from the SVG file.
        buildSpiralPath(spiral)
    }

    fun draw(
        canvas: Canvas,
        character: PuppyCharacter,
        state: PuppyState,
        timeSec: Float,
        earSpring: Float,
        tailAngle: Float,
        blink: Boolean,
    ) {
        val isMaltese = character == PuppyCharacter.MALTESE
        val bodyColor = if (isMaltese) PuppyPalette.MALTESE else PuppyPalette.RETRIEVER

        // Back layer: hand-drawn side tail + both crown ears sit behind the body.
        drawTail(canvas, isMaltese, tailAngle)
        drawEars(canvas, earSpring, bodyColor)

        // Main flat body: one open path, filled (auto-closed) then stroked so
        // the crown gap shows as a hand-drawn broken line.
        fill.color = bodyColor
        canvas.drawPath(bodyPath, fill)
        canvas.drawPath(bodyPath, ink)

        if (!isMaltese) drawCollar(canvas)

        // Signature props are part of the pose: drawn every frame. SIGNATURE
        // state adds a gentle pulse so the 9-state animation still reads.
        val pulse = if (state == PuppyState.SIGNATURE) {
            1f + 0.06f * sin(timeSec * 6f)
        } else 1f
        if (isMaltese) drawFlower(canvas, bodyColor, pulse)
        else drawHearts(canvas, bodyColor, pulse)

        if (state == PuppyState.EAT) drawBowl(canvas)

        drawFace(canvas, state, timeSec, blink)
    }

    // ---------------------------------------------------------------
    // Parts
    // ---------------------------------------------------------------

    /** Short hand-drawn side hook, swaying with the tail bone angle. */
    private fun drawTail(canvas: Canvas, isMaltese: Boolean, tailAngle: Float) {
        val path = if (isMaltese) tailLeft else tailRight
        val root = PuppyRig.pivot(PuppyBone.C_Tail_01)
        canvas.save()
        canvas.rotate(tailAngle * 0.3f, root.x, root.y)
        canvas.drawPath(path, ink)
        canvas.restore()
    }

    /** Two small round ears on the crown, both swing with earSpring. */
    private fun drawEars(canvas: Canvas, earSpring: Float, bodyColor: Int) {
        val pivotL = PuppyRig.pivot(PuppyBone.L_Ear_01)
        val pivotR = PuppyRig.pivot(PuppyBone.R_Ear_01)
        fill.color = bodyColor
        canvas.save()
        canvas.rotate(earSpring * 0.4f, pivotL.x, pivotL.y)
        canvas.drawPath(earLeft, fill)
        canvas.drawPath(earLeft, ink)
        canvas.restore()
        canvas.save()
        canvas.rotate(-earSpring * 0.4f, pivotR.x, pivotR.y)
        canvas.drawPath(earRight, fill)
        canvas.drawPath(earRight, ink)
        canvas.restore()
    }

    private fun drawCollar(canvas: Canvas) {
        canvas.drawPath(collarPath, collarBlack)
        canvas.drawPath(collarPath, collarPink)
    }

    /** Maltese: one raised paw holds a yellow five-petal flower. */
    private fun drawFlower(canvas: Canvas, bodyColor: Int, pulse: Float) {
        armFill.color = bodyColor
        canvas.drawPath(armFlower, armInk)
        canvas.drawPath(armFlower, armFill)

        canvas.drawPath(flowerStem, stemPaint)
        canvas.drawPath(flowerLeafLeft, leafFill)
        canvas.drawPath(flowerLeafRight, leafFill)

        canvas.save()
        // Pulse around the bloom centre (106, 27).
        canvas.translate(106f, 27f)
        canvas.scale(pulse, pulse)
        canvas.translate(-106f, -27f)
        canvas.drawPath(flowerBloom, flowerFill)
        canvas.drawPath(flowerBloom, thinInk)
        canvas.drawPath(flowerCenter, flowerCenterFill)
        canvas.restore()
    }

    /** Retriever: both paws up, one pink heart in each. */
    private fun drawHearts(canvas: Canvas, bodyColor: Int, pulse: Float) {
        armFill.color = bodyColor
        canvas.drawPath(armHeartLeft, armInk)
        canvas.drawPath(armHeartRight, armInk)
        canvas.drawPath(armHeartLeft, armFill)
        canvas.drawPath(armHeartRight, armFill)

        drawOneHeart(canvas, heartLeft, pulse, 28f, 49f)
        drawOneHeart(canvas, heartRight, pulse, 112f, 49f)
    }

    private fun drawOneHeart(canvas: Canvas, path: Path, pulse: Float, cx: Float, cy: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.scale(pulse, pulse)
        canvas.translate(-cx, -cy)
        canvas.drawPath(path, heartFill)
        canvas.drawPath(path, thinInk)
        canvas.restore()
    }

    private fun drawFace(
        canvas: Canvas,
        state: PuppyState,
        timeSec: Float,
        blink: Boolean,
    ) {
        val leftEye = PuppyProportions.HEAD_CENTER_X - PuppyProportions.EYE_OFFSET
        val rightEye = PuppyProportions.HEAD_CENTER_X + PuppyProportions.EYE_OFFSET
        val eyeState = when {
            state == PuppyState.DIZZY -> EyeState.DIZZY
            state == PuppyState.SLEEP -> EyeState.SLEEP
            state == PuppyState.DRAGGED -> EyeState.SURPRISED
            state == PuppyState.HAPPY || state == PuppyState.SIGNATURE -> EyeState.HAPPY
            blink -> EyeState.SLEEP
            else -> EyeState.DOT
        }
        drawEye(canvas, leftEye, PuppyProportions.EYE_Y, eyeState, timeSec)
        drawEye(canvas, rightEye, PuppyProportions.EYE_Y, eyeState, timeSec)

        canvas.drawPath(nosePath, eyeFill)
        drawMouth(canvas, state, timeSec)
    }

    private fun drawEye(canvas: Canvas, cx: Float, cy: Float, state: EyeState, timeSec: Float) {
        when (state) {
            EyeState.DOT -> canvas.drawCircle(cx, cy, PuppyProportions.EYE_DIAMETER / 2f, eyeFill)
            EyeState.SURPRISED -> {
                eyeOval.set(cx - 3.0f, cy - 3.0f, cx + 3.0f, cy + 3.0f)
                canvas.drawOval(eyeOval, thinInk)
            }
            EyeState.SLEEP -> canvas.drawLine(cx - 3.2f, cy, cx + 3.2f, cy, thinInk)
            EyeState.HAPPY -> {
                eyeOval.set(cx - 4.2f, cy - 3.0f, cx + 4.2f, cy + 3.2f)
                canvas.drawArc(eyeOval, 200f, 140f, false, thinInk)
            }
            EyeState.DIZZY -> {
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(timeSec * 260f)
                canvas.drawPath(spiral, thinInk)
                canvas.restore()
            }
        }
    }

    private fun drawMouth(canvas: Canvas, state: PuppyState, timeSec: Float) {
        // Default sticker pose: wide open smiling mouth with a red tongue.
        when (state) {
            PuppyState.TALK -> {
                val open = 1.2f + 3.0f * ((sin(timeSec * 12f) + 1f) * .5f)
                mouthOval.set(66.5f, 64f, 73.5f, 64f + open)
                canvas.drawOval(mouthOval, eyeFill)
                mouthOval.set(68f, 64f + open * .42f, 72f, 64f + open)
                canvas.drawOval(mouthOval, tongueFill)
            }
            PuppyState.SLEEP -> {
                // closed content mouth
                canvas.drawPath(mouthPath, thinInk)
            }
            else -> {
                canvas.drawPath(mouthPath, eyeFill)
                canvas.drawPath(tonguePath, tongueFill)
            }
        }
    }

    private fun drawBowl(canvas: Canvas) {
        bowlOval.set(54f, 113f, 86f, 124f)
        canvas.drawOval(bowlOval, bowlFill)
        canvas.drawOval(bowlOval, ink)
        foodOval.set(59f, 111f, 81f, 117f)
        canvas.drawOval(foodOval, foodFill)
    }

    // ---------------------------------------------------------------
    // Precomputed geometry helpers
    // ---------------------------------------------------------------

    private fun buildSpiralPath(path: Path) {
        path.reset()
        path.moveTo(0f, 0f)
        val steps = 42
        for (i in 1..steps) {
            val t = i.toFloat() / steps
            val angle = t * TWO_PI * 2.1f
            val radius = .25f + t * 3.0f
            path.lineTo(cos(angle) * radius, sin(angle) * radius)
        }
    }

    private companion object {
        val TWO_PI = PI.toFloat() * 2f
    }
}
