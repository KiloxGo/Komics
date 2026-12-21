package com.kiloxgo.komics

import android.graphics.Bitmap
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.withLock
import okhttp3.Call
import okhttp3.Callback
import okio.Buffer
import okhttp3.Cache
import okhttp3.Cookie
import okhttp3.CookieJar
import okhttp3.HttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import org.json.JSONException
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit

internal data class OnlineBook(
    val id: String,
    val title: String,
    val cover: String?,
    val status: String,
    val source: String = Manhuagui.id,
    val author: String = "",
) {
    val key get() = "$source:$id"
}

internal data class OnlineChapter(val id: String, val title: String, val group: String)

internal data class OnlineDetail(
    val book: OnlineBook,
    val description: String,
    val chapters: List<OnlineChapter>,
    val tags: List<String> = emptyList(),
)

/** 来源里的一个分类或榜单。id 交给 browse 使用，cover 为分类配图（哔咔有）。 */
internal data class SourceCategory(val id: String, val title: String, val cover: String? = null)

/** 推荐页的一行。more 不为空时标题可点开完整列表。 */
internal data class HomeSection(
    val title: String,
    val subtitle: String,
    val books: List<OnlineBook>,
    val more: SourceCategory? = null,
)

/** 一张图片的最终请求。transform 用于需要还原切片的来源（例如禁漫）。 */
internal data class ImageRequest(
    val url: String,
    val headers: Map<String, String> = emptyMap(),
    val transform: ((Bitmap) -> Bitmap)? = null,
    val fallbackUrls: List<String> = emptyList(),
    val onLoaded: (String) -> Unit = {},
)

/** 阅读页里的一页。部分来源（E-Hentai）要先打开单页才能拿到图片地址，所以延迟解析，解析结果会记住。 */
internal class PageImage(val key: String, private val resolver: suspend () -> ImageRequest) {
    @Volatile private var resolved: ImageRequest? = null
    private val lock = kotlinx.coroutines.sync.Mutex()

    suspend fun resolve(): ImageRequest = resolved ?: lock.withLock { resolved ?: resolver().also { resolved = it } }
    suspend fun invalidate() = lock.withLock { resolved = null }
}

internal interface OnlineSource {
    val id: String
    val name: String
    val adult: Boolean get() = false

    suspend fun search(query: String, page: Int = 1): List<OnlineBook>
    suspend fun detail(bookId: String): OnlineDetail
    suspend fun pages(bookId: String, chapterId: String): List<PageImage>

    /** 推荐页内容。 */
    suspend fun home(): List<HomeSection> = emptyList()

    /** 分类页内容。 */
    suspend fun categories(): List<SourceCategory> = emptyList()

    /** 分类或榜单的作品列表，page 从 1 开始，返回空表示没有更多。 */
    suspend fun browse(category: String, page: Int): List<OnlineBook> = emptyList()

    /** 封面请求需要附带的请求头，例如 Referer。 */
    fun coverHeaders(): Map<String, String> = emptyMap()

    fun invalidateCache() = Unit

    /** 账户设置。为空表示无需登录。 */
    val account: SourceAccount? get() = null
}

/** 登录或凭据输入框。secret 的值只用于本次登录，不会保存。 */
internal data class AccountField(
    val key: String,
    val label: String,
    val secret: Boolean = false,
)

internal interface SourceAccount {
    /** 保存凭据用的键，多个来源可以共用一个账户。 */
    val id: String
    val hint: String
    val fields: List<AccountField>

    /** 用输入值登录，返回要持久化的数据（令牌、Cookie 等）。失败时抛出 IOException。 */
    suspend fun signIn(values: Map<String, String>): Map<String, String>

    /** 启动时恢复已保存的数据。 */
    fun restore(saved: Map<String, String>)

    /** 当前账户的说明，例如「已登录 xxx」。null 表示未登录。 */
    fun summary(): String?

    fun signOut()

    /** 登录后可显示的账户资料，例如用户 ID、等级。 */
    suspend fun profile(): List<Pair<String, String>> = emptyList()
}

