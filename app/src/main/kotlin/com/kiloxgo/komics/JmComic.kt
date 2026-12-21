package com.kiloxgo.komics

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import android.util.Base64
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.security.MessageDigest
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

/**
 * 禁漫天堂 App API。
 * - 请求头 token = md5(时间戳 + 密钥)，tokenparam = "时间戳,版本"。
 * - 响应的 data 字段是 AES-ECB 加密的 Base64，密钥为 md5(时间戳 + 数据密钥) 的十六进制文本。
 * - API 域名从域名服务器下发的加密列表获取，失败时用内置域名。
 * - 部分章节的图片被横向切成若干条并倒序排列，按 scramble_id 和图片名还原。
 * 作品 ID 为 album id；章节 ID 为 photo id，单章作品的章节 ID 与作品 ID 相同。
 */
internal object JmComic : OnlineSource, AccountFavorites {
    override val id = "jmcomic"
    override val name = "禁漫天堂"
    override val adult = true
    override val account: SourceAccount get() = JmAccount

    /** 登录会话（AVS Cookie 的值），未登录为 null。 */
    @Volatile internal var session: String? = null

    private const val version = "2.0.6"
    private const val tokenSecret = "18comicAPP"
    private const val contentSecret = "18comicAPPContent"
    private const val dataSecret = "185Hcomic3PAPP7R"
    private const val domainSecret = "diosfjckwpqpdfjkvnqQjsik"
    private const val domainServer = "https://rup4a04-c02.tos-cn-hongkong.bytepluses.com/newsvr-2025.txt"
    private const val userAgent =
        "Mozilla/5.0 (Linux; Android 10; wv) AppleWebKit/537.36 (KHTML, like Gecko) Version/4.0 Chrome/131.0.0.0 Mobile Safari/537.36"
    private val fallbackDomains = listOf("www.cdnaspa.club", "www.cdnplaystation6.vip", "www.cdnplaystation6.cc")
    private val imageHosts = listOf(
        "cdn-msp.jmapiproxy1.cc", "cdn-msp.jmapiproxy2.cc", "cdn-msp2.jmapiproxy2.cc",
        "cdn-msp3.jmapiproxy2.cc", "cdn-msp.jmapinodeudzn.net", "cdn-msp3.jmapinodeudzn.net",
    )
    private const val defaultScrambleId = 220980
    private val directId = Regex("""(?i)^\s*(?:JM)?([0-9]{1,9})\s*$|(?:18comic|jmcomic)[a-z0-9-]*\.[a-z]+/album/([0-9]+)""")
    private val scramblePattern = Regex("""var\s+scramble_id\s*=\s*(\d+)\s*;""")

    @Volatile private var domains: List<String>? = null
    @Volatile private var imageHost: String? = null
    /** 用户选的图片分流，null 为自动。 */
    @Volatile var preferredHost: String? = null
    val imageHostChoices get() = imageHosts
    private val albums = LruCache<String, Pair<Long, JSONObject>>(16)
    override fun invalidateCache() { albums.evictAll() }

    override fun coverHeaders() = mapOf("User-Agent" to userAgent)

