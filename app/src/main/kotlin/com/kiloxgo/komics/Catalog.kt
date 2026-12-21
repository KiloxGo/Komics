package com.kiloxgo.komics

import android.content.Context
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.IOException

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
    ComicSource("exhentai", "ExHentai", "https://exhentai.org/", adult = true),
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

/** 一本书读到哪里。page 从 0 开始。 */
internal data class ReadingProgress(
    val book: OnlineBook,
    val chapterId: String,
    val chapterTitle: String,
    val page: Int,
    val pageCount: Int,
    val readAt: Long,
)

/** 收藏、阅读进度、浏览记录和设置。列表都放在 Compose 状态里，界面会随修改自动刷新。 */
internal class KomicsStore(context: Context) {
    private val prefs = context.getSharedPreferences("komics", Context.MODE_PRIVATE)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var favorites by mutableStateOf(readBooks("online-favorites"))
        private set
    var progress by mutableStateOf(readProgress())
        private set
    var history by mutableStateOf(readBooks("online-history"))
        private set
    var enabledSources by mutableStateOf(
        prefs.getStringSet("sources-enabled", setOf("manhuagui")).orEmpty().toSet())
        private set
    var glass by mutableStateOf(prefs.getBoolean("glass", true))
        private set

    var readerWidth by mutableStateOf(prefs.getInt("reader-width", 0).coerceIn(0, 2))
        private set

    fun updateReaderWidth(value: Int) {
        readerWidth = value
        prefs.edit().putInt("reader-width", value).apply()
    }

    /** 阅读模式：true 为左右翻页，false 为垂直滚动。 */
    var readerPaged by mutableStateOf(prefs.getBoolean("reader-paged", false))
        private set
    /** 阅读方向：true 为从右到左（日漫习惯）。 */
    var readerRtl by mutableStateOf(prefs.getBoolean("reader-rtl", false))
        private set
    /** 点按翻页：true 为点右侧翻下一页。 */
    var tapNextOnRight by mutableStateOf(prefs.getBoolean("reader-tap-right", true))
        private set

    fun updateReader(paged: Boolean = readerPaged, rtl: Boolean = readerRtl, nextOnRight: Boolean = tapNextOnRight) {
        readerPaged = paged
        readerRtl = rtl
        tapNextOnRight = nextOnRight
        prefs.edit().putBoolean("reader-paged", paged).putBoolean("reader-rtl", rtl)
            .putBoolean("reader-tap-right", nextOnRight).apply()
    }

    fun isFavorite(book: OnlineBook) = favorites.any { it.key == book.key }

    fun setFavorite(book: OnlineBook, favorite: Boolean) {
        if (isFavorite(book) != favorite) toggleFavorite(book)
    }

    fun toggleFavorite(book: OnlineBook) {
        favorites = if (isFavorite(book)) favorites.filter { it.key != book.key } else listOf(book) + favorites
        writeBooks("online-favorites", favorites)
    }

    var syncingFavorites by mutableStateOf(setOf<String>())
        private set

    fun syncFavorite(book: OnlineBook, target: Boolean, onMessage: (String) -> Unit) {
        val remote = Sources.get(book.source) as? AccountFavorites
        if (remote?.favoritesReady != true) {
            setFavorite(book, target)
            return
        }
        if (book.key in syncingFavorites) return
        syncingFavorites = syncingFavorites + book.key
        scope.launch {
            try {
                remote.setFavorite(book.id, target)
                setFavorite(book, target)
                onMessage(if (target) "已同步收藏" else "已同步取消收藏")
            } catch (error: IOException) {
                onMessage("收藏同步失败：${error.message ?: "请稍后重试"}")
            } finally {
                syncingFavorites = syncingFavorites - book.key
            }
        }
    }

    fun progressOf(book: OnlineBook): ReadingProgress? = progress.find { it.book.key == book.key }

    fun saveProgress(entry: ReadingProgress) {
        progress = (listOf(entry) + progress.filter { it.book.key != entry.book.key })
        prefs.edit().putString("progress:${entry.book.key}", progressJson(entry).toString()).apply()
    }

    fun removeProgress(book: OnlineBook) {
        progress = progress.filter { it.book.key != book.key }
        prefs.edit().remove("progress:${book.key}").apply()
    }

    private fun progressJson(item: ReadingProgress) = JSONObject().put("book", bookJson(item.book))
        .put("chapterId", item.chapterId).put("chapterTitle", item.chapterTitle)
        .put("page", item.page).put("pageCount", item.pageCount).put("readAt", item.readAt)

    fun addHistory(book: OnlineBook) {
        history = (listOf(book) + history.filter { it.key != book.key }).take(300)
        writeBooks("online-history", history)
    }

