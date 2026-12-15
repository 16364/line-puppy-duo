package com.linepuppy.app.ui.overlay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.RectF
import android.util.Log
import android.util.LruCache
import com.linepuppy.app.model.PuppyCharacter
import com.linepuppy.app.model.PuppyState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.json.JSONObject

/**
 * 一条已经解码好的 3D 动画序列帧：横向排列的若干张 192 × 192 透明帧。
 */
class PuppySpriteStrip internal constructor(
    val bitmap: Bitmap,
    val frameCount: Int,
    val loopSeconds: Float,
) {
    /** 当前状态时间对应的帧号（循环播放）。 */
    fun frameIndexAt(stateSeconds: Float): Int =
        PuppySpriteMath.frameIndexFor(
            stateSeconds = stateSeconds.toDouble(),
            frameCount = frameCount,
            loopSeconds = loopSeconds.toDouble(),
        )
}

/**
 * 3D 小狗的序列帧素材集 —— 和桌面版 `PuppySpriteSet` 使用同一套资源。
 *
 * assets/3d/sprites.json 列出两只角色 × 13 个状态各自的序列帧文件、帧数
 * 与循环时长；PNG 在第一次用到时才解码（序列帧是横向长条，单条最大
 * 4608 × 192，解码后约 3.5 MB），因此这里用容量为 4 条的 LRU 缓存按需
 * 保留，和桌面版 `MaxCachedStrips = 4` 一致。
 *
 * 素材缺失或清单损坏时所有查询都安全降级（[isAvailable] 返回 false /
 * [strip] 返回 null），调用方回退到 2D 原画，绝不让桌宠崩溃。
 */
object PuppySpriteSet {

    private const val TAG = "PuppySpriteSet"
    private const val ASSET_DIR = "3d/"
    private const val MANIFEST_ASSET = "3d/sprites.json"
    private const val MAX_CACHED_STRIPS = 4

    private data class StripInfo(
        val file: String,
        val frames: Int,
        val loopSeconds: Float,
    )

    private val decodeLock = Any()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile
    private var manifest: Map<String, StripInfo>? = null

    // 注意：被淘汰的 Bitmap 不主动 recycle。硬件加速画布的 drawBitmap 只是
    // 记录命令，真正的光栅化在 RenderThread 上稍后进行；提前 recycle 可能让
    // 仍在排队的命令拿到已回收的像素。丢掉强引用后由 GC 在 GPU 用完后回收。
    private val cache = object : LruCache<String, PuppySpriteStrip>(MAX_CACHED_STRIPS) {
        override fun sizeOf(key: String, value: PuppySpriteStrip): Int = 1
    }

    /** 3D 素材清单是否可用（至少登记了一个状态）。 */
    fun isAvailable(context: Context): Boolean = manifest(context).isNotEmpty()

    /** 某只狗的某个状态是否有 3D 序列帧。 */
    fun hasStrip(context: Context, character: PuppyCharacter, state: PuppyState): Boolean =
        manifest(context).containsKey(key(character, state))

    /**
     * 只在清单里查当前状态时间对应的帧号，不解码位图。
     * 供帧循环判断"这一帧要不要重绘"使用。
     */
    fun frameIndexAt(
        context: Context,
        character: PuppyCharacter,
        state: PuppyState,
        stateSeconds: Float,
    ): Int {
        val info = manifest(context)[key(character, state)] ?: return 0
        return PuppySpriteMath.frameIndexFor(
            stateSeconds = stateSeconds.toDouble(),
            frameCount = info.frames,
            loopSeconds = info.loopSeconds.toDouble(),
        )
    }

