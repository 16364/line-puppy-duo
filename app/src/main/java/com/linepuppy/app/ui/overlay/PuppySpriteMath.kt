package com.linepuppy.app.ui.overlay

import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState

/**
 * 3D 序列帧的纯数学部分（不依赖 Android 类型，可直接跑 JVM 单测）。
 *
 * 数值与桌面版 `LinePuppyDuo.Core.Animation.ArtworkLayout` /
 * `LinePuppyDuo.Rendering.PuppySpriteSet` 一一对应：
 * - 每帧 192 × 192 像素，角色在帧内高 144 像素，脚底距帧底 8 像素；
 * - 序列帧按 1:1 的节奏循环播放（帧号由 `stateSeconds % loop` 决定）；
 * - 绘制时整帧缩放到 152 × 152 设计单位（角色 114 单位高），左右
 *   居中于 140 单位设计空间，角色脚底落在 GROUND_Y = 126。
 */
object PuppySpriteMath {

    const val DESIGN_SIZE = 140f
    const val GROUND_Y = 126f
    const val TARGET_HEIGHT = 114f

    /** 一帧的边长（像素），与 sprites.json 的 frameSize 一致。 */
    const val FRAME_SIZE = 192

    /** 角色在帧内的高度（像素），与 sprites.json 的 characterHeightPx 一致。 */
    const val CHARACTER_HEIGHT_PX = 144

    /** 角色脚底到帧底的留白（像素），与 sprites.json 的 groundPx 一致。 */
    const val GROUND_PX = 8

    /**
     * 当前状态时间对应的帧号（0-based，循环无缝）。
     *
     * 与桌面版 `SpriteStrip.FrameIndexFor` 逐行一致；1e-6 的 epsilon 用来
     * 避免时钟取整让恰好落在帧边界的时刻掉到上一帧。
     */
    fun frameIndexFor(stateSeconds: Double, frameCount: Int, loopSeconds: Double): Int {
        if (frameCount <= 1) return 0
        val loop = if (loopSeconds > 0.0) loopSeconds else 1.0
        var t = stateSeconds % loop
        if (t < 0.0) t += loop
        val index = (t / loop * frameCount + 1e-6).toInt()
        return if (index >= frameCount) frameCount - 1 else index
    }

    /** 序列帧里 1 像素对应多少设计单位（114 / 144）。 */
    val unitsPerPixel: Float
        get() = TARGET_HEIGHT / CHARACTER_HEIGHT_PX.toFloat()

    /** 整帧缩放后在设计空间里的宽度（152 单位）。 */
    val spriteWidthUnits: Float
        get() = FRAME_SIZE * unitsPerPixel

    /** 整帧缩放后在设计空间里的高度（152 单位）。 */
    val spriteHeightUnits: Float
        get() = FRAME_SIZE * unitsPerPixel

    /** 序列帧目标矩形的左边界（-6 单位，居中于 140 单位设计空间）。 */
    val spriteLeftUnits: Float
        get() = (DESIGN_SIZE / 2f) - (spriteWidthUnits / 2f)

    /** 序列帧目标矩形的上边界（角色顶部落到 y = 12，脚底落在 y = 126）。 */
    val spriteTopUnits: Float
        get() = GROUND_Y + (GROUND_PX * unitsPerPixel) - spriteHeightUnits

    /** 把 sprites.json 里的角色键（Maltese / GoldenRetriever）映射到枚举。 */
    fun parseCharacter(name: String): PuppyCharacter? {
        val wanted = normalize(name)
        return PuppyCharacter.entries.firstOrNull { normalize(it.name) == wanted }
    }

    /** 把 sprites.json 里的状态键（Idle、Happy…）映射到枚举。 */
    fun parseState(name: String): PuppyState? =
        PuppyState.entries.firstOrNull { it.name.equals(name, ignoreCase = true) }

    private fun normalize(name: String): String =
        name.replace("_", "").lowercase()
}
