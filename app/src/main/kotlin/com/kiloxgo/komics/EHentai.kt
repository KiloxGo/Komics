package com.kiloxgo.komics

import android.net.Uri
import android.util.LruCache
import org.jsoup.Jsoup
import org.jsoup.nodes.Document
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.CookieJar
import okhttp3.FormBody
import okhttp3.Request
import java.io.IOException

internal object EHentai : EHentaiSite("ehentai", "E-Hentai", "https://e-hentai.org")

/** 里站与表站页面结构相同，需要登录 Cookie，并且账户要有里站权限。 */
internal object ExHentai : EHentaiSite("exhentai", "ExHentai", "https://exhentai.org") {
    override fun ready() {
        if (!EHentaiAccount.signedIn) throw IOException("请先在「漫画来源」里登录 E-Hentai 账户")
    }
}

/** E-Hentai 网页解析。图库 ID 记为 "gid/token"，整本作为一章。 */
internal open class EHentaiSite(
    final override val id: String,
    final override val name: String,
    private val origin: String,
) : OnlineSource, AccountFavorites {
    override val adult = true
    override val account: SourceAccount get() = EHentaiAccount
    private val galleryPath = Regex("""/g/([0-9]+)/([0-9a-f]+)/?""")
    private val galleryKey = Regex("""[0-9]+/[0-9a-f]+""")
    private val cssUrl = Regex("""url\(([^)]+)\)""")
    private val pageCount = Regex("""([0-9,]+)\s*pages?""")
    private val pageLinks = LruCache<String, List<String>>(16)

    // nw=1 跳过内容提醒页。
    private fun headers() = mapOf("Cookie" to EHentaiAccount.cookie(), "Referer" to "$origin/")

    override fun coverHeaders() = mapOf("Referer" to "$origin/")

    protected open fun ready() = Unit

    private suspend fun document(url: String): Document {
        ready()
        if (Uri.parse(url).host != Uri.parse(origin).host) throw IOException("图册链接无效")
        val text = Http.text(url, name, headers(), Http.plain)
        if (text.isBlank()) throw IOException("$name 返回了空白页面，账户可能没有里站权限")
        if (text.startsWith("Your IP address has been temporarily banned")) {
            throw IOException("$name 暂时封禁了当前 IP，请稍后再试")
        }
        return Jsoup.parse(text, url)
    }

    override suspend fun search(query: String, page: Int): List<OnlineBook> {
        galleryPath.find(query)?.let { match ->
            if (page > 1) return emptyList()
            return listOf(detail("${match.groupValues[1]}/${match.groupValues[2]}").book)
        }
        return listing("$origin/?f_search=${Uri.encode(query.trim())}", page)
    }

    /** 列表页用 next=<gid> 游标翻页：记下每个列表上一页的「下一页」链接。 */
    private val nextPages = LruCache<String, String>(64)
    override fun invalidateCache() {
        pageLinks.evictAll()
        nextPages.evictAll()
    }

    private suspend fun listing(firstUrl: String, page: Int): List<OnlineBook> {
        val url = if (page <= 1) firstUrl else nextPages.get("$firstUrl#${page - 1}") ?: return emptyList()
        val doc = document(url)
        return parsing(name) {
            doc.selectFirst("a#unext[href], a#dnext[href]")?.absUrl("href")?.takeIf(String::isNotBlank)
                ?.let { nextPages.put("$firstUrl#$page", it) }
            val books = doc.select(".itg .glink").mapNotNull { title ->
                val link = title.closest("a") ?: title.parent()?.closest("a") ?: return@mapNotNull null
                val match = galleryPath.find(link.absUrl("href")) ?: return@mapNotNull null
                val row = title.closest("tr") ?: title.closest(".gl1t")
                val image = row?.selectFirst(".glthumb img, .gl1e img, .gl3t img, img")
                val cover = image?.attr("data-src")?.takeIf(String::isNotBlank) ?: image?.attr("src")
                val category = row?.selectFirst(".cn, .cs")?.text().orEmpty()
                val count = row?.text()?.let { pageCount.find(it)?.groupValues?.get(1) }
                OnlineBook(
                    id = "${match.groupValues[1]}/${match.groupValues[2]}",
                    title = title.text(),
                    cover = cover?.takeIf { it.startsWith("https://") },
                    status = listOfNotNull(category.ifBlank { null }, count?.let { "$it 页" }).joinToString(" · "),
                    source = id,
                    author = row?.selectFirst("a[href*=/uploader/]")?.text().orEmpty(),
                )
            }.distinctBy(OnlineBook::id)
            if (books.isEmpty() && doc.selectFirst(".itg") == null && !doc.text().contains("No hits found")) {
                throw IOException("$name 的列表页面暂时无法识别")
            }
            books
        }
    }

    private val categoryBits = listOf(
        "Doujinshi" to 2, "Manga" to 4, "Artist CG" to 8, "Game CG" to 16, "Western" to 512,
        "Non-H" to 256, "Image Set" to 32, "Cosplay" to 64, "Asian Porn" to 128, "Misc" to 1,
    )

    override suspend fun home(): List<HomeSection> = listOf(
        HomeSection("当前热门", name, listing("$origin/popular", 1)),
        HomeSection("最新上传", name, listing("$origin/", 1), SourceCategory("latest", "最新上传")),
    ).filter { it.books.isNotEmpty() }

    override suspend fun categories(): List<SourceCategory> =
        listOf(SourceCategory("latest", "最新上传"), SourceCategory("popular", "当前热门")) +
            categoryBits.map { (title, bit) -> SourceCategory(bit.toString(), title) }

    override suspend fun browse(category: String, page: Int): List<OnlineBook> = when (category) {
        "latest" -> listing("$origin/", page)
        "popular" -> if (page > 1) emptyList() else listing("$origin/popular", 1)
        else -> {
            val bit = category.toIntOrNull()?.takeIf { value -> categoryBits.any { it.second == value } }
                ?: throw IOException("未知的 $name 分类")
            // f_cats 是要排除的分类位。
            listing("$origin/?f_cats=${1023 - bit}", page)
        }
    }

    override val favoritesReady get() = EHentaiAccount.signedIn

    override suspend fun isFavorite(bookId: String): Boolean {
        require(galleryKey.matches(bookId))
        // 图库页的收藏链接：未收藏时写着 Add to Favorites，已收藏时显示所在收藏夹名称。
        val link = document("$origin/g/$bookId/").selectFirst("#favoritelink")?.text().orEmpty()
        return link.isNotBlank() && !link.contains("Add to Favorites", ignoreCase = true)
    }

    override suspend fun setFavorite(bookId: String, favorite: Boolean) {
        require(galleryKey.matches(bookId))
        ready()
        val (gid, token) = bookId.split('/', limit = 2)
        val form = mapOf("favcat" to if (favorite) "0" else "favdel", "favnote" to "", "update" to "1",
            "apply" to if (favorite) "Add to Favorites" else "Apply Changes")
        val (code, _, _) = Http.post("$origin/gallerypopups.php?gid=$gid&t=$token&act=addfav", name, form, headers())
        if (code !in 200..399) throw IOException("$name 收藏失败（HTTP $code）")
    }

    override suspend fun favorites(page: Int): List<OnlineBook> = listing("$origin/favorites.php", page)

    override suspend fun detail(bookId: String): OnlineDetail {
        require(galleryKey.matches(bookId))
        val doc = document("$origin/g/$bookId/")
        return parsing(name) {
            val title = doc.selectFirst("#gj")?.text()?.takeIf(String::isNotBlank)
                ?: doc.selectFirst("#gn")?.text()?.takeIf(String::isNotBlank)
                ?: throw IOException("无法识别 E-Hentai 的图库页面")
            val cover = doc.selectFirst("#gd1 div")?.attr("style")
                ?.let { cssUrl.find(it)?.groupValues?.get(1)?.trim('\'', '"') }
            val pages = doc.select("#gdd tr").firstNotNullOfOrNull { row ->
                pageCount.find(row.text())?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
            } ?: 0
            val category = doc.selectFirst("#gdc")?.text().orEmpty()
            val rows = doc.select("#taglist tr").associate { row ->
                row.selectFirst("td.tc")?.text().orEmpty().removeSuffix(":") to row.select("td:not(.tc) a").eachText()
            }
            val author = (rows["artist"] ?: rows["group"]).orEmpty().joinToString(" / ")
            val description = rows.filterKeys { it in setOf("parody", "character", "language") }
                .entries.joinToString("\n") { "${it.key}：${it.value.joinToString("、")}" }
            val tags = rows.filterKeys { it !in setOf("parody", "character", "language", "artist", "group") }
                .values.flatten()
            val book = OnlineBook(bookId, title, cover, listOf(category, "$pages 页").filter(String::isNotBlank)
                .joinToString(" · "), id, author)
            OnlineDetail(book, description, listOf(OnlineChapter("0", "全本 · $pages 页", "")), tags)
        }
    }

    override suspend fun pages(bookId: String, chapterId: String): List<PageImage> {
        require(galleryKey.matches(bookId))
        val links = pageLinks.get(bookId) ?: collectLinks(bookId).also { pageLinks.put(bookId, it) }
        return links.map { link ->
            PageImage(link) {
                val doc = document(link)
                val src = parsing(name) {
                    doc.selectFirst("img#img")?.absUrl("src")?.takeIf(String::isNotBlank)
                        ?: throw IOException("这一页的图片地址没有找到")
                }
                val imageHeaders = if (Uri.parse(src).host == Uri.parse(origin).host) headers() else emptyMap()
                ImageRequest(src, imageHeaders + ("Referer" to link))
            }
        }
    }

    private suspend fun collectLinks(bookId: String): List<String> {
        val links = LinkedHashSet<String>()
        var index = 0
        var total = Int.MAX_VALUE
        while (links.size < total && index < 500) {
            val doc = document("$origin/g/$bookId/?p=$index")
            val found = parsing(name) {
                if (total == Int.MAX_VALUE) {
                    total = doc.select("#gdd tr").firstNotNullOfOrNull { row ->
                        pageCount.find(row.text())?.groupValues?.get(1)?.replace(",", "")?.toIntOrNull()
                    } ?: 0
                }
                doc.select("#gdt a[href]").map { it.absUrl("href") }.filter { "/s/" in it }
            }
            if (!links.addAll(found)) break
            index++
        }
        if (links.isEmpty()) throw IOException("这个图库没有可读取的页面")
        return links.toList()
    }
}

