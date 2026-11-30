package com.linepuppy.app.overlay

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * One overlay touch pipeline for every phase:
 * - movement past 10dp = drag, never a click;
 * - a press that stays within slop and lifts = tap;
 * - long press is separated so Phase 2 can bind the radial menu without
 *   rewriting drag code.
 *
 * The overlay stays FLAG_NOT_FOCUSABLE, so touching the pet never steals input
 * from the app underneath.
 */
class PetTouchController(
    context: Context,
    private val params: WindowManager.LayoutParams,
    private val callbacks: Callbacks,
) : View.OnTouchListener {

    interface Callbacks {
        fun onTap(view: View)
        fun onLongPress(view: View)
        fun onDragStart()
        fun onDragMove()
        fun onDragEnd()
    }

    private val slopPx = DRAG_THRESHOLD_DP * context.resources.displayMetrics.density
    private val handler = Handler(Looper.getMainLooper())
    private var downRawX = 0f
    private var downRawY = 0f
    private var downWindowX = 0
    private var downWindowY = 0
    private var dragging = false
    private var longPressFired = false

    private val longPressRunnable = Runnable {
        if (!dragging) {
            longPressFired = true
            val view = paramsView
            if (view != null) callbacks.onLongPress(view)
        }
    }

    // Kept out of the constructor so the service can pass a view only when added.
    private var paramsView: View? = null

    fun attach(view: View) {
        paramsView = view
        view.setOnTouchListener(this)
    }

    /** Cancel pending long-press callbacks when the overlay is torn down. */
    fun release() {
        handler.removeCallbacks(longPressRunnable)
        paramsView = null
    }

    override fun onTouch(view: View, event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downRawX = event.rawX
                downRawY = event.rawY
                downWindowX = params.x
                downWindowY = params.y
                dragging = false
                longPressFired = false
                handler.postDelayed(longPressRunnable, LONG_PRESS_MS)
                return true
            }

            MotionEvent.ACTION_MOVE -> {
                val dx = event.rawX - downRawX
                val dy = event.rawY - downRawY
                if (!dragging && (abs(dx) > slopPx || abs(dy) > slopPx)) {
                    dragging = true
                    handler.removeCallbacks(longPressRunnable)
                    callbacks.onDragStart()
                }
                if (dragging) {
                    val metrics = view.resources.displayMetrics
                    params.x = (downWindowX + dx.roundToInt()).coerceIn(
                        0,
                        (metrics.widthPixels - params.width).coerceAtLeast(0),
                    )
                    params.y = (downWindowY + dy.roundToInt()).coerceIn(
                        0,
                        (metrics.heightPixels - params.height).coerceAtLeast(0),
                    )
                    callbacks.onDragMove()
                }
                return true
            }

            MotionEvent.ACTION_UP -> {
                handler.removeCallbacks(longPressRunnable)
                if (dragging) {
                    callbacks.onDragEnd()
                } else if (!longPressFired) {
                    view.performClick()
                    callbacks.onTap(view)
                }
                dragging = false
                return true
            }

            MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (dragging) callbacks.onDragEnd()
                dragging = false
                return true
            }
        }
        return false
    }

    companion object {
        /** Gesture contract: <= 10dp is a tap candidate, > 10dp is a drag. */
        const val DRAG_THRESHOLD_DP = 10f
        private const val LONG_PRESS_MS = 550L
    }
}
