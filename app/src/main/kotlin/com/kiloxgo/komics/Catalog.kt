package com.kiloxgo.komics

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject

data class Book(
    val id: String,
    val title: String,
    val author: String,
    val genre: String,
    val chapter: String,
    val description: String,
    val cover: Int,
)

val catalog = listOf(
    Book("fog", "雾港来信", "林舟", "悬疑", "第 12 话",
        "一封没有寄件人的信，把多年未归的旅人引回了雾中的旧港。每到退潮，消失的渡轮便会重新亮灯。",
        R.drawable.cover_fog),
    Book("orbit", "轨道终点", "白曜", "科幻", "第 08 话",
        "末班列车驶离月面车站，驾驶员在乘客名单里发现了一个三十年前消失的名字。",
        R.drawable.cover_orbit),
    Book("forest", "纸上森林", "木下灯", "奇幻", "第 05 话",
        "地图上的树一夜之间长出了新枝。年轻的测绘师沿着一条画不完的小路，走进了森林深处。",
        R.drawable.cover_forest),
    Book("platform", "第九站台", "陆岸", "日常", "第 03 话",
        "一场大雨让两位陌生人错过末班车。漫长的清晨，他们在小站一起等雨停。",
        R.drawable.cover_platform),
)

data class ComicSource(
    val id: String,
    val name: String,
    val url: String,
    val adult: Boolean = false,
)

val presetSources = listOf(
    ComicSource("manhuagui", "漫画柜", "https://www.manhuagui.com/"),
    ComicSource("pica", "哔咔漫画", "https://picacomic.com/", adult = true),
    ComicSource("jmcomic", "禁漫天堂", "https://18comic.vip/", adult = true),
    ComicSource("nhentai", "nhentai", "https://nhentai.net/", adult = true),
    ComicSource("ehentai", "E-Hentai", "https://e-hentai.org/", adult = true),
)

fun websiteUri(raw: String): Uri? {
    val input = raw.trim()
    if (input.isEmpty() || input.any { it.isWhitespace() }) return null
    val uri = Uri.parse(if ("://" in input) input else "https://$input")
    return uri.takeIf {
        it.isHierarchical && it.scheme?.lowercase() in listOf("http", "https") &&
            !it.host.isNullOrBlank() && it.userInfo == null
    }
}

class KomicsStore(context: Context) {
    private val prefs = context.getSharedPreferences("komics", Context.MODE_PRIVATE)

    fun favorites(): Set<String> = prefs.getStringSet("favorites", emptySet()).orEmpty().toSet()
    fun saveFavorites(ids: Set<String>) = prefs.edit().putStringSet("favorites", ids).apply()
    fun history(): List<String> =
        prefs.getString("history", "").orEmpty().split(',').filter(String::isNotEmpty)

    fun page(book: Book): Int = prefs.getInt("page-${book.id}", 0).coerceIn(0, 2)

    fun savePage(book: Book, page: Int): List<String> {
        val history = (listOf(book.id) + history().filter { it != book.id }).take(20)
        prefs.edit().putInt("page-${book.id}", page)
            .putString("history", history.joinToString(",")).apply()
        return history
    }

    fun glass(): Boolean = prefs.getBoolean("glass", true)
    fun setGlass(value: Boolean) = prefs.edit().putBoolean("glass", value).apply()
    fun enabledSources(): Set<String> = prefs.getStringSet("sources-enabled", setOf("manhuagui")).orEmpty().toSet()
    fun saveEnabledSources(ids: Set<String>) = prefs.edit().putStringSet("sources-enabled", ids).apply()

    fun customSources(): List<ComicSource> = runCatching {
        val records = JSONArray(prefs.getString("sources-custom", "[]"))
        List(records.length()) { index ->
            val item = records.getJSONObject(index)
            ComicSource(item.getString("id"), item.getString("name"), item.getString("url"))
        }
    }.getOrDefault(emptyList())

    fun saveCustomSources(sources: List<ComicSource>) {
        val records = JSONArray()
        sources.forEach { source ->
            records.put(JSONObject().put("id", source.id).put("name", source.name).put("url", source.url))
        }
        prefs.edit().putString("sources-custom", records.toString()).apply()
    }
}