/** 表站和里站共用的 E-Hentai 账户：保存论坛登录得到的 ipb_member_id、ipb_pass_hash 和里站的 igneous。 */
internal object EHentaiAccount : SourceAccount {
    override val id = "ehentai"
    override val hint = "登录后可浏览里站 ExHentai。可以填用户名和密码，" +
        "也可以从浏览器复制 ipb_member_id 和 ipb_pass_hash（论坛登录要验证码时用后者）。密码不会保存。"
    override val fields = listOf(
        AccountField("username", "用户名"),
        AccountField("password", "密码", secret = true),
        AccountField("ipb_member_id", "ipb_member_id"),
        AccountField("ipb_pass_hash", "ipb_pass_hash"),
        AccountField("igneous", "igneous（可选）"),
    )

    @Volatile private var cookies: Map<String, String> = emptyMap()
    val signedIn get() = cookies["ipb_member_id"] != null && cookies["ipb_pass_hash"] != null

    private val raw = Http.client.newBuilder().cookieJar(CookieJar.NO_COOKIES).followRedirects(false).build()

    fun cookie(): String = (mapOf("nw" to "1") + cookies).entries.joinToString("; ") { "${it.key}=${it.value}" }

    override fun restore(saved: Map<String, String>) {
        cookies = saved.filterKeys { it in setOf("ipb_member_id", "ipb_pass_hash", "igneous", "user") }
            .filterValues(String::isNotBlank)
    }

