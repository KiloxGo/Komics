package com.kiloxgo.komics

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.UUID

/** 以图搜图的一条结果。book 为 null 表示来源不在 Komics 里，只能打开网页。 */
internal data class ImageMatch(val book: OnlineBook?, val title: String, val thumbnail: String?, val score: Int,
                               val site: String, val url: String?)

/**
 * 以图搜图，使用 soutubot.moe（Shiro 也用它）：
 * 1. POST /api/search/jobs/<随机 UUID>，multipart 上传图片和参数，返回任务状态；
 * 2. 轮询 GET /api/search/jobs/<id>，直到 state 为 completed 或 failed；
 * 3. GET /api/results/<result_id> 取结果。每条结果的 path_segments 里有来源、作品 ID 和标题。
 */
internal object ImageSearch {
    private const val origin = "https://soutubot.moe"
    private const val label = "搜图服务"

    /** 读取并缩小图片（长边 1280），转成 JPEG，减少上传流量。 */
    suspend fun prepare(context: Context, uri: Uri): ByteArray = withContext(Dispatchers.IO) {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest <= 0) throw IOException("无法读取这张图片")
        var sample = 1
        while (longest / (sample * 2) >= 1280) sample *= 2
        val bitmap = context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sample })
        } ?: throw IOException("无法读取这张图片")
        val scale = 1280f / maxOf(bitmap.width, bitmap.height)
        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap, (bitmap.width * scale).toInt(),
            (bitmap.height * scale).toInt(), true) else bitmap
        ByteArrayOutputStream().use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 90, out)
            out.toByteArray()
        }
    }

    private fun json(text: String): JSONObject = try {
        JSONObject(text)
    } catch (error: org.json.JSONException) {
        throw IOException("$label 返回的内容无法识别", error)
    }

    private suspend fun read(path: String): JSONObject {
        val request = Request.Builder().url("$origin$path").header("Accept", "application/json")
            .header("User-Agent", Http.BROWSER_UA).build()
        val (code, text) = Http.send(request, label, Http.plain)
        if (code == 429) throw IOException("$label 当前繁忙，请稍后再试")
        if (code !in 200..299) throw IOException("$label 返回 HTTP $code")
        return json(text)
    }

    /** strict 为 true 时用「严格」匹配（factor 1.4），结果更少但更准。 */
    suspend fun search(image: ByteArray, strict: Boolean = false, progress: (String) -> Unit = {}): List<ImageMatch> {
        val id = UUID.randomUUID().toString()
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("file", "image.jpg", image.toRequestBody("image/jpeg".toMediaType()))
            .addFormDataPart("factor", if (strict) "1.4" else "1.2")
            .addFormDataPart("image_processing_enabled", "true")
            .addFormDataPart("metadata_mode", "display")
            .build()
        progress("正在上传图片…")
        val upload = Request.Builder().url("$origin/api/search/jobs/$id").post(body)
            .header("Accept", "application/json").header("User-Agent", Http.BROWSER_UA)
            .header("Origin", origin).header("Referer", "$origin/").build()
        val (code, text) = Http.send(upload, label, Http.plain)
        if (code !in 200..299) {
            val message = runCatching { JSONObject(text).optJSONObject("error")?.optString("message") }.getOrNull()
            throw IOException(message?.takeIf(String::isNotBlank) ?: "$label 上传失败（HTTP $code）")
        }
        var status = json(text)
        val deadline = System.currentTimeMillis() + 90_000
        while (status.optString("state") !in setOf("completed", "failed")) {
            if (System.currentTimeMillis() > deadline) throw IOException("$label 超时，请稍后重试")
            progress(if (status.optString("state") == "queued") "排队中，前面还有 ${status.optInt("queue_position", 1)} 个" else "正在搜索…")
            delay(1500)
            status = read("/api/search/jobs/$id")
        }
        if (status.optString("state") == "failed") throw IOException("$label 搜索失败，请换一张图片试试")
        val result = status.optJSONObject("result")
            ?: read("/api/results/${android.net.Uri.encode(status.optString("result_id"))}")
        return withContext(Dispatchers.Default) { parse(result) }
    }

    /** 搜图服务的缩略图域名。加载这些缩略图时不能带来源网站的 Cookie。 */
    private val thumbnailHosts = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun isThumbnail(url: String): Boolean = Uri.parse(url).host in thumbnailHosts

    private val ehentaiGallery = Regex("""e[-x]hentai\.org/g/([0-9]+)/([0-9a-f]+)""")

    private fun parse(result: JSONObject): List<ImageMatch> {
        val hits = result.optJSONArray("results") ?: return emptyList()
        return List(hits.length()) { hits.getJSONObject(it) }.mapNotNull { hit ->
            val segment = hit.optJSONArray("path_segments")?.optJSONObject(0) ?: return@mapNotNull null
            val meta = segment.optJSONObject("metadata")
            val title = meta?.optJSONObject("title")?.let { t ->
                t.optString("primary").takeIf { it.isNotBlank() && it != "null" }
                    ?: t.optString("japanese_or_alias").takeIf { it.isNotBlank() && it != "null" }
            } ?: return@mapNotNull null
            val key = segment.optString("source_key")
            val external = segment.optString("external_id").takeIf { it.isNotBlank() && it != "null" }
            val url = segment.optString("source_url").takeIf { it.startsWith("https://") }
            val site = meta.optJSONObject("source")?.optString("name")?.takeIf { it.isNotBlank() && it != "null" } ?: key
            val author = meta.optJSONArray("creators")?.optJSONObject(0)?.optString("name").orEmpty()
            val score = hit.optDouble("score", 0.0).toInt()
            val page = segment.optInt("page_no", 0)
            val status = listOfNotNull("相似度 $score%", page.takeIf { it > 0 }?.let { "第 $it 页" }).joinToString(" · ")
            val thumb = segment.optString("thumbnail_url").takeIf { it.startsWith("https://") }
            thumb?.let { Uri.parse(it).host }?.let(thumbnailHosts::add)
            val book = when (key) {
                "nhentai" -> external?.takeIf { it.all(Char::isDigit) }?.let { OnlineBook(it, title, thumb, status, Nhentai.id, author) }
                "jmcomic" -> external?.takeIf { it.all(Char::isDigit) }?.let { OnlineBook(it, title, thumb, status, JmComic.id, author) }
                "ehentai" -> url?.let { ehentaiGallery.find(it) }?.let {
                    OnlineBook("${it.groupValues[1]}/${it.groupValues[2]}", title, thumb, status, "ehentai", author)
                }
                else -> null
            }
            ImageMatch(book, title, thumb, score, site, url)
        }.distinctBy { it.book?.key ?: it.url ?: it.title }.sortedByDescending { it.score }
    }
}
