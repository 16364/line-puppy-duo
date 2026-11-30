# 第二阶段完整代码（无省略）

版本：0.3.0-phase2 / versionCode 4


## 1. model/PuppyCharacter.kt

```kotlin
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
    val bodyColor: Long,
    val signatureColor: Long,
    val visualScale: Float,
) {
    MALTESE(
        labelRes = R.string.character_maltese,
        taglineRes = R.string.character_maltese_tagline,
        bodyColor = 0xFFFFFFFF,
        signatureColor = 0xFFFF8FAB,
        visualScale = 1.0f,
    ),
    GOLDEN_RETRIEVER(
        labelRes = R.string.character_golden_retriever,
        taglineRes = R.string.character_golden_retriever_tagline,
        bodyColor = 0xFFDEB682,
        signatureColor = 0xFFFFD166,
        visualScale = 1.06f,
    );

    fun other(): PuppyCharacter = if (this == MALTESE) GOLDEN_RETRIEVER else MALTESE

    companion object {
        fun fromStored(value: String?): PuppyCharacter =
            PuppyCharacter.entries.firstOrNull { it.name == value } ?: MALTESE
    }
}
```


## 2. model/PuppyState.kt

```kotlin
package com.linepuppy.app.model

/**
 * The nine animation states. State transitions are owned by LinePuppyView,
 * while user/autonomous triggers come from PetOverlayService.
 */
enum class PuppyState {
    IDLE,
    WALK,
    HAPPY,
    EAT,
    SLEEP,
    DRAGGED,
    TALKING,
    DIZZY,
    SIGNATURE,
}
```


## 3. ui/overlay/LinePuppyView.kt