    fun clearHistory() {
        history = emptyList()
        prefs.edit().remove("online-history").apply()
    }

    fun updateGlass(value: Boolean) {
        glass = value
        prefs.edit().putBoolean("glass", value).apply()
    }

    fun setSourceEnabled(id: String, active: Boolean) {
        enabledSources = if (active) enabledSources + id else enabledSources - id
        prefs.edit().putStringSet("sources-enabled", enabledSources).apply()
    }

    /** 来源的单项设置，例如哔咔画质、禁漫分流。 */
    fun option(sourceId: String, key: String): String? = prefs.getString("option-$sourceId-$key", null)

    fun setOption(sourceId: String, key: String, value: String?) {
        prefs.edit().apply { if (value == null) remove("option-$sourceId-$key") else putString("option-$sourceId-$key", value) }.apply()
        applyOptions()
    }

    var blocked by mutableStateOf(readBlocked())
        private set

    private fun readBlocked(): Map<String, List<String>> = runCatching {
        val record = JSONObject(prefs.getString("blocked", "{}").orEmpty())
        record.keys().asSequence().associateWith { key ->
            val array = record.getJSONArray(key)
            List(array.length()) { array.getString(it) }
        }
    }.getOrDefault(emptyMap())

    fun setBlocked(sourceId: String, words: List<String>) {
        blocked = (blocked - sourceId) + if (words.isEmpty()) emptyMap() else mapOf(sourceId to words)
        val record = JSONObject()
        blocked.forEach { (key, list) -> record.put(key, org.json.JSONArray(list)) }
        prefs.edit().putString("blocked", record.toString()).apply()
        Blocking.rules = blocked
        Feeds.invalidate(sourceId)
    }

    /** 把保存的设置交给各来源。启动时和每次修改后调用。 */
    fun applyOptions() {
        Manhuagui.preferredHost = option("manhuagui", "host")
        Pica.quality = option("pica", "quality") ?: "original"
        JmComic.preferredHost = option("jmcomic", "host")
        Blocking.rules = blocked
    }

    fun account(id: String): Map<String, String> = runCatching {
        val record = JSONObject(prefs.getString("account-$id", "{}").orEmpty())
        record.keys().asSequence().associateWith { record.getString(it) }
    }.getOrDefault(emptyMap())

    /** 登录或退出时加一，读它的界面（如书库的账户收藏）会随之刷新。 */
    var accountsRevision by mutableStateOf(0)
        private set

    fun saveAccount(id: String, values: Map<String, String>) {
        val editor = prefs.edit()
        if (values.isEmpty()) editor.remove("account-$id") else editor.putString("account-$id", JSONObject(values).toString())
        editor.apply()
        accountsRevision++
        Images.clear()
        Sources.native.filter { it.account?.id == id }.forEach { Feeds.invalidate(it.id) }
    }

    private fun bookJson(book: OnlineBook) = JSONObject().put("id", book.id).put("title", book.title)
        .put("cover", book.cover ?: "").put("status", book.status).put("source", book.source).put("author", book.author)

    private fun bookOf(item: JSONObject) = OnlineBook(item.getString("id"), item.getString("title"),
        item.optString("cover").takeIf(String::isNotBlank), item.optString("status"), item.getString("source"),
        item.optString("author"))

    private fun readBooks(key: String): List<OnlineBook> = runCatching {
        val records = JSONArray(prefs.getString(key, "[]"))
        List(records.length()) { bookOf(records.getJSONObject(it)) }
    }.getOrDefault(emptyList())

    private fun writeBooks(key: String, books: List<OnlineBook>) {
        val records = JSONArray()
        books.forEach { records.put(bookJson(it)) }
        prefs.edit().putString(key, records.toString()).apply()
    }

    private fun progressOf(item: JSONObject) = ReadingProgress(bookOf(item.getJSONObject("book")), item.getString("chapterId"),
        item.optString("chapterTitle"), item.optInt("page"), item.optInt("pageCount"), item.optLong("readAt"))

    private fun readProgress(): List<ReadingProgress> {
        if (prefs.contains("online-progress")) {
            val records = JSONArray(prefs.getString("online-progress", "[]"))
            val editor = prefs.edit()
            for (index in 0 until records.length()) {
                val item = progressOf(records.getJSONObject(index))
                if (!prefs.contains("progress:${item.book.key}"))
                    editor.putString("progress:${item.book.key}", progressJson(item).toString())
            }
            editor.remove("online-progress").apply()
        }
        return prefs.all.entries.filter { it.key.startsWith("progress:") }
            .mapNotNull { runCatching { progressOf(JSONObject(it.value as String)) }.getOrNull() }
            .sortedByDescending(ReadingProgress::readAt)
    }
}
