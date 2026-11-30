package com.linepuppy.app.ui.overlay

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.linepuppy.app.model.EyeState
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
 * Geometry is traced faithfully from the two reference images into
 * assets/svg/puppy_rig.svg (the single source of truth): each breed has its
 * OWN continuous body silhouette because the two poses differ - Maltese holds
 * a yellow flower in one raised paw, Retriever holds a pink heart in each.
 * The small crown ears are part of that silhouette (not separate swinging
 * paths), matching the reference where ears merge into the head.
 *
 * Style: open/broken-looking chunky ink outline, flat unlit fill, wobbly
 * asymmetric contour, dot eyes + triangle nose + open mouth with red tongue.
 *
 * The animation engine in LinePuppyView (tick / transforms / particles) and
 * this draw() contract are UNCHANGED; only the visual source was redrawn.
 * Dynamic FX (eye states, spirals, food bowl) stay procedural. Every Paint /
 * RectF is preallocated; draw() allocates nothing.
 */
class PuppyRigRenderer(private val svg: SvgPathLoader) {

    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 3.4f                 // chunky hand-drawn line
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val thinInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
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
        strokeWidth = 7f
        strokeCap = Paint.Cap.ROUND
    }
    private val collarPink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.COLLAR
        style = Paint.Style.STROKE
        strokeWidth = 5f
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
        strokeWidth = 4f
        strokeCap = Paint.Cap.ROUND
    }
    private val leafFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.LEAF
        style = Paint.Style.FILL
    }
    private val bowlFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EFE4.toInt()
        style = Paint.Style.FILL
    }
    private val foodFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9A441.toInt()
        style = Paint.Style.FILL
    }

    // ---- Geometry parsed from the SVG source of truth ----
    private val bodyMaltese: Path = svg.path("body_maltese")
    private val bodyRetriever: Path = svg.path("body_retriever")
    private val nosePath: Path = svg.path("nose")
    private val mouthPath: Path = svg.path("mouth")
    private val tonguePath: Path = svg.path("tongue")
    private val collarPath: Path = svg.path("collar")
    private val flower: Path = svg.path("flower")
    private val flowerCenter: Path = svg.path("flower_center")
    private val flowerStem: Path = svg.path("flower_stem")
    private val leafLeft: Path = svg.path("leaf_left")
    private val leafRight: Path = svg.path("leaf_right")
    private val heartLeft: Path = svg.path("heart_left")
    private val heartRight: Path = svg.path("heart_right")
    private val tail: Path = svg.path("tail")
    private val spiral = Path()

    private val eyeOval = RectF()
    private val mouthOval = RectF()
    private val bowlOval = RectF()
    private val foodOval = RectF()

    init {
        // Only animation-driven FX spirals remain procedural.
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
        val body = if (isMaltese) bodyMaltese else bodyRetriever

        // Side tail behind the body (Retriever only in the reference).
        if (!isMaltese) drawTail(canvas, tailAngle)

        // One continuous silhouette: flat fill + chunky outline. Ears are part
        // of this path; their sway is expressed by the whole-body transform in
        // LinePuppyView (earSpring still drives that transform, unchanged).
        fill.color = bodyColor
        canvas.drawPath(body, fill)
        canvas.drawPath(body, ink)

        if (!isMaltese) drawCollar(canvas)

        // Signature props are part of the reference pose: drawn every frame.
        if (isMaltese) drawFlower(canvas) else drawHearts(canvas, bodyColor)

        if (state == PuppyState.EAT) drawBowl(canvas)

        drawFace(canvas, state, timeSec, blink, isMaltese)
    }

    // ---------------------------------------------------------------
    // Parts
    // ---------------------------------------------------------------

    private fun drawTail(canvas: Canvas, tailAngle: Float) {
        val root = PuppyRig.pivot(PuppyBone.C_Tail_01)
        canvas.save()
        canvas.rotate(tailAngle * 0.3f, root.x, root.y)
        canvas.drawPath(tail, ink)
        canvas.restore()
    }

    private fun drawCollar(canvas: Canvas) {
        canvas.drawPath(collarPath, collarBlack)
        canvas.drawPath(collarPath, collarPink)
    }

    /** Maltese: yellow five-petal flower held in the raised right paw. */
    private fun drawFlower(canvas: Canvas) {
        canvas.drawPath(flowerStem, stemPaint)
        canvas.drawPath(leafLeft, leafFill)
        canvas.drawPath(leafRight, leafFill)
        canvas.drawPath(flower, flowerFill)
        canvas.drawPath(flower, thinInk)
        canvas.drawPath(flowerCenter, flowerCenterFill)
    }

    /** Retriever: one pink heart in each raised paw. */
    private fun drawHearts(canvas: Canvas, bodyColor: Int) {
        canvas.drawPath(heartLeft, heartFill)
        canvas.drawPath(heartLeft, thinInk)
        canvas.drawPath(heartRight, heartFill)
        canvas.drawPath(heartRight, thinInk)
    }

    private fun drawFace(
        canvas: Canvas,
        state: PuppyState,
        timeSec: Float,
        blink: Boolean,
        isMaltese: Boolean,
    ) {
        // Eye centres read from the traced reference (design space).
        val eyes = if (isMaltese) floatArrayOf(49f, 67f) else floatArrayOf(53.5f, 75.5f)
        val eyeY = if (isMaltese) 39f else 43f
        val eyeState = when {
            state == PuppyState.DIZZY -> EyeState.DIZZY
            state == PuppyState.SLEEP -> EyeState.SLEEP
            state == PuppyState.DRAGGED -> EyeState.SURPRISED
            state == PuppyState.HAPPY || state == PuppyState.SIGNATURE -> EyeState.HAPPY
            blink -> EyeState.SLEEP
            else -> EyeState.DOT
        }
        drawEye(canvas, eyes[0], eyeY, eyeState, timeSec)
        drawEye(canvas, eyes[1], eyeY, eyeState, timeSec)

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
        when (state) {
            PuppyState.TALKING -> {
                val open = 1.2f + 3.0f * (((sin((timeSec * 12f).toDouble()) + 1.0) * .5).toFloat())
                mouthOval.set(60f, 50f, 67f, 50f + open)
                canvas.drawOval(mouthOval, eyeFill)
                mouthOval.set(61.5f, 50f + open * .42f, 65.5f, 50f + open)
                canvas.drawOval(mouthOval, tongueFill)
            }
            PuppyState.SLEEP -> canvas.drawPath(mouthPath, thinInk)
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
