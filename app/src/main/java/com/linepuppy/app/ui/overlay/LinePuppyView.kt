package com.linepuppy.app.ui.overlay

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.View
import android.view.animation.LinearInterpolator
import android.view.animation.OvershootInterpolator
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.PetVisualState
import com.linepuppy.app.overlay.PetVisualSurface
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/**
 * The complete two-breed Canvas pet.
 *
 * Layout contract: the View is 140dp square, but the dog is drawn inside a
 * 140-unit design space whose ground line is at y=126. The top ~34 units are
 * reserved for raised arms, hearts, Zzz, notes and stars, so WindowManager
 * never clips the effects.
 *
 * The animation loop is one infinite ValueAnimator; onDraw is allocation-free
 * because every Paint/Path/RectF and particle array is preallocated.
 */
@SuppressLint("ViewConstructor")
class LinePuppyView(
    context: Context,
    initialCharacter: PuppyCharacter = PuppyCharacter.MALTESE,
) : View(context), PetVisualSurface {

    var onStateChanged: ((PuppyState) -> Unit)? = null

    val character: PuppyCharacter
        get() = currentCharacter

    val currentState: PuppyState
        get() = state

    val isSwitching: Boolean
        get() = poofActive

    private var currentCharacter = initialCharacter
    private var state = PuppyState.IDLE
    private var stateStartedMs = 0L
    private var stateDurationMs = 0L
    private var pendingCharacter: PuppyCharacter? = null

    private var poofActive = false
    private var poofSwapped = false
    private var poofStartMs = 0L
    private var poofScale = 1f

    private var facingLeft = false
    private var earSpring = 0f
    private var tailAngle = 0f
    private var dragVX = 0f
    private var dragVY = 0f

    private var breathScale = 1f
    private var blinkStartMs = -1L
    private var blinkNextMs = 0L
    private var lastFrameMs = 0L
    private var timeSec = 0f
    private var unit = 1f
    private val rigRenderer = PuppyRigRenderer()

    private val random = Random.Default
    private val overshoot = OvershootInterpolator()

    // ---- Paints (all reused; no allocations in onDraw) ----
    private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = STROKE
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val eyeStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = 2.6f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val thinInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = 1.8f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val whiteFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MALTESE_BODY
        style = Paint.Style.FILL
    }
    private val goldenFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = GOLDEN_BODY
        style = Paint.Style.FILL
    }
    private val whiteStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
        strokeCap = Paint.Cap.ROUND
    }
    private val armOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = 5.4f
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val eyeFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.FILL
    }
    private val blushFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = BLUSH
        style = Paint.Style.FILL
    }
    private val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFF8FAB.toInt()
        style = Paint.Style.FILL
    }
    private val starFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD166.toInt()
        style = Paint.Style.FILL
    }
    private val tongueFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF48FB1.toInt()
        style = Paint.Style.FILL
    }
    private val collarFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE57373.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 4.2f
        strokeCap = Paint.Cap.ROUND
    }
    private val tagFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFFFD166.toInt()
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
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22000000
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFE58FA2.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    // ---- Reused geometry ----
    private val malteseSilhouettePath = Path()
    private val malteseTailPath = Path()
    private val goldenHeadPath = Path()
    private val goldenBodyPath = Path()
    private val goldenSilhouettePath = Path()
    private val heartPath = Path()
    private val starPath = Path()
    private val spiralPath = Path()
    private val armLeftPath = Path()
    private val armRightPath = Path()

    private val cloudXs = FloatArray(CLOUD_STEPS)
    private val cloudYs = FloatArray(CLOUD_STEPS)

    private val goldenHeadRect = RectF()
    private val goldenBodyRect = RectF()
    private val earRect = RectF()
    private val eyeRect = RectF()
    private val noseRect = RectF()
    private val mouthRect = RectF()
    private val blushRect = RectF()
    private val collarRect = RectF()
    private val tagRect = RectF()
    private val bowlRect = RectF()
    private val foodRect = RectF()
    private val boneRect = RectF()
    private val shadowRect = RectF()
    private val tempRect = RectF()

    // ---- Particle pool ----
    private val px = FloatArray(MAX_PARTICLES)
    private val py = FloatArray(MAX_PARTICLES)
    private val pvx = FloatArray(MAX_PARTICLES)
    private val pvy = FloatArray(MAX_PARTICLES)
    private val plife = FloatArray(MAX_PARTICLES)
    private val pmaxLife = FloatArray(MAX_PARTICLES)
    private val psize = FloatArray(MAX_PARTICLES)
    private val pangle = FloatArray(MAX_PARTICLES)
    private val ptype = IntArray(MAX_PARTICLES)
    private var particleCount = 0
    private var lastParticleMs = 0L

    private val frameAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 1000L
        repeatCount = ValueAnimator.INFINITE
        interpolator = LinearInterpolator()
        addUpdateListener {
            val now = SystemClock.uptimeMillis()
            if (lastFrameMs == 0L) lastFrameMs = now
            val dt = (now - lastFrameMs).coerceIn(0L, 48L)
            lastFrameMs = now
            tick(now, dt)
            invalidate()
        }
    }

    init {
        contentDescription = "线条小狗；拖动可移动"
        // One continuous head+body silhouette, like the sticker reference.
        // Head and body are unioned before outlining so there is no neck seam.
        // One tall cloud blob: head and body are the same silhouette, which
        // matches the reference stickers much better than two joined lobes.
        buildCloud(malteseSilhouettePath, 70f, 80f, 32f, 43f, bumps = 9, amplitude = .030f)
        // Two small oval ear bumps are unioned into the cloud silhouette, so
        // they read as fluffy ears instead of separate outline "handles".
        val leftEar = Path().apply { addOval(38f, 45f, 50f, 67f, Path.Direction.CW) }
        val rightEar = Path().apply { addOval(90f, 45f, 102f, 67f, Path.Direction.CW) }
        malteseSilhouettePath.op(leftEar, Path.Op.UNION)
        malteseSilhouettePath.op(rightEar, Path.Op.UNION)
        buildCloud(malteseTailPath, 98f, 101f, 8f, 7f, bumps = 6, amplitude = .08f)

        goldenHeadRect.set(39f, 35f, 101f, 89f)
        goldenBodyRect.set(39f, 65f, 101f, 123f)
        goldenHeadPath.reset()
        goldenHeadPath.addOval(goldenHeadRect, Path.Direction.CW)
        goldenBodyPath.reset()
        goldenBodyPath.addOval(goldenBodyRect, Path.Direction.CW)
        goldenSilhouettePath.op(goldenHeadPath, goldenBodyPath, Path.Op.UNION)

        buildHeartPath(heartPath)
        buildStarPath(starPath)
        buildSpiralPath(spiralPath)

        // Short arms rise behind the head; only the segment above the head is
        // visible, so the heart pose never crosses the eyes.
        armLeftPath.moveTo(52f, 90f)
        armLeftPath.cubicTo(50f, 62f, 54f, 40f, 64f, 28f)
        armRightPath.moveTo(88f, 90f)
        armRightPath.cubicTo(90f, 62f, 86f, 40f, 76f, 28f)

        blinkNextMs = SystemClock.uptimeMillis() + 3000L
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        unit = min(w, h).toFloat() / DESIGN_SIZE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        lastFrameMs = SystemClock.uptimeMillis()
        if (!frameAnimator.isStarted) frameAnimator.start()
    }

    override fun onDetachedFromWindow() {
        frameAnimator.cancel()
        super.onDetachedFromWindow()
    }

    // ---- Public control surface ----

    fun playState(newState: PuppyState, durationMs: Long = defaultDuration(newState)) {
        if (poofActive) return
        setStateInternal(newState, durationMs)
        invalidate()
    }

    fun playSignature() {
        playState(PuppyState.SIGNATURE, 2800L)
    }

    /** Single tap: Maltese prefers the heart; Golden prefers a happy wiggle. */
    fun playTapReaction() {
        if (poofActive) return
        val roll = random.nextInt(100)
        if (currentCharacter == PuppyCharacter.MALTESE) {
            if (roll < 55) playSignature() else playState(PuppyState.HAPPY)
        } else {
            if (roll < 55) playState(PuppyState.HAPPY) else playSignature()
        }
    }

    fun switchCharacter(newCharacter: PuppyCharacter) {
        if (newCharacter == currentCharacter || poofActive) return
        pendingCharacter = newCharacter
        poofActive = true
        poofSwapped = false
        poofStartMs = SystemClock.uptimeMillis()
        poofScale = 1f
        setStateInternal(PuppyState.IDLE, 0L)
        clearParticles()
        spawnSmoke(9)
        invalidate()
    }

    fun setFacingLeft(left: Boolean) {
        if (facingLeft == left) return
        facingLeft = left
        invalidate()
    }

    fun setDragVector(dxPx: Float, dyPx: Float) {
        val scale = if (unit > 0f) 1f / unit else 1f
        dragVX = dxPx * scale
        dragVY = dyPx * scale
    }

    fun clearDrag() {
        dragVX = 0f
        dragVY = 0f
    }

    fun startTalking() {
        playState(PuppyState.TALKING, 0L)
    }

    fun stopTalking() {
        if (state == PuppyState.TALKING) playState(PuppyState.IDLE, 0L)
    }

    override fun setCharacter(character: PuppyCharacter) {
        if (currentCharacter == character && !poofActive) return
        poofActive = false
        poofSwapped = false
        pendingCharacter = null
        currentCharacter = character
        state = PuppyState.IDLE
        stateStartedMs = SystemClock.uptimeMillis()
        stateDurationMs = 0L
        clearParticles()
        invalidate()
    }

    override fun setVisualState(state: PetVisualState) {
        when (state) {
            PetVisualState.IDLE -> if (this.state == PuppyState.DRAGGED) playState(PuppyState.IDLE, 0L)
            PetVisualState.DRAGGED -> playState(PuppyState.DRAGGED, 0L)
        }
    }

    override fun release() {
        frameAnimator.cancel()
        onStateChanged = null
        clearParticles()
    }

    private fun setStateInternal(newState: PuppyState, durationMs: Long) {
        state = newState
        stateStartedMs = SystemClock.uptimeMillis()
        stateDurationMs = durationMs
        clearParticles()
        lastParticleMs = stateStartedMs
        onStateChanged?.invoke(newState)
    }

    // ---- 60fps simulation ----

    private fun tick(now: Long, dtMs: Long) {
        val dtSec = dtMs / 1000f
        timeSec += dtSec

        val breathPeriod = if (state == PuppyState.SLEEP) 5.4f else 3.4f
        val breathAmp = if (state == PuppyState.IDLE || state == PuppyState.SLEEP) .03f else .014f
        breathScale = 1f + sin(timeSec * TWO_PI / breathPeriod) * breathAmp

        if (blinkStartMs < 0L && now >= blinkNextMs) {
            blinkStartMs = now
            blinkNextMs = now + 2500L + random.nextInt(1500)
        }
        if (blinkStartMs >= 0L && now - blinkStartMs >= 130L) {
            blinkStartMs = -1L
        }

        if (stateDurationMs > 0L && now - stateStartedMs >= stateDurationMs) {
            setStateInternal(PuppyState.IDLE, 0L)
        }

        if (poofActive) {
            val elapsed = now - poofStartMs
            if (elapsed >= POOF_SWAP_MS && !poofSwapped) {
                pendingCharacter?.let { currentCharacter = it }
                poofSwapped = true
            }
            if (elapsed >= POOF_TOTAL_MS) {
                poofActive = false
                poofSwapped = false
                pendingCharacter = null
                poofScale = 1f
                playSignature()
            } else if (poofSwapped) {
                val progress = ((elapsed - POOF_SWAP_MS).toFloat() /
                    (POOF_TOTAL_MS - POOF_SWAP_MS)).coerceIn(0f, 1f)
                poofScale = .80f + .20f * overshoot.getInterpolation(progress)
            }
        }

        updateParticles(dtMs)
        spawnParticlesIfNeeded(now)

        val earTarget = when (state) {
            PuppyState.WALK -> sin(timeSec * 8f) * 8f
            PuppyState.HAPPY -> sin(timeSec * 14f) * 14f
            PuppyState.SIGNATURE -> if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                sin(timeSec * 12f) * 16f
            } else {
                sin(timeSec * 10f) * 4f
            }
            PuppyState.DRAGGED -> (-dragVX * .8f).coerceIn(-16f, 16f)
            PuppyState.TALKING -> sin(timeSec * 20f) * 4f
            PuppyState.SLEEP -> 0f
            else -> sin(timeSec * 2.2f) * 2f
        }
        earSpring += (earTarget - earSpring) * (dtSec * 10f).coerceIn(0f, 1f)

        tailAngle = when (state) {
            PuppyState.HAPPY -> sin(timeSec * 16f) * 35f
            PuppyState.SIGNATURE -> sin(timeSec * 12f) * 30f
            PuppyState.WALK -> sin(timeSec * 8f) * 10f
            PuppyState.DRAGGED -> sin(timeSec * 6f) * 6f
            else -> sin(timeSec * 2.2f) * 4f
        }

        if (state != PuppyState.DRAGGED) {
            dragVX *= .82f
            dragVY *= .82f
        }
    }

    private fun defaultDuration(state: PuppyState): Long = when (state) {
        PuppyState.IDLE -> 0L
        PuppyState.WALK -> 7000L
        PuppyState.HAPPY -> 2400L
        PuppyState.EAT -> 3200L
        PuppyState.SLEEP -> 0L
        PuppyState.DRAGGED -> 0L
        PuppyState.TALKING -> 0L
        PuppyState.DIZZY -> 3000L
        PuppyState.SIGNATURE -> 2800L
    }

    // ---- Particle simulation ----

    private fun spawnParticlesIfNeeded(now: Long) {
        if (poofActive) return
        val interval = when (state) {
            PuppyState.HAPPY -> 140L
            PuppyState.SIGNATURE -> if (currentCharacter == PuppyCharacter.MALTESE) 120L else 110L
            PuppyState.EAT -> 420L
            PuppyState.SLEEP -> 520L
            else -> 0L
        }
        if (interval == 0L || now - lastParticleMs < interval) return
        lastParticleMs = now
        when {
            state == PuppyState.HAPPY -> spawnHeart()
            state == PuppyState.SIGNATURE && currentCharacter == PuppyCharacter.MALTESE -> spawnHeart()
            state == PuppyState.SIGNATURE -> spawnStar()
            state == PuppyState.EAT -> spawnNote()
            state == PuppyState.SLEEP -> spawnZzz()
        }
    }

    private fun updateParticles(dtMs: Long) {
        val dtSec = dtMs / 1000f
        var i = 0
        while (i < particleCount) {
            plife[i] -= dtMs
            if (plife[i] <= 0f) {
                val last = particleCount - 1
                px[i] = px[last]
                py[i] = py[last]
                pvx[i] = pvx[last]
                pvy[i] = pvy[last]
                plife[i] = plife[last]
                pmaxLife[i] = pmaxLife[last]
                psize[i] = psize[last]
                pangle[i] = pangle[last]
                ptype[i] = ptype[last]
                particleCount = last
                continue
            }
            px[i] += pvx[i] * dtSec
            py[i] += pvy[i] * dtSec
            i++
        }
    }

    private fun spawnHeart() {
        spawnParticle(
            type = PARTICLE_HEART,
            x = 70f + random.nextInt(-18, 19).toFloat(),
            y = 36f + random.nextInt(-5, 6).toFloat(),
            vx = random.nextFloat() * 14f - 7f,
            vy = -20f - random.nextFloat() * 12f,
            life = 1050f + random.nextFloat() * 300f,
            size = 1.05f + random.nextFloat() * .55f,
            angle = random.nextFloat() * 50f - 25f,
        )
    }

    private fun spawnStar() {
        spawnParticle(
            type = PARTICLE_STAR,
            x = 38f + random.nextFloat() * 64f,
            y = 38f + random.nextFloat() * 62f,
            vx = random.nextFloat() * 8f - 4f,
            vy = -4f - random.nextFloat() * 8f,
            life = 800f + random.nextFloat() * 420f,
            size = .9f + random.nextFloat() * .7f,
            angle = random.nextFloat() * 360f,
        )
    }

    private fun spawnNote() {
        spawnParticle(
            type = PARTICLE_NOTE,
            x = 70f + random.nextInt(-16, 17).toFloat(),
            y = 40f + random.nextInt(-4, 5).toFloat(),
            vx = random.nextFloat() * 6f - 3f,
            vy = -17f - random.nextFloat() * 5f,
            life = 1250f + random.nextFloat() * 250f,
            size = .9f + random.nextFloat() * .4f,
            angle = 0f,
        )
    }

    private fun spawnZzz() {
        spawnParticle(
            type = PARTICLE_ZZZ,
            x = 86f + random.nextFloat() * 5f,
            y = 43f + random.nextFloat() * 4f,
            vx = 2f + random.nextFloat() * 3f,
            vy = -10f - random.nextFloat() * 4f,
            life = 1700f + random.nextFloat() * 300f,
            size = .9f + random.nextFloat() * .3f,
            angle = 0f,
        )
    }

    private fun spawnSmoke(count: Int) {
        repeat(count) { index ->
            val angle = index * TWO_PI / count + random.nextFloat() * .4f
            val speed = 16f + random.nextFloat() * 22f
            spawnParticle(
                type = PARTICLE_SMOKE,
                x = 70f + random.nextFloat() * 8f - 4f,
                y = 74f + random.nextFloat() * 10f - 5f,
                vx = cos(angle) * speed,
                vy = sin(angle) * speed,
                life = 360f,
                size = 5.5f + random.nextFloat() * 4f,
                angle = angle,
            )
        }
    }

    private fun spawnParticle(
        type: Int,
        x: Float,
        y: Float,
        vx: Float,
        vy: Float,
        life: Float,
        size: Float,
        angle: Float,
    ) {
        if (particleCount >= MAX_PARTICLES) return
        val i = particleCount
        px[i] = x
        py[i] = y
        pvx[i] = vx
        pvy[i] = vy
        plife[i] = life
        pmaxLife[i] = life
        psize[i] = size
        pangle[i] = angle
        ptype[i] = type
        particleCount++
    }

    private fun clearParticles() {
        particleCount = 0
    }

    // ---- Rendering ----

    override fun onDraw(canvas: Canvas) {
        val s = min(width, height).toFloat()
        if (s <= 0f) return
        val currentUnit = s / DESIGN_SIZE
        unit = currentUnit

        canvas.save()
        canvas.translate((width - s) / 2f, (height - s) / 2f)
        canvas.scale(currentUnit, currentUnit)

        drawShadow(canvas)

        canvas.save()
        canvas.scale(breathScale, breathScale, 70f, GROUND_Y)
        applyStateTransform(canvas)
        if (poofActive && poofSwapped) {
            canvas.scale(poofScale, poofScale, 70f, 108f)
        }
        if (facingLeft) {
            canvas.scale(-1f, 1f, 70f, 70f)
        }
        rigRenderer.draw(
            canvas = canvas,
            character = currentCharacter,
            state = state,
            timeSec = timeSec,
            earSpring = earSpring,
            tailAngle = tailAngle,
            blink = blinkStartMs >= 0L,
        )
        canvas.restore()

        drawParticles(canvas)
        canvas.restore()
    }

    private fun drawShadow(canvas: Canvas) {
        shadowRect.set(40f, GROUND_Y - 2.5f, 100f, GROUND_Y + 4f)
        shadowPaint.alpha = if (state == PuppyState.DRAGGED) 26 else 34
        canvas.drawOval(shadowRect, shadowPaint)
    }

    private fun applyStateTransform(canvas: Canvas) {
        canvas.scale(currentCharacter.visualScale, currentCharacter.visualScale, 70f, GROUND_Y)
        when (state) {
            PuppyState.SLEEP -> {
                canvas.scale(1f, .84f, 70f, GROUND_Y)
                canvas.translate(0f, 6f)
            }
            PuppyState.EAT -> {
                // Whole chubby body bows toward the bowl; no separate head seam.
                val dip = (sin(timeSec * 6f - 1.57f) + 1f) * 1.4f
                canvas.rotate(7f, 70f, GROUND_Y)
                canvas.translate(0f, dip)
            }
            PuppyState.DRAGGED -> {
                canvas.translate(0f, (-5f + (dragVY * .12f).coerceIn(-4f, 4f)))
                canvas.rotate((-dragVX * .35f).coerceIn(-10f, 10f), 70f, 80f)
            }
            PuppyState.SIGNATURE -> {
                if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                    canvas.rotate(-6f, 70f, GROUND_Y)
                    canvas.translate(0f, 1.5f)
                } else {
                    canvas.translate(0f, -abs(sin(timeSec * 5f)) * 1.2f)
                }
            }
            PuppyState.DIZZY -> canvas.translate(sin(timeSec * 9f) * 2.2f, 0f)
            PuppyState.WALK -> canvas.rotate(sin(timeSec * 8f) * 1.8f, 70f, GROUND_Y)
            PuppyState.TALKING -> canvas.translate(0f, sin(timeSec * 18f) * .5f)
            else -> Unit
        }
    }

    private fun drawParticles(canvas: Canvas) {
        for (i in 0 until particleCount) {
            val lifeRatio = (plife[i] / pmaxLife[i]).coerceIn(0f, 1f)
            val alpha = (lifeRatio * 255f).toInt().coerceIn(0, 255)
            when (ptype[i]) {
                PARTICLE_HEART -> {
                    heartFill.color = 0xFFFF8FAB.toInt()
                    heartFill.alpha = alpha
                    canvas.save()
                    canvas.translate(px[i], py[i])
                    canvas.rotate(pangle[i])
                    canvas.scale(psize[i], psize[i])
                    canvas.drawPath(heartPath, heartFill)
                    canvas.restore()
                }
                PARTICLE_STAR -> {
                    starFill.color = currentCharacter.signatureColor.toInt()
                    starFill.alpha = alpha
                    canvas.save()
                    canvas.translate(px[i], py[i])
                    canvas.rotate(pangle[i])
                    canvas.scale(psize[i], psize[i])
                    canvas.drawPath(starPath, starFill)
                    canvas.restore()
                }
                PARTICLE_NOTE -> {
                    textPaint.color = 0xFFE58FA2.toInt()
                    textPaint.alpha = alpha
                    textPaint.textSize = 7f + psize[i] * 2f
                    canvas.drawText(NOTE_TEXT, px[i], py[i] + textPaint.textSize / 3f, textPaint)
                }
                PARTICLE_ZZZ -> {
                    textPaint.color = 0xFF6F6A66.toInt()
                    textPaint.alpha = alpha
                    textPaint.textSize = 7f + (1f - lifeRatio) * 5f
                    canvas.drawText(Z_TEXT, px[i], py[i] + textPaint.textSize / 3f, textPaint)
                }
                PARTICLE_SMOKE -> {
                    smokePaint.alpha = (lifeRatio * 150f).toInt().coerceIn(0, 255)
                    val radius = psize[i] * (1.7f - .7f * lifeRatio)
                    canvas.drawCircle(px[i], py[i], radius, smokePaint)
                }
            }
        }
    }

    // ---- Precomputed paths ----

    private fun buildCloud(
        path: Path,
        cx: Float,
        cy: Float,
        rx: Float,
        ry: Float,
        bumps: Int,
        amplitude: Float,
    ) {
        for (i in 0 until CLOUD_STEPS) {
            val angle = i.toFloat() / CLOUD_STEPS * TWO_PI
            val radius = 1f + amplitude * cos(bumps * angle)
            cloudXs[i] = cx + cos(angle) * rx * radius
            cloudYs[i] = cy + sin(angle) * ry * radius
        }
        path.reset()
        path.moveTo(
            (cloudXs[CLOUD_STEPS - 1] + cloudXs[0]) / 2f,
            (cloudYs[CLOUD_STEPS - 1] + cloudYs[0]) / 2f,
        )
        for (i in 0 until CLOUD_STEPS) {
            val next = (i + 1) % CLOUD_STEPS
            path.quadTo(
                cloudXs[i],
                cloudYs[i],
                (cloudXs[i] + cloudXs[next]) / 2f,
                (cloudYs[i] + cloudYs[next]) / 2f,
            )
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

    private fun buildStarPath(path: Path) {
        path.reset()
        path.moveTo(0f, -5.5f)
        path.quadTo(1.4f, -1.4f, 5.5f, 0f)
        path.quadTo(1.4f, 1.4f, 0f, 5.5f)
        path.quadTo(-1.4f, 1.4f, -5.5f, 0f)
        path.quadTo(-1.4f, -1.4f, 0f, -5.5f)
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
        const val DESIGN_SIZE = 140f
        const val GROUND_Y = 126f
        const val STROKE = 3.2f
        const val MAX_PARTICLES = 40
        const val CLOUD_STEPS = 96

        const val POOF_SWAP_MS = 180L
        const val POOF_TOTAL_MS = 360L

        const val PARTICLE_HEART = 0
        const val PARTICLE_STAR = 1
        const val PARTICLE_NOTE = 2
        const val PARTICLE_ZZZ = 3
        const val PARTICLE_SMOKE = 4

        const val NOTE_TEXT = "♪"
        const val Z_TEXT = "Z"

        val INK = 0xFF1E1E1E.toInt()
        val MALTESE_BODY = 0xFFFFFFFF.toInt()
        val GOLDEN_BODY = 0xFFDEB682.toInt()
        val BLUSH = 0x99FFB6C1.toInt()

        val LEG_OFFSETS = floatArrayOf(-17f, -5.5f, 5.5f, 17f)
        val TWO_PI = PI.toFloat() * 2f
    }
}
