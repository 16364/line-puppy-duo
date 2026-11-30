package com.linepuppy.app.ui.overlay

import android.content.Context
import android.graphics.Path

/**
 * 形象几何运行时加载器。
 *
 * 从 assets/svg/puppy_rig.svg 读取 <path id d>，逐条经 [SvgPathParser] 转成
 * [Path]，按 id 提供给渲染器。这里是「SVG 出图 → 转成 Path」的唯一切换点：
 * v1.2 里写在 PuppyRigRenderer 的硬编码 cubicTo/quadTo 几何已原样导出到该 SVG，
 * 因此换源后形象零变化；动画引擎（LinePuppyView 的 tick / 变换 / 粒子、
 * 渲染器的 Paint / 渐变 / Canvas rotate）完全不动。
 */
class SvgPathLoader(context: Context) {

    private val paths: Map<String, Path>

    init {
        val svg = context.assets.open(ASSET_PATH).bufferedReader().use { it.readText() }
        val parsed = LinkedHashMap<String, Path>()
        PATH_TAG.findAll(svg).forEach { match ->
            val id = match.groupValues[1]
            val data = match.groupValues[2]
            parsed[id] = SvgPathParser.parse(data)
        }
        require(parsed.isNotEmpty()) { "$ASSET_PATH 未解析到任何 <path id d>" }
        paths = parsed
    }

    /** 按 id 取已解析的轮廓路径。 */
    fun path(id: String): Path =
        paths[id] ?: throw IllegalArgumentException("SVG 缺少 path id: $id")

    /** 便于自检：包含的形象轮廓 id 集合。 */
    fun ids(): Set<String> = paths.keys

    companion object {
        const val ASSET_PATH = "svg/puppy_rig.svg"

        /** 形象轮廓 id（v1.3.1 手绘贴纸真实描点；FX 螺旋等仍由代码绘制）。 */
        val REQUIRED_IDS = listOf(
            "body_maltese", "body_retriever",
            "nose", "mouth", "tongue", "collar",
            "flower", "flower_center", "flower_stem", "leaf_left", "leaf_right",
            "heart_left", "heart_right", "tail",
        )

        /** 抓取 <path id="..." d="...">；属性顺序固定，由 tools 生成。 */
        val PATH_TAG = Regex("""<path\s+id="([^"]+)"\s+d="([^"]+)"[^>]*>""")
    }
}