    override fun summary(): String? = if (signedIn) {
        val user = cookies["user"]?.let { " $it" }.orEmpty()
        "已登录$user · " + if (cookies["igneous"] != null) "可访问里站" else "尚未取得里站权限"
    } else null

    override fun signOut() {
        cookies = emptyMap()
    }

    private suspend fun setCookies(request: Request): Pair<Int, Map<String, String>> = withContext(Dispatchers.IO) {
        try {
            raw.newCall(request).execute().use { response ->
                response.code to response.headers("Set-Cookie").mapNotNull { header ->
                    val pair = header.substringBefore(';').split('=', limit = 2)
                    if (pair.size == 2 && pair[1].isNotBlank() && pair[1] != "deleted" && pair[1] != "mystery") {
                        pair[0].trim() to pair[1].trim()
                    } else null
                }.toMap()
            }
        } catch (error: IOException) {
            throw IOException("暂时连不上 E-Hentai，请检查网络后重试", error)
        }
    }

    override suspend fun signIn(values: Map<String, String>): Map<String, String> {
        val found = mutableMapOf<String, String>()
        val member = values["ipb_member_id"].orEmpty().trim()
        val hash = values["ipb_pass_hash"].orEmpty().trim()
        val username = values["username"].orEmpty().trim()
        val password = values["password"].orEmpty()
        when {
            member.isNotEmpty() && hash.isNotEmpty() -> {
                if (!member.all(Char::isDigit)) throw IOException("ipb_member_id 应为数字")
                found["ipb_member_id"] = member
                found["ipb_pass_hash"] = hash
            }
            username.isNotEmpty() && password.isNotEmpty() -> {
                val form = FormBody.Builder()
                    .add("referer", "https://forums.e-hentai.org/index.php?")
                    .add("b", "").add("bt", "")
                    .add("UserName", username).add("PassWord", password).add("CookieDate", "1")
                    .build()
                val request = Http.builder("https://forums.e-hentai.org/index.php?act=Login&CODE=01").post(form).build()
                val (_, set) = setCookies(request)
                if (set["ipb_member_id"] == null || set["ipb_pass_hash"] == null) {
                    throw IOException("论坛登录没有成功。可能需要验证码，请改填浏览器里的 ipb_member_id 和 ipb_pass_hash")
                }
                found["ipb_member_id"] = set.getValue("ipb_member_id")
                found["ipb_pass_hash"] = set.getValue("ipb_pass_hash")
                found["user"] = username
            }
            else -> throw IOException("请填写用户名和密码，或 ipb_member_id 和 ipb_pass_hash")
        }
        values["igneous"]?.trim()?.takeIf(String::isNotEmpty)?.let { found["igneous"] = it }
        // 访问里站首页换取 igneous；没有里站权限的账户会得到空白页。
        if (found["igneous"] == null) {
            val cookie = found.entries.joinToString("; ") { "${it.key}=${it.value}" }
            val (_, set) = setCookies(Http.builder("https://exhentai.org/").header("Cookie", cookie).build())
            set["igneous"]?.let { found["igneous"] = it }
        }
        cookies = found
        return found
    }
}
