package com.kiloxgo.komics

import android.net.Uri
import okhttp3.HttpUrl
import org.json.JSONObject
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import org.jsoup.nodes.Element
import java.io.IOException
import java.net.URI

internal object Manhuagui : OnlineSource, AccountFavorites {
    override val id = "manhuagui"
    override val name = "漫画柜"
    private const val origin = "https://www.manhuagui.com"
    val imageHosts = listOf("eu", "us", "eu1", "us1", "eu2", "us2", "us3", "i")
    @Volatile private var bestHost = imageHosts.first()
    @Volatile var preferredHost: String? = null
    private val websiteHosts = setOf("www.manhuagui.com", "manhuagui.com", "m.manhuagui.com", "tw.manhuagui.com")
    private val contentHosts = websiteHosts + "cf.mhgui.com"
    private val bookPath = Regex("/comic/([0-9]{1,12})/?")
    private val chapterPath = Regex("/comic/([0-9]{1,12})/([0-9]{1,12})\\.html")
    private val numericId = Regex("[0-9]{1,12}")
    private val packed = Regex(
        """\}\('((?:\\.|[^'\\])*)',(\d+),(\d+),'([A-Za-z0-9+/=]+)'\[""",
    )
    private val imageData = Regex("""SMH\.imgData\((\{.*?\})\)\.preInit""", RegexOption.DOT_MATCHES_ALL)

    // isAdult=1 让 18+ 作品直接显示目录，不出现确认页。
    // 手机浏览器标识会被 301 跳转到 m.manhuagui.com（页面结构不同），所以用桌面浏览器标识。
    private const val desktopAgent =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
    private val headers get() = mapOf("Referer" to "$origin/", "User-Agent" to desktopAgent,
        "Cookie" to listOfNotNull("isAdult=1", userCookie).joinToString("; "))

    override val account: SourceAccount get() = ManhuaguiAccount

    /** 登录后网站下发的 Cookie（“名=值; 名=值”），未登录为 null。 */
    @Volatile internal var userCookie: String? = null

    /** 调用网站的 Ajax 接口，返回 status 为 1 时的结果，否则抛出网站给的提示。 */
    private suspend fun ajax(action: String, form: Map<String, String>): Pair<JSONObject, Map<String, String>> {
        val (code, text, cookies) = Http.post("$origin/tools/submit_ajax.ashx?action=$action", name, form,
            headers + ("X-Requested-With" to "XMLHttpRequest"))
        if (code !in 200..299) throw IOException("$name 返回 HTTP $code")
        val body = parsing(name) { JSONObject(text) }
        if (body.optInt("status") != 1) {
            throw IOException(body.optString("msg").removePrefix("错误提示：").ifBlank { "$name 操作失败" })
        }
        return body to cookies
    }

    internal suspend fun login(username: String, password: String): Map<String, String> {
        if (username.isBlank() || password.isBlank()) throw IOException("请输入用户名和密码")
        userCookie = null
        val (_, cookies) = ajax("user_login", mapOf("txtUserName" to username, "txtPassword" to password, "remember" to "checked"))
        val cookie = cookies.filterValues(String::isNotBlank).entries.joinToString("; ") { "${it.key}=${it.value}" }
        if (cookie.isBlank()) throw IOException("$name 没有返回登录会话")
        userCookie = cookie
        return mapOf("cookie" to cookie, "username" to username)
    }

    override val favoritesReady get() = userCookie != null

    override suspend fun isFavorite(bookId: String): Boolean {
        require(numericId.matches(bookId))
        return runCatching { ajax("user_book_shelf_check", mapOf("book_id" to bookId)) }.isSuccess
    }

    override suspend fun setFavorite(bookId: String, favorite: Boolean) {
        require(numericId.matches(bookId))
        ajax(if (favorite) "user_book_shelf_add" else "user_book_shelf_delete", mapOf("book_id" to bookId))
    }

    /** 网站「我的书架」，每页若干本，链接形如 /comic/<id>/。 */
    override suspend fun favorites(page: Int): List<OnlineBook> {
        val doc = document(if (page <= 1) "$origin/user/book/shelf/" else "$origin/user/book/shelf/$page/")
        return parsing(name) {
            if (doc.selectFirst("form[action*=login], #txtUserName") != null) throw IOException("漫画柜登录已失效，请重新登录")
            doc.select("a[href]:has(img)").mapNotNull { link ->
                val id = bookPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val image = link.selectFirst("img")
                val title = link.attr("title").ifBlank { image?.attr("alt").orEmpty() }.trim()
                if (title.isBlank()) return@mapNotNull null
                OnlineBook(id, title, coverUrl(image), "", Manhuagui.id)
            }.distinctBy(OnlineBook::id)
        }
    }