    /**
     * 取某只狗某个状态的序列帧，未命中时同步解码一次。
     *
     * @return 序列帧；清单里没有该状态或解码失败时返回 null。
     */
    fun strip(
        context: Context,
        character: PuppyCharacter,
        state: PuppyState,
    ): PuppySpriteStrip? {
        val cacheKey = key(character, state)
        val info = manifest(context)[cacheKey] ?: return null

        cache.get(cacheKey)?.let { return it }

        synchronized(decodeLock) {
            // 双检：后台预热与主线程同时解码时只保留一份。
            cache.get(cacheKey)?.let { return it }
            val decoded = decodeStrip(context.applicationContext, info) ?: return null
            cache.put(cacheKey, decoded)
            return decoded
        }
    }

    /** 后台预热某一条序列帧（进程内与已有缓存自动去重）。 */
    fun preloadAsync(context: Context, character: PuppyCharacter, state: PuppyState) {
        val app = context.applicationContext
        if (cache.get(key(character, state)) != null) return
        ioScope.launch {
            runCatching { strip(app, character, state) }
        }
    }

    /** 清空已解码的序列帧（释放位图内存）。 */
    fun clear() {
        cache.evictAll()
    }

    /**
     * 序列帧在 140 设计空间里的目标矩形：整帧 152 × 152 单位，
     * 角色 114 单位高、脚底贴地，与桌面版 `ArtworkLayout.PlaceSprite` 一致。
     */
    fun placeSprite(out: RectF) {
        val width = PuppySpriteMath.spriteWidthUnits
        val height = PuppySpriteMath.spriteHeightUnits
        val left = PuppySpriteMath.spriteLeftUnits
        val top = PuppySpriteMath.spriteTopUnits
        out.set(left, top, left + width, top + height)
    }

    // ---- Internals ----

    private fun key(character: PuppyCharacter, state: PuppyState): String =
        "${character.name}:${state.name}"

    private fun manifest(context: Context): Map<String, StripInfo> {
        manifest?.let { return it }
        synchronized(decodeLock) {
            manifest?.let { return it }
            val parsed = try {
                parseManifest(context.applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "读取 3D 序列帧清单失败，回退 2D 原画", e)
                emptyMap()
            }
            manifest = parsed
            return parsed
        }
    }

    private fun parseManifest(context: Context): Map<String, StripInfo> {
        val text = context.assets.open(MANIFEST_ASSET)
            .bufferedReader(Charsets.UTF_8)
            .use { it.readText() }
        val root = JSONObject(text)
        val characters = root.optJSONObject("characters") ?: return emptyMap()
        val result = HashMap<String, StripInfo>()

        val characterKeys = characters.keys()
        while (characterKeys.hasNext()) {
            val characterName = characterKeys.next()
            val character = PuppySpriteMath.parseCharacter(characterName) ?: continue
            val states = characters.optJSONObject(characterName)
                ?.optJSONObject("states") ?: continue

            val stateKeys = states.keys()
            while (stateKeys.hasNext()) {
                val stateName = stateKeys.next()
                val state = PuppySpriteMath.parseState(stateName) ?: continue
                val info = states.optJSONObject(stateName) ?: continue
                val file = info.optString("file")
                val frames = info.optInt("frames", 0)
                val loop = info.optDouble("loop", 1.0).toFloat()
                if (file.isNotEmpty() && frames > 0) {
                    result[key(character, state)] = StripInfo(
                        file = file,
                        frames = frames,
                        loopSeconds = if (loop > 0f) loop else 1f,
                    )
                }
            }
        }
        return result
    }

    private fun decodeStrip(context: Context, info: StripInfo): PuppySpriteStrip? {
        return try {
            context.assets.open(ASSET_DIR + info.file).use { stream ->
                val options = BitmapFactory.Options().apply {
                    inPreferredConfig = Bitmap.Config.ARGB_8888
                    inScaled = false
                }
                val bitmap = BitmapFactory.decodeStream(stream, null, options)
                if (bitmap == null) {
                    Log.w(TAG, "3D 序列帧解码失败：${info.file}")
                    null
                } else {
                    PuppySpriteStrip(bitmap, info.frames, info.loopSeconds)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "读取 3D 序列帧失败：${info.file}", e)
            null
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "解码 3D 序列帧内存不足：${info.file}", e)
            null
        }
    }
}
