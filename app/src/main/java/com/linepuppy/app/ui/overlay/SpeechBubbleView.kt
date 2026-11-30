package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.drawable.Drawable
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.ViewGroup
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.TextView

/**
 * Hand-drawn speech bubble. It owns only text layout/typewriter behavior;
 * WindowManager placement is coordinated by PetOverlayService so the bubble
 * can follow the pet and flip above/below the screen edge.
 */
@SuppressLint("ViewConstructor")
class SpeechBubbleView(context: Context) : FrameLayout(context) {

    var onBubbleClick: (() -> Unit)? = null
    var onContentSizeChanged: (() -> Unit)? = null
    var onStreamingComplete: (() -> Unit)? = null

    private val textView = TextView(context).apply {
        setTextColor(INK)
        setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        includeFontPadding = false
        setLineSpacing(0f, 1.15f)
        maxWidth = dp(MAX_WIDTH_DP) - dp(HORIZONTAL_PADDING_DP * 2)
        isClickable = true
        setOnClickListener { onBubbleClick?.invoke() }
    }
    private val bubbleDrawable = BubbleDrawable(context)
    private val handler = Handler(Looper.getMainLooper())

    private var targetText = ""
    private var displayedCount = 0
    private var streaming = false
    private var tickerRunning = false
    private var completedNotified = false
    private var tailAtTop = false

    private val ticker = object : Runnable {
        override fun run() {
            tickerRunning = false
            if (displayedCount < targetText.length) {
                displayedCount = (displayedCount + TYPEWRITER_STEP)
                    .coerceAtMost(targetText.length)
                render()
                startTicker()
            } else if (!streaming) {
                notifyComplete()
            }
        }
    }

    init {
        background = bubbleDrawable
        clipToPadding = false
        isClickable = true
        setOnClickListener { onBubbleClick?.invoke() }
        applyTailPadding()
        addView(
            textView,
            LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { gravity = Gravity.CENTER_HORIZONTAL },
        )
        render()
    }

    fun setTailAtTop(atTop: Boolean) {
        if (tailAtTop == atTop) return
        tailAtTop = atTop
        bubbleDrawable.setTailAtTop(atTop)
        applyTailPadding()
        requestLayout()
        invalidate()
    }

    fun setTailCenterX(xPx: Float) {
        bubbleDrawable.setTailCenterX(xPx)
        invalidate()
    }

    fun showText(fullText: String, isStreaming: Boolean) {
        alpha = 1f
        if (fullText != targetText) {
            completedNotified = false
        }
        if (!fullText.startsWith(targetText)) {
            displayedCount = 0
        }
        targetText = fullText
        streaming = isStreaming
        if (displayedCount > targetText.length) displayedCount = targetText.length
        render()
        if (displayedCount < targetText.length) {
            startTicker()
        } else if (!streaming) {
            notifyComplete()
        }
    }

    fun finishStreaming() {
        streaming = false
        if (displayedCount >= targetText.length) {
            notifyComplete()
        } else {
            startTicker()
        }
        render()
    }

