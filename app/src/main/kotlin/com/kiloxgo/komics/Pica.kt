package com.kiloxgo.komics

import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.IOException
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * 哔咔漫画 App API。每个请求按「路径 + 时间 + nonce + 方法 + api-key」做 HMAC-SHA256 签名，
 * 除登录外都要带登录得到的 token。章节 ID 记为 ep 的 order，页面按 order 分页拉取。
 */
internal object Pica : OnlineSource, SourceAccount, AccountFavorites {
    override val id = "pica"
    override val name = "哔咔漫画"
    override val adult = true
    override val account: SourceAccount get() = this
    // id 同时用作账户的存储键。

    private const val base = "https://picaapi.picacomic.com/"
    private const val apiKey = "C69BAF41DA5ABD1FFEDC6D2FEA56B"
    private const val secret = "~d}\$Q7\$eIni=V)9\\RK/P.RM4;9[7|@/CA}b~OW!3?EV`:<>M7pddUBL5n|0/*Cn"
    private val json = "application/json; charset=UTF-8".toMediaType()
    private val directId = Regex("""^[0-9a-f]{24}$""")

    @Volatile private var token: String? = null
    @Volatile private var user: String? = null
    var onSessionExpired: () -> Unit = {}

    /** 图片质量：original、high、medium、low。 */
    @Volatile var quality: String = "original"

    override val hint = "哔咔需要登录后才能搜索和阅读。密码只用于本次登录，应用只保存登录令牌。"
    override val fields = listOf(AccountField("email", "用户名或邮箱"), AccountField("password", "密码", secret = true))

    override fun restore(saved: Map<String, String>) {
        token = saved["token"]?.takeIf(String::isNotBlank)
        user = saved["email"]
    }

    override fun summary(): String? = token?.let { "已登录 ${user.orEmpty()}".trim() }

    override suspend fun profile(): List<Pair<String, String>> {
        val user = call("GET", "users/profile").optJSONObject("user") ?: throw IOException("$name 的账户资料无法识别")
        return parsing(name) {
            listOfNotNull(
                user.optString("name").takeIf(String::isNotBlank)?.let { "昵称" to it },
                user.optString("_id").takeIf(String::isNotBlank)?.let { "用户 ID" to it },
                "等级" to "Lv.${user.optInt("level")}",
                "经验值" to user.optInt("exp").toString(),
                user.optString("slogan").takeIf { it.isNotBlank() && it != "null" }?.let { "个人简介" to it },
            )
        }
    }

    override fun signOut() {
        token = null
        user = null
    }

    override suspend fun signIn(values: Map<String, String>): Map<String, String> {
        val email = values["email"].orEmpty().trim()
        val password = values["password"].orEmpty()
        if (email.isEmpty() || password.isEmpty()) throw IOException("请输入哔咔的用户名和密码")
        val body = JSONObject().put("email", email).put("password", password).toString()
        val data = call("POST", "auth/sign-in", body, authorized = false)
        val newToken = parsing(name) { data.getString("token") }
        token = newToken
        user = email
        return mapOf("token" to newToken, "email" to email)
    }