    override fun coverHeaders() = mapOf("Referer" to "$origin/")

    override suspend fun search(query: String, page: Int): List<OnlineBook> {
        val path = if (page > 1) "${Uri.encode(query.trim())}_p$page" else Uri.encode(query.trim())
        val doc = document("$origin/s/$path.html")
        return parsing(name) {
            val result = doc.selectFirst(".book-result") ?: throw IOException("无法识别漫画柜的搜索页面")
            val books = result.select("a.bcover[href]").mapNotNull { link ->
                val id = bookPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val title = link.attr("title").ifBlank { link.selectFirst("img")?.attr("alt").orEmpty() }
                if (title.isBlank()) return@mapNotNull null
                OnlineBook(id, title, coverUrl(link.selectFirst("img")), link.selectFirst(".tt")?.text().orEmpty(), Manhuagui.id)
            }.distinctBy(OnlineBook::id)
            if (books.isEmpty() && !result.text().contains("没有查找到") && page == 1) {
                throw IOException("漫画柜的搜索结果暂时无法读取")
            }
            books
        }
    }

    private val genres = listOf(
        "rexue" to "热血", "maoxian" to "冒险", "mohuan" to "魔幻", "gaoxiao" to "搞笑", "mengxi" to "萌系",
        "aiqing" to "爱情", "kehuan" to "科幻", "xiaoyuan" to "校园", "shenghuo" to "生活", "baihe" to "百合",
        "danmei" to "耽美", "hougong" to "后宫", "zhiyu" to "治愈", "meishi" to "美食", "tuili" to "推理",
        "xuanyi" to "悬疑", "kongbu" to "恐怖", "gedou" to "格斗", "wuxia" to "武侠", "lishi" to "历史",
        "jingji" to "竞技", "sige" to "四格", "japan" to "日本", "korea" to "韩国", "china" to "内地",
        "hongkong" to "港台", "europe" to "欧美",
    )
    private val listingId = Regex("""(?:[a-z]+/)?(?:update|view)""")

    override suspend fun home(): List<HomeSection> = listOf(
        HomeSection("最近更新", name, browse("update", 1), SourceCategory("update", "最近更新")),
        HomeSection("人气排行", name, browse("view", 1), SourceCategory("view", "人气排行")),
    )

    override suspend fun categories(): List<SourceCategory> =
        listOf(SourceCategory("update", "最近更新"), SourceCategory("view", "人气排行")) +
            genres.map { (slug, title) -> SourceCategory("$slug/update", title) }

