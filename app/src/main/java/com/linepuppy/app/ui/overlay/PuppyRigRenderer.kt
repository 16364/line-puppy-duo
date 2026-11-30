package com.linepuppy.app.ui.overlay

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RectF
import android.graphics.Shader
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
 * 2D transcription of the "3D character concept / three-view" sheet.
 *
 * The front view defines the single head-and-body silhouette and the face;
 * the side view defines ear thickness, the ball tail and body depth; the back
 * view defines the ball tail and the black soles. Both breeds share one bone
 * rig (model/PuppyRig.kt) and one animation library (LinePuppyView).
 *
 * v1.2 changes vs the old sticker look:
 *  - smooth round head (no cloud wave), short stubs instead of four long legs
 *  - both breeds get independent hanging ears that can swing
 *  - cream-gold #E5C298, coral collar, ball tail, black soles, no blush
 *  - signature props: Maltese hugs a big coral heart, Retriever raises a rose
 *
 * Every Paint / Path / RectF is preallocated; draw() allocates nothing.
 * Geometry constants here are mirrored by tools/preview_rig.py for visual QA.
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
    private val faceLine = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        strokeCap = Paint.Cap.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val shade = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val highlight = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    // Gradient shading has no hard internal edge, so the head and body read
    // as one continuous soft-vinyl shell (a filled oval created a seam).
    private val shadeGradient = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lightGradient = Paint(Paint.ANTI_ALIAS_FLAG)
    // Shaders are prebuilt per breed; assigning a shader to a Paint costs
    // nothing, so draw() stays allocation-free at 60 fps.
    private val shadeShaderMaltese = shadeShader(PuppyPalette.MALTESE_SHADE)
    private val shadeShaderRetriever = shadeShader(PuppyPalette.RETRIEVER_SHADE)
    private val lightShaderMaltese = lightShader(PuppyPalette.MALTESE_LIGHT)
    private val lightShaderRetriever = lightShader(PuppyPalette.RETRIEVER_LIGHT)
    private val eyeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.FILL
    }
    private val tongueFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.TONGUE
        style = Paint.Style.FILL
    }
    private val footFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.FILL
    }
    private val collarBlack = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 7.6f
        strokeCap = Paint.Cap.ROUND
    }
    private val collarRed = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.COLLAR
        style = Paint.Style.STROKE
        strokeWidth = 6.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.HEART
        style = Paint.Style.FILL
    }
    private val heartShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.HEART_SHADE
        style = Paint.Style.FILL
    }
    private val heartInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.OUTLINE
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        strokeJoin = Paint.Join.ROUND
    }
    private val roseFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.ROSE
        style = Paint.Style.FILL
    }
    private val roseShade = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.ROSE_SHADE
        style = Paint.Style.STROKE
        strokeWidth = 1.6f
        strokeCap = Paint.Cap.ROUND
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

    // ---- Precomputed geometry ----
    private val bodyPath = Path()
    private val malteseEarLeft = Path()
    private val malteseEarRight = Path()
    private val retrieverEarLeft = Path()
    private val retrieverEarRight = Path()
    private val hugLeft = Path()
    private val hugRight = Path()
    private val roseArm = Path()
    private val roseStem = Path()
    private val roseLeafLeft = Path()
    private val roseLeafRight = Path()
    private val heartLarge = Path()
    private val collarPath = Path()
    private val nosePath = Path()
    private val mouthLeft = Path()
    private val mouthRight = Path()
    private val roseSpiral = Path()
    private val spiral = Path()

    private val shadeOval = RectF()
    private val eyeOval = RectF()
    private val mouthOval = RectF()
    private val footOval = RectF()
    private val toeOval = RectF()
    private val bowlOval = RectF()
    private val foodOval = RectF()
    private val roseOval = RectF()

    init {
        // ONE continuous shell: head, body, both short legs and the U-shaped
        // gap between them are a single closed path. Drawing the legs as
        // separate capsules produced a visible seam across the belly, which
        // the soft-vinyl reference does not have.
        bodyPath.moveTo(70f, 26f)
        bodyPath.cubicTo(87f, 26f, 98f, 38f, 98f, 56f)
        bodyPath.cubicTo(98f, 70f, 97f, 78f, 96f, 84f)
        bodyPath.cubicTo(103f, 88f, 104f, 100f, 98f, 106f)
        bodyPath.cubicTo(96f, 109f, 94f, 111f, 92f, 112f)
        bodyPath.cubicTo(92f, 118f, 91f, 123f, 88f, 126f)
        bodyPath.lineTo(74f, 126f)
        bodyPath.cubicTo(74f, 118f, 74f, 112f, 74f, 109f)
        bodyPath.cubicTo(72f, 106f, 68f, 106f, 66f, 109f)
        bodyPath.cubicTo(66f, 112f, 66f, 118f, 66f, 126f)
        bodyPath.lineTo(52f, 126f)
        bodyPath.cubicTo(49f, 123f, 48f, 118f, 48f, 112f)
        bodyPath.cubicTo(46f, 111f, 44f, 109f, 42f, 106f)
        bodyPath.cubicTo(36f, 100f, 37f, 88f, 44f, 84f)
        bodyPath.cubicTo(43f, 78f, 42f, 70f, 42f, 56f)
        bodyPath.cubicTo(42f, 38f, 53f, 26f, 70f, 26f)
        bodyPath.close()

        // Maltese: shorter, rounder drop ears at the temples.
        buildEar(malteseEarLeft, 46f, 38f, 24f, 54f, 34f, 72f, long = false)
        buildEar(malteseEarRight, 94f, 38f, 116f, 54f, 106f, 72f, long = false)
        // Retriever: longer, thinner drop ears (about 50% of head height).
        buildEar(retrieverEarLeft, 46f, 36f, 22f, 60f, 36f, 88f, long = true)
        buildEar(retrieverEarRight, 94f, 36f, 118f, 60f, 104f, 88f, long = true)

        // Short paws reaching inward to cradle the heart (Maltese signature).
        // Keeping them short avoids the "two rings on the hips" artefact of a
        // full U-shaped arm loop overlapping the body outline.
        hugLeft.moveTo(46f, 88f)
        hugLeft.cubicTo(47f, 95f, 52f, 96f, 56f, 88f)
        hugRight.moveTo(94f, 88f)
        hugRight.cubicTo(93f, 95f, 88f, 96f, 84f, 88f)

        // Raised arm holding the rose (Retriever signature).
        roseArm.moveTo(46f, 88f)
        roseArm.cubicTo(38f, 84f, 33f, 78f, 33f, 70f)
        roseStem.moveTo(33f, 70f)
        roseStem.quadTo(29f, 84f, 34f, 97f)
        roseLeafLeft.moveTo(31f, 84f)
        roseLeafLeft.quadTo(19f, 77f, 21f, 88f)
        roseLeafLeft.quadTo(25f, 91f, 31f, 84f)
        roseLeafRight.moveTo(33f, 90f)
        roseLeafRight.quadTo(45f, 83f, 43f, 95f)
        roseLeafRight.quadTo(39f, 97f, 33f, 90f)

        // Big coral heart, centred on the chest.
        heartLarge.moveTo(70f, 103f)
        heartLarge.cubicTo(61f, 95f, 54f, 89f, 54f, 82f)
        heartLarge.cubicTo(54f, 74f, 62f, 72f, 70f, 80f)
        heartLarge.cubicTo(78f, 72f, 86f, 74f, 86f, 82f)
        heartLarge.cubicTo(86f, 89f, 79f, 95f, 70f, 103f)
        heartLarge.close()

        // Curved coral collar band (front view of the three-view sheet).
        collarPath.moveTo(48f, 77f)
        collarPath.quadTo(70f, 83f, 92f, 77f)

        // Rounded black nose and the W-shaped smile.
        nosePath.moveTo(70f, 58.2f)
        nosePath.cubicTo(72.6f, 58.2f, 73.6f, 59.8f, 73.1f, 61.4f)
        nosePath.cubicTo(72.6f, 62.9f, 71f, 63.6f, 70f, 63.6f)
        nosePath.cubicTo(69f, 63.6f, 67.4f, 62.9f, 66.9f, 61.4f)
        nosePath.cubicTo(66.4f, 59.8f, 67.4f, 58.2f, 70f, 58.2f)
        nosePath.close()
        mouthLeft.moveTo(70f, 63.6f)
        mouthLeft.cubicTo(67.5f, 67.4f, 64.4f, 68f, 62.2f, 65.2f)
        mouthRight.moveTo(70f, 63.6f)
        mouthRight.cubicTo(72.5f, 67.4f, 75.6f, 68f, 77.8f, 65.2f)

        buildSpiralPath(spiral)
        buildRoseSpiral(roseSpiral)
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
        val lightColor = if (isMaltese) PuppyPalette.MALTESE_LIGHT else PuppyPalette.RETRIEVER_LIGHT
        val shadeColor = if (isMaltese) PuppyPalette.MALTESE_SHADE else PuppyPalette.RETRIEVER_SHADE

        // Back layer: ball tail and both ears sit behind the silhouette.
        drawBallTail(canvas, tailAngle, bodyColor, shadeColor)
        drawEars(canvas, character, earSpring, bodyColor, shadeColor)

        // Main soft-vinyl body: one closed shell. Shading and black soles are
        // clipped to it so no internal outline is introduced.
        fill.color = bodyColor
        canvas.drawPath(bodyPath, fill)
        canvas.save()
        canvas.clipPath(bodyPath)
        drawSoftVinylShade(canvas, isMaltese)
        drawSoles(canvas, lightColor)
        canvas.restore()
        canvas.drawPath(bodyPath, ink)

        if (!isMaltese) drawCollar(canvas)

        // Signature props are drawn over the body, before the face.
        if (state == PuppyState.SIGNATURE) {
            if (isMaltese) drawHeartHug(canvas, bodyColor) else drawRose(canvas, bodyColor)
        }
        if (state == PuppyState.EAT) drawBowl(canvas)

        drawFace(canvas, state, timeSec, blink)
    }

    // ---------------------------------------------------------------
    // Parts
    // ---------------------------------------------------------------

    private fun drawBallTail(
        canvas: Canvas,
        tailAngle: Float,
        bodyColor: Int,
        shadeColor: Int,
    ) {
        val root = PuppyRig.pivot(PuppyBone.C_Tail_01)
        canvas.save()
        canvas.rotate(tailAngle * 0.35f, root.x, root.y)
        val cx = 99f
        val cy = 105f
        val r = PuppyProportions.TAIL_RADIUS
        fill.color = bodyColor
        canvas.drawCircle(cx, cy, r, fill)
        // inner shading crescent keeps the ball reading as a sphere
        shade.color = shadeColor
        shade.alpha = 110
        shadeOval.set(cx - r + 1f, cy - r + 1f, cx + r, cy + r)
        canvas.drawOval(shadeOval, shade)
        // Only the exposed half gets an outline. A full ring becomes a hollow
        // "handle" once the body covers the inner half of the ball.
        shadeOval.set(cx - r, cy - r, cx + r, cy + r)
        canvas.drawArc(shadeOval, -90f, 180f, false, ink)
        canvas.restore()
    }

    private fun drawEars(
        canvas: Canvas,
        character: PuppyCharacter,
        earSpring: Float,
        bodyColor: Int,
        shadeColor: Int,
    ) {
        val maltese = character == PuppyCharacter.MALTESE
        val left = if (maltese) malteseEarLeft else retrieverEarLeft
        val right = if (maltese) malteseEarRight else retrieverEarRight
        val pivotL = PuppyRig.pivot(PuppyBone.L_Ear_01)
        val pivotR = PuppyRig.pivot(PuppyBone.R_Ear_01)

        fill.color = bodyColor
        canvas.save()
        canvas.rotate(earSpring * 0.45f, pivotL.x, pivotL.y)
        drawOneEar(canvas, left, shadeColor, 32f, 44f, 42f, 68f)
        canvas.restore()

        canvas.save()
        canvas.rotate(-earSpring * 0.45f, pivotR.x, pivotR.y)
        drawOneEar(canvas, right, shadeColor, 98f, 44f, 108f, 68f)
        canvas.restore()
    }

    private fun drawOneEar(
        canvas: Canvas,
        path: Path,
        shadeColor: Int,
        sx0: Float,
        sy0: Float,
        sx1: Float,
        sy1: Float,
    ) {
        canvas.drawPath(path, fill)
        canvas.drawPath(path, ink)
        // Soft inner shadow: the inner half of the ear, clipped to its outline.
        canvas.save()
        canvas.clipPath(path)
        shade.color = shadeColor
        shade.alpha = 95
        shadeOval.set(sx0, sy0, sx1, sy1)
        canvas.drawOval(shadeOval, shade)
        canvas.restore()
    }

    /**
     * Black soles + soft toe band, clipped to the single body shell.
     * Leg motion is expressed as whole-body transforms in LinePuppyView
     * (bob / tilt), since the concept figure is one continuous piece of vinyl.
     */
    private fun drawSoles(canvas: Canvas, lightColor: Int) {
        val halfW = PuppyProportions.LEG_WIDTH / 2f
        for (x in LEG_CENTERS) {
            footOval.set(x - halfW, 121.5f, x + halfW, 128f)
            canvas.drawOval(footOval, footFill)
            highlight.color = lightColor
            highlight.alpha = 170
            toeOval.set(x - halfW + 1f, 117.5f, x + halfW - 1f, 121.5f)
            canvas.drawOval(toeOval, highlight)
        }
    }

    /**
     * Unlit soft-vinyl shading. A vertical gradient (not filled ovals) means
     * there is no hard boundary inside the silhouette, so head and body stay
     * one continuous shell. A faint radial gradient adds crown ambient light.
     */
    private fun drawSoftVinylShade(canvas: Canvas, isMaltese: Boolean) {
        shadeGradient.shader = if (isMaltese) shadeShaderMaltese else shadeShaderRetriever
        canvas.drawRect(0f, 0f, 140f, 140f, shadeGradient)
        lightGradient.shader = if (isMaltese) lightShaderMaltese else lightShaderRetriever
        canvas.drawRect(0f, 0f, 140f, 140f, lightGradient)
    }

    private fun drawCollar(canvas: Canvas) {
        // A curved band, not a full ellipse: an ellipse reads as a mouth at
        // small icon sizes. Dark edge + coral fill only; a third gloss stroke
        // made the collar look like red/white stripes at pet size.
        canvas.drawPath(collarPath, collarBlack)
        canvas.drawPath(collarPath, collarRed)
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

        val mouthState = when {
            state == PuppyState.TALKING -> MouthState.TALK
            else -> MouthState.W
        }
        drawMouth(canvas, mouthState, timeSec)
        // No blush: the concept sheet has a clean white / cream face.
    }

    private fun drawEye(canvas: Canvas, cx: Float, cy: Float, state: EyeState, timeSec: Float) {
        when (state) {
            EyeState.DOT -> canvas.drawCircle(cx, cy, PuppyProportions.EYE_DIAMETER / 2f, eyeFill)
            EyeState.SURPRISED -> {
                eyeOval.set(cx - 3.0f, cy - 3.0f, cx + 3.0f, cy + 3.0f)
                canvas.drawOval(eyeOval, detail)
            }
            EyeState.SLEEP -> canvas.drawLine(cx - 3.2f, cy, cx + 3.2f, cy, detail)
            EyeState.HAPPY -> {
                eyeOval.set(cx - 4.2f, cy - 3.0f, cx + 4.2f, cy + 3.2f)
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
            MouthState.W -> {
                canvas.drawPath(mouthLeft, faceLine)
                canvas.drawPath(mouthRight, faceLine)
            }
            MouthState.TALK -> {
                val open = 1.2f + 3.4f * ((sin(timeSec * 12f) + 1f) * .5f)
                mouthOval.set(66.5f, 65f, 73.5f, 65f + open)
                canvas.drawOval(mouthOval, eyeFill)
                mouthOval.set(68f, 65f + open * .42f, 72f, 65f + open)
                canvas.drawOval(mouthOval, tongueFill)
            }
            MouthState.BLEP -> {
                canvas.drawPath(mouthLeft, faceLine)
                canvas.drawPath(mouthRight, faceLine)
                mouthOval.set(67f, 67f, 73f, 71f)
                canvas.drawOval(mouthOval, tongueFill)
            }
        }
    }

    /** Maltese signature: both arms wrap around a big coral heart. */
    private fun drawHeartHug(canvas: Canvas, bodyColor: Int) {
        armFill.color = bodyColor
        canvas.drawPath(hugLeft, armInk)
        canvas.drawPath(hugRight, armInk)
        canvas.drawPath(hugLeft, armFill)
        canvas.drawPath(hugRight, armFill)

        canvas.drawPath(heartLarge, heartFill)
        // inner shading on the lower half of the heart
        canvas.save()
        canvas.clipPath(heartLarge)
        heartShade.alpha = 90
        shadeOval.set(54f, 88f, 86f, 104f)
        canvas.drawOval(shadeOval, heartShade)
        canvas.restore()
        canvas.drawPath(heartLarge, heartInk)

        // paws resting on the heart's left / right edges
        fill.color = bodyColor
        canvas.drawCircle(56f, 86f, 3.6f, fill)
        canvas.drawCircle(56f, 86f, 3.6f, ink)
        canvas.drawCircle(84f, 86f, 3.6f, fill)
        canvas.drawCircle(84f, 86f, 3.6f, ink)
    }

    /** Retriever signature: one raised arm holds a dusty-pink rose. */
    private fun drawRose(canvas: Canvas, bodyColor: Int) {
        armFill.color = bodyColor
        canvas.drawPath(roseArm, armInk)
        canvas.drawPath(roseArm, armFill)

        canvas.drawPath(roseStem, stemPaint)
        canvas.drawPath(roseLeafLeft, leafFill)
        canvas.drawPath(roseLeafRight, leafFill)

        // Rolled-petal rose: one inward spiral reads as a bloom rather than
        // a plain pink disc with concentric "bullseye" arcs.
        val cx = 32f
        val cy = 62f
        canvas.drawCircle(cx, cy, 9f, roseFill)
        canvas.drawCircle(cx, cy, 9f, heartInk)
        canvas.save()
        canvas.translate(cx, cy)
        canvas.drawPath(roseSpiral, roseShade)
        canvas.restore()
        fill.color = PuppyPalette.ROSE_SHADE
        canvas.drawCircle(cx, cy, 1.5f, fill)
        fill.color = bodyColor
        // green calyx under the bloom
        roseOval.set(cx - 3f, cy + 7f, cx + 3f, cy + 11f)
        canvas.drawOval(roseOval, leafFill)

        // paw at the stem
        fill.color = bodyColor
        canvas.drawCircle(34f, 96f, 3.8f, fill)
        canvas.drawCircle(34f, 96f, 3.8f, ink)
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

    /**
     * Builds a hanging ear from a temple root to a rounded tip.
     * [long] selects the Retriever's longer, thinner silhouette.
     */
    private fun buildEar(
        path: Path,
        rootX: Float,
        rootY: Float,
        outerX: Float,
        outerY: Float,
        tipX: Float,
        tipY: Float,
        long: Boolean,
    ) {
        val mirror = if (rootX < 70f) 1f else -1f
        val sway = if (long) 4f else 2f
        path.reset()
        path.moveTo(rootX, rootY)
        path.cubicTo(
            rootX - 10f * mirror, rootY - 4f,
            outerX - sway * mirror, outerY - 12f,
            outerX, outerY,
        )
        path.cubicTo(
            outerX - 2f * mirror, outerY + 10f,
            outerX + 6f * mirror, tipY + 4f,
            tipX, tipY,
        )
        path.cubicTo(
            tipX + 7f * mirror, tipY,
            tipX + 9f * mirror, tipY - 10f,
            rootX + 1f * mirror, rootY + 18f,
        )
        path.cubicTo(
            rootX + 2f * mirror, rootY + 8f,
            rootX + 1f * mirror, rootY + 2f,
            rootX, rootY,
        )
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

    /** Rolled rose petals: a single inward spiral instead of concentric arcs. */
    private fun buildRoseSpiral(path: Path) {
        path.reset()
        val steps = 60
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val angle = t * TWO_PI * 1.8f + .6f
            val radius = 7.2f - t * 5.6f
            val x = cos(angle) * radius
            val y = sin(angle) * radius
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
    }

    private companion object {
        val TWO_PI = PI.toFloat() * 2f
        val LEG_CENTERS = floatArrayOf(59f, 81f)

        fun shadeShader(color: Int): LinearGradient = LinearGradient(
            0f, 70f, 0f, 126f,
            Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(105, Color.red(color), Color.green(color), Color.blue(color)),
            Shader.TileMode.CLAMP,
        )

        fun lightShader(color: Int): RadialGradient = RadialGradient(
            70f, 34f, 40f,
            Color.argb(70, Color.red(color), Color.green(color), Color.blue(color)),
            Color.argb(0, Color.red(color), Color.green(color), Color.blue(color)),
            Shader.TileMode.CLAMP,
        )
    }
}
