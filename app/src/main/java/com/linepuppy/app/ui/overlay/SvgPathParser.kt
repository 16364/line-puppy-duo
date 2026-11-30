package com.linepuppy.app.ui.overlay

import android.graphics.Path

/**
 * 精简 SVG <path d="..."> 解析器：把路径字符串转成 [Path]。
 *
 * 只使用 android.graphics.Path 的基线公开方法（moveTo / lineTo / cubicTo /
 * quadTo / close），不依赖带 @RestrictTo 注解的 androidx PathParser，因此
 * CI 的 Lint 步骤不会因内部 API 告警而失败。
 *
 * 支持命令（绝对 + 相对）：M L H V C S Q T Z，含隐式重复参数（例如
 * "L x y x y" 或 "C ... ... ..." 的后续组）。弧线 A 不在形象轮廓里使用，
 * 遇到会给出明确异常而不是静默画错。
 *
 * 输入固定来自 assets/svg/puppy_rig.svg（本仓库自己生成），语法可控。
 */
internal object SvgPathParser {

    /** 把 d 字符串解析成一条 Path。当前点原点 (0,0)，与 SVG 默认一致。 */
    fun parse(d: String): Path {
        val tokens = tokenize(d)
        val path = Path()
        var i = 0
        var cmd = '\u0000'

        var cx = 0f
        var cy = 0f
        var startX = 0f
        var startY = 0f
        var ctrlX = 0f
        var ctrlY = 0f
        var lastWasCurve = false
        var lastWasQuad = false

        fun num(): Float {
            if (i >= tokens.size) throw IllegalArgumentException("SVG path 参数不足: $d")
            return tokens[i++].toFloat()
        }
        fun isLetterAt(): Boolean =
            i < tokens.size && tokens[i].length == 1 && tokens[i][0].isLetter()

        while (i < tokens.size) {
            // 一条命令后若紧跟数字，表示同一命令隐式重复（M 的后续组按 L 处理）。
            if (isLetterAt()) cmd = tokens[i++][0]
            val relative = cmd.isLowerCase()
            val c = cmd.uppercaseChar()

            when (c) {
                'M' -> {
                    val x = num(); val y = num()
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.moveTo(cx, cy)
                    startX = cx; startY = cy
                    // M 之后的隐式重复组等价于 L。
                    cmd = if (relative) 'l' else 'L'
                    lastWasCurve = false; lastWasQuad = false
                }
                'L' -> {
                    val x = num(); val y = num()
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.lineTo(cx, cy)
                    lastWasCurve = false; lastWasQuad = false
                }
                'H' -> {
                    val x = num()
                    cx = if (relative) cx + x else x
                    path.lineTo(cx, cy)
                    lastWasCurve = false; lastWasQuad = false
                }
                'V' -> {
                    val y = num()
                    cy = if (relative) cy + y else y
                    path.lineTo(cx, cy)
                    lastWasCurve = false; lastWasQuad = false
                }
                'C' -> {
                    val x1 = num(); val y1 = num()
                    val x2 = num(); val y2 = num()
                    val x = num(); val y = num()
                    val a1x = if (relative) cx + x1 else x1
                    val a1y = if (relative) cy + y1 else y1
                    val a2x = if (relative) cx + x2 else x2
                    val a2y = if (relative) cy + y2 else y2
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.cubicTo(a1x, a1y, a2x, a2y, cx, cy)
                    ctrlX = a2x; ctrlY = a2y
                    lastWasCurve = true; lastWasQuad = false
                }
                'S' -> {
                    val x2 = num(); val y2 = num()
                    val x = num(); val y = num()
                    val r1x = if (lastWasCurve) 2 * cx - ctrlX else cx
                    val r1y = if (lastWasCurve) 2 * cy - ctrlY else cy
                    val a2x = if (relative) cx + x2 else x2
                    val a2y = if (relative) cy + y2 else y2
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.cubicTo(r1x, r1y, a2x, a2y, cx, cy)
                    ctrlX = a2x; ctrlY = a2y
                    lastWasCurve = true; lastWasQuad = false
                }
                'Q' -> {
                    val x1 = num(); val y1 = num()
                    val x = num(); val y = num()
                    val a1x = if (relative) cx + x1 else x1
                    val a1y = if (relative) cy + y1 else y1
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.quadTo(a1x, a1y, cx, cy)
                    ctrlX = a1x; ctrlY = a1y
                    lastWasCurve = false; lastWasQuad = true
                }
                'T' -> {
                    val x = num(); val y = num()
                    val r1x = if (lastWasQuad) 2 * cx - ctrlX else cx
                    val r1y = if (lastWasQuad) 2 * cy - ctrlY else cy
                    cx = if (relative) cx + x else x
                    cy = if (relative) cy + y else y
                    path.quadTo(r1x, r1y, cx, cy)
                    ctrlX = r1x; ctrlY = r1y
                    lastWasCurve = false; lastWasQuad = true
                }
                'Z' -> {
                    path.close()
                    cx = startX; cy = startY
                    lastWasCurve = false; lastWasQuad = false
                }
                else -> throw IllegalArgumentException(
                    "不支持的 SVG 命令 '$c'（形象轮廓仅用 M/L/H/V/C/S/Q/T/Z）: $d"
                )
            }
        }
        return path
    }

    /** 把 d 拆成命令字母与数字 token；支持逗号/空格分隔与指数记数法。 */
    internal fun tokenize(d: String): List<String> {
        val out = ArrayList<String>()
        val buf = StringBuilder()
        for (ch in d) {
            when {
                // 'e'/'E' 紧跟在数字后是指数记数法的一部分，不是命令字母。
                (ch == 'e' || ch == 'E') && buf.isNotEmpty() && buf.last().isDigit() ->
                    buf.append(ch)
                ch.isLetter() -> {
                    if (buf.isNotEmpty()) { out.add(buf.toString()); buf.setLength(0) }
                    out.add(ch.toString())
                }
                ch == ',' || ch == ' ' || ch == '\t' || ch == '\n' || ch == '\r' -> {
                    if (buf.isNotEmpty()) { out.add(buf.toString()); buf.setLength(0) }
                }
                else -> buf.append(ch) // 数字、'.'、'-'、'+'
            }
        }
        if (buf.isNotEmpty()) out.add(buf.toString())
        return out
    }
}