    override suspend fun browse(category: String, page: Int): List<OnlineBook> {
        require(listingId.matches(category))
        if (page > 50) return emptyList()
        val doc = document("$origin/list/$category${if (page > 1) "_p$page" else ""}.html")
        return parsing(name) {
            val items = doc.select("#contList > li")
            if (items.isEmpty() && page == 1) throw IOException("漫画柜的分类页面暂时无法识别")
            items.mapNotNull { item ->
                val link = item.selectFirst("a.bcover[href]") ?: return@mapNotNull null
                val id = bookPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())?.groupValues?.get(1)
                    ?: return@mapNotNull null
                val title = link.attr("title").ifBlank { item.selectFirst("p a")?.text().orEmpty() }
                OnlineBook(id, title, coverUrl(link.selectFirst("img")), link.selectFirst(".tt")?.text().orEmpty(), Manhuagui.id)
            }.distinctBy(OnlineBook::id)
        }
    }

    override suspend fun detail(bookId: String): OnlineDetail {
        require(numericId.matches(bookId))
        val doc = document("$origin/comic/$bookId/")
        return parsing(name) {
            val title = doc.selectFirst(".book-title h1")?.text()?.takeIf(String::isNotBlank)
                ?: throw IOException("无法识别漫画柜的作品页面")
            val status = doc.selectFirst(".hcover .text")?.text().orEmpty()
            val author = doc.select(".detail-list a[href^=/author/]").eachText().joinToString(" / ")
            val tags = doc.select(".detail-list a[href^=/list/]").eachText().distinct()
            val book = OnlineBook(bookId, title, coverUrl(doc.selectFirst(".hcover img")), status, id, author)
            val description = doc.selectFirst("#intro-all, #intro-cut")?.text().orEmpty()
            // 18+ 作品的目录被 lz-string 压缩后放在隐藏字段里。
            val listRoot: Element = doc.selectFirst("#__VIEWSTATE")?.attr("value")?.takeIf(String::isNotBlank)
                ?.let(LZString::decompressFromBase64)
                ?.let { Jsoup.parseBodyFragment(it, "$origin/").body() }
                ?: doc
            val lists = listRoot.select(".chapter-list")
            val names = (listRoot.select("h4").eachText().takeIf { it.isNotEmpty() }
                ?: doc.select(".chapter-bar h4, .chapter-bar .title").eachText())
            val chapters = lists.flatMapIndexed { index, list ->
                val group = names.getOrNull(index).orEmpty()
                list.select("a[href]").mapNotNull { link ->
                    val match = chapterPath.matchEntire(URI(link.absUrl("href")).path.orEmpty())
                        ?: return@mapNotNull null
                    if (match.groupValues[1] != bookId) return@mapNotNull null
                    val chapterName = link.attr("title").ifBlank { link.text() }
                    if (chapterName.isBlank()) return@mapNotNull null
                    OnlineChapter(match.groupValues[2], chapterName, group)
                }
            }.distinctBy(OnlineChapter::id)
            if (chapters.isEmpty()) throw IOException("此作品的章节目录暂时不可用")
            OnlineDetail(book, description, ChapterOrder.fromManhuagui(chapters), tags)
        }
    }

    override suspend fun pages(bookId: String, chapterId: String): List<PageImage> {
        require(numericId.matches(bookId) && numericId.matches(chapterId))
        val html = Http.text(readerUrl(bookId, chapterId), name, headers, Http.plain)
        return parsing(name) {
            val match = packed.find(html) ?: throw IOException("没有找到章节图片数据，可能需要稍后重试")
            val payload = match.groupValues[1].replace("\\'", "'").replace("\\\\", "\\")
            val words = LZString.decompressFromBase64(match.groupValues[4])
                ?: throw IOException("章节图片数据解压失败")
            val script = JsUnpacker.unpack(payload, match.groupValues[2].toInt(), match.groupValues[3].toInt(),
                words.split('|'))
            val json = JSONObject(imageData.find(script)?.groupValues?.get(1)
                ?: throw IOException("章节图片数据解析失败"))
            val path = json.getString("path")
            val sl = json.optJSONObject("sl")
            val query = sl?.let { data ->
                data.keys().asSequence().joinToString("&") { key ->
                    "${Uri.encode(key)}=${Uri.encode(data.getString(key))}"
                }
            }
            val files = json.getJSONArray("files")
            List(files.length()) { index ->
                val fileName = files.getString(index)
                PageImage("$id:$bookId:$chapterId:$index:$fileName") {
                    val hosts = (listOf(preferredHost ?: bestHost) + imageHosts).distinct().take(4)
                    val urls = hosts.map { imageUrl(it, path, fileName, query).toString() }
                    ImageRequest(urls.first(), mapOf("Referer" to "$origin/"),
                        fallbackUrls = urls.drop(1), onLoaded = { bestHost = URI(it).host.substringBefore('.') })
                }
            }
        }
    }

    // 图片清单的目录和文件名可能同时包含原始字符与已有的百分号编码。
    internal fun imageUrl(host: String, path: String, fileName: String, query: String?): HttpUrl =
        HttpUrl.Builder()
            .scheme("https")
            .host("$host.hamreus.com")
            .encodedPath(path)
            .addEncodedPathSegment(fileName)
            .encodedQuery(query)
            .build()

    fun readerUrl(bookId: String, chapterId: String) = "$origin/comic/$bookId/$chapterId.html"

    private fun coverUrl(image: Element?): String? {
        val raw = image?.attr("data-src")?.takeIf(String::isNotBlank)?.let { image.absUrl("data-src") }
            ?: image?.absUrl("src") ?: return null
        val url = if (raw.startsWith("//")) "https:$raw" else raw
        val uri = Uri.parse(url)
        return url.takeIf { uri.scheme == "https" && uri.host in contentHosts }
    }

    private suspend fun document(url: String): Document = Jsoup.parse(Http.text(url, name, headers, Http.plain), url)
}


/** 漫画柜账户：保存网站下发的登录 Cookie，不保存密码。 */
internal object ManhuaguiAccount : SourceAccount {
    override val id = "manhuagui"
    override val hint = "登录后「收藏」会同步到漫画柜的「我的书架」。密码只用于本次登录，应用只保存登录 Cookie。"
    override val fields = listOf(AccountField("username", "用户名"), AccountField("password", "密码", secret = true))
    @Volatile private var username: String? = null

    override suspend fun signIn(values: Map<String, String>): Map<String, String> =
        Manhuagui.login(values["username"].orEmpty().trim(), values["password"].orEmpty()).also { username = it["username"] }

    override fun restore(saved: Map<String, String>) {
        Manhuagui.userCookie = saved["cookie"]?.takeIf(String::isNotBlank)
        username = saved["username"]
    }

    override fun summary(): String? = Manhuagui.userCookie?.let { "已登录 ${username.orEmpty()}".trim() }

    override fun signOut() {
        Manhuagui.userCookie = null
        username = null
    }
}
