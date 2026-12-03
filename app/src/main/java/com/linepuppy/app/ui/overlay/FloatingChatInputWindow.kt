package com.linepuppy.app.ui.overlay

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.GradientDrawable
import android.text.InputType
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import com.linepuppy.app.model.PuppyCharacter

/**
 * A separate, focusable overlay window for chat input.
 *
 * The pet window itself never gives up FLAG_NOT_FOCUSABLE. This window is
 * added only while typing and removed immediately on send/dismiss, so the
 * underlying app gets focus back.
 */
@SuppressLint("SetTextI18n", "ViewConstructor")
class FloatingChatInputWindow(
    private val context: Context,
    private val character: PuppyCharacter,
    private val onSend: (String) -> Unit,
    private val onDismiss: () -> Unit,
    /**
     * Text to pre-fill. When the previous request failed the user's message
     * used to vanish together with the input window, so it is handed back
     * here and can be sent again.
     */
    private val initialText: String = "",
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val imm = context.getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager

    private var root: FrameLayout? = null
    private var editText: EditText? = null

    var isShowing: Boolean = false
        private set

    fun show() {
        if (isShowing) return

        val container = FrameLayout(context).apply {
            isClickable = true
            setBackgroundColor(Color.TRANSPARENT)
        }

        val mask = View(context).apply {
            setBackgroundColor(0x22000000)
            isClickable = true
            setOnClickListener { dismiss() }
        }
        container.addView(
            mask,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT,
            ),
        )

        val card = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10), dp(8), dp(10), dp(8))
            background = roundedBackground(
                fill = Color.WHITE,
                stroke = INK,
                strokeWidthDp = 2.5f,
                radiusDp = 20f,
            )
            elevation = dp(8).toFloat()
            isClickable = true
            setOnClickListener { /* consume taps so the card never dismisses itself */ }
        }

        val cardLayout = FrameLayout.LayoutParams(
            FrameLayout.LayoutParams.MATCH_PARENT,
            FrameLayout.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = Gravity.BOTTOM
            setMargins(dp(16), 0, dp(16), dp(20))
        }

        val avatar = TextView(context).apply {
            text = if (character == PuppyCharacter.MALTESE) "ᐡ•ﻌ•ᐡ" else "ᐡ˘ﻌ˘ᐡ"
            setTextColor(INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 16f)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(character.bodyColor.toInt())
                setStroke(dp(2f).toInt().coerceAtLeast(1), INK)
            }
        }
        card.addView(
            avatar,
            LinearLayout.LayoutParams(dp(44), dp(44)).apply {
                marginEnd = dp(10)
            },
        )

        val input = EditText(context).apply {
            hint = if (character == PuppyCharacter.MALTESE) {
                "和马尔济斯说点什么…"
            } else {
                "和小金毛说点什么…"
            }
            setHintTextColor(0xFF8A8580.toInt())
            setTextColor(INK)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            background = null
            setPadding(dp(8), dp(8), dp(8), dp(8))
            // Multi line: a single line made long sentences impossible to
            // write without fighting the field.
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                InputType.TYPE_TEXT_FLAG_MULTI_LINE
            imeOptions = EditorInfo.IME_ACTION_SEND
            maxLines = 3
            setHorizontallyScrolling(false)
            if (initialText.isNotEmpty()) {
                setText(initialText)
                setSelection(initialText.length)
            }
            setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_SEND) {
                    send()
                    true
                } else {
                    false
                }
            }
        }
        card.addView(
            input,
            LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f),
        )

        val send = TextView(context).apply {
            text = "发送"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            gravity = Gravity.CENTER
            setPadding(dp(14), dp(10), dp(14), dp(10))
            background = roundedBackground(
                fill = INK,
                stroke = INK,
                strokeWidthDp = 2f,
                radiusDp = 16f,
            )
            isClickable = true
            setOnClickListener { send() }
        }
        card.addView(
            send,
            LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { marginStart = dp(8) },
        )

        container.addView(card, cardLayout)

        // FLAG_LAYOUT_IN_SCREEN lets the window ignore IME insets, so push the
        // card up by the keyboard height ourselves.
        val insetListener = android.view.View.OnApplyWindowInsetsListener { view, insets ->
            val imeBottom = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                insets.getInsets(android.view.WindowInsets.Type.ime()).bottom
            } else {
                // Pre-R: stableInsetBottom tracks the soft keyboard for windows
                // that request resize; a safe fallback for overlay windows.
                insets.stableInsetBottom
            }
            val newBottom = dp(20) + imeBottom
            if (cardLayout.bottomMargin != newBottom) {
                cardLayout.bottomMargin = newBottom
                card.layoutParams = cardLayout
            }
            insets
        }
        container.setOnApplyWindowInsetsListener(insetListener)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE
            title = "LinePuppyChatInput"
        }

        try {
            windowManager.addView(container, params)
        } catch (_: WindowManager.BadTokenException) {
            onDismiss()
            return
        } catch (_: SecurityException) {
            onDismiss()
            return
        }

        root = container
        editText = input
        isShowing = true
        container.post {
            if (!isShowing || editText !== input) return@post
            input.requestFocus()
            imm.showSoftInput(input, InputMethodManager.SHOW_IMPLICIT)
        }
    }

    fun dismiss() {
        if (!isShowing) return
        isShowing = false
        val input = editText
        if (input?.windowToken != null) {
            imm.hideSoftInputFromWindow(input.windowToken, 0)
        }
        val container = root
        root = null
        editText = null
        if (container != null) {
            runCatching { windowManager.removeViewImmediate(container) }
        }
        onDismiss()
    }

    private fun send() {
        val text = editText?.text?.toString()?.trim().orEmpty()
        if (text.isEmpty()) return
        val callback = onSend
        dismiss()
        callback(text)
    }

    private fun roundedBackground(
        fill: Int,
        stroke: Int,
        strokeWidthDp: Float,
        radiusDp: Float,
    ): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(fill)
        cornerRadius = dp(radiusDp)
        setStroke(dp(strokeWidthDp).toInt().coerceAtLeast(1), stroke)
    }

    private fun dp(value: Int): Int =
        (value * context.resources.displayMetrics.density).toInt()

    private fun dp(value: Float): Float =
        value * context.resources.displayMetrics.density

    private companion object {
        const val INK = 0xFF1E1E1E.toInt()
    }
}
