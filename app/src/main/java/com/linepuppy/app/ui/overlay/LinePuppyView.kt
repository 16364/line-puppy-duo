package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import android.os.SystemClock
import android.view.Choreographer
import android.view.View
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
import kotlin.math.roundToInt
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
 * v1.6.0 渲染性能优化（帧循环）：
 * - 驱动方式从 `ValueAnimator` 换成 [Choreographer.postFrameCallback]。
 *   ValueAnimator 受系统「移除动画」无障碍开关和 `ANIMATOR_DURATION_SCALE`
 *   影响，而且直接跟着屏幕刷新率跑（120Hz 机型就是 120fps）。
 * - **按状态降频**：IDLE / SLEEP 目标 30fps（≈33ms 一帧），其余状态 60fps。
 *   降频只改变采样频率：动画本身用 `timeSec` 累积真实时间，节奏完全不变。
 * - **按需重绘**：tick() 会判断这一帧是否真的有可见变化，没有就跳过
 *   `invalidate()`，省掉一次无意义的绘制。
 * - **生命周期启停**：窗口不可见（`onWindowVisibilityChanged` /
 *   `onVisibilityAggregated`）时停止帧回调，可见时恢复；也可以用
 *   [setAnimating] 显式开关。构造参数 `animated = false` 用于设置页的
 *   角色预览卡：只画一张静止的 IDLE 首帧，完全不跑帧循环。
 *
 * The View is 140dp square; the dog is drawn in a 140-unit design space with
 * its ground line at y=126. The top ~34 units are reserved for raised props,
 * Zzz, notes and hearts so WindowManager never clips them.
 */
