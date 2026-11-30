package com.linepuppy.app.data.repository

import android.content.Context
import com.linepuppy.app.model.PuppyCharacter
import java.io.IOException
import kotlin.random.Random
import org.json.JSONException
import org.json.JSONObject

enum class PhraseCategory(val key: String) {
    SWITCH_IN("switch_in"),
    HEAD_PAT("head_pat"),
    LOW_BATTERY("low_battery"),
    SEDENTARY("sedentary_reminder"),
    GREETING("greeting"),
}

/**
 * Reads the bundled phrase library once, then answers synchronously from memory.
 * A small code fallback keeps taps working even if the asset is unreadable.
 */
class PhraseRepository(context: Context) {
    private val appContext = context.applicationContext
    private val random = Random.Default

    @Volatile
    private var loaded: Map<String, Map<String, List<String>>>? = null

    /** Call from Dispatchers.IO during service startup. */
    fun preload() {
        if (loaded != null) return
        loaded = runCatching { parseAsset() }.getOrElse { emptyMap() }
    }

    fun randomPhrase(character: PuppyCharacter, category: PhraseCategory): String {
        val byCategory = loaded?.get(character.name)
        val fromAsset = byCategory?.get(category.key)
        val pool = fromAsset?.takeIf { it.isNotEmpty() }
            ?: FALLBACK[character.name]?.get(category.key)
            ?: listOf("汪呜…")
        return pool[random.nextInt(pool.size)]
    }

    private fun parseAsset(): Map<String, Map<String, List<String>>> {
        val text = try {
            appContext.assets.open(ASSET_NAME).bufferedReader(Charsets.UTF_8).use { it.readText() }
        } catch (exception: IOException) {
            return emptyMap()
        }
        val root = try {
            JSONObject(text)
        } catch (exception: JSONException) {
            return emptyMap()
        }
        val result = HashMap<String, Map<String, List<String>>>()
        for (character in PuppyCharacter.entries) {
            val role = root.optJSONObject(character.name) ?: continue
            val categories = HashMap<String, List<String>>()
            for (category in PhraseCategory.entries) {
                val array = role.optJSONArray(category.key) ?: continue
                val phrases = ArrayList<String>(array.length())
                for (index in 0 until array.length()) {
                    val phrase = array.optString(index).trim()
                    if (phrase.isNotEmpty()) phrases.add(phrase)
                }
                if (phrases.isNotEmpty()) categories[category.key] = phrases
            }
            if (categories.isNotEmpty()) result[character.name] = categories
        }
        return result
    }

    private companion object {
        const val ASSET_NAME = "puppy_phrases.json"

        val FALLBACK: Map<String, Map<String, List<String>>> = mapOf(
            PuppyCharacter.MALTESE.name to mapOf(
                PhraseCategory.SWITCH_IN.key to listOf("汪呜！本小狗登场♡", "哼哼~ 换我来陪你啦！"),
                PhraseCategory.HEAD_PAT.key to listOf("呜哇…再摸一下嘛！", "本小狗才没有很享受呢…♡"),
                PhraseCategory.LOW_BATTERY.key to listOf("汪呜…我快没电啦，主人记得充电！"),
                PhraseCategory.SEDENTARY.key to listOf("主人坐太久啦，起来喝口水嘛~"),
                PhraseCategory.GREETING.key to listOf("汪呜！今天也要和主人黏在一起♡"),
            ),
            PuppyCharacter.GOLDEN_RETRIEVER.name to mapOf(
                PhraseCategory.SWITCH_IN.key to listOf("汪~ 小金毛来啦，主人贴贴！"),
                PhraseCategory.HEAD_PAT.key to listOf("嘿嘿…主人的手好舒服~", "汪~ 再摸一会儿嘛。"),
                PhraseCategory.LOW_BATTERY.key to listOf("呜…电量快见底了，主人记得充电哦。"),
                PhraseCategory.SEDENTARY.key to listOf("主人，坐太久啦，起来走两步吧~"),
                PhraseCategory.GREETING.key to listOf("汪~ 今天也一起慢慢过吧。"),
            ),
        )
    }
}