    /**
     * Measures with the service's available width and returns the full bubble
     * height, including the tail and text padding.
     */
    fun measureBubble(maxWidthPx: Int): Int {
        measure(
            MeasureSpec.makeMeasureSpec(maxWidthPx, MeasureSpec.AT_MOST),
            MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED),
        )
        return measuredHeight
    }

    fun bubbleWidth(): Int = measuredWidth

    fun release() {
        handler.removeCallbacksAndMessages(null)
        tickerRunning = false
        onBubbleClick = null
        onContentSizeChanged = null
        onStreamingComplete = null
    }

    override fun onDetachedFromWindow() {
        handler.removeCallbacks(ticker)
        tickerRunning = false
        super.onDetachedFromWindow()
    }

    private fun applyTailPadding() {
        val horizontal = dp(HORIZONTAL_PADDING_DP)
        val baseVertical = dp(VERTICAL_PADDING_DP)
        val tail = dp(TAIL_HEIGHT_DP)
        setPadding(
            horizontal,
            baseVertical + if (tailAtTop) tail else 0,
            horizontal,
            baseVertical + if (tailAtTop) 0 else tail,
        )
    }

    private fun render() {
        val visible = if (displayedCount <= targetText.length) {
            targetText.substring(0, displayedCount)
        } else {
            targetText
        }
        textView.text = if (streaming) visible + CURSOR else visible
        requestLayout()
        onContentSizeChanged?.invoke()
    }

    private fun startTicker() {
        if (tickerRunning) return
        tickerRunning = true
        handler.postDelayed(ticker, TYPEWRITER_DELAY_MS)
    }

    private fun notifyComplete() {
        if (completedNotified) return
        completedNotified = true
        onStreamingComplete?.invoke()
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()

    private class BubbleDrawable(context: Context) : Drawable() {
        private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.FILL
        }
        private val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = INK
            style = Paint.Style.STROKE
            strokeWidth = dp(context, 2.5f)
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val erase = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            style = Paint.Style.STROKE
            strokeWidth = stroke.strokeWidth
            strokeCap = Paint.Cap.ROUND
        }
        private val rect = RectF()
        private val tailPath = Path()
        private val outlinePath = Path()
        private val radius = dp(context, 18f)
        private val tailHeight = dp(context, TAIL_HEIGHT_DP.toFloat())
        private val tailHalfWidth = dp(context, TAIL_WIDTH_DP.toFloat()) / 2f

        private var tailAtTop = false
        private var tailCenterX = 0f

        fun setTailAtTop(atTop: Boolean) {
            tailAtTop = atTop
            invalidateSelf()
        }

        fun setTailCenterX(xPx: Float) {
            tailCenterX = xPx
            invalidateSelf()
        }

        override fun draw(canvas: Canvas) {
            val bounds = bounds
            if (bounds.isEmpty) return
            val half = stroke.strokeWidth / 2f
            val left = bounds.left + half
            val right = bounds.right - half
            val top = if (tailAtTop) bounds.top + tailHeight else bounds.top + half
            val bottom = if (tailAtTop) bounds.bottom - half else bounds.bottom - tailHeight
            if (right <= left || bottom <= top) return

            rect.set(left, top, right, bottom)
            canvas.drawRoundRect(rect, radius, radius, fill)

            val rawCenter = if (tailCenterX > 0f) tailCenterX else rect.centerX()
            val minCenter = minOf(left + radius, right - radius)
            val maxCenter = maxOf(left + radius, right - radius)
            val center = rawCenter.coerceIn(minCenter, maxCenter)
            val baseY = if (tailAtTop) top else bottom
            val tipY = if (tailAtTop) bounds.top.toFloat() else bounds.bottom.toFloat()

            tailPath.reset()
            tailPath.moveTo(center - tailHalfWidth, baseY)
            tailPath.lineTo(center, tipY)
            tailPath.lineTo(center + tailHalfWidth, baseY)
            tailPath.close()
            canvas.drawPath(tailPath, fill)

            canvas.drawRoundRect(rect, radius, radius, stroke)
            // Remove the rounded-rect border where the tail opens into it.
            canvas.drawLine(center - tailHalfWidth, baseY, center + tailHalfWidth, baseY, erase)

            outlinePath.reset()
            outlinePath.moveTo(center - tailHalfWidth, baseY)
            outlinePath.lineTo(center, tipY)
            outlinePath.lineTo(center + tailHalfWidth, baseY)
            canvas.drawPath(outlinePath, stroke)
        }

        override fun setAlpha(alpha: Int) {
            fill.alpha = alpha
            stroke.alpha = alpha
            erase.alpha = alpha
            invalidateSelf()
        }

        override fun setColorFilter(colorFilter: android.graphics.ColorFilter?) {
            fill.colorFilter = colorFilter
            stroke.colorFilter = colorFilter
            erase.colorFilter = colorFilter
            invalidateSelf()
        }

        @Deprecated("Deprecated in Java")
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT

        private fun dp(context: Context, value: Float): Float =
            value * context.resources.displayMetrics.density
    }

    private companion object {
        const val INK = 0xFF1E1E1E.toInt()
        const val MAX_WIDTH_DP = 210
        const val HORIZONTAL_PADDING_DP = 16
        const val VERTICAL_PADDING_DP = 12
        const val TAIL_HEIGHT_DP = 10
        const val TAIL_WIDTH_DP = 16
        const val CURSOR = "▍"
        const val TYPEWRITER_STEP = 2
        const val TYPEWRITER_DELAY_MS = 26L
    }
}