```kotlin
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
    private val browStroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = 2.1f
        strokeCap = Paint.Cap.ROUND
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
    private val collarOutline = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = 6.2f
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
    private val malteseHeadPath = Path()
    private val malteseBodyPath = Path()
    private val malteseTailPath = Path()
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
        buildCloud(malteseHeadPath, 70f, 59f, 28.5f, 24.5f, bumps = 10, amplitude = .045f)
        buildCloud(malteseBodyPath, 70f, 100f, 26.5f, 22.5f, bumps = 9, amplitude = .040f)
        buildCloud(malteseTailPath, 97f, 96f, 8.5f, 7.5f, bumps = 7, amplitude = .10f)

        goldenHeadRect.set(41f, 33f, 99f, 85f)
        goldenBodyRect.set(41f, 78f, 99f, 124f)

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
        drawDog(canvas)
        drawProps(canvas)
        canvas.restore()

        drawParticles(canvas)
        canvas.restore()
    }

    private fun drawShadow(canvas: Canvas) {
        shadowRect.set(42f, GROUND_Y - 2.5f, 98f, GROUND_Y + 4f)
        shadowPaint.alpha = if (state == PuppyState.DRAGGED) 26 else 34
        canvas.drawOval(shadowRect, shadowPaint)
    }

    private fun applyStateTransform(canvas: Canvas) {
        canvas.scale(currentCharacter.visualScale, currentCharacter.visualScale, 70f, GROUND_Y)
        when (state) {
            PuppyState.SLEEP -> {
                canvas.scale(1f, .86f, 70f, GROUND_Y)
                canvas.translate(0f, 5f)
            }
            PuppyState.DRAGGED -> {
                canvas.translate(0f, (-5f + (dragVY * .12f).coerceIn(-4f, 4f)))
                canvas.rotate((-dragVX * .35f).coerceIn(-10f, 10f), 70f, 80f)
            }
            PuppyState.SIGNATURE -> {
                if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                    canvas.rotate(-5f, 70f, GROUND_Y)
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

    private fun drawDog(canvas: Canvas) {
        // The raised arms and heart sit behind the head: the head hides the
        // arm roots, leaving a clean "hands above head" silhouette.
        if (state == PuppyState.SIGNATURE && currentCharacter == PuppyCharacter.MALTESE) {
            drawHeartArms(canvas)
        }
        drawTail(canvas)
        drawLegs(canvas)
        drawBody(canvas)
        drawHeadGroup(canvas)
    }

    private fun drawBody(canvas: Canvas) {
        val fill = if (currentCharacter == PuppyCharacter.MALTESE) whiteFill else goldenFill
        fill.color = currentCharacter.bodyColor.toInt()
        if (currentCharacter == PuppyCharacter.MALTESE) {
            canvas.drawPath(malteseBodyPath, fill)
            canvas.drawPath(malteseBodyPath, ink)
        } else {
            canvas.drawOval(goldenBodyRect, fill)
            canvas.drawOval(goldenBodyRect, ink)
        }
    }

    private fun drawHeadGroup(canvas: Canvas) {
        canvas.save()
        when (state) {
            PuppyState.EAT -> {
                val dip = (sin(timeSec * 6f - 1.57f) + 1f) * 4.5f
                canvas.translate(0f, dip)
                canvas.rotate(8f, 70f, 60f)
            }
            PuppyState.SLEEP -> canvas.translate(0f, 7f)
            PuppyState.TALKING -> canvas.translate(0f, sin(timeSec * 18f) * .6f)
            PuppyState.DIZZY -> canvas.translate(sin(timeSec * 9f) * 2f, 0f)
            PuppyState.SIGNATURE -> if (currentCharacter == PuppyCharacter.MALTESE) {
                canvas.translate(0f, -1.5f)
            }
            else -> Unit
        }
        drawEars(canvas)
        drawHead(canvas)
        drawFace(canvas)
        if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
            drawCollar(canvas)
        }
        canvas.restore()
    }

    private fun drawHead(canvas: Canvas) {
        val fill = if (currentCharacter == PuppyCharacter.MALTESE) whiteFill else goldenFill
        fill.color = currentCharacter.bodyColor.toInt()
        if (currentCharacter == PuppyCharacter.MALTESE) {
            canvas.drawPath(malteseHeadPath, fill)
            canvas.drawPath(malteseHeadPath, ink)
        } else {
            canvas.drawOval(goldenHeadRect, fill)
            canvas.drawOval(goldenHeadRect, ink)
        }
    }

    private fun drawEars(canvas: Canvas) {
        if (currentCharacter == PuppyCharacter.MALTESE) {
            drawEar(canvas, 44f, 48f, 7f, 12f, -(22f + earSpring * .35f))
            drawEar(canvas, 96f, 48f, 7f, 12f, 22f + earSpring * .35f)
        } else {
            drawEar(canvas, 42f, 70f, 8.5f, 23f, 8f + earSpring)
            drawEar(canvas, 98f, 70f, 8.5f, 23f, -8f - earSpring)
        }
    }

    private fun drawEar(canvas: Canvas, cx: Float, cy: Float, rx: Float, ry: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, cx, cy)
        earRect.set(cx - rx, cy - ry, cx + rx, cy + ry)
        val fill = if (currentCharacter == PuppyCharacter.MALTESE) whiteFill else goldenFill
        fill.color = currentCharacter.bodyColor.toInt()
        canvas.drawOval(earRect, fill)
        canvas.drawOval(earRect, ink)
        canvas.restore()
    }

    private fun drawFace(canvas: Canvas) {
        drawEyes(canvas)
        if (currentCharacter == PuppyCharacter.MALTESE) {
            drawBrows(canvas)
        }
        noseRect.set(67.5f, 61f, 72.5f, 65f)
        canvas.drawOval(noseRect, eyeFill)
        drawMouth(canvas)
        blushFill.color = BLUSH
        blushRect.set(48f, 62f, 56f, 66f)
        canvas.drawOval(blushRect, blushFill)
        blushRect.set(84f, 62f, 92f, 66f)
        canvas.drawOval(blushRect, blushFill)
    }

    private fun drawEyes(canvas: Canvas) {
        when {
            state == PuppyState.DIZZY -> {
                drawSpiralEye(canvas, 60f, 55f)
                drawSpiralEye(canvas, 80f, 55f)
            }
            state == PuppyState.SLEEP -> {
                canvas.drawLine(55f, 55f, 65f, 55f, eyeStroke)
                canvas.drawLine(75f, 55f, 85f, 55f, eyeStroke)
            }
            state == PuppyState.HAPPY || state == PuppyState.SIGNATURE -> {
                drawHappyEye(canvas, 60f, 55f)
                drawHappyEye(canvas, 80f, 55f)
            }
            state == PuppyState.DRAGGED -> {
                canvas.drawCircle(60f, 55f, 3.3f, eyeFill)
                canvas.drawCircle(80f, 55f, 3.3f, eyeFill)
            }
            blinkStartMs >= 0L -> {
                canvas.drawLine(56f, 55f, 64f, 55f, eyeStroke)
                canvas.drawLine(76f, 55f, 84f, 55f, eyeStroke)
            }
            else -> {
                canvas.drawCircle(60f, 55f, 2.6f, eyeFill)
                canvas.drawCircle(80f, 55f, 2.6f, eyeFill)
            }
        }
    }

    private fun drawHappyEye(canvas: Canvas, cx: Float, cy: Float) {
        eyeRect.set(cx - 5f, cy - 3f, cx + 5f, cy + 4f)
        canvas.drawArc(eyeRect, 200f, 140f, false, eyeStroke)
    }

    private fun drawSpiralEye(canvas: Canvas, cx: Float, cy: Float) {
        canvas.save()
        canvas.translate(cx, cy)
        canvas.rotate(timeSec * 260f)
        canvas.drawPath(spiralPath, thinInk)
        canvas.restore()
    }

    private fun drawBrows(canvas: Canvas) {
        val leftAngle: Float
        val rightAngle: Float
        when (state) {
            PuppyState.DRAGGED -> {
                leftAngle = -12f
                rightAngle = 12f
            }
            PuppyState.SIGNATURE -> {
                leftAngle = 8f
                rightAngle = -8f
            }
            PuppyState.HAPPY -> {
                leftAngle = 4f
                rightAngle = -4f
            }
            else -> {
                leftAngle = 0f
                rightAngle = 0f
            }
        }
        val lift = if (state == PuppyState.HAPPY || state == PuppyState.SIGNATURE) -1.5f else 0f
        drawBrow(canvas, 56f, 45f + lift, leftAngle)
        drawBrow(canvas, 84f, 45f + lift, rightAngle)
    }

    private fun drawBrow(canvas: Canvas, cx: Float, cy: Float, angle: Float) {
        canvas.save()
        canvas.rotate(angle, cx, cy)
        canvas.drawLine(cx - 3.2f, cy, cx + 3.2f, cy, browStroke)
        canvas.restore()
    }

    private fun drawMouth(canvas: Canvas) {
        when (state) {
            PuppyState.TALKING -> {
                val open = 1.2f + 3.2f * ((sin(timeSec * 12f) + 1f) * .5f)
                mouthRect.set(66f, 66f, 74f, 66f + open)
                canvas.drawOval(mouthRect, eyeFill)
                tempRect.set(67.5f, 66f + open * .42f, 72.5f, 66f + open)
                canvas.drawOval(tempRect, tongueFill)
            }
            PuppyState.SLEEP -> canvas.drawLine(66f, 68f, 74f, 68f, browStroke)
            PuppyState.SIGNATURE -> {
                mouthRect.set(63f, 63f, 77f, 71f)
                canvas.drawArc(mouthRect, 20f, 140f, false, eyeStroke)
                if (currentCharacter == PuppyCharacter.GOLDEN_RETRIEVER) {
                    tempRect.set(67f, 68f, 73f, 72f)
                    canvas.drawOval(tempRect, tongueFill)
                }
            }
            else -> {
                mouthRect.set(64f, 63f, 76f, 70f)
                canvas.drawArc(mouthRect, 20f, 140f, false, eyeStroke)
            }
        }
    }

    private fun drawCollar(canvas: Canvas) {
        collarRect.set(54f, 78f, 86f, 94f)
        canvas.drawArc(collarRect, 25f, 130f, false, collarOutline)
        canvas.drawArc(collarRect, 25f, 130f, false, collarFill)
        tagRect.set(67f, 86f, 73f, 92f)
        canvas.drawOval(tagRect, tagFill)
        canvas.drawOval(tagRect, thinInk)
    }

    private fun drawTail(canvas: Canvas) {
        if (currentCharacter == PuppyCharacter.MALTESE) {
            canvas.save()
            canvas.rotate(tailAngle, 91f, 100f)
            whiteFill.color = MALTESE_BODY
            canvas.drawPath(malteseTailPath, whiteFill)
            canvas.drawPath(malteseTailPath, ink)
            canvas.restore()
        } else {
            canvas.save()
            canvas.rotate(-20f + tailAngle, 91f, 100f)
            tempRect.set(90f, 92f, 106f, 104f)
            goldenFill.color = GOLDEN_BODY
            canvas.drawOval(tempRect, goldenFill)
            canvas.drawOval(tempRect, ink)
            canvas.restore()
        }
    }

    private fun drawLegs(canvas: Canvas) {
        for (i in 0 until 4) {
            val x = 70f + LEG_OFFSETS[i]
            var footX = x
            var bottom = GROUND_Y
            when (state) {
                PuppyState.WALK -> {
                    val phase = sin(timeSec * 8f + if (i % 2 == 0) 0f else PI.toFloat())
                    if (phase > 0f) bottom -= phase * 3.5f
                    footX += phase * 1.5f
                }
                PuppyState.DRAGGED -> {
                    bottom = 132f + sin(timeSec * 10f + i) * 2.5f
                    footX += if (x < 70f) -2.5f else 2.5f
                }
                PuppyState.SLEEP -> bottom = 124f
                else -> Unit
            }
            canvas.drawLine(x, 108f, footX, bottom, ink)
        }
    }

    private fun drawProps(canvas: Canvas) {
        if (state != PuppyState.EAT) return
        bowlRect.set(54f, 118f, 86f, 127f)
        bowlFill.color = 0xFFF3EFE4.toInt()
        canvas.drawOval(bowlRect, bowlFill)
        canvas.drawOval(bowlRect, ink)
        foodRect.set(59f, 116f, 81f, 121f)
        foodFill.color = 0xFFD9A441.toInt()
        canvas.drawOval(foodRect, foodFill)

        // A small bone lies beside the bowl.
        canvas.save()
        canvas.translate(94f, 120f)
        canvas.rotate(-18f)
        boneRect.set(-6f, -2.2f, 6f, 2.2f)
        canvas.drawRoundRect(boneRect, 2.2f, 2.2f, whiteFill)
        canvas.drawRoundRect(boneRect, 2.2f, 2.2f, ink)
        canvas.drawCircle(-6f, -2f, 2.2f, whiteFill)
        canvas.drawCircle(-6f, -2f, 2.2f, ink)
        canvas.drawCircle(-6f, 2f, 2.2f, whiteFill)
        canvas.drawCircle(-6f, 2f, 2.2f, ink)
        canvas.drawCircle(6f, -2f, 2.2f, whiteFill)
        canvas.drawCircle(6f, -2f, 2.2f, ink)
        canvas.drawCircle(6f, 2f, 2.2f, whiteFill)
        canvas.drawCircle(6f, 2f, 2.2f, ink)
        canvas.restore()
    }

    private fun drawHeartArms(canvas: Canvas) {
        canvas.save()
        canvas.drawPath(armLeftPath, armOutline)
        canvas.drawPath(armRightPath, armOutline)
        whiteStroke.strokeWidth = 2.2f
        canvas.drawPath(armLeftPath, whiteStroke)
        canvas.drawPath(armRightPath, whiteStroke)

        canvas.drawCircle(66f, 27f, 3.2f, whiteFill)
        canvas.drawCircle(66f, 27f, 3.2f, ink)
        canvas.drawCircle(74f, 27f, 3.2f, whiteFill)
        canvas.drawCircle(74f, 27f, 3.2f, ink)

        canvas.save()
        canvas.translate(70f, 21f)
        canvas.scale(1.35f, 1.35f)
        heartFill.color = currentCharacter.signatureColor.toInt()
        heartFill.alpha = 255
        canvas.drawPath(heartPath, heartFill)
        thinInk.strokeWidth = 1.4f
        canvas.drawPath(heartPath, thinInk)
        thinInk.strokeWidth = 1.8f
        canvas.restore()
        canvas.restore()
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

        val LEG_OFFSETS = floatArrayOf(-18f, -6f, 6f, 18f)
        val TWO_PI = PI.toFloat() * 2f
    }
}
```