    private fun md5(text: String): String =
        MessageDigest.getInstance("MD5").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun decrypt(data: String, key: String): String {
        val clean = data.filter { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }
        val cipher = Cipher.getInstance("AES/ECB/PKCS5Padding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(md5(key).toByteArray(), "AES"))
        return String(cipher.doFinal(Base64.decode(clean, Base64.DEFAULT)), Charsets.UTF_8)
    }

    private suspend fun domains(): List<String> {
        domains?.let { return it }
        val found = runCatching {
            val text = Http.text(domainServer, name, mapOf("User-Agent" to userAgent))
            val servers = JSONObject(decrypt(text, domainSecret)).getJSONArray("Server")
            List(servers.length()) { servers.get(it) }.flatMap { item ->
                if (item is JSONArray) List(item.length()) { item.getString(it) } else listOf(item.toString())
            }.map { it.removePrefix("https://").removePrefix("http://").trimEnd('/') }.filter(String::isNotBlank)
        }.getOrNull().orEmpty()
        return (found + fallbackDomains).distinct().also { domains = it }
    }

    private fun headers(time: Long, secret: String = tokenSecret) = buildMap {
        put("token", md5("$time$secret"))
        put("tokenparam", "$time,$version")
        put("User-Agent", userAgent)
        session?.let { put("Cookie", "AVS=$it") }
    }

    /** 最近一次表单请求返回的 Cookie，登录时用来取会话。 */
    @Volatile private var lastCookies: Map<String, String> = emptyMap()

    /** 依次尝试各个 API 域名，返回第一个可用域名的原始正文。 */
    private suspend fun raw(path: String, time: Long, secret: String = tokenSecret, form: Map<String, String>? = null): String {
        var last: IOException? = null
        val list = domains()
        for (domain in list) {
            try {
                // 会话 Cookie 手动附加，所以用不带共享 Cookie 的客户端。
                val text = if (form == null) Http.text("https://$domain$path", name, headers(time, secret), Http.plain)
                else {
                    val (code, body, cookies) = Http.post("https://$domain$path", name, form, headers(time, secret))
                    if (code >= 500 || body.isBlank()) throw IOException("$name 返回 HTTP $code")
                    lastCookies = cookies
                    body
                }
                // 可用域名放到最前面，后续请求优先使用。
                if (domain != list.first()) domains = listOf(domain) + list.filter { it != domain }
                return text
            } catch (error: IOException) {
                last = error
            }
        }
        throw last ?: IOException("暂时连不上$name")
    }

    private suspend fun api(path: String, form: Map<String, String>? = null): Any {
        val time = System.currentTimeMillis() / 1000
        val text = raw(path, time, form = form)
        return parsing(name) {
            val body = JSONObject(text)
            if (body.optInt("code") != 200) {
                val message = body.optString("errorMsg").takeIf { it.isNotBlank() && it != "null" }
                throw IOException(message?.let { "$name：$it" } ?: "$name 返回错误 ${body.optInt("code")}")
            }
            val data = body.get("data")
            if (data is String) {
                val plain = decrypt(data, "$time$dataSecret").trim()
                if (plain.startsWith("[")) JSONArray(plain) else JSONObject(plain)
            } else data
        }
    }

    private suspend fun imageHost(): String {
        preferredHost?.let { return it }
        imageHost?.let { return it }
        val fromSetting = runCatching {
            val setting = api("/setting") as JSONObject
            setting.optString("img_host").removePrefix("https://").removePrefix("http://").trimEnd('/')
        }.getOrNull()?.takeIf(String::isNotBlank)
        return (fromSetting ?: imageHosts.first()).also { imageHost = it }
    }

    /** 测一个分流的响应时间（毫秒），连不上返回 null。 */
    suspend fun measure(host: String): Long? = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
        val client = Http.client.newBuilder().cache(null)
            .connectTimeout(5, java.util.concurrent.TimeUnit.SECONDS)
            .readTimeout(5, java.util.concurrent.TimeUnit.SECONDS).build()
        val started = System.nanoTime()
        runCatching {
            val request = okhttp3.Request.Builder().url("https://$host/media/albums/1_3x4.jpg")
                .header("User-Agent", userAgent).head().build()
            Http.execute(client, request) { response ->
                if (response.isSuccessful) (System.nanoTime() - started) / 1_000_000 else null
            }
        }.getOrNull()
    }

    private fun cover(host: String, albumId: String) = "https://$host/media/albums/${albumId}_3x4.jpg"

    override suspend fun search(query: String, page: Int): List<OnlineBook> {
        directId.find(query)?.let { match ->
            if (page > 1) return emptyList()
            return listOf(detail(match.groupValues[1].ifEmpty { match.groupValues[2] }).book)
        }
        val host = imageHost()
        val data = api("/search?search_query=${Uri.encode(query.trim())}&page=$page&o=mr&main_tag=0") as? JSONObject
            ?: throw IOException("$name 的搜索结果无法识别")
        return parsing(name) {
            data.optString("redirect_aid").takeIf { it.isNotBlank() && it != "null" }?.let { aid ->
                return if (page == 1) listOf(detail(aid).book) else emptyList()
            }
            books(host, data.optJSONArray("content"))
        }
    }