    private fun signature(path: String, time: String, nonce: String, method: String): String {
        val raw = (path + time + nonce + method + apiKey).lowercase()
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(), "HmacSHA256"))
        return mac.doFinal(raw.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    /** 发请求并返回响应里的 data 对象。 */
    private suspend fun call(method: String, path: String, body: String? = null, authorized: Boolean = true): JSONObject {
        val currentToken = token
        if (authorized && currentToken == null) throw IOException("请先在「漫画来源」里登录哔咔")
        val time = (System.currentTimeMillis() / 1000).toString()
        val nonce = UUID.randomUUID().toString().replace("-", "")
        val builder = Http.builder(base + path)
            .header("api-key", apiKey)
            .header("accept", "application/vnd.picacomic.com.v1+json")
            .header("app-channel", "2")
            .header("time", time)
            .header("nonce", nonce)
            .header("signature", signature(path, time, nonce, method))
            .header("app-version", "2.2.1.2.3.3")
            .header("app-uuid", "defaultUuidString")
            .header("app-platform", "android")
            .header("app-build-version", "44")
            .header("image-quality", quality)
            .header("User-Agent", "okhttp/3.8.1")
        if (authorized && currentToken != null) builder.header("authorization", currentToken)
        builder.method(method, body?.toRequestBody(json))
        val (code, text) = Http.send(builder.build(), name)
        if (code == 401) {
            if (authorized && token == currentToken) {
                signOut()
                onSessionExpired()
            }
            throw IOException(if (authorized) "哔咔登录已过期，请重新登录" else "哔咔用户名或密码不正确")
        }
        val result = parsing(name) { JSONObject(text.ifBlank { "{}" }) }
        if (code !in 200..299) {
            val message = result.optString("message").takeIf { it.isNotBlank() && it != "null" }
            throw IOException("哔咔返回 HTTP $code${message?.let { "：$it" }.orEmpty()}")
        }
        return parsing(name) { result.getJSONObject("data") }
    }

    private fun image(media: JSONObject?): String? {
        media ?: return null
        val server = media.optString("fileServer").trimEnd('/').takeIf(String::isNotBlank) ?: return null
        val path = media.optString("path").takeIf(String::isNotBlank) ?: return null
        return if ("/static/" in server) "$server/$path" else "$server/static/$path"
    }

    private fun book(item: JSONObject, comicId: String = item.getString("_id")): OnlineBook {
        val pages = item.optInt("pagesCount")
        val eps = item.optInt("epsCount")
        val status = listOfNotNull(
            item.optString("author").takeIf { it.isNotBlank() && it != "null" },
            eps.takeIf { it > 0 }?.let { "$it 话" },
            pages.takeIf { it > 0 }?.let { "$it 页" },
            if (item.optBoolean("finished")) "完结" else null,
        ).joinToString(" · ")
        val author = item.optString("author").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
        return OnlineBook(comicId, item.getString("title"), image(item.optJSONObject("thumb")), status, id, author)
    }

    private fun books(array: org.json.JSONArray?): List<OnlineBook> =
        array?.let { list -> List(list.length()) { book(list.getJSONObject(it)) } }.orEmpty()

    private val rankings = listOf("H24" to "日榜", "D7" to "周榜", "D30" to "月榜")

    override suspend fun home(): List<HomeSection> {
        val sections = mutableListOf<HomeSection>()
        val day = call("GET", "comics/leaderboard?tt=H24&ct=VC")
        sections += HomeSection("哔咔日榜", name, parsing(name) { books(day.optJSONArray("comics")) },
            SourceCategory("rank:H24", "日榜"))
        runCatching { call("GET", "collections") }.getOrNull()?.let { data ->
            parsing(name) {
                val collections = data.optJSONArray("collections") ?: org.json.JSONArray()
                repeat(collections.length()) { index ->
                    val item = collections.getJSONObject(index)
                    sections += HomeSection(item.optString("title"), name, books(item.optJSONArray("comics")))
                }
            }
        }
        return sections.filter { it.books.isNotEmpty() }
    }

    override suspend fun categories(): List<SourceCategory> {
        val data = call("GET", "categories")
        return rankings.map { (key, title) -> SourceCategory("rank:$key", title) } + parsing(name) {
            val list = data.getJSONArray("categories")
            List(list.length()) { list.getJSONObject(it) }
                .filter { !it.optBoolean("isWeb") && it.optString("title").isNotBlank() }
                .map { SourceCategory(it.getString("title"), it.getString("title"), image(it.optJSONObject("thumb"))) }
        }
    }

    override suspend fun browse(category: String, page: Int): List<OnlineBook> {
        if (category.startsWith("rank:")) {
            if (page > 1) return emptyList()
            val key = category.removePrefix("rank:").takeIf { key -> rankings.any { it.first == key } }
                ?: throw IOException("未知的哔咔榜单")
            return parsing(name) { books(call("GET", "comics/leaderboard?tt=$key&ct=VC").optJSONArray("comics")) }
        }
        val data = call("GET", "comics?page=$page&c=${android.net.Uri.encode(category)}&s=dd")
        return parsing(name) {
            val comics = data.getJSONObject("comics")
            if (page > comics.optInt("pages", 1)) emptyList() else books(comics.getJSONArray("docs"))
        }
    }

    override suspend fun search(query: String, page: Int): List<OnlineBook> {
        val term = query.trim()
        if (directId.matches(term)) return if (page == 1) listOf(detail(term).book) else emptyList()
        val body = JSONObject().put("keyword", term).put("sort", "dd").toString()
        val data = call("POST", "comics/advanced-search?page=$page", body)
        return parsing(name) {
            val comics = data.getJSONObject("comics")
            if (page > comics.optInt("pages", 1)) return emptyList()
            books(comics.getJSONArray("docs"))
        }
    }

    override val favoritesReady get() = token != null

    override suspend fun isFavorite(bookId: String): Boolean {
        require(directId.matches(bookId))
        return parsing(name) { call("GET", "comics/$bookId").getJSONObject("comic").optBoolean("isFavourite", false) }
    }

    override suspend fun setFavorite(bookId: String, favorite: Boolean) {
        // 接口是切换式的，先确认当前状态。
        if (isFavorite(bookId) == favorite) return
        call("POST", "comics/$bookId/favourite", "{}")
    }

    override suspend fun favorites(page: Int): List<OnlineBook> {
        val comics = parsing(name) { call("GET", "users/favourite?s=dd&page=$page").getJSONObject("comics") }
        return parsing(name) {
            if (page > comics.optInt("pages", 1)) emptyList() else books(comics.optJSONArray("docs"))
        }
    }

    override suspend fun detail(bookId: String): OnlineDetail {
        require(directId.matches(bookId))
        val comic = parsing(name) { call("GET", "comics/$bookId").getJSONObject("comic") }
        val chapters = mutableListOf<OnlineChapter>()
        var page = 1
        var total = 1
        while (page <= total && page <= 50) {
            val eps = parsing(name) { call("GET", "comics/$bookId/eps?page=$page").getJSONObject("eps") }
            parsing(name) {
                total = eps.optInt("pages", 1)
                val docs = eps.getJSONArray("docs")
                repeat(docs.length()) { index ->
                    val ep = docs.getJSONObject(index)
                    chapters += OnlineChapter(ep.getInt("order").toString(), ep.getString("title"), "")
                }
            }
            page++
        }
        return parsing(name) {
            val tags = comic.optJSONArray("tags")?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
            val categories = comic.optJSONArray("categories")
                ?.let { array -> List(array.length()) { array.getString(it) } }.orEmpty()
            val description = listOfNotNull(
                comic.optString("description").takeIf { it.isNotBlank() && it != "null" },
                comic.optString("chineseTeam").takeIf { it.isNotBlank() && it != "null" }?.let { "汉化：$it" },
            ).joinToString("\n")
            // 接口按新到旧返回章节，与漫画柜一致。
            OnlineDetail(book(comic, bookId), description, chapters.sortedByDescending { it.id.toInt() }, categories + tags)
        }
    }

    override suspend fun pages(bookId: String, chapterId: String): List<PageImage> {
        require(directId.matches(bookId) && chapterId.all(Char::isDigit))
        val urls = mutableListOf<String>()
        var page = 1
        var total = 1
        while (page <= total && page <= 100) {
            val data = call("GET", "comics/$bookId/order/$chapterId/pages?page=$page")
            parsing(name) {
                val pages = data.getJSONObject("pages")
                total = pages.optInt("pages", 1)
                val docs = pages.getJSONArray("docs")
                repeat(docs.length()) { index -> image(docs.getJSONObject(index).optJSONObject("media"))?.let(urls::add) }
            }
            page++
        }
        if (urls.isEmpty()) throw IOException("这一话没有可读取的图片")
        return urls.map { url -> PageImage(url) { ImageRequest(url) } }
    }
}