## 4. service/AutonomousBehaviorScheduler.kt

```kotlin
package com.linepuppy.app.service

import com.linepuppy.app.model.PuppyState
import java.time.LocalTime
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * Coroutine-based idle behavior scheduler.
 *
 * It never owns the view: the service passes predicates and a state consumer,
 * so the scheduler is easy to test and its lifetime is tied to the service
 * scope. The optional bubble callback is the hand-off point for Phase 3.
 */
class AutonomousBehaviorScheduler(
    private val scope: CoroutineScope,
    private val isUserIdle: () -> Boolean,
    private val canAutoChange: () -> Boolean,
    private val onStateSelected: (PuppyState) -> Unit,
    private val batteryLevelProvider: () -> Int,
) {
    var onAutonomousBubbleEvent: ((eventType: String) -> Unit)? = null

    private val random = Random.Default
    private var job: Job? = null
    private var lowBatteryNotified = false

    fun start() {
        if (job?.isActive == true) return
        job = scope.launch {
            while (isActive) {
                delay(random.nextInt(MIN_INTERVAL_MS, MAX_INTERVAL_MS + 1).toLong())
                if (!isUserIdle() || !canAutoChange()) continue

                onStateSelected(chooseState(LocalTime.now().hour, random.nextInt(100)))

                val battery = batteryLevelProvider()
                if (battery in 0 until LOW_BATTERY_THRESHOLD && !lowBatteryNotified) {
                    lowBatteryNotified = true
                    onAutonomousBubbleEvent?.invoke(EVENT_LOW_BATTERY)
                } else if (battery > LOW_BATTERY_THRESHOLD) {
                    lowBatteryNotified = false
                }
            }
        }
    }

    fun stop() {
        job?.cancel()
        job = null
    }

    /**
     * Pure decision function: 70% sleep at night, otherwise a gentle mix.
     * [roll] is 0..99, making the weights testable without waiting.
     */
    fun chooseState(hour: Int, roll: Int): PuppyState {
        val night = hour >= NIGHT_START_HOUR || hour < NIGHT_END_HOUR
        return if (night) {
            when {
                roll < 70 -> PuppyState.SLEEP
                roll < 90 -> PuppyState.IDLE
                else -> PuppyState.WALK
            }
        } else {
            when {
                roll < 40 -> PuppyState.IDLE
                roll < 80 -> PuppyState.WALK
                else -> PuppyState.SLEEP
            }
        }
    }

    companion object {
        const val EVENT_LOW_BATTERY = "LOW_BATTERY"
        const val LOW_BATTERY_THRESHOLD = 20
        private const val NIGHT_START_HOUR = 23
        private const val NIGHT_END_HOUR = 6
        private const val MIN_INTERVAL_MS = 8_000
        private const val MAX_INTERVAL_MS = 15_000
    }
}
```


