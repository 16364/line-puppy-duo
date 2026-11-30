package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import com.linepuppy.app.model.PuppyCharacter
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

class RadialMenuOverlay(
    private val context: Context,
    private val onAction: (Action) -> Unit,
) {
    enum class Action {
        CHAT,
        SWITCH_PARTNER,
        FEED,
        PAT,
        SLEEP,
        COLLAPSE,
    }

    private val windowManager =
        context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var view: RadialMenuView? = null

    var isShowing: Boolean = false
        private set

    fun show(anchorX: Float, anchorY: Float, character: PuppyCharacter) {
        if (isShowing) dismiss()
        val menu = RadialMenuView(
            context = context,
            character = character,
            onSelected = { action ->
                dismiss()
                onAction(action)
            },
            onDismiss = { dismiss() },
        )
        menu.setAnchor(anchorX, anchorY)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            title = "LinePuppyRadialMenu"
        }
        try {
            windowManager.addView(menu, params)
        } catch (_: WindowManager.BadTokenException) {
            return
        } catch (_: SecurityException) {
            return
        }
        view = menu
        isShowing = true
        menu.alpha = 0f
        menu.animate().alpha(1f).setDuration(140L).start()
    }

    fun dismiss() {
        if (!isShowing) return
        isShowing = false
        val current = view
        view = null
        if (current != null) {
            runCatching { windowManager.removeViewImmediate(current) }
        }
    }
}

@SuppressLint("ViewConstructor")
private class RadialMenuView(
    context: Context,
    private val character: PuppyCharacter,
    private val onSelected: (RadialMenuOverlay.Action) -> Unit,
    private val onDismiss: () -> Unit,
) : View(context) {

    private val scrimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0x33000000
        style = Paint.Style.FILL
    }
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.FILL
    }
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val iconPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = INK
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = sp(18f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF4A4540.toInt()
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT
        textSize = sp(11f)
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = character.bodyColor.toInt()
        style = Paint.Style.FILL
    }

    private val labels = arrayOf("和我聊天", "切换伙伴", "喂食骨头", "摸摸头", "睡觉/唤醒", "收起贴边")
    private val icons = arrayOf("聊", "换", "喂", "摸", "睡", "收")
    private val actions = arrayOf(
        RadialMenuOverlay.Action.CHAT,
        RadialMenuOverlay.Action.SWITCH_PARTNER,
        RadialMenuOverlay.Action.FEED,
        RadialMenuOverlay.Action.PAT,
        RadialMenuOverlay.Action.SLEEP,
        RadialMenuOverlay.Action.COLLAPSE,
    )

    private val buttonX = FloatArray(BUTTON_COUNT)
    private val buttonY = FloatArray(BUTTON_COUNT)
    private val labelY = FloatArray(BUTTON_COUNT)

    private var anchorX = 0f
    private var anchorY = 0f
    private var menuCenterX = 0f
    private var menuCenterY = 0f
    private var pressedIndex = -1

    private val buttonRadius = dp(26f)
    private val orbitRadius = dp(94f)
    private val margin = dp(16f)

    fun setAnchor(x: Float, y: Float) {
        anchorX = x
        anchorY = y
        if (width > 0 && height > 0) {
            computeLayout(width, height)
            invalidate()
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        computeLayout(w, h)
    }

    private fun computeLayout(w: Int, h: Int) {
        val statusBar = statusBarHeight()
        val navBar = navigationBarHeight()
        val minX = orbitRadius + buttonRadius + margin
        val maxX = w - orbitRadius - buttonRadius - margin
        val minY = statusBar + orbitRadius + buttonRadius + margin
        val maxY = h - navBar - orbitRadius - buttonRadius - margin

        menuCenterX = if (maxX >= minX) anchorX.coerceIn(minX, maxX) else w / 2f
        menuCenterY = if (maxY >= minY) anchorY.coerceIn(minY, maxY) else h / 2f

        var direction = atan2(
            (h / 2f - menuCenterY).toDouble(),
            (w / 2f - menuCenterX).toDouble(),
        ).toFloat()
        if (abs(menuCenterX - w / 2f) < dp(2f) && abs(menuCenterY - h / 2f) < dp(2f)) {
            direction = -PI.toFloat() / 2f
        }

        for (index in 0 until BUTTON_COUNT) {
            // Six 52dp buttons around the orbit; center the fan on direction.
            val angle = direction + (index - 2.5f) * (PI.toFloat() / 5f)
            buttonX[index] = (menuCenterX + cos(angle) * orbitRadius).coerceIn(
                margin + buttonRadius,
                w - margin - buttonRadius,
            )
            buttonY[index] = (menuCenterY + sin(angle) * orbitRadius).coerceIn(
                statusBar + margin + buttonRadius,
                h - navBar - margin - buttonRadius,
            )
            labelY[index] = (buttonY[index] + buttonRadius + dp(15f)).coerceAtMost(
                h - navBar - dp(6f),
            )
        }
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), scrimPaint)

        // A quiet anchor dot keeps the menu visually tied to the pet even when
        // the orbit is pushed inward near a screen edge.
        canvas.drawCircle(anchorX, anchorY, dp(5f), dotPaint)
        canvas.drawCircle(anchorX, anchorY, dp(5f), strokePaint)

        for (index in 0 until BUTTON_COUNT) {
            fillPaint.color = if (pressedIndex == index) 0xFFFFE3EC.toInt() else Color.WHITE
            canvas.drawCircle(buttonX[index], buttonY[index], buttonRadius, fillPaint)
            canvas.drawCircle(buttonX[index], buttonY[index], buttonRadius, strokePaint)
            canvas.drawText(
                icons[index],
                buttonX[index],
                buttonY[index] + iconPaint.textSize / 3f,
                iconPaint,
            )
            canvas.drawText(labels[index], buttonX[index], labelY[index], labelPaint)
        }
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                pressedIndex = findButton(event.x, event.y)
                invalidate()
                return true
            }
            MotionEvent.ACTION_MOVE -> {
                val next = findButton(event.x, event.y)
                if (next != pressedIndex) {
                    pressedIndex = next
                    invalidate()
                }
                return true
            }
            MotionEvent.ACTION_UP -> {
                val index = findButton(event.x, event.y)
                if (index >= 0 && index == pressedIndex) {
                    performClick()
                    onSelected(actions[index])
                } else {
                    onDismiss()
                }
                pressedIndex = -1
                invalidate()
                return true
            }
            MotionEvent.ACTION_CANCEL -> {
                pressedIndex = -1
                invalidate()
                onDismiss()
                return true
            }
        }
        return true
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun findButton(x: Float, y: Float): Int {
        for (index in 0 until BUTTON_COUNT) {
            if (hypot(x - buttonX[index], y - buttonY[index]) <= buttonRadius + dp(8f)) {
                return index
            }
        }
        return -1
    }

    private fun statusBarHeight(): Float {
        val id = resources.getIdentifier("status_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id).toFloat() else dp(24f)
    }

    private fun navigationBarHeight(): Float {
        val id = resources.getIdentifier("navigation_bar_height", "dimen", "android")
        return if (id > 0) resources.getDimensionPixelSize(id).toFloat() else dp(48f)
    }

    private fun dp(value: Float): Float =
        value * resources.displayMetrics.density

    private fun sp(value: Float): Float =
        TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_SP,
            value,
            resources.displayMetrics,
        )

    private companion object {
        const val BUTTON_COUNT = 6
        const val INK = 0xFF1E1E1E.toInt()
    }
}