    private fun books(host: String, content: JSONArray?): List<OnlineBook> {
        content ?: return emptyList()
        return List(content.length()) { index ->
            val item = content.getJSONObject(index)
            val albumId = item.get("id").toString()
            val category = item.optJSONObject("category")?.optString("title")?.takeIf { it.isNotBlank() && it != "null" }
            val author = item.optString("author").takeIf { it.isNotBlank() && it != "null" }.orEmpty()
            OnlineBook(albumId, item.getString("name"), cover(host, albumId),
                listOfNotNull("JM$albumId", category).joinToString(" · "), id, author)
        }.distinctBy(OnlineBook::id)
    }

    private val rankings = listOf("mv_t" to "日榜", "mv_w" to "周榜", "mv_m" to "月榜", "mv" to "总榜", "tf" to "最多爱心")

    override suspend fun home(): List<HomeSection> {
        val host = imageHost()
        val sections = mutableListOf<HomeSection>()
        runCatching {
            val week = api("/week") as JSONObject
            val issue = week.getJSONArray("categories").getJSONObject(0)
            val types = week.optJSONArray("type")
            val type = types?.optJSONObject(0)
            val typeId = type?.optString("id")?.takeIf(String::isNotBlank) ?: "manga"
            val list = api("/week/filter?id=${issue.getString("id")}&page=0&type=$typeId") as JSONObject
            val subtitle = listOfNotNull(name, type?.optString("title")?.takeIf(String::isNotBlank),
                issue.optString("time").takeIf(String::isNotBlank)).joinToString(" · ")
            sections += HomeSection("每周必看", subtitle, books(host, list.optJSONArray("list")))
        }
        val promote = api("/promote?page=0") as? JSONArray ?: throw IOException("$name 的推荐暂时无法读取")
        parsing(name) {
            repeat(promote.length()) { index ->
                val item = promote.getJSONObject(index)
                // 书库和小说不是漫画，跳过。
                if (item.optString("slug") in setOf("library", "novels")) return@repeat
                val title = item.optString("title").substringBefore("→").trim()
                val more = when (item.optString("type")) {
                    "category_id" -> item.optString("slug").takeIf(String::isNotBlank)?.let { SourceCategory("mr|$it", title) }
                    else -> null
                }
                sections += HomeSection(title, name, books(host, item.optJSONArray("content")), more)
            }
        }
        return sections.filter { it.books.isNotEmpty() }
    }

    override suspend fun categories(): List<SourceCategory> {
        val data = api("/categories") as? JSONObject ?: throw IOException("$name 的分类暂时无法读取")
        return rankings.map { (order, title) -> SourceCategory("$order|", title) } + parsing(name) {
            val list = data.getJSONArray("categories")
            List(list.length()) { list.getJSONObject(it) }.mapNotNull { item ->
                val title = item.optString("name").takeIf(String::isNotBlank) ?: return@mapNotNull null
                SourceCategory("mr|${item.optString("slug")}", title)
            }
        }
    }

    override suspend fun browse(category: String, page: Int): List<OnlineBook> {
        val order = category.substringBefore('|')
        val slug = category.substringAfter('|', "")
        require(order.all { it.isLetter() || it == '_' } && slug.all { it.isLetterOrDigit() || it == '_' || it == '-' })
        if (page > 300) return emptyList()
        val host = imageHost()
        val data = api("/categories/filter?o=$order&c=${Uri.encode(slug)}&page=$page") as? JSONObject
            ?: throw IOException("$name 的分类结果无法识别")
        return parsing(name) { books(host, data.optJSONArray("content")) }
    }