## 5. service/PetOverlayService.kt

```kotlin
package com.linepuppy.app.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.BatteryManager
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.Toast
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.linepuppy.app.MainActivity
import com.linepuppy.app.R
import com.linepuppy.app.data.PetPreferences
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import com.linepuppy.app.overlay.OverlayGeometry
import com.linepuppy.app.overlay.OverlayPermission
import com.linepuppy.app.overlay.PetOverlayRuntime
import com.linepuppy.app.overlay.PetTouchController
import com.linepuppy.app.service.AutonomousBehaviorScheduler.Companion.EVENT_LOW_BATTERY
import com.linepuppy.app.ui.overlay.LinePuppyView
import kotlin.math.roundToInt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Foreground overlay host. WindowManager/lifecycle lives here; all drawing is
 * delegated to LinePuppyView, and all idle decisions to the scheduler.
 */
class PetOverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private var petView: View? = null
    private var petVisual: LinePuppyView? = null
    private var windowParams: WindowManager.LayoutParams? = null
    private var touchController: PetTouchController? = null
    private var scheduler: AutonomousBehaviorScheduler? = null
    private var walkJob: Job? = null
    private var isAdded = false
    private var foregroundReady = false
    private var characterRequestVersion = 0
    private var currentCharacter = PuppyCharacter.MALTESE

    private var lastInteractionMs = 0L
    private var deferredCharacter: PuppyCharacter? = null
    private var walkDirection = 1
    private var lastDragX = 0
    private var lastDragY = 0

    private val tapTimes = LongArray(6)
    private var tapCursor = 0

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createNotificationChannel()

        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                startForeground(
                    NOTIFICATION_ID,
                    buildNotification(),
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
                )
            } else {
                startForeground(NOTIFICATION_ID, buildNotification())
            }
            foregroundReady = true
        } catch (_: IllegalStateException) {
            stopSelf()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!foregroundReady) return START_NOT_STICKY
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!OverlayPermission.isGranted(this)) {
            stopSelf()
            return START_NOT_STICKY
        }

        val requested = intent
            ?.getStringExtra(EXTRA_CHARACTER)
            ?.let { PuppyCharacter.fromStored(it) }

        if (requested != null) {
            lastInteractionMs = SystemClock.uptimeMillis()
            characterRequestVersion++
            if (isAdded) {
                applyCharacter(requested)
            } else {
                addPetWindow(requested)
            }
        } else if (!isAdded) {
            val version = characterRequestVersion
            serviceScope.launch {
                val saved = withContext(Dispatchers.IO) {
                    PetPreferences(this@PetOverlayService).settings.first().character
                }
                if (version != characterRequestVersion) return@launch
                if (!isAdded) addPetWindow(saved) else applyCharacter(saved)
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        scheduler?.stop()
        scheduler = null
        walkJob?.cancel()
        walkJob = null
        serviceScope.cancel()

        val view = petView
        if (view != null && isAdded) {
            try {
                windowManager.removeViewImmediate(view)
            } catch (_: IllegalArgumentException) {
                // Already detached.
            }
        }
        touchController?.release()
        petVisual?.release()
        touchController = null
        petVisual = null
        petView = null
        windowParams = null
        isAdded = false
        PetOverlayRuntime.markRunning(false)
        super.onDestroy()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).roundToInt()

    private fun addPetWindow(character: PuppyCharacter) {
        if (isAdded || !OverlayPermission.isGranted(this)) return

        currentCharacter = character
        val sizePx = dp(PET_SIZE_DP)
        val view = LinePuppyView(this, character)
        val params = WindowManager.LayoutParams(
            sizePx,
            sizePx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = dp(24)
            y = dp(160)
            title = "LinePuppyOverlay"
        }

        view.onStateChanged = { newState ->
            if (newState == PuppyState.WALK) startWalking() else stopWalking()
            if (newState == PuppyState.SIGNATURE) {
                deferredCharacter?.let { next ->
                    deferredCharacter = null
                    applyCharacter(next)
                }
            }
        }

        val controller = PetTouchController(
            context = this,
            params = params,
            callbacks = object : PetTouchController.Callbacks {
                override fun onTap(view: View) {
                    petVisual?.let(::handleTap)
                }

                override fun onLongPress(view: View) = handleLongPress()

                override fun onDragStart() = handleDragStart(view, params)

                override fun onDragMove() = handleDragMove(view, params)

                override fun onDragEnd() = handleDragEnd(view)
            },
        )
        controller.attach(view)
        touchController = controller

        try {
            windowManager.addView(view, params)
            petView = view
            petVisual = view
            windowParams = params
            isAdded = true
            lastInteractionMs = SystemClock.uptimeMillis()
            PetOverlayRuntime.markRunning(true)
            startScheduler(view)
        } catch (_: WindowManager.BadTokenException) {
            view.release()
            stopSelf()
        } catch (_: SecurityException) {
            view.release()
            stopSelf()
        }
    }

    private fun handleTap(view: LinePuppyView) {
        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        if (view.isSwitching) return
        // Once the fifth rapid tap lands, keep the 3-second dizzy loop intact;
        // further taps must not immediately overwrite it with HAPPY/SIGNATURE.
        if (view.currentState == PuppyState.DIZZY) return
        if (registerRapidTap()) {
            resetRapidTaps()
            view.playState(PuppyState.DIZZY, 3000L)
        } else {
            view.playTapReaction()
        }
    }

    private fun handleLongPress() {
        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        val view = petVisual ?: return
        if (view.isSwitching) return
        val next = currentCharacter.other()
        currentCharacter = next
        view.switchCharacter(next)
    }

    private fun handleDragStart(view: LinePuppyView, params: WindowManager.LayoutParams) {
        lastInteractionMs = SystemClock.uptimeMillis()
        stopWalking()
        lastDragX = params.x
        lastDragY = params.y
        view.clearDrag()
        view.playState(PuppyState.DRAGGED, 0L)
    }

    private fun handleDragMove(view: LinePuppyView, params: WindowManager.LayoutParams) {
        val dx = params.x - lastDragX
        val dy = params.y - lastDragY
        lastDragX = params.x
        lastDragY = params.y
        view.setDragVector(dx.toFloat(), dy.toFloat())
        safelyUpdateWindow()
    }

    private fun handleDragEnd(view: LinePuppyView) {
        lastInteractionMs = SystemClock.uptimeMillis()
        view.clearDrag()
        view.playState(PuppyState.IDLE, 0L)
        snapToNearestEdge()
    }

    private fun registerRapidTap(): Boolean {
        val now = SystemClock.uptimeMillis()
        tapTimes[tapCursor % tapTimes.size] = now
        tapCursor++
        var count = 0
        for (tapTime in tapTimes) {
            if (tapTime > 0L && now - tapTime <= RAPID_TAP_WINDOW_MS) count++
        }
        return count >= RAPID_TAP_COUNT
    }

    private fun resetRapidTaps() {
        tapTimes.fill(0L)
        tapCursor = 0
    }

    private fun startScheduler(view: LinePuppyView) {
        scheduler?.stop()
        val newScheduler = AutonomousBehaviorScheduler(
            scope = serviceScope,
            isUserIdle = {
                SystemClock.uptimeMillis() - lastInteractionMs >= IDLE_THRESHOLD_MS
            },
            canAutoChange = {
                view.currentState != PuppyState.DRAGGED &&
                    view.currentState != PuppyState.TALKING &&
                    !view.isSwitching
            },
            onStateSelected = { state ->
                if (!view.isSwitching) view.playState(state)
            },
            batteryLevelProvider = ::readBatteryLevel,
        )
        newScheduler.onAutonomousBubbleEvent = { event ->
            if (event == EVENT_LOW_BATTERY) showLowBatteryReminder()
        }
        newScheduler.start()
        scheduler = newScheduler
    }

    private fun startWalking() {
        val view = petVisual ?: return
        val params = windowParams ?: return
        walkJob?.cancel()
        val screenWidth = resources.displayMetrics.widthPixels
        walkDirection = if (params.x + params.width / 2 < screenWidth / 2) 1 else -1
        view.setFacingLeft(walkDirection < 0)
        walkJob = serviceScope.launch {
            val step = (WALK_STEP_DP * resources.displayMetrics.density).roundToInt()
                .coerceAtLeast(1)
            while (isActive && view.currentState == PuppyState.WALK) {
                val maxX = (resources.displayMetrics.widthPixels - params.width).coerceAtLeast(0)
                var nextX = params.x + walkDirection * step
                if (nextX <= 0) {
                    nextX = 0
                    walkDirection = 1
                    view.setFacingLeft(false)
                } else if (nextX >= maxX) {
                    nextX = maxX
                    walkDirection = -1
                    view.setFacingLeft(true)
                }
                params.x = nextX
                safelyUpdateWindow()
                delay(FRAME_DELAY_MS)
            }
        }
    }

    private fun stopWalking() {
        walkJob?.cancel()
        walkJob = null
    }

    private fun readBatteryLevel(): Int {
        val manager = getSystemService(BatteryManager::class.java)
        val level = manager.getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
        return if (level in 0..100) level else 100
    }

    private fun showLowBatteryReminder() {
        val text = if (currentCharacter == PuppyCharacter.MALTESE) {
            "汪呜…没电啦，记得充电"
        } else {
            "呜…电量快见底了"
        }
        Toast.makeText(this, text, Toast.LENGTH_SHORT).show()
    }

    private fun applyCharacter(character: PuppyCharacter) {
        if (character == currentCharacter) return
        val view = petVisual ?: run {
            currentCharacter = character
            return
        }
        if (view.isSwitching) {
            deferredCharacter = character
            return
        }
        currentCharacter = character
        view.switchCharacter(character)
    }

    private fun snapToNearestEdge() {
        val params = windowParams ?: return
        params.x = OverlayGeometry.snapXToNearestEdge(
            windowX = params.x,
            petWidth = params.width,
            screenWidth = resources.displayMetrics.widthPixels,
        )
        safelyUpdateWindow()
    }

    private fun safelyUpdateWindow() {
        val view = petView ?: return
        val params = windowParams ?: return
        if (!isAdded) return
        try {
            windowManager.updateViewLayout(view, params)
        } catch (_: IllegalArgumentException) {
            // View was removed while an input event was in flight.
        }
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val stopIntent = PendingIntent.getService(
            this,
            REQUEST_STOP,
            Intent(this, PetOverlayService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_puppy)
            .setContentTitle(getString(R.string.overlay_notification_title))
            .setContentText(getString(R.string.overlay_notification_text))
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .addAction(0, getString(R.string.stop_pet), stopIntent)
            .build()
    }

    private fun createNotificationChannel() {
        val manager = getSystemService(NotificationManager::class.java)
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            getString(R.string.overlay_channel_name),
            NotificationManager.IMPORTANCE_LOW,
        ).apply {
            description = getString(R.string.overlay_channel_description)
            setShowBadge(false)
        }
        manager.createNotificationChannel(channel)
    }

    companion object {
        private const val NOTIFICATION_CHANNEL_ID = "line_puppy_overlay"
        private const val NOTIFICATION_ID = 17001
        private const val REQUEST_STOP = 17002
        private const val ACTION_STOP = "com.linepuppy.app.action.STOP_OVERLAY"
        private const val ACTION_SET_CHARACTER = "com.linepuppy.app.action.SET_CHARACTER"
        private const val EXTRA_CHARACTER = "extra_character"
        private const val PET_SIZE_DP = 140
        private const val FRAME_DELAY_MS = 16L
        private const val WALK_STEP_DP = .45f
        private const val RAPID_TAP_WINDOW_MS = 2000L
        private const val RAPID_TAP_COUNT = 5
        private const val IDLE_THRESHOLD_MS = 30_000L

        fun start(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context).putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun updateCharacter(context: Context, character: PuppyCharacter) {
            if (!OverlayPermission.isGranted(context)) return
            ContextCompat.startForegroundService(
                context,
                buildIntent(context)
                    .setAction(ACTION_SET_CHARACTER)
                    .putExtra(EXTRA_CHARACTER, character.name),
            )
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, PetOverlayService::class.java))
        }

        private fun buildIntent(context: Context): Intent =
            Intent(context, PetOverlayService::class.java)
    }
}
```
