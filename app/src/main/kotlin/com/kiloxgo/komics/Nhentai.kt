package com.kiloxgo.komics

import okhttp3.RequestBody.Companion.toRequestBody
import android.net.Uri
import android.util.LruCache
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException

/** nhentai 官方 API v2。服务器地址从 /cdn 获取，路径原样拼接。 */
internal object Nhentai : OnlineSource, AccountFavorites {
    override val id = "nhentai"
    override val name = "nhentai"
    override val adult = true
    private const val api = "https://nhentai.net/api/v2"
    private val directId = Regex("""(?i)^\s*(?:NH)?([0-9]{1,8})\s*$|nhentai\.net/g/([0-9]{1,8})""")

    /** 在 nhentai 账户设置里生成的 API key，可选。 */
    @Volatile private var apiKey: String? = null

    override val account: SourceAccount = object : SourceAccount {
        override val id = "nhentai"
        override val hint = "可选。在 nhentai 网页的「账户设置 → API Keys」生成密钥，用于收藏等需要登录的接口。"
        override val fields = listOf(AccountField("apiKey", "API key"))
        override fun restore(saved: Map<String, String>) {
            apiKey = saved["apiKey"]?.takeIf(String::isNotBlank)
        }
        override fun summary() = apiKey?.let { "已设置 API key" }
        override fun signOut() {
            apiKey = null
        }
        override suspend fun signIn(values: Map<String, String>): Map<String, String> {
            val key = values["apiKey"].orEmpty().trim()
            if (key.isEmpty()) throw IOException("请输入 API key")
            apiKey = key
            return mapOf("apiKey" to key)
        }
    }

    private var servers: Pair<List<String>, List<String>>? = null
    private val details = LruCache<String, Pair<Long, JSONObject>>(24)
    override fun invalidateCache() { details.evictAll() }

    private fun headers(): Map<String, String> = buildMap {
        put("User-Agent", "Komics/0.3 (Android; https://github.com/KiloxGo)")
        put("Accept", "application/json")
        apiKey?.takeIf(String::isNotBlank)?.let { put("Authorization", "Key $it") }
    }

    private suspend fun json(path: String): String = Http.text("$api$path", name, headers())

    private suspend fun cdn(): Pair<List<String>, List<String>> {
        servers?.let { return it }
        val text = json("/cdn")
        val found = parsing(name) {
            val body = JSONObject(text)
            fun list(key: String) = body.getJSONArray(key).let { array -> List(array.length()) { array.getString(it) } }
            list("image_servers") to list("thumb_servers")
        }
        if (found.first.isEmpty() || found.second.isEmpty()) throw IOException("nhentai 没有返回可用的图片服务器")
        servers = found
        return found
    }

    private fun join(server: String, path: String): String {
        val base = if ("://" in server) server else "https://$server"
        return base.trimEnd('/') + "/" + path.trimStart('/')
    }

    override suspend fun search(query: String, page: Int): List<OnlineBook> {
        directId.find(query)?.let { match ->
            val galleryId = match.groupValues[1].ifEmpty { match.groupValues[2] }
            if (page > 1) return emptyList()
            return listOf(detail(galleryId).book)
        }
        return listing("/search?query=${Uri.encode(query.trim())}&page=$page")
    }

    private suspend fun listing(path: String): List<OnlineBook> {
        val thumbs = cdn().second
        val body = json(path)
        return parsing(name) {
            val text = body.trim()
            val result = if (text.startsWith("[")) JSONArray(text) else JSONObject(text).getJSONArray("result")
            List(result.length()) { index ->
                val item = result.getJSONObject(index)
                OnlineBook(
                    id = item.getInt("id").toString(),
                    title = item.optString("japanese_title").takeIf { it.isNotBlank() && it != "null" }
                        ?: item.getString("english_title"),
                    cover = join(thumbs[index % thumbs.size], item.getString("thumbnail")),
                    status = "${item.optInt("num_pages")} 页",
                    source = id,
                    author = artist.find(item.optString("english_title"))?.groupValues?.get(1).orEmpty(),
                )
            }
        }
    }

    /** 标题开头方括号里通常是社团或作者。 */
    private val artist = Regex("""^\s*(?:\([^)]*\)\s*)?\[([^\]]+)]""")
    private val categoryNames = listOf("doujinshi", "manga", "artistcg", "gamecg", "western", "non-h", "imageset",
        "cosplay", "asianporn", "misc")

