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
 * Every Paint / RectF is preallocated; draw() allocates nothing.
 *
 * v1.3: the static silhouette geometry now comes from assets/svg/puppy_rig.svg
 * via [SvgPathLoader] (the single source of truth). The animation engine in
 * LinePuppyView and the Canvas transforms / gradients here are unchanged;
 * only where the Path objects come from was switched from hardcoded cubicTo
 * calls to parsed SVG. Dynamic primitives (eyes, soles, FX spirals) stay
 * procedural because they are driven by animation state.
 */
class PuppyRigRenderer(private val svg: SvgPathLoader) {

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

    // ---- Geometry: static silhouettes parsed from the SVG source of truth ----
    // Dynamic FX (spirals) stay procedural; they move with animation state.
    private val bodyPath: Path = svg.path("body")
    private val malteseEarLeft: Path = svg.path("ear_maltese_left")
    private val malteseEarRight: Path = svg.path("ear_maltese_right")
    private val retrieverEarLeft: Path = svg.path("ear_retriever_left")
    private val retrieverEarRight: Path = svg.path("ear_retriever_right")
    private val hugLeft: Path = svg.path("hug_left")
    private val hugRight: Path = svg.path("hug_right")
    private val roseArm: Path = svg.path("rose_arm")
    private val roseStem: Path = svg.path("rose_stem")
    private val roseLeafLeft: Path = svg.path("rose_leaf_left")
    private val roseLeafRight: Path = svg.path("rose_leaf_right")
    private val heartLarge: Path = svg.path("heart")
    private val collarPath: Path = svg.path("collar")
    private val nosePath: Path = svg.path("nose")
    private val mouthLeft: Path = svg.path("mouth_left")
    private val mouthRight: Path = svg.path("mouth_right")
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
        // All static silhouettes are loaded from assets/svg/puppy_rig.svg by
        // SvgPathLoader. Only animation-driven FX spirals remain procedural:
        // their centres move with state, so they are intentionally not in SVG.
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
