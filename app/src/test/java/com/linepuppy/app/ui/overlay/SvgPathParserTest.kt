package com.linepuppy.app.ui.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * 守卫 v1.3 的 SVG 几何真源与解析器：
 *  - tokenize 是纯字符串逻辑，可在本地 JVM 单测中验证；
 *  - 真源完整性检查 assets/svg/puppy_rig.svg 的 16 条轮廓齐全、d 合法。
 * parse() 依赖 android.graphics.Path，属于设备侧行为，由 CI 的 assembleDebug 编译验证。
 */
class SvgPathParserTest {

    @Test
    fun `tokenize 拆分绝对命令与小数`() {
        val got = SvgPathParser.tokenize("M70 26 C87 26 98 38 98 56 Z")
        assertEquals(listOf("M", "70", "26", "C", "87", "26", "98", "38", "98", "56", "Z"), got)
    }

    @Test
    fun `tokenize 支持相对命令 负数 逗号与指数记数法`() {
        val got = SvgPathParser.tokenize("m10,-3 l-2.5 4,c1e-2 2 3 4 5 6")
        assertTrue(got.contains("m"))
        assertTrue(got.contains("-2.5"))
        assertTrue(got.contains("1e-2")) // e 紧跟数字时应并入同一 token
    }

    @Test
    fun `SVG 真源包含全部 14 条形象轮廓`() {
        val svg = svgFile().readText(Charsets.UTF_8)
        val ids = SvgPathLoader.PATH_TAG.findAll(svg).map { it.groupValues[1] }.toSet()
        SvgPathLoader.REQUIRED_IDS.forEach { id ->
            assertTrue("SVG 缺少轮廓: $id", ids.contains(id))
        }
        assertEquals(14, SvgPathLoader.REQUIRED_IDS.size)
    }

    @Test
    fun `每条轮廓的 d 都以移动命令开始且非空`() {
        val svg = svgFile().readText(Charsets.UTF_8)
        SvgPathLoader.PATH_TAG.findAll(svg).forEach { m ->
            val d = m.groupValues[2].trim()
            assertTrue("${m.groupValues[1]} 的 d 为空", d.isNotEmpty())
            assertTrue("${m.groupValues[1]} 的 d 未以 M/m 开始", d[0] == 'M' || d[0] == 'm')
        }
    }

    /** Gradle unitTest 的工作目录是模块根 (app/)，兼容从仓库根启动的情况。 */
    private fun svgFile(): File {
        val moduleRelative = File("src/main/assets/svg/puppy_rig.svg")
        return if (moduleRelative.exists()) moduleRelative
        else File("app/src/main/assets/svg/puppy_rig.svg")
    }
}