    override suspend fun home(): List<HomeSection> = listOf(
        HomeSection("今日热门", name, listing("/galleries/popular")),
        HomeSection("最新上传", name, listing("/galleries?page=1"), SourceCategory("recent", "最新上传")),
    ).filter { it.books.isNotEmpty() }

    override suspend fun categories(): List<SourceCategory> =
        listOf(SourceCategory("recent", "最新上传")) + categoryNames.map { SourceCategory(it, it) }

    override suspend fun browse(category: String, page: Int): List<OnlineBook> = when (category) {
        "recent" -> listing("/galleries?page=$page")
        in categoryNames -> listing("/search?query=${Uri.encode("category:$category")}&page=$page")
        else -> throw IOException("未知的 nhentai 分类")
    }

    private suspend fun gallery(galleryId: String): JSONObject {
        require(galleryId.all(Char::isDigit))
        details.get(galleryId)?.takeIf { System.currentTimeMillis() - it.first < 60_000 }?.let { return it.second }
        val body = json("/galleries/$galleryId")
        return parsing(name) { JSONObject(body) }.also { details.put(galleryId, System.currentTimeMillis() to it) }
    }

    override val favoritesReady get() = apiKey != null

    override suspend fun isFavorite(bookId: String): Boolean {
        require(bookId.all(Char::isDigit))
        val body = json("/galleries/$bookId?include=favorite")
        return parsing(name) { JSONObject(body).optBoolean("is_favorited", false) }
    }

    override suspend fun setFavorite(bookId: String, favorite: Boolean) {
        require(bookId.all(Char::isDigit))
        val builder = okhttp3.Request.Builder().url("$api/galleries/$bookId/favorite")
        headers().forEach { (key, value) -> builder.header(key, value) }
        if (favorite) builder.post(ByteArray(0).toRequestBody(null)) else builder.delete()
        val (code, text) = Http.send(builder.build(), name)
        if (code == 401 || code == 403) throw IOException("$name 的 API key 无效或已过期")
        if (code !in 200..299) throw IOException(
            parsing(name) { runCatching { JSONObject(text).optString("error") }.getOrNull() }
                ?.takeIf(String::isNotBlank)?.let { "$name：$it" } ?: "$name 返回 HTTP $code")
        details.remove(bookId)
    }

    override suspend fun favorites(page: Int): List<OnlineBook> = listing("/favorites?page=$page")

    override suspend fun detail(bookId: String): OnlineDetail {
        val thumbs = cdn().second
        val data = gallery(bookId)
        return parsing(name) {
            val title = data.getJSONObject("title")
            val tags = data.optJSONArray("tags") ?: JSONArray()
            val grouped = List(tags.length()) { tags.getJSONObject(it) }
                .groupBy({ it.getString("type") }, { it.getString("name") })
            val author = (grouped["artist"] ?: grouped["group"]).orEmpty().joinToString(" / ")
            val order = listOf("parody", "character", "group", "language", "category")
            val labels = mapOf("parody" to "原作", "character" to "角色", "artist" to "作者", "group" to "社团",
                "language" to "语言", "category" to "分类", "tag" to "标签")
            val description = order.mapNotNull { type ->
                grouped[type]?.let { "${labels[type]}：${it.joinToString("、")}" }
            }.joinToString("\n")
            val pages = data.getInt("num_pages")
            val book = OnlineBook(
                id = bookId,
                title = title.optString("japanese").takeIf { it.isNotBlank() && it != "null" }
                    ?: title.getString("pretty"),
                cover = join(thumbs.first(), data.getJSONObject("cover").getString("path")),
                status = "NH$bookId · $pages 页",
                source = id,
                author = author,
            )
            OnlineDetail(book, description, listOf(OnlineChapter("1", "全本 · $pages 页", "")), grouped["tag"].orEmpty())
        }
    }

    override suspend fun pages(bookId: String, chapterId: String): List<PageImage> {
        val images = cdn().first
        val data = gallery(bookId)
        return parsing(name) {
            val pages = data.getJSONArray("pages")
            List(pages.length()) { index ->
                val url = join(images[index % images.size], pages.getJSONObject(index).getString("path"))
                PageImage(url) { ImageRequest(url, mapOf("Referer" to "https://nhentai.net/")) }
            }
        }
    }
}