/**
 * 账户收藏：登录后和来源网站的收藏夹同步。
 * 由来源对象实现；ready 为 false 时（未登录）不做任何网络请求。
 */
internal interface AccountFavorites {
    val favoritesReady: Boolean

    /** 这本书是否在账户收藏里。 */
    suspend fun isFavorite(bookId: String): Boolean

    suspend fun setFavorite(bookId: String, favorite: Boolean)

    /** 账户收藏列表，从第 1 页开始；没有更多时返回空列表。 */
    suspend fun favorites(page: Int): List<OnlineBook>
}

/** 账户收藏在分类浏览页里的虚拟分类 ID。 */
internal const val accountFavoritesCategory = "@favorites"

/** 屏蔽设置：每个来源一组关键词，标题或作者含有任一关键词的漫画不显示。 */
internal object Blocking {
    @Volatile var rules: Map<String, List<String>> = emptyMap()

    fun filter(sourceId: String, books: List<OnlineBook>): List<OnlineBook> {
        val words = rules[sourceId].orEmpty()
        if (words.isEmpty()) return books
        return books.filterNot { book -> words.any { book.title.contains(it, true) || book.author.contains(it, true) } }
    }
}

internal object Sources {
    val native: List<OnlineSource> = listOf(Manhuagui, Pica, JmComic, Nhentai, EHentai, ExHentai)
    fun get(id: String): OnlineSource? = native.find { it.id == id }
}

internal class HttpStatusException(val code: Int) : IOException("图片返回 HTTP $code")

internal object Http {
    const val BROWSER_UA =
        "Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"

    private val cookieStore = HashMap<String, MutableList<Cookie>>()

    /** 由 MainActivity 在启动时设置，用作图片和页面的磁盘缓存。 */
    @Volatile var cacheDir: File? = null

    val cache: Cache? by lazy { cacheDir?.let { Cache(File(it, "http"), 512L * 1024 * 1024) } }

    val client: OkHttpClient by lazy { OkHttpClient.Builder()
        .cache(cache)
        .dns(PicaNetwork)
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .eventListenerFactory {
            object : okhttp3.EventListener() {
                private val start = System.nanoTime()
                override fun responseHeadersEnd(call: Call, response: Response) {
                    android.util.Log.d("KomicsHttp", "${call.request().url.host} ${response.protocol} ${response.code} headers=${(System.nanoTime() - start) / 1_000_000}ms")
                }
                override fun callEnd(call: Call) {
                    android.util.Log.d("KomicsHttp", "${call.request().url.host} total=${(System.nanoTime() - start) / 1_000_000}ms")
                }
            }
        }
        .cookieJar(object : CookieJar {
            override fun saveFromResponse(url: HttpUrl, cookies: List<Cookie>) = synchronized(cookieStore) {
                val list = cookieStore.getOrPut(url.host) { mutableListOf() }
                cookies.forEach { cookie -> list.removeAll { it.name == cookie.name }; list.add(cookie) }
            }

            override fun loadForRequest(url: HttpUrl): List<Cookie> = synchronized(cookieStore) {
                cookieStore[url.host]?.filter { it.expiresAt > System.currentTimeMillis() && it.matches(url) }.orEmpty()
            }
        })
        .build() }

    /** 不带共享 Cookie 的客户端。需要自己管理登录会话的来源用它，避免共享 Cookie 覆盖手动设置的 Cookie。 */
    val plain: OkHttpClient by lazy { client.newBuilder().cookieJar(CookieJar.NO_COOKIES).build() }
    val cdn: OkHttpClient by lazy {
        client.newBuilder().connectTimeout(4, TimeUnit.SECONDS).readTimeout(10, TimeUnit.SECONDS).build()
    }

    /** Cancellation closes the underlying request, including while reading its body. */
    suspend fun <T> execute(client: OkHttpClient, request: Request, read: (Response) -> T): T =
        suspendCancellableCoroutine { continuation ->
            val call = client.newCall(request)
            continuation.invokeOnCancellation { call.cancel() }
            call.enqueue(object : Callback {
                override fun onFailure(call: Call, e: IOException) {
                    continuation.resumeWith(Result.failure(e))
                }
                override fun onResponse(call: Call, response: Response) {
                    continuation.resumeWith(runCatching { response.use(read) })
                }
            })
        }