    /** 登录，返回要保存的会话和资料。 */
    internal suspend fun login(username: String, password: String): Map<String, String> {
        if (username.isBlank() || password.isBlank()) throw IOException("请输入用户名和密码")
        session = null
        val data = api("/login", mapOf("username" to username, "password" to password)) as? JSONObject
            ?: throw IOException("$name 的登录结果无法识别")
        val avs = data.optString("s").takeIf { it.isNotBlank() && it != "null" } ?: lastCookies["AVS"]
            ?: throw IOException("$name 没有返回登录会话")
        session = avs
        fun text(key: String) = data.optString(key).takeIf { it.isNotBlank() && it != "null" }
        return buildMap {
            put("session", avs)
            put("username", text("username") ?: username)
            text("uid")?.let { put("uid", it) }
            (text("level_name") ?: text("level"))?.let { put("level", it) }
            text("exp")?.let { exp -> put("exp", text("nextLevelExp")?.let { "$exp / $it" } ?: exp) }
            text("coin")?.let { put("coin", it) }
            text("album_favorites")?.let { count -> put("favorites", text("album_favorites_max")?.let { "$count / $it" } ?: count) }
        }
    }

    override val favoritesReady get() = session != null

    override suspend fun isFavorite(bookId: String): Boolean {
        // 收藏状态要实时取，不用缓存的作品资料。
        albums.remove(bookId)
        return album(bookId).optBoolean("is_favorite", false)
    }

    override suspend fun setFavorite(bookId: String, favorite: Boolean) {
        require(bookId.all(Char::isDigit))
        // 接口是切换式的，先确认当前状态，避免反向操作。
        if (isFavorite(bookId) == favorite) return
        api("/favorite", mapOf("aid" to bookId))
        albums.remove(bookId)
    }

    override suspend fun favorites(page: Int): List<OnlineBook> {
        val host = imageHost()
        val data = api("/favorite?page=$page&o=mr&folder_id=0") as? JSONObject
            ?: throw IOException("$name 的收藏列表无法识别")
        return parsing(name) { books(host, data.optJSONArray("list")) }
    }

    private suspend fun album(albumId: String): JSONObject {
        require(albumId.all(Char::isDigit))
        albums.get(albumId)?.takeIf { System.currentTimeMillis() - it.first < 60_000 }?.let { return it.second }
        val data = api("/album?id=$albumId") as? JSONObject ?: throw IOException("没有找到 JM$albumId")
        if (data.optString("name").let { it.isBlank() || it == "null" }) throw IOException("没有找到 JM$albumId")
        return data.also { albums.put(albumId, System.currentTimeMillis() to it) }
    }

    private fun strings(array: JSONArray?): List<String> =
        array?.let { list -> List(list.length()) { list.optString(it) } }.orEmpty().filter { it.isNotBlank() && it != "null" }

    override suspend fun detail(bookId: String): OnlineDetail {
        val host = imageHost()
        val data = album(bookId)
        return parsing(name) {
            val authors = strings(data.optJSONArray("author"))
            val series = data.optJSONArray("series") ?: JSONArray()
            val chapters = List(series.length()) { series.getJSONObject(it) }
                .sortedBy { it.optString("sort").toIntOrNull() ?: 0 }
                .mapIndexed { index, item ->
                    val title = item.optString("name").takeIf { it.isNotBlank() && it != "null" }
                    val number = item.optString("sort").takeIf { it.isNotBlank() && it != "null" } ?: (index + 1).toString()
                    OnlineChapter(item.get("id").toString(), "第 $number 话${title?.let { " · $it" }.orEmpty()}", "")
                }
                .ifEmpty { listOf(OnlineChapter(bookId, "全本", "")) }
                .asReversed()
            val description = listOfNotNull(
                data.optString("description").takeIf { it.isNotBlank() && it != "null" },
                strings(data.optJSONArray("works")).takeIf { it.isNotEmpty() }?.let { "作品：${it.joinToString("、")}" },
                strings(data.optJSONArray("actors")).takeIf { it.isNotEmpty() }?.let { "角色：${it.joinToString("、")}" },
            ).joinToString("\n")
            val book = OnlineBook(bookId, data.getString("name"), cover(host, bookId),
                listOfNotNull("JM$bookId", "${chapters.size} 话").joinToString(" · "), id, authors.joinToString(" / "))
            OnlineDetail(book, description, chapters, strings(data.optJSONArray("tags")))
        }
    }

