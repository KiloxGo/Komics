package com.kiloxgo.komics

import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import java.io.IOException
import java.net.URI

internal data class OnlineBook(val id: String, val title: String, val cover: String?, val status: String)
internal data class OnlineChapter(val id: String, val title: String, val group: String)
internal data class OnlineDetail(val book: OnlineBook, val description: String, val chapters: List<OnlineChapter>)

internal object Manhuagui {
    const val id = "manhuagui"
    private const val origin = "https://www.manhuagui.com"
    private val websiteHosts = setOf("www.manhuagui.com", "manhuagui.com", "m.manhuagui.com")
    private val contentHosts = websiteHosts + "cf.mhgui.com"
    private val bookPath = Regex("/comic/([0-9]{1,12})/")
    private val chapterPath = Regex("/comic/([0-9]{1,12})/([0-9]{1,12})\\.html")
    private val numericId = Regex("[0-9]{1,12}")

    suspend fun search(query: String): List<OnlineBook> = withContext(Dispatchers.IO) {
        val doc = request("$origin/s/${Uri.encode(query.trim())}.html")
        val result = doc.selectFirst(".book-result") ?: throw IOException("无法识别漫画柜的搜索页面")
        val books = result.select("a.bcover[href]").mapNotNull { link ->
            val id = bookPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())?.groupValues?.get(1)
                ?: return@mapNotNull null
            val title = link.attr("title").ifBlank { link.selectFirst("img")?.attr("alt").orEmpty() }
            if (title.isBlank()) return@mapNotNull null
            OnlineBook(id, title, coverUrl(link.selectFirst("img")?.absUrl("src")), link.selectFirst(".tt")?.text().orEmpty())
        }.distinctBy(OnlineBook::id)
        if (books.isEmpty() && !result.text().contains("没有查找到")) {
            throw IOException("漫画柜的搜索结果暂时无法读取")
        }
        books
    }

    suspend fun detail(id: String): OnlineDetail = withContext(Dispatchers.IO) {
        require(numericId.matches(id))
        val doc = request("$origin/comic/$id/")
        val title = doc.selectFirst(".book-title h1")?.text()?.takeIf(String::isNotBlank)
            ?: throw IOException("无法识别漫画柜的作品页面")
        val status = doc.selectFirst(".hcover .text")?.text().orEmpty()
        val book = OnlineBook(id, title, coverUrl(doc.selectFirst(".hcover img")?.absUrl("src")), status)
        val description = doc.selectFirst("#intro-all, #intro-cut")?.text().orEmpty()
        val lists = doc.select(".chapter-list")
        val names = doc.select(".chapter-bar h4, .chapter-bar .title").eachText()
        val chapters = lists.flatMapIndexed { index, list ->
            val group = names.getOrNull(index).orEmpty()
            list.select("a[href]").mapNotNull { link ->
                val match = chapterPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())
                    ?: return@mapNotNull null
                if (match.groupValues[1] != id) return@mapNotNull null
                val name = link.attr("title").ifBlank { link.text() }
                if (name.isBlank()) return@mapNotNull null
                OnlineChapter(match.groupValues[2], name, group)
            }
        }.distinctBy(OnlineChapter::id)
        if (lists.isEmpty()) throw IOException("此作品的章节目录暂时不可用")
        OnlineDetail(book, description, chapters)
    }

    fun readerUrl(bookId: String, chapterId: String): String {
        require(numericId.matches(bookId) && numericId.matches(chapterId))
        return "$origin/comic/$bookId/$chapterId.html"
    }

    fun chapterAt(url: Uri, bookId: String): String? {
        if (url.scheme != "https" || url.host !in websiteHosts || url.userInfo != null) return null
        val route = chapterPath.matchEntire(url.path.orEmpty()) ?: return null
        return route.groupValues[2].takeIf { route.groupValues[1] == bookId }
    }

    private fun coverUrl(url: String?): String? {
        val uri = url?.let(Uri::parse) ?: return null
        return url.takeIf { uri.scheme == "https" && uri.host in contentHosts }
    }

    private fun request(url: String): Document = try {
        Jsoup.connect(url)
            .timeout(12_000)
            .maxBodySize(2_500_000)
            .get()
    } catch (error: org.jsoup.HttpStatusException) {
        throw IOException("漫画柜返回 HTTP ${error.statusCode}，请稍后重试", error)
    } catch (error: IOException) {
        throw IOException("暂时连不上漫画柜，请检查网络后重试", error)
    }
}