    /** 提交表单，返回状态码、正文和响应设置的 Cookie（名称到值）。 */
    suspend fun post(
        url: String,
        label: String,
        form: Map<String, String>,
        headers: Map<String, String> = emptyMap(),
        client: OkHttpClient = plain,
    ): Triple<Int, String, Map<String, String>> {
        val body = okhttp3.FormBody.Builder().apply { form.forEach { (key, value) -> add(key, value) } }.build()
        val builder = Request.Builder().url(url).header("User-Agent", BROWSER_UA).post(body)
        headers.forEach { (name, value) -> builder.header(name, value) }
        return try {
            execute(client, builder.build()) { response ->
                val cookies = response.headers("Set-Cookie").mapNotNull { line ->
                    line.substringBefore(';').split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0].trim() to it[1].trim() }
                }.toMap()
                Triple(response.code, response.body?.string().orEmpty(), cookies)
            }
        } catch (error: IOException) {
            throw IOException("暂时连不上$label，请检查网络后重试", error)
        }
    }

    private fun request(url: String, headers: Map<String, String>): Request {
        val builder = Request.Builder().url(url).header("User-Agent", BROWSER_UA)
        headers.forEach { (name, value) -> builder.header(name, value) }
        return builder.build()
    }

    suspend fun text(url: String, label: String, headers: Map<String, String> = emptyMap(),
                     client: OkHttpClient = this.client): String =
        try {
                execute(client, request(url, headers)) { response ->
                    if (response.code == 429) throw IOException("$label 请求过于频繁，请稍后再试")
                    if (!response.isSuccessful) throw IOException("$label 返回 HTTP ${response.code}，请稍后重试")
                    response.body?.string() ?: throw IOException("$label 返回了空内容")
                }
            } catch (error: IOException) {
                if (error.message?.startsWith(label) == true) throw error
                android.util.Log.w("KomicsHttp", "$label 请求失败：${error.javaClass.simpleName}")
                throw IOException("暂时连不上$label，请检查网络后重试", error)
            }

    /** 发送任意请求，返回状态码和正文，由调用方判断状态码。 */
    suspend fun send(request: Request, label: String, client: OkHttpClient = this.client): Pair<Int, String> =
        try {
                execute(client, request) { response: Response ->
                    response.code to (response.body?.string() ?: "")
                }
            } catch (error: IOException) {
                throw IOException("暂时连不上$label，请检查网络后重试", error)
            }

    fun builder(url: String): Request.Builder = Request.Builder().url(url).header("User-Agent", BROWSER_UA)

    suspend fun bytes(
        url: String,
        headers: Map<String, String>,
        limit: Int = 25_000_000,
        client: OkHttpClient = this.client,
    ): ByteArray = execute(client, request(url, headers)) { response ->
        if (!response.isSuccessful) throw HttpStatusException(response.code)
        val body = response.body ?: throw IOException("图片为空")
        if (body.contentLength() > limit) throw IOException("图片过大")
        val buffer = Buffer()
        while (buffer.size <= limit && body.source().read(buffer, minOf(8192L, limit + 1L - buffer.size)) != -1L) Unit
        if (buffer.size > limit) throw IOException("图片过大")
        buffer.readByteArray()
    }
}

/** 把解析阶段的运行时异常统一成 IOException，界面层只需要处理一种错误。 */
internal inline fun <T> parsing(label: String, block: () -> T): T = try {
    block()
} catch (error: IOException) {
    throw error
} catch (error: JSONException) {
    throw IOException("${label}返回的数据格式变了，暂时无法读取", error)
} catch (cancelled: kotlinx.coroutines.CancellationException) {
    throw cancelled
} catch (error: RuntimeException) {
    throw IOException("${label}的页面暂时无法识别", error)
}
