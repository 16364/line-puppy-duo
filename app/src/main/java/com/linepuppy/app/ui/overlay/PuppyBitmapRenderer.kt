package com.linepuppy.app.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState

/**
 * v1.3.2 — 直接绘制从用户原始参考图抠出的透明底 PNG。
 *
 * 形象零改动：所有可见像素都来自原图（tools/raw 里的两张 282×282 手绘图，
 * 只去掉了灰白棋盘格背景），这里不再叠加任何程序化五官、轮廓、项圈、
 * 花朵、爱心或舌头 —— 原图里本来就都有，重画只会改变形象。
 *
 * 动画仍然由 [LinePuppyView] 里那套既有引擎驱动：呼吸缩放、9 态整体变换、
 * 粒子、拖拽倾斜、左右翻转、切换烟雾。本类只负责"把原图放到设计空间的
 * 正确位置"，draw() 的签名与旧的 PuppyRigRenderer 完全一致，View 无需改逻辑。
 *
 * onDraw 不分配对象：Bitmap / RectF / Paint 全部在构造时预置。
 */
class PuppyBitmapRenderer(context: Context) {

    private val maltese: Bitmap = decode(context, "img/puppy_maltese.png")
    private val retriever: Bitmap = decode(context, "img/puppy_retriever.png")

    private val malteseDst = RectF()
    private val retrieverDst = RectF()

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

    init {
        // 底部贴地面线、水平居中；原图自带的举手道具一并完整放入。
        place(maltese, malteseDst)
        place(retriever, retrieverDst)
    }

    private fun decode(context: Context, assetPath: String): Bitmap =
        context.assets.open(assetPath).use { stream ->
            BitmapFactory.decodeStream(stream)
                ?: error("Missing puppy bitmap asset: $assetPath")
        }

    /** 把整张原图等比缩放到底边贴 GROUND_Y、在 140 设计空间内水平居中。 */
    private fun place(bitmap: Bitmap, dst: RectF) {
        val scale = TARGET_HEIGHT / bitmap.height.toFloat()
        val width = bitmap.width * scale
        val left = (DESIGN_SIZE - width) / 2f
        dst.set(left, GROUND_Y - TARGET_HEIGHT, left + width, GROUND_Y)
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
        val bitmap = if (character == PuppyCharacter.MALTESE) maltese else retriever
        val dst = if (character == PuppyCharacter.MALTESE) malteseDst else retrieverDst
        canvas.drawBitmap(bitmap, null, dst, null)

        if (state == PuppyState.EAT) drawBowl(canvas)
    }

    private fun drawBowl(canvas: Canvas) {
        bowlOval.set(54f, 113f, 86f, 124f)
        canvas.drawOval(bowlOval, bowlFill)
        canvas.drawOval(bowlOval, bowlInk)
        foodOval.set(59f, 111f, 81f, 117f)
        canvas.drawOval(foodOval, foodFill)
    }

    private companion object {
        const val DESIGN_SIZE = 140f
        const val GROUND_Y = 126f
        const val TARGET_HEIGHT = 114f   // y = 12..126，顶部留给举手道具
    }
}
