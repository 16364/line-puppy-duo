package com.linepuppy.app.ui.overlay

import android.graphics.Canvas
import android.graphics.Color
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
 * Renders the two breeds from the shared [PuppyRig] proportions.
 *
 * It is deliberately independent from the animation ticker: LinePuppyView
 * computes breath/ear/tail phases and passes them in. Every Paint, Path and
 * RectF is preallocated, so draw() is allocation-free.
 */
class PuppyRigRenderer {

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = PuppyProportions.OUTLINE_WIDTH
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val detail = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 2.2f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val eyeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.FILL
    }
    private val blushFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.BLUSH
        style = Paint.Style.FILL
    }
    private val tongueFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.TONGUE
        style = Paint.Style.FILL
    }
    private val collarBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 5.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val collarRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.COLLAR
        style = Paint.Style.STROKE
        strokeWidth = 3.0f
        strokeCap = Paint.Cap.ROUND
    }
    private val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.HEART
        style = Paint.Style.FILL
    }
    private val armInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 5.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val armFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.MALTESE
        style = Paint.Style.STROKE
        strokeWidth = 2.8f
        strokeCap = Paint.Cap.ROUND
    }
    private val bowlFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EFE4.toInt()
        style = Paint.Style.FILL
    }
    private val foodFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9A441.toInt()
        style = Paint.Style.FILL
    }
    private val white = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }

    private val malteseSilhouette = Path()
    private val retrieverSilhouette = Path()
    private val retrieverEarLeft = Path()
    private val retrieverEarRight = Path()
    private val malteseTail = Path()
    private val heart = Path()
    private val spiral = Path()
    private val armLeft = Path()
    private val armRight = Path()

    private val silhouetteXs = FloatArray(SILHOUETTE_STEPS)
    private val silhouetteYs = FloatArray(SILHOUETTE_STEPS)

    private val capsule = RectF()
    private val earOval = RectF()
    private val shadowOval = RectF()
    private val eyeOval = RectF()
    private val mouthOval = RectF()
    private val noseOval = RectF()
    private val blushOval = RectF()
    private val collarOval = RectF()
    private val bowlOval = RectF()
    private val foodOval = RectF()
    private val heartScale = RectF()

    init {
        buildSilhouette(malteseSilhouette, wave = true)
        // Short round ears are unioned into the cloud silhouette so they can
        // never detach or read as separate white capsules on a white head.
        val ear = Path()
        ear.addOval(44f, 24f, 56f, 46f, Path.Direction.CW)
        malteseSilhouette.op(ear, Path.Op.UNION)
        ear.reset()
        ear.addOval(84f, 24f, 96f, 46f, Path.Direction.CW)
        malteseSilhouette.op(ear, Path.Op.UNION)
        buildSilhouette(retrieverSilhouette, wave = false)

        // Long ears: 50% of head height, hanging at 9 and 3 o'clock.
        retrieverEarLeft.reset()
        retrieverEarLeft.moveTo(52f, 50f)
        retrieverEarLeft.cubicTo(42f, 52f, 36f, 62f, 36f, 74f)
        retrieverEarLeft.cubicTo(36f, 84f, 40f, 91f, 46f, 91f)
        retrieverEarLeft.cubicTo(52f, 91f, 54f, 84f, 54f, 74f)
        retrieverEarLeft.cubicTo(54f, 64f, 54f, 57f, 52f, 50f)
        retrieverEarLeft.close()
        retrieverEarRight.reset()
        retrieverEarRight.moveTo(88f, 50f)
        retrieverEarRight.cubicTo(98f, 52f, 104f, 62f, 104f, 74f)
        retrieverEarRight.cubicTo(104f, 84f, 100f, 91f, 94f, 91f)
        retrieverEarRight.cubicTo(88f, 91f, 86f, 84f, 86f, 74f)
        retrieverEarRight.cubicTo(86f, 64f, 86f, 57f, 88f, 50f)
        retrieverEarRight.close()

        buildCloudTail(malteseTail)
        buildHeartPath(heart)
        buildSpiralPath(spiral)
        armLeft.moveTo(PuppyRig.pivot(PuppyBone.L_Arm_01).x, PuppyRig.pivot(PuppyBone.L_Arm_01).y)
        armLeft.cubicTo(50f, 60f, 54f, 40f, 64f, 30f)
        armRight.moveTo(PuppyRig.pivot(PuppyBone.R_Arm_01).x, PuppyRig.pivot(PuppyBone.R_Arm_01).y)
        armRight.cubicTo(90f, 60f, 86f, 40f, 76f, 30f)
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
        val bodyColor = if (character == PuppyCharacter.MALTESE) {
            PuppyPalette.MALTESE
        } else {
            PuppyPalette.RETRIEVER
        }
        val shadeColor = if (character == PuppyCharacter.MALTESE) {
            PuppyPalette.MALTESE_SHADE
        } else {
            PuppyPalette.RETRIEVER_SHADE
        }

        if (state == PuppyState.SIGNATURE && character == PuppyCharacter.MALTESE) {
            drawHeartArms(canvas)
        }

        drawTail(canvas, character, tailAngle, bodyColor)
        drawLegs(canvas, state, timeSec, bodyColor)
        // Retriever ears sit behind the silhouette; Maltese short ears are drawn
        // on top so they remain readable against the white cloud head.
        if (character == PuppyCharacter.GOLDEN_RETRIEVER) {
            drawEars(canvas, character, earSpring, bodyColor)
        }

        val silhouette = if (character == PuppyCharacter.MALTESE) {
            malteseSilhouette
        } else {
            retrieverSilhouette
        }
        fill.color = bodyColor
        canvas.drawPath(silhouette, fill)
        canvas.drawPath(silhouette, ink)

        // Two-band cel shade: a clipped lower crescent, no highlights.
        canvas.save()
        canvas.clipPath(silhouette)
        shade.color = shadeColor
        shade.alpha = 90
        shadowOval.set(38f, 78f, 102f, 106f)
        canvas.drawOval(shadowOval, shade)
        canvas.restore()

        if (character == PuppyCharacter.GOLDEN_RETRIEVER) {
            drawCollar(canvas)
        }
        drawFace(canvas, state, timeSec, blink, character)
        if (state == PuppyState.EAT) drawBowl(canvas)
    }

    // ---------------------------------------------------------------
    // Parts
    // ---------------------------------------------------------------

    private fun drawTail(
        canvas: Canvas,
        character: PuppyCharacter,
        tailAngle: Float,
        bodyColor: Int,
    ) {
        if (character == PuppyCharacter.MALTESE) {
            canvas.save()
            val root = PuppyRig.pivot(PuppyBone.C_Tail_01)
            canvas.rotate(tailAngle - 12f, root.x, root.y)
            fill.color = bodyColor
            canvas.drawPath(malteseTail, fill)
            canvas.drawPath(malteseTail, ink)
            canvas.restore()
        } else {
            canvas.save()
            val root = PuppyRig.pivot(PuppyBone.C_Tail_01)
            canvas.rotate(-160f + tailAngle, root.x, root.y)
            capsule.set(root.x - 3.5f, root.y, root.x + 3.5f, root.y + 16f)
            fill.color = bodyColor
            canvas.drawRoundRect(capsule, 3.5f, 3.5f, fill)
            canvas.drawRoundRect(capsule, 3.5f, 3.5f, ink)
            canvas.restore()
        }
    }

    private fun drawLegs(canvas: Canvas, state: PuppyState, timeSec: Float, bodyColor: Int) {
        fill.color = bodyColor
        val xOffsets = LEG_X
        for (i in 0 until 4) {
            var bottom = PuppyProportions.GROUND_Y
            var x = xOffsets[i]
            when (state) {
                PuppyState.WALK -> {
                    val phase = sin(timeSec * 8f + if (i % 2 == 0) 0f else PI.toFloat())
                    bottom -= phase * 3.2f
                    x += phase * 1.2f
                }
                PuppyState.DRAGGED -> {
                    bottom = 132f + sin(timeSec * 10f + i) * 2.2f
                    x += if (i % 2 == 0) -2.2f else 2.2f
                }
                PuppyState.SLEEP -> bottom -= 4f
                else -> Unit
            }
            capsule.set(x - 3.8f, 99f, x + 3.8f, bottom)
            canvas.drawRoundRect(capsule, 3.8f, 3.8f, fill)
            canvas.drawRoundRect(capsule, 3.8f, 3.8f, ink)
        }
    }

    private fun drawEars(
        canvas: Canvas,
        character: PuppyCharacter,
        earSpring: Float,
        bodyColor: Int,
    ) {
        fill.color = bodyColor
        // Retriever ears only; Maltese ears are part of its silhouette.
        val left = PuppyRig.pivot(PuppyBone.L_Ear_01)
        val right = PuppyRig.pivot(PuppyBone.R_Ear_01)
        canvas.save()
        canvas.rotate(earSpring * .35f, left.x, left.y)
        canvas.drawPath(retrieverEarLeft, fill)
        canvas.drawPath(retrieverEarLeft, ink)
        canvas.restore()
        canvas.save()
        canvas.rotate(-earSpring * .35f, right.x, right.y)
        canvas.drawPath(retrieverEarRight, fill)
        canvas.drawPath(retrieverEarRight, ink)
        canvas.restore()
    }

    private fun drawCollar(canvas: Canvas) {
        // Front-view collar: a thin rounded band with a dark edge. A full
        // ellipse would read as a mouth at small sizes.
        canvas.drawLine(54f, 79f, 86f, 79f, collarBlack)
        canvas.drawLine(54f, 79f, 86f, 79f, collarRed)
    }

    private fun drawFace(
        canvas: Canvas,
        state: PuppyState,
        timeSec: Float,
        blink: Boolean,
        character: PuppyCharacter,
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

        noseOval.set(
            PuppyProportions.HEAD_CENTER_X - 2.2f,
            PuppyProportions.NOSE_Y - 2.2f,
            PuppyProportions.HEAD_CENTER_X + 2.2f,
            PuppyProportions.NOSE_Y + 2.2f,
        )
        canvas.drawOval(noseOval, eyeFill)

        val mouthState = when {
            state == PuppyState.TALKING -> MouthState.TALK
            state == PuppyState.SIGNATURE && character == PuppyCharacter.GOLDEN_RETRIEVER ->
                MouthState.BLEP
            else -> MouthState.W
        }
        drawMouth(canvas, mouthState, timeSec)

        blushOval.set(52f, 62f, 60f, 66.8f)
        canvas.drawOval(blushOval, blushFill)
        blushOval.set(80f, 62f, 88f, 66.8f)
        canvas.drawOval(blushOval, blushFill)
    }

    private fun drawEye(canvas: Canvas, cx: Float, cy: Float, state: EyeState, timeSec: Float) {
        when (state) {
            EyeState.DOT -> canvas.drawCircle(cx, cy, 2.9f, eyeFill)
            EyeState.SURPRISED -> {
                eyeOval.set(cx - 3.2f, cy - 3.2f, cx + 3.2f, cy + 3.2f)
                canvas.drawOval(eyeOval, detail)
            }
            EyeState.SLEEP -> canvas.drawLine(cx - 3.2f, cy, cx + 3.2f, cy, detail)
            EyeState.HAPPY -> {
                eyeOval.set(cx - 4.6f, cy - 2.8f, cx + 4.6f, cy + 3.4f)
                canvas.drawArc(eyeOval, 200f, 140f, false, detail)
            }
            EyeState.DIZZY -> {
                canvas.save()
                canvas.translate(cx, cy)
                canvas.rotate(timeSec * 260f)
                canvas.drawPath(spiral, detail)
                canvas.restore()
            }
        }
    }

    private fun drawMouth(canvas: Canvas, state: MouthState, timeSec: Float) {
        when (state) {
            MouthState.W -> drawWMouth(canvas)
            MouthState.TALK -> {
                val open = 1.2f + 3.4f * ((sin(timeSec * 12f) + 1f) * .5f)
                mouthOval.set(66.5f, 66f, 73.5f, 66f + open)
                canvas.drawOval(mouthOval, eyeFill)
                mouthOval.set(68f, 66f + open * .42f, 72f, 66f + open)
                canvas.drawOval(mouthOval, tongueFill)
            }
            MouthState.BLEP -> {
                drawWMouth(canvas)
                mouthOval.set(67f, 68f, 73f, 72f)
                canvas.drawOval(mouthOval, tongueFill)
            }
        }
    }

    private fun drawWMouth(canvas: Canvas) {
        mouthOval.set(64f, 65f, 70f, 70f)
        canvas.drawArc(mouthOval, 20f, 75f, false, detail)
        mouthOval.set(70f, 65f, 76f, 70f)
        canvas.drawArc(mouthOval, 85f, 75f, false, detail)
    }

    private fun drawHeartArms(canvas: Canvas) {
        armFill.color = PuppyPalette.MALTESE
        canvas.drawPath(armLeft, armInk)
        canvas.drawPath(armRight, armInk)
        canvas.drawPath(armLeft, armFill)
        canvas.drawPath(armRight, armFill)
        canvas.drawCircle(64f, 30f, 3.4f, white)
        canvas.drawCircle(64f, 30f, 3.4f, ink)
        canvas.drawCircle(76f, 30f, 3.4f, white)
        canvas.drawCircle(76f, 30f, 3.4f, ink)
        canvas.save()
        canvas.translate(70f, 21f)
        canvas.scale(1.3f, 1.3f)
        canvas.drawPath(heart, heartFill)
        canvas.drawPath(heart, detail)
        canvas.restore()
    }

    private fun drawBowl(canvas: Canvas) {
        bowlOval.set(54f, 113f, 86f, 124f)
        canvas.drawOval(bowlOval, bowlFill)
        canvas.drawOval(bowlOval, ink)
        foodOval.set(59f, 111f, 81f, 117f)
        canvas.drawOval(foodOval, foodFill)
    }

    // ---------------------------------------------------------------
    // Precomputed geometry
    // ---------------------------------------------------------------

    private fun buildSilhouette(path: Path, wave: Boolean) {
        val cx = PuppyProportions.HEAD_CENTER_X
        val cy = 63f
        val rx = PuppyProportions.HEAD_WIDTH / 2f
        val ry = 38.5f
        for (i in 0 until SILHOUETTE_STEPS) {
            val angle = i.toFloat() / SILHOUETTE_STEPS * TWO_PI
            val widthScale = 1f + .055f * sin(angle) +
                if (wave) .050f * cos(7f * angle) else 0f
            silhouetteXs[i] = cx + cos(angle) * rx * widthScale
            silhouetteYs[i] = cy + sin(angle) * ry * widthScale
        }
        path.reset()
        path.moveTo(
            (silhouetteXs[SILHOUETTE_STEPS - 1] + silhouetteXs[0]) / 2f,
            (silhouetteYs[SILHOUETTE_STEPS - 1] + silhouetteYs[0]) / 2f,
        )
        for (i in 0 until SILHOUETTE_STEPS) {
            val next = (i + 1) % SILHOUETTE_STEPS
            path.quadTo(
                silhouetteXs[i],
                silhouetteYs[i],
                (silhouetteXs[i] + silhouetteXs[next]) / 2f,
                (silhouetteYs[i] + silhouetteYs[next]) / 2f,
            )
        }
        path.close()
    }

    private fun buildCloudTail(path: Path) {
        val cx = 98f
        val cy = 95f
        val rx = 8f
        val ry = 7f
        path.reset()
        for (i in 0..36) {
            val angle = i.toFloat() / 36f * TWO_PI
            val radius = 1f + .10f * cos(6f * angle)
            val x = cx + cos(angle) * rx * radius
            val y = cy + sin(angle) * ry * radius
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        path.close()
    }

    private fun buildHeartPath(path: Path) {
        path.reset()
        path.moveTo(0f, 3.8f)
        path.cubicTo(-5.6f, -1.8f, -6.4f, -5.4f, -3.2f, -5.4f)
        path.cubicTo(-1.2f, -5.4f, 0f, -3.6f, 0f, -2.4f)
        path.cubicTo(0f, -3.6f, 1.2f, -5.4f, 3.2f, -5.4f)
        path.cubicTo(6.4f, -5.4f, 5.6f, -1.8f, 0f, 3.8f)
        path.close()
    }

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
        const val SILHOUETTE_STEPS = 120
        val TWO_PI = PI.toFloat() * 2f
        val LEG_X = floatArrayOf(58f, 66f, 74f, 82f)
    }
}