    private suspend fun scrambleId(chapterId: String): Int {
        val time = System.currentTimeMillis() / 1000
        return runCatching {
            val html = raw("/chapter_view_template?id=$chapterId&mode=vertical&page=0&app_img_shunt=1&express=off&v=$time",
                time, contentSecret)
            scramblePattern.find(html)?.groupValues?.get(1)?.toInt()
        }.getOrNull() ?: defaultScrambleId
    }

    override suspend fun pages(bookId: String, chapterId: String): List<PageImage> {
        require(chapterId.all(Char::isDigit))
        val host = imageHost()
        val data = api("/chapter?id=$chapterId") as? JSONObject ?: throw IOException("这一话无法读取")
        val images = parsing(name) { strings(data.optJSONArray("images")) }
        if (images.isEmpty()) throw IOException("这一话没有可读取的图片")
        val scramble = scrambleId(chapterId)
        val photo = chapterId.toInt()
        return images.map { file ->
            val url = "https://$host/media/photos/$chapterId/$file"
            val segments = segments(scramble, photo, file)
            PageImage(url) {
                ImageRequest(url, mapOf("User-Agent" to userAgent),
                    if (segments > 1) { bitmap -> unscramble(bitmap, segments) } else null)
            }
        }
    }

    /** 图片被切成的条数，0 或 1 表示无需还原。 */
    private fun segments(scrambleId: Int, photoId: Int, file: String): Int {
        if (file.endsWith(".gif", ignoreCase = true)) return 0
        if (photoId < scrambleId) return 0
        if (photoId < 268850) return 10
        val modulus = if (photoId < 421926) 10 else 8
        val digest = md5("$photoId${file.substringBeforeLast('.')}")
        return digest.last().code % modulus * 2 + 2
    }

    /** 原图从下往上按条排列，最上面一条带着整除余下的像素。 */
    private fun unscramble(source: Bitmap, count: Int): Bitmap {
        val width = source.width
        val height = source.height
        if (height < count) return source
        val result = Bitmap.createBitmap(width, height, source.config ?: Bitmap.Config.ARGB_8888)
        val canvas = Canvas(result)
        val step = height / count
        val over = height % count
        for (index in 0 until count) {
            var move = step
            val srcTop = height - step * (index + 1) - over
            var dstTop = step * index
            if (index == 0) move += over else dstTop += over
            canvas.drawBitmap(source, Rect(0, srcTop, width, srcTop + move), Rect(0, dstTop, width, dstTop + move), null)
        }
        return result
    }
}


/** 禁漫账户：只保存登录会话和资料，不保存密码。 */
internal object JmAccount : SourceAccount {
    override val id = "jmcomic"
    override val hint = "登录后可以同步禁漫收藏。密码只用于本次登录，应用只保存登录会话。"
    override val fields = listOf(AccountField("username", "用户名"), AccountField("password", "密码", secret = true))
    @Volatile private var saved: Map<String, String> = emptyMap()

    override suspend fun signIn(values: Map<String, String>): Map<String, String> =
        JmComic.login(values["username"].orEmpty().trim(), values["password"].orEmpty()).also { saved = it }

    override fun restore(saved: Map<String, String>) {
        this.saved = saved
        JmComic.session = saved["session"]?.takeIf(String::isNotBlank)
    }

    override fun summary(): String? = JmComic.session?.let { "已登录 ${saved["username"].orEmpty()}".trim() }

    override suspend fun profile(): List<Pair<String, String>> = listOfNotNull(
        saved["username"]?.let { "用户名" to it },
        saved["uid"]?.let { "用户 ID" to it },
        saved["level"]?.let { "等级" to it },
        saved["exp"]?.let { "经验值" to it },
        saved["coin"]?.let { "金币" to it },
        saved["favorites"]?.let { "收藏数" to it },
    )

    override fun signOut() {
        saved = emptyMap()
        JmComic.session = null
    }
}
