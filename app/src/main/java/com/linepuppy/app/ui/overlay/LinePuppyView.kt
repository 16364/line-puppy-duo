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
import com.linepuppy.app.model.PuppyPalette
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
 * The animation driver for the two-breed Canvas pet.
 *
 * v1.3.2: the visual layer is now [PuppyBitmapRenderer], which draws the
 * user's original reference art as a transparent PNG with zero shape changes.
 * This class still owns ONLY the 9-state animation ticker, whole-body
 * transforms, particle pool and frame loop — none of that logic changed.
 * onDraw stays allocation-free: every Paint / Path / RectF and array is
 * preallocated.
 *
 * The View is 140dp square; the dog is drawn in a 140-unit design space with
 * its ground line at y=126. The top ~34 units are reserved for raised props,
 * Zzz, notes and hearts so WindowManager never clips them.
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

    private var collapsedMode = false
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
    // Artwork comes straight from the original reference PNGs (cut out to
    // transparent); the animation ticker below is unchanged.
    private val rigRenderer = PuppyBitmapRenderer(context)

    private val random = Random.Default
    private val overshoot = OvershootInterpolator()

    // ---- Paints (all reused; no allocations in onDraw) ----
    private val heartFill = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22000000
        style = Paint.Style.FILL
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
    }

    // ---- Reused geometry ----
    private val heartPath = Path()
    private val starPath = Path()
    private val shadowRect = RectF()
    private val starPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }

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
        buildHeartPath(heartPath)
        buildStarPath(starPath)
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
        // Each breed keeps its signature bias; v1.5.0 adds extra reactions so
        // repeated taps do not look identical.
        val signatureBias = if (currentCharacter == PuppyCharacter.MALTESE) 45 else 55
        if (roll < signatureBias) {
            playSignature()
            return
        }
        val extra = if (currentCharacter == PuppyCharacter.MALTESE) {
            listOf(PuppyState.HAPPY, PuppyState.WAVE, PuppyState.JUMP, PuppyState.LAUGH, PuppyState.SPIN)
        } else {
            listOf(PuppyState.HAPPY, PuppyState.JUMP, PuppyState.LAUGH, PuppyState.WAVE, PuppyState.SPIN)
        }
        playState(extra[random.nextInt(extra.size)])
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

    override fun setCollapsed(collapsed: Boolean) {
        // WindowManager shrinks the view, so the 140-unit design space scales
        // the whole cutout down automatically. Suppress particles in tab mode.
        collapsedMode = collapsed
        if (collapsed) clearParticles()
        invalidate()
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

        // v1.5.2: amplify every motion so the cutout reads as livelier.
        val breathPeriod = if (state == PuppyState.SLEEP) 5.4f else 3.4f
        val breathAmp = if (state == PuppyState.IDLE || state == PuppyState.SLEEP) .05f else .026f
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

        // Both breeds now have independent hanging ears, so both swing.
        val earTarget = when (state) {
            PuppyState.WALK -> sin(timeSec * 8f) * 13f
            PuppyState.HAPPY -> sin(timeSec * 14f) * 22f
            PuppyState.SIGNATURE -> if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                sin(timeSec * 12f) * 24f
            } else {
                sin(timeSec * 10f) * 13f
            }
            PuppyState.DRAGGED -> (-dragVX * 1.2f).coerceIn(-24f, 24f)
            PuppyState.TALKING -> sin(timeSec * 20f) * 7f
            PuppyState.SLEEP -> 0f
            PuppyState.JUMP -> sin(timeSec * 10f) * 15f
            PuppyState.SPIN -> sin(timeSec * 16f) * 22f
            PuppyState.WAVE -> sin(timeSec * 11f) * 24f
            PuppyState.LAUGH -> sin(timeSec * 15f) * 19f
            else -> sin(timeSec * 2.2f) * 4f
        }
        earSpring += (earTarget - earSpring) * (dtSec * 10f).coerceIn(0f, 1f)

        // A small ball tail swings less than the old long tails did.
        tailAngle = when (state) {
            PuppyState.HAPPY -> sin(timeSec * 16f) * 28f
            PuppyState.SIGNATURE -> sin(timeSec * 12f) * 24f
            PuppyState.WALK -> sin(timeSec * 8f) * 13f
            PuppyState.DRAGGED -> sin(timeSec * 6f) * 10f
            PuppyState.JUMP -> sin(timeSec * 10f) * 16f
            PuppyState.SPIN -> sin(timeSec * 16f) * 26f
            PuppyState.WAVE -> sin(timeSec * 11f) * 16f
            PuppyState.LAUGH -> sin(timeSec * 15f) * 28f
            else -> sin(timeSec * 2.2f) * 7f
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
        PuppyState.JUMP -> 1500L
        PuppyState.SPIN -> 2200L
        PuppyState.WAVE -> 2400L
        PuppyState.LAUGH -> 2600L
    }

    // ---- Particle simulation ----

    private fun spawnParticlesIfNeeded(now: Long) {
        if (poofActive || collapsedMode) return
        val interval = when (state) {
            PuppyState.HAPPY -> 140L
            // Both signatures now emit floating petals/hearts tinted to the
            // character's prop colour instead of the old generic star.
            PuppyState.SIGNATURE -> 120L
            PuppyState.EAT -> 420L
            PuppyState.SLEEP -> 520L
            PuppyState.JUMP -> 150L
            PuppyState.SPIN -> 120L
            PuppyState.WAVE -> 200L
            PuppyState.LAUGH -> 130L
            else -> 0L
        }
        if (interval == 0L || now - lastParticleMs < interval) return
        lastParticleMs = now
        when {
            state == PuppyState.HAPPY -> spawnHeart()
            state == PuppyState.SIGNATURE -> spawnHeart()
            state == PuppyState.EAT -> spawnNote()
            state == PuppyState.SLEEP -> spawnZzz()
            state == PuppyState.JUMP -> spawnSpark()
            state == PuppyState.SPIN -> spawnSpark()
            state == PuppyState.WAVE -> spawnHeart()
            state == PuppyState.LAUGH -> spawnHeart()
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

    /** v1.5.0: twinkling four-point star for JUMP / SPIN. */
    private fun spawnSpark() {
        spawnParticle(
            type = PARTICLE_STAR,
            x = 70f + random.nextInt(-26, 27).toFloat(),
            y = 40f + random.nextInt(-6, 7).toFloat(),
            vx = random.nextFloat() * 12f - 6f,
            vy = -14f - random.nextFloat() * 14f,
            life = 700f + random.nextFloat() * 350f,
            size = .7f + random.nextFloat() * .7f,
            angle = random.nextFloat() * 60f - 30f,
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

    /**
     * Whole-body transforms. The v1.2 figure is one continuous soft-vinyl
     * shell, so leg motion is expressed as a small bob/tilt instead of
     * moving individual leg capsules (which used to create a belly seam).
     */
    private fun applyStateTransform(canvas: Canvas) {
        canvas.scale(currentCharacter.visualScale, currentCharacter.visualScale, 70f, GROUND_Y)
        when (state) {
            PuppyState.SLEEP -> {
                canvas.scale(1f, .78f, 70f, GROUND_Y)
                canvas.translate(0f, 8f)
            }
            PuppyState.EAT -> {
                val dip = (sin(timeSec * 6f - 1.57f) + 1f) * 2.4f
                canvas.rotate(11f, 70f, GROUND_Y)
                canvas.translate(0f, dip)
            }
            PuppyState.DRAGGED -> {
                canvas.translate(0f, (-7f + (dragVY * .18f).coerceIn(-6f, 6f)))
                canvas.rotate((-dragVX * .55f).coerceIn(-16f, 16f), 70f, 80f)
            }
            PuppyState.SIGNATURE -> {
                if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                    canvas.rotate(-10f, 70f, GROUND_Y)
                    canvas.translate(0f, 2.5f)
                } else {
                    canvas.translate(0f, -abs(sin(timeSec * 5f)) * 2.6f)
                }
            }
            PuppyState.DIZZY -> canvas.translate(sin(timeSec * 9f) * 4.5f, 0f)
            PuppyState.WALK -> {
                canvas.rotate(sin(timeSec * 8f) * 3.5f, 70f, GROUND_Y)
                canvas.translate(0f, -abs(sin(timeSec * 8f)) * 3f)
            }
            PuppyState.TALKING -> canvas.translate(0f, sin(timeSec * 18f) * 1.3f)
            // v1.5.2: amplified whole-body transforms for the four extra states.
            PuppyState.JUMP -> {
                val hop = abs(sin(timeSec * 9f))
                canvas.translate(0f, -hop * 26f)
                canvas.rotate(sin(timeSec * 9f) * 6f, 70f, GROUND_Y)
            }
            PuppyState.SPIN -> {
                val turn = cos(timeSec * 10f)
                canvas.scale(turn, 1f, 70f, 80f)
                canvas.translate(0f, -abs(sin(timeSec * 10f)) * 5f)
            }
            PuppyState.WAVE -> canvas.rotate(sin(timeSec * 11f) * 13f, 70f, GROUND_Y)
            PuppyState.LAUGH -> {
                val bounce = abs(sin(timeSec * 13f))
                canvas.scale(1f + bounce * .10f, 1f - bounce * .08f, 70f, GROUND_Y)
                canvas.translate(0f, -bounce * 3.5f)
            }
            else -> Unit
        }
    }

    private fun drawParticles(canvas: Canvas) {
        for (i in 0 until particleCount) {
            val lifeRatio = (plife[i] / pmaxLife[i]).coerceIn(0f, 1f)
            val alpha = (lifeRatio * 255f).toInt().coerceIn(0, 255)
            when (ptype[i]) {
                PARTICLE_HEART -> {
                    heartFill.color = if (currentCharacter == PuppyCharacter.MALTESE) {
                        PuppyPalette.HEART
                    } else {
                        PuppyPalette.ROSE
                    }
                    heartFill.alpha = alpha
                    canvas.save()
                    canvas.translate(px[i], py[i])
                    canvas.rotate(pangle[i])
                    canvas.scale(psize[i], psize[i])
                    canvas.drawPath(heartPath, heartFill)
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
                PARTICLE_STAR -> {
                    starPaint.color = if (currentCharacter == PuppyCharacter.MALTESE) {
                        0xFFF2D65C.toInt()
                    } else {
                        0xFFF4A9AE.toInt()
                    }
                    starPaint.alpha = alpha
                    canvas.save()
                    canvas.translate(px[i], py[i])
                    canvas.rotate(pangle[i] + timeSec * 120f)
                    canvas.scale(psize[i], psize[i])
                    canvas.drawPath(starPath, starPaint)
                    canvas.restore()
                }
            }
        }
    }

    // ---- Precomputed paths ----

    private fun buildHeartPath(path: Path) {
        path.reset()
        path.moveTo(0f, 3.8f)
        path.cubicTo(-5.6f, -1.8f, -6.4f, -5.4f, -3.2f, -5.4f)
        path.cubicTo(-1.2f, -5.4f, 0f, -3.6f, 0f, -2.4f)
        path.cubicTo(0f, -3.6f, 1.2f, -5.4f, 3.2f, -5.4f)
        path.cubicTo(6.4f, -5.4f, 5.6f, -1.8f, 0f, 3.8f)
        path.close()
    }

    /** Four-point twinkle used by the new jump / spin reactions. */
    private fun buildStarPath(path: Path) {
        path.reset()
        path.moveTo(0f, -5f)
        path.quadTo(.9f, -.9f, 5f, 0f)
        path.quadTo(.9f, .9f, 0f, 5f)
        path.quadTo(-.9f, .9f, -5f, 0f)
        path.quadTo(-.9f, -.9f, 0f, -5f)
        path.close()
    }

    private companion object {
        const val DESIGN_SIZE = 140f
        const val GROUND_Y = 126f
        const val MAX_PARTICLES = 40

        const val POOF_SWAP_MS = 180L
        const val POOF_TOTAL_MS = 360L

        const val PARTICLE_HEART = 0
        const val PARTICLE_NOTE = 1
        const val PARTICLE_ZZZ = 2
        const val PARTICLE_SMOKE = 3
        const val PARTICLE_STAR = 4

        const val NOTE_TEXT = "♪"
        const val Z_TEXT = "Z"

        val TWO_PI = PI.toFloat() * 2f
    }
}
