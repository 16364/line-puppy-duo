package com.linepuppy.app.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState

/**
 * v1.3.2 — 直接绘制从用户原始参考图抠出的透明底 PNG。
 *
 * 形象零改动：所有可见像素都来自原图（assets/img 里的两张手绘图，
 * 只去掉了灰白棋盘格背景），这里不再叠加任何程序化五官、轮廓、项圈、
 * 花朵、爱心或舌头 —— 原图里本来就都有，重画只会改变形象。
 *
 * 动画仍然由 [LinePuppyView] 里那套既有引擎驱动：呼吸缩放、9 态整体变换、
 * 粒子、拖拽倾斜、左右翻转、切换烟雾。本类只负责"把原图放到设计空间的
 * 正确位置"，draw() 的签名与旧的 PuppyRigRenderer 完全一致，View 无需改逻辑。
 *
 * v1.6.0 渲染性能优化：
 * - 位图不再由本类解码，改从进程级 [PuppyArtworkCache] 取（已预缩放）。
 *   构造本类**不会**在主线程重复解码 PNG。
 * - 绘制不再传 `null` Paint：改用 `isFilterBitmap = true` 的 Paint，
 *   放大时走双线性过滤，消除最近邻采样的锯齿。
 *
 * onDraw 不分配对象：Bitmap / RectF / Paint 全部在构造时预置，
 * 每帧只在两个 CharacterArt 之间做一次引用选择。
 */
class PuppyBitmapRenderer(
    context: Context,
    initialCharacter: PuppyCharacter = PuppyCharacter.MALTESE,
) {

    private val appContext = context.applicationContext

    private var malteseArt: CharacterArt? = null
    private var retrieverArt: CharacterArt? = null

    // EAT 状态的饭碗属于场景道具，不是角色形象，沿用旧版表现。
    private val bowlOval = RectF()
    private val foodOval = RectF()
    private val bowlFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFF3EFE4.toInt()
        style = Paint.Style.FILL
    }
    private val bowlInk = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFF2B2B2B.toInt()
        style = Paint.Style.STROKE
        strokeWidth = 2.4f
    }
    private val foodFill = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = 0xFFD9A441.toInt()
        style = Paint.Style.FILL
    }

    /**
     * 画角色用的 Paint：开启双线性过滤。
     *
     * 之前这里是 `canvas.drawBitmap(bitmap, null, dst, null)` —— 传 null Paint
     * 等于关掉 FILTER_BITMAP，放大 1.33~2.0 倍时是最近邻采样，边缘锯齿明显。
     */
    private val artworkPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isFilterBitmap = true
        isDither = false
    }

    // 3D 序列帧的源矩形（当前帧在横条里的位置）与目标矩形（140 设计空间，
    // 与桌面版 ArtworkLayout.PlaceSprite 完全一致），每帧复用不分配对象。
    private val spriteSource = Rect()
    private val spriteDst = RectF()

    init {
        // 初始角色立刻取好，避免第一帧才去解码（首次会慢一点）。
        artFor(initialCharacter)
        PuppySpriteSet.placeSprite(spriteDst)
    }

    /** 把整张原图等比缩放到底边贴 GROUND_Y、在 140 设计空间内水平居中。 */
    private fun place(bitmap: Bitmap, dst: RectF) {
        val scale = TARGET_HEIGHT / bitmap.height.toFloat()
        val width = bitmap.width * scale
        val left = (DESIGN_SIZE - width) / 2f
        dst.set(left, GROUND_Y - TARGET_HEIGHT, left + width, GROUND_Y)
    }

    /**
     * 取（并在缺失时加载）某只狗的位图 + 目标矩形。
     *
     * 每只狗只会真正加载一次；位图来自 [PuppyArtworkCache]，
     * 所以角色切换时通常只是命中缓存，不会再解码。
     */
    private fun artFor(character: PuppyCharacter): CharacterArt {
        val existing = if (character == PuppyCharacter.MALTESE) malteseArt else retrieverArt
        if (existing != null) return existing

        val bitmap = PuppyArtworkCache.get(appContext, character)
        val dst = RectF()
        place(bitmap, dst)
        val art = CharacterArt(bitmap, dst)
        if (character == PuppyCharacter.MALTESE) malteseArt = art else retrieverArt = art
        return art
    }

    fun draw(
        canvas: Canvas,
        character: PuppyCharacter,
        state: PuppyState,
        timeSec: Float,
        earSpring: Float,
        tailAngle: Float,
        blink: Boolean,
    ) {
        // 参数保留以维持调用契约：表情与摆动全部留在原图像素与 View 变换里，
        // 这里刻意不再绘制任何叠加层，确保形象与原图逐像素一致。
        val art = artFor(character)
        canvas.drawBitmap(art.bitmap, null, art.dst, artworkPaint)

        if (state == PuppyState.EAT) drawBowl(canvas)
    }

    /**
     * 画一帧 3D 序列帧（Unreal 渲染的 13 态动画，与桌面版同一套素材）。
     *
     * @param stateElapsedSec 当前状态已经播放了多少秒（循环取帧）。
     * @return true 表示已经画出 3D 帧；false 表示该状态没有可用序列帧，
     *   调用方应回退到 2D 原画。
     */
    fun drawSprite(
        canvas: Canvas,
        character: PuppyCharacter,
        state: PuppyState,
        stateElapsedSec: Float,
    ): Boolean {
        val strip = PuppySpriteSet.strip(appContext, character, state) ?: return false
        val frameSize = PuppySpriteMath.FRAME_SIZE
        val availableFrames = strip.bitmap.width / frameSize
        val index = if (availableFrames > 0) {
            strip.frameIndexAt(stateElapsedSec).coerceAtMost(availableFrames - 1)
        } else {
            0
        }
        val left = index * frameSize
        spriteSource.set(left, 0, left + frameSize, frameSize)
        canvas.drawBitmap(strip.bitmap, spriteSource, spriteDst, artworkPaint)
        return true
    }

    private fun drawBowl(canvas: Canvas) {
        bowlOval.set(54f, 113f, 86f, 124f)
        canvas.drawOval(bowlOval, bowlFill)
        canvas.drawOval(bowlOval, bowlInk)
        foodOval.set(59f, 111f, 81f, 117f)
        canvas.drawOval(foodOval, foodFill)
    }

    /** 一只狗的位图 + 它在 140 设计空间里的目标矩形。 */
    private class CharacterArt(val bitmap: Bitmap, val dst: RectF)

    private companion object {
        const val DESIGN_SIZE = 140f
        const val GROUND_Y = 126f
        const val TARGET_HEIGHT = 114f   // y = 12..126，顶部留给举手道具
    }
}
