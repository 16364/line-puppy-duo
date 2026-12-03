package com.linepuppy.app.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.Log
import android.util.LruCache
import com.linepuppy.app.model.PuppyCharacter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * 进程级角色素材缓存。
 *
 * v1.6.0 渲染性能优化：桌宠（Service）与设置页的两张角色预览卡会同时存在，
 * 以前每次构造 [LinePuppyView] 都会在主线程同步 `BitmapFactory.decodeStream`
 * 解码两张 PNG —— 三个实例就是六次主线程解码。现在全进程只解码一次，
 * 服务与预览卡共用同一份位图。
 *
 * 关键点：
 * - **进程级单例**：用 [android.util.LruCache] 持有，两只狗各一张。
 * - **后台解码**：提供 [preloadAsync] 在 `Dispatchers.IO` 上预热；
 *   [get] 在缓存未命中时会**同步**解码一次（首帧略慢，但渲染路径保持
 *   同步，不引入空白帧与线程安全问题）。
 * - **预缩放**：源图只有 252×258 / 257×228，实际绘制时被放大 1.33~2.0 倍。
 *   缓存里存的是**已缩放到目标像素**的位图（目标高度按设备密度算），
 *   绘制时 1:1 落点，既避免 GPU 最近邻采样的锯齿，又省掉逐帧重采样。
 * - **不崩溃**：素材缺失或解码失败时返回 1×1 透明占位图并打 warning，
 *   不再抛 `IllegalStateException` 把 App 带走。
 */
object PuppyArtworkCache {

    private const val TAG = "PuppyArtworkCache"

    private const val MALTESE_ASSET = "img/puppy_maltese.png"
    private const val RETRIEVER_ASSET = "img/puppy_retriever.png"

    /** 视口边长（dp）。桌宠默认 140dp，设置页预览卡 118dp。 */
    const val DEFAULT_VIEW_SIZE_DP = 140f

    /** 形象在 140 单位设计空间里占 114 单位高度（与 PuppyBitmapRenderer 一致）。 */
    private const val DESIGN_SIZE = 140f
    private const val ARTWORK_HEIGHT_UNITS = 114f

    /** 缓存上限 8MB，两张 ARGB_8888 位图绰绰有余。 */
    private const val CACHE_MAX_KB = 8 * 1024

    private val decodeLock = Any()

    private val cache = object : LruCache<String, Bitmap>(CACHE_MAX_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int =
            (value.allocationByteCount / 1024).coerceAtLeast(1)
    }

    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var preloadScheduled = false

    // ---- Public API ----

    /**
     * 取角色位图（已缩放、可直接绘制）。缓存未命中时同步解码一次。
     *
     * @param viewSizeDp 视口边长（dp）。默认 140dp，即桌宠的默认尺寸；
     *   角色被放大到 210dp 时可以传入更大的值以拿到更高分辨率的位图。
     */
    fun get(
        context: Context,
        character: PuppyCharacter,
        viewSizeDp: Float = DEFAULT_VIEW_SIZE_DP,
    ): Bitmap {
        val app = context.applicationContext
        val targetPx = targetHeightPx(app, viewSizeDp)
        val key = cacheKey(character, targetPx)

        cache.get(key)?.let { if (!it.isRecycled) return it }

        synchronized(decodeLock) {
            // 双检：并发时只解码一次。
            cache.get(key)?.let { if (!it.isRecycled) return it }
            val bitmap = decodeScaled(app, assetPathOf(character), targetPx)
            cache.put(key, bitmap)
            return bitmap
        }
    }

    /** 同步预热两张角色图。**调用方应放在后台线程**（耗时是一次 PNG 解码 + 缩放）。 */
    fun preload(context: Context, viewSizeDp: Float = DEFAULT_VIEW_SIZE_DP) {
        for (character in PuppyCharacter.entries) {
            get(context, character, viewSizeDp)
        }
    }

    /** 后台预热（进程内只会真正跑一次）。适合在 Application/Service 启动时调用。 */
    fun preloadAsync(context: Context, viewSizeDp: Float = DEFAULT_VIEW_SIZE_DP) {
        if (preloadScheduled) return
        preloadScheduled = true
        val app = context.applicationContext
        ioScope.launch {
            runCatching { preload(app, viewSizeDp) }
        }
    }

    /** 查询是否已经缓存了某只狗的位图（不触发解码）。 */
    fun cached(
        context: Context,
        character: PuppyCharacter,
        viewSizeDp: Float = DEFAULT_VIEW_SIZE_DP,
    ): Bitmap? {
        val targetPx = targetHeightPx(context.applicationContext, viewSizeDp)
        return cache.get(cacheKey(character, targetPx))?.takeIf { !it.isRecycled }
    }

    /** 目标像素高度：形象高度(dp) × 屏幕密度。3x 屏 140dp 视口 → 342px。 */
    fun targetHeightPx(context: Context, viewSizeDp: Float = DEFAULT_VIEW_SIZE_DP): Int {
        val density = context.resources.displayMetrics.density
        val heightDp = ARTWORK_HEIGHT_UNITS * (viewSizeDp / DESIGN_SIZE)
        return (heightDp * density).roundToInt().coerceAtLeast(1)
    }

    /** 清空缓存（释放位图内存）。 */
    fun clear() {
        cache.evictAll()
    }

    // ---- Internals ----

    private fun cacheKey(character: PuppyCharacter, targetPx: Int): String =
        "${character.name}@$targetPx"

    private fun assetPathOf(character: PuppyCharacter): String = when (character) {
        PuppyCharacter.MALTESE -> MALTESE_ASSET
        PuppyCharacter.GOLDEN_RETRIEVER -> RETRIEVER_ASSET
    }

    /**
     * 解码 + 预缩放。
     *
     * `inPreferredConfig = ARGB_8888`（PNG 带 alpha，必须 32 位），
     * `inScaled = false`（assets 里的 PNG 不带密度信息，禁止系统二次缩放）。
     */
    private fun decodeScaled(context: Context, assetPath: String, targetPx: Int): Bitmap {
        val raw = try {
            context.assets.open(assetPath).use { stream ->
                BitmapFactory.decodeStream(
                    stream,
                    null,
                    BitmapFactory.Options().apply {
                        inPreferredConfig = Bitmap.Config.ARGB_8888
                        inScaled = false
                        inDither = false
                    },
                )
            }
        } catch (e: Exception) {
            Log.w(TAG, "读取角色素材失败：$assetPath", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "解码角色素材内存不足：$assetPath", e)
            null
        }

        if (raw == null) {
            Log.w(TAG, "角色素材缺失或解码失败：$assetPath，改用 1×1 占位图")
            return placeholder()
        }

        if (raw.height == targetPx) return raw

        // 等比缩放到目标高度：位图自身比例保持不变，绘制时 1:1 落点。
        val width = max(1, (raw.width * targetPx.toFloat() / raw.height).roundToInt())
        val scaled = try {
            Bitmap.createScaledBitmap(raw, width, targetPx, true)
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "缩放角色素材失败：$assetPath，沿用原图", e)
            return raw
        }
        if (scaled !== raw) raw.recycle()
        return scaled
    }

    /** 素材缺失时的占位图：1×1 全透明，不崩溃也不占内存。 */
    private fun placeholder(): Bitmap =
        Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
}