@SuppressLint("ViewConstructor")
class LinePuppyView(
    context: Context,
    initialCharacter: PuppyCharacter = PuppyCharacter.MALTESE,
    /**
     * false 时**不启动帧循环**：`onAttachedToWindow` 不会 post 任何帧回调，
     * `onDraw` 仍然会画出一张正确的静态帧（IDLE 状态的第 0 帧）。
     *
     * 设置页的两张角色预览卡用这个参数，省掉两个满帧跑的动画实例。
     */
    animated: Boolean = true,
    /**
     * 是否使用 Unreal 渲染的 3D 序列帧（与桌面版「使用 3D 小狗」一致），
     * 默认开启。素材缺失或清单损坏时自动回退到 2D 原画。
     */
    use3DArtwork: Boolean = true,
) : View(context), PetVisualSurface {

    var onStateChanged: ((PuppyState) -> Unit)? = null

    val character: PuppyCharacter
        get() = currentCharacter

    val currentState: PuppyState
        get() = state

    val isSwitching: Boolean
        get() = poofActive

    /** 当前是否允许跑动画（构造参数与 [setAnimating] 的合流结果）。 */
    val isAnimating: Boolean
        get() = animatingEnabled

    private val appContext = context.applicationContext
    private var use3DArtwork = use3DArtwork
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
    /** 当前状态已经播放的时间（秒），供 3D 序列帧循环取帧；切换状态时归零。 */
    private var stateElapsedSec = 0f
    /** 每个设计单位对应多少物理像素（onSizeChanged / onDraw 里更新）。 */
    private var unit = 0f
    // Artwork comes straight from the original reference PNGs (cut out to
    // transparent); the animation ticker below is unchanged. The bitmaps are
    // shared process-wide through [PuppyArtworkCache] (decoded once, already
    // pre-scaled, drawn with a filtering Paint).
    private val rigRenderer = PuppyBitmapRenderer(context, initialCharacter)

    private val random = Random.Default
    private val overshoot = OvershootInterpolator()

    // ---- Paints (all reused; no allocations in onDraw) ----
    private val smokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x22000000
        style = Paint.Style.FILL
    }

    // 粒子用的颜色是固定的几种组合，直接预置成常量 Paint，循环里只选不设。
    private val heartFillMaltese = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.HEART
        style = Paint.Style.FILL
    }
    private val heartFillGolden = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = PuppyPalette.ROSE
        style = Paint.Style.FILL
    }
    private val starFillMaltese = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF2D65C.toInt()
        style = Paint.Style.FILL
    }
    private val starFillGolden = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF4A9AE.toInt()
        style = Paint.Style.FILL
    }
    private val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = 0xFFE58FA2.toInt()
    }
    private val zzzPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        color = 0xFF6F6A66.toInt()
    }

    // ---- Reused geometry ----
    private val heartPath = Path()
    private val starPath = Path()
    private val shadowRect = RectF()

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

    // ---- "本帧是否有可见变化"的基准快照 ----
    // 记录上一次**真正画到屏幕上**的内容，由 onDraw 更新。

    private var drawnState = PuppyState.IDLE
    private var drawnCharacter = initialCharacter
    private var drawnBreath = 1f
    private var drawnPoofActive = false
    private var drawnPoofScale = 1f
    private var drawnBlink = false
    private var drawnFacingLeft = false
    private var drawnCollapsed = false
    private var drawnUse3D = false
    private var drawnSpriteFrame = -1

    // ---- Frame loop (Choreographer) ----

    /**
     * Choreographer 是线程局部的，getInstance() 要求所在线程有 Looper。
     * 延迟到第一次真正要用帧循环时再取，避免在异常线程上构造 View 时直接崩。
     */
    private val choreographer: Choreographer by lazy(LazyThreadSafetyMode.PUBLICATION) {
        Choreographer.getInstance()
    }

    /** 用户层面的开关：构造参数 animated + setAnimating()。 */
    private var animatingEnabled = animated

    /** 窗口是否可见（onWindowVisibilityChanged）。 */
    private var windowVisible = true

    /** 聚合可见性（onVisibilityAggregated，API 24+）。 */
    private var aggregatedVisible = true

    /** 当前是否已经有一个帧回调挂在 Choreographer 上。 */
    private var frameCallbackPosted = false

    /** 上一次 doFrame 的 vsync 时间戳，用来测屏幕刷新间隔。 */
    private var lastFrameTimeNanos = 0L

    /**
     * 观察到的最小 vsync 间隔（ms）。
     *
     * 掉帧只会让两次回调之间的间隔变大，不会变小，所以取**最小值**比取
     * 平均值准得多（一个 60Hz 屏的平均值会被偶发卡顿拉到 30ms）。
     */
    private var displayIntervalMs = 0f

    /** 上一次刷新 displayIntervalMs 的时刻，用于判断刷新率是否变了。 */
    private var lastIntervalSeenMs = 0L

    /** 一次 tick 之间要跳过多少个 vsync（120Hz 屏跑 60fps 就是 2）。 */
    private var framesPerTick = 1

    /** 已经过去但还没凑够 framesPerTick 的 vsync 数。 */
    private var vsyncCounter = 0

    private val frameCallback = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            frameCallbackPosted = false
            if (!isFrameLoopActive()) return
            updateDisplayInterval(frameTimeNanos)
            updateFrameBudget()
            vsyncCounter++
            if (vsyncCounter >= framesPerTick) {
                vsyncCounter = 0
                val now = SystemClock.uptimeMillis()
                val elapsed = if (lastFrameMs == 0L) 0L else now - lastFrameMs
                lastFrameMs = now
                val dt = elapsed.coerceIn(0L, MAX_FRAME_DT_MS)
                // 只有真的产生了可见变化才重绘。
                if (tick(now, dt)) invalidate()
            }
            postFrameCallback()
        }
    }

    init {
        contentDescription = "线条小狗；拖动可移动"
        buildHeartPath(heartPath)
        buildStarPath(starPath)
        blinkNextMs = SystemClock.uptimeMillis() + 3000L
        // 进程级预热：解码放到后台线程，避免首个 View 构造时卡主线程。
        PuppyArtworkCache.preloadAsync(context)
        if (use3DArtwork) {
            PuppySpriteSet.preloadAsync(appContext, currentCharacter, state)
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        unit = min(w, h).toFloat() / DESIGN_SIZE
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        windowVisible = windowVisibility == VISIBLE
        updateAnimationState()
    }

    override fun onDetachedFromWindow() {
        stopFrameLoop()
        super.onDetachedFromWindow()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        windowVisible = visibility == VISIBLE
        updateAnimationState()
    }

    override fun onVisibilityAggregated(isVisible: Boolean) {
        super.onVisibilityAggregated(isVisible)
        aggregatedVisible = isVisible
        updateAnimationState()
    }

    // ---- Public control surface ----

    /**
     * 显式开关动画。窗口不可见时帧循环本来就会停，这里可以额外让可见的
     * 桌宠也停下来（例如 Service 折叠成侧边标签时）。
     */
    fun setAnimating(enabled: Boolean) {
        if (animatingEnabled == enabled) return
        animatingEnabled = enabled
        updateAnimationState()
    }

    /**
     * 切换 3D 小狗 / 2D 原画（对应桌面版的「使用 3D 小狗」开关）。
     * 立即重绘；开启时后台预热当前状态的序列帧。
     */
    fun setUse3DArtwork(enabled: Boolean) {
        if (use3DArtwork == enabled) return
        use3DArtwork = enabled
        if (enabled) {
            PuppySpriteSet.preloadAsync(appContext, currentCharacter, state)
        }
        invalidate()
    }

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
        // 常量表：每次点击都 new 一个 List 是纯浪费。
        val extra = if (currentCharacter == PuppyCharacter.MALTESE) {
            MALTESE_EXTRA_REACTIONS
        } else {
            GOLDEN_EXTRA_REACTIONS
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
        stateElapsedSec = 0f
        clearParticles()
        if (use3DArtwork) {
            PuppySpriteSet.preloadAsync(appContext, currentCharacter, PuppyState.IDLE)
        }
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
        stopFrameLoop()
        onStateChanged = null
        clearParticles()
    }

    private fun setStateInternal(newState: PuppyState, durationMs: Long) {
        state = newState
        stateStartedMs = SystemClock.uptimeMillis()
        stateDurationMs = durationMs
        stateElapsedSec = 0f
        clearParticles()
        lastParticleMs = stateStartedMs
        if (use3DArtwork) {
            PuppySpriteSet.preloadAsync(appContext, currentCharacter, newState)
        }
        onStateChanged?.invoke(newState)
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

    // ---- Frame loop plumbing ----

    /** 帧循环当前是否应该继续跑。 */
    private fun isFrameLoopActive(): Boolean =
        animatingEnabled &&
            windowVisible &&
            aggregatedVisible &&
            visibility == VISIBLE &&
            isAttachedToWindow

    private fun updateAnimationState() {
        if (isFrameLoopActive()) startFrameLoop() else stopFrameLoop()
    }

    private fun startFrameLoop() {
        if (frameCallbackPosted) return
        lastFrameMs = 0L
        lastFrameTimeNanos = 0L
        vsyncCounter = 0
        postFrameCallback()
    }

    private fun stopFrameLoop() {
        if (frameCallbackPosted) {
            choreographer.removeFrameCallback(frameCallback)
            frameCallbackPosted = false
        }
        lastFrameMs = 0L
        lastFrameTimeNanos = 0L
        vsyncCounter = 0
    }

    private fun postFrameCallback() {
        if (frameCallbackPosted) return
        frameCallbackPosted = true
        choreographer.postFrameCallback(frameCallback)
    }

    /** 用 vsync 时间戳估出屏幕刷新间隔（取最小值，掉帧只会让间隔变大）。 */
    private fun updateDisplayInterval(frameTimeNanos: Long) {
        if (lastFrameTimeNanos != 0L) {
            val deltaMs = (frameTimeNanos - lastFrameTimeNanos) / 1_000_000f
            if (deltaMs in 1f..200f) {
                val nowMs = SystemClock.uptimeMillis()
                if (displayIntervalMs <= 0f || deltaMs < displayIntervalMs) {
                    displayIntervalMs = deltaMs
                    lastIntervalSeenMs = nowMs
                } else if (nowMs - lastIntervalSeenMs > 3000L) {
                    // 3 秒没再见过更快的间隔：刷新率可能变了（例如省电模式降频），
                    // 用新值重新起步。
                    displayIntervalMs = deltaMs
                    lastIntervalSeenMs = nowMs
                }
            }
        }
        lastFrameTimeNanos = frameTimeNanos
    }

    /**
     * 根据目标帧间隔和屏幕刷新率，算出一次 tick 之间要跳过几个 vsync。
     *
     * 60Hz 屏：IDLE/SLEEP → 2（30fps），其余 → 1（60fps）。
     * 120Hz 屏：IDLE/SLEEP → 4（30fps），其余 → 2（60fps）。
     */
    private fun updateFrameBudget() {
        val display = displayIntervalMs
        val next = if (display <= 0f) {
            1
        } else {
            (targetFrameIntervalMs() / display).roundToInt().coerceIn(1, MAX_FRAMES_PER_TICK)
        }
        if (next != framesPerTick) {
            framesPerTick = next
            vsyncCounter = 0
        }
    }

    /** 空闲状态降到 30fps，其余保持 60fps。 */
    private fun targetFrameIntervalMs(): Long = when (state) {
        PuppyState.IDLE, PuppyState.SLEEP -> IDLE_FRAME_INTERVAL_MS
        else -> ACTIVE_FRAME_INTERVAL_MS
    }

    // ---- 60fps simulation ----

    /**
     * 推进一帧动画，并回答「这一帧有没有可见变化」。
     *
     * 动画逻辑与时序语义和以前完全一致（呼吸、眨眼、耳朵/尾巴、粒子、
     * 变身 poof、状态时长），只是多返回了一个"脏标记"。
     */
    private fun tick(now: Long, dtMs: Long): Boolean {
        val dtSec = dtMs / 1000f
        timeSec += dtSec
        stateElapsedSec += dtSec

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

        return hasVisibleChange()
    }

    /**
     * 判断「这一帧和上一次真正画出去的画面相比，有没有可见变化」。
     *
     * 快照在 [onDraw] 里更新，所以比较的是"已经画到屏幕上"的内容，
     * 跳过的帧不会刷新基准，变化会累积到超过阈值才触发一次重绘。
     *
     * 注意：耳朵角度与尾巴角度**不参与**判断 —— 当前的贴图渲染器
     * （[PuppyBitmapRenderer]）只画原图，earSpring / tailAngle 只是为了
     * 保持 draw() 的调用契约，并没有被画出来。拿它们当"脏"条件只会白白
     * 触发重绘。真正会影响画面的量是：呼吸缩放、状态整体变换、粒子、
     * 变身 poof、角色/朝向/折叠状态。
     */
    private fun hasVisibleChange(): Boolean {
        if (state != drawnState) return true
        if (currentCharacter != drawnCharacter) return true
        if (poofActive != drawnPoofActive) return true
        if (poofActive && abs(poofScale - drawnPoofScale) > scaleEpsilon()) return true
        if (particleCount > 0) return true
        if (collapsedMode != drawnCollapsed) return true

        val is3D = is3DModeActive()
        if (is3D != drawnUse3D) return true
        if (is3D) {
            // 3D 序列帧自带呼吸和动作，呼吸 / 眨眼 / 朝向都不参与绘制；
            // 只有帧号前进（或上面的状态、角色、poof 变化）才需要重绘。
            return currentSpriteFrame() != drawnSpriteFrame
        }

        if ((blinkStartMs >= 0L) != drawnBlink) return true
        if (abs(breathScale - drawnBreath) > scaleEpsilon()) return true
        if (facingLeft != drawnFacingLeft) return true
        if (state == PuppyState.DRAGGED) return true
        if (stateHasTimeVaryingTransform(state)) return true
        return false
    }

    /** 3D 模式是否真正生效：用户开启且 3D 素材清单可用。 */
    private fun is3DModeActive(): Boolean =
        use3DArtwork && PuppySpriteSet.isAvailable(appContext)

    /** 当前角色 / 状态 / 已播放时长对应的 3D 序列帧帧号。 */
    private fun currentSpriteFrame(): Int =
        PuppySpriteSet.frameIndexAt(appContext, currentCharacter, state, stateElapsedSec)

    /** 这些状态的整体变换本身随时间连续变化，每一帧都要重绘。 */
    private fun stateHasTimeVaryingTransform(state: PuppyState): Boolean = when (state) {
        PuppyState.EAT,
        PuppyState.DIZZY,
        PuppyState.WALK,
        PuppyState.TALKING,
        PuppyState.JUMP,
        PuppyState.SPIN,
        PuppyState.WAVE,
        PuppyState.LAUGH,
        -> true
        PuppyState.SIGNATURE -> currentCharacter == PuppyCharacter.MALTESE
        else -> false
    }

    /**
     * 缩放类变化的可见阈值：小于 1 个物理像素的变化不值得重绘。
     * 换算方式：缩放 1 单位 ≈ 形象在屏幕上的高度（像素）。
     */
    private fun scaleEpsilon(): Float {
        val artworkPx = unit * ARTWORK_HEIGHT_UNITS
        return if (artworkPx > 1f) 1f / artworkPx else 0.0025f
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
        if (is3DModeActive()) {
            // 3D 序列帧自带呼吸与状态动作：只保留切换角色时的 poof 缩放，
            // 2D 的呼吸缩放、状态整体变换和朝向翻转都让位，避免动效叠加。
            if (poofActive && poofSwapped) {
                canvas.scale(poofScale, poofScale, 70f, 108f)
            }
            val drewSprite = rigRenderer.drawSprite(
                canvas = canvas,
                character = currentCharacter,
                state = state,
                stateElapsedSec = stateElapsedSec,
            )
            if (!drewSprite) {
                // 该状态没有可用序列帧：回退到 2D 原画，桌宠不会因此消失。
                rigRenderer.draw(
                    canvas = canvas,
                    character = currentCharacter,
                    state = state,
                    timeSec = timeSec,
                    earSpring = earSpring,
                    tailAngle = tailAngle,
                    blink = blinkStartMs >= 0L,
                )
            }
        } else {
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
        }
        canvas.restore()

        drawParticles(canvas)
        canvas.restore()

        rememberDrawnFrame()
    }

    /** 记录这一帧真正画出去的内容，作为下一次"可见变化"判断的基准。 */
    private fun rememberDrawnFrame() {
        drawnState = state
        drawnCharacter = currentCharacter
        drawnBreath = breathScale
        drawnPoofActive = poofActive
        drawnPoofScale = poofScale
        drawnBlink = blinkStartMs >= 0L
        drawnFacingLeft = facingLeft
        drawnCollapsed = collapsedMode
        val is3D = is3DModeActive()
        drawnUse3D = is3D
        drawnSpriteFrame = if (is3D) currentSpriteFrame() else -1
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
        if (particleCount == 0) return
        // 颜色是固定的几种组合：预先选好 Paint，循环里只改 alpha / textSize。
        val heartPaint = if (currentCharacter == PuppyCharacter.MALTESE) {
            heartFillMaltese
        } else {
            heartFillGolden
        }
        val starPaint = if (currentCharacter == PuppyCharacter.MALTESE) {
            starFillMaltese
        } else {
            starFillGolden
        }
        for (i in 0 until particleCount) {
            val lifeRatio = (plife[i] / pmaxLife[i]).coerceIn(0f, 1f)
            val alpha = (lifeRatio * 255f).toInt().coerceIn(0, 255)
            when (ptype[i]) {
                PARTICLE_HEART -> {
                    heartPaint.alpha = alpha
                    canvas.save()
                    canvas.translate(px[i], py[i])
                    canvas.rotate(pangle[i])
                    canvas.scale(psize[i], psize[i])
                    canvas.drawPath(heartPath, heartPaint)
                    canvas.restore()
                }
                PARTICLE_NOTE -> {
                    notePaint.alpha = alpha
                    notePaint.textSize = 7f + psize[i] * 2f
                    canvas.drawText(NOTE_TEXT, px[i], py[i] + notePaint.textSize / 3f, notePaint)
                }
                PARTICLE_ZZZ -> {
                    zzzPaint.alpha = alpha
                    zzzPaint.textSize = 7f + (1f - lifeRatio) * 5f
                    canvas.drawText(Z_TEXT, px[i], py[i] + zzzPaint.textSize / 3f, zzzPaint)
                }
                PARTICLE_SMOKE -> {
                    smokePaint.alpha = (lifeRatio * 150f).toInt().coerceIn(0, 255)
                    val radius = psize[i] * (1.7f - .7f * lifeRatio)
                    canvas.drawCircle(px[i], py[i], radius, smokePaint)
                }
                PARTICLE_STAR -> {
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

        /** 形象在设计空间里的高度（与 PuppyBitmapRenderer 的 TARGET_HEIGHT 一致）。 */
        const val ARTWORK_HEIGHT_UNITS = 114f

        /** 目标帧间隔：空闲 30fps，其余 60fps。 */
        const val ACTIVE_FRAME_INTERVAL_MS = 16L
        const val IDLE_FRAME_INTERVAL_MS = 33L

        /** 一次 tick 之间最多跳过几个 vsync（240Hz 屏跑 30fps 就是 8）。 */
        const val MAX_FRAMES_PER_TICK = 8

        /** 单帧 dt 上限，避免卡顿后动画瞬移（沿用旧值）。 */
        const val MAX_FRAME_DT_MS = 48L

        /** 点击反应的候选状态：常量表，避免每次点击都分配一个 List。 */
        val MALTESE_EXTRA_REACTIONS = listOf(
            PuppyState.HAPPY, PuppyState.WAVE, PuppyState.JUMP, PuppyState.LAUGH, PuppyState.SPIN,
        )
        val GOLDEN_EXTRA_REACTIONS = listOf(
            PuppyState.HAPPY, PuppyState.JUMP, PuppyState.LAUGH, PuppyState.WAVE, PuppyState.SPIN,
        )

        val TWO_PI = PI.toFloat() * 2f
    }
}
