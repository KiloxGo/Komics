package com.kiloxgo.komics

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.net.URL
import javax.net.ssl.HttpsURLConnection

internal sealed interface SourceResult<out T> {
    data object Waiting : SourceResult<Nothing>
    data object Loading : SourceResult<Nothing>
    data class Ready<T>(val data: T) : SourceResult<T>
    data class Problem(val message: String) : SourceResult<Nothing>
}

@Composable
internal fun RemoteSearchPage(
    padding: PaddingValues,
    online: Boolean,
    setOnline: (Boolean) -> Unit,
    enabled: Boolean,
    onSources: () -> Unit,
    onBook: (Book) -> Unit,
    onRemoteBook: (OnlineBook) -> Unit,
) {
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var retry by rememberSaveable { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<SourceResult<List<OnlineBook>>>(SourceResult.Waiting) }
    val focus = LocalFocusManager.current

    fun submit() {
        val term = query.trim()
        if (term.isEmpty() || !enabled) return
        focus.clearFocus()
        submitted = term
        retry++
    }

    LaunchedEffect(submitted, retry, online, enabled) {
        if (!online || !enabled || submitted.isBlank()) {
            state = SourceResult.Waiting
            return@LaunchedEffect
        }
        state = SourceResult.Loading
        state = try {
            SourceResult.Ready(Manhuagui.search(submitted))
        } catch (error: IOException) {
            SourceResult.Problem(error.message.orEmpty())
        }
    }

    val local = catalog.filter { book ->
        listOf(book.title, book.genre, book.author).any { it.contains(query.trim(), ignoreCase = true) }
    }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = padding, verticalArrangement = Arrangement.spacedBy(11.dp)) {
        item { Label("搜索", 30, weight = FontWeight.Bold) }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceSelector("漫画柜", online) { setOnline(true) }
                SourceSelector("试读书目", !online) { setOnline(false) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f)) {
                    TextInput(query, { query = it.take(100) },
                        if (online) "输入漫画名" else "作品、作者或分类",
                        Glyph.Search, onSubmit = if (online) ::submit else null)
                }
                if (online && enabled) PrimaryButton("搜索", Glyph.Search, onClick = ::submit)
            }
        }
        if (online) {
            if (!enabled) {
                item { OnlineMessage("漫画柜尚未启用", "管理来源", onSources) }
            } else {
                when (val result = state) {
                    SourceResult.Waiting -> Unit
                    SourceResult.Loading -> item { OnlineMessage("正在搜索「$submitted」…") }
                    is SourceResult.Problem -> item { OnlineMessage(result.message, "重试", ::submit) }
                    is SourceResult.Ready -> {
                        if (result.data.isEmpty()) item { OnlineMessage("漫画柜里没有找到「$submitted」") }
                        else {
                            item { Label("「$submitted」的搜索结果", 16, TextMuted) }
                            items(result.data, key = OnlineBook::id) { book ->
                                OnlineBookRow(book) { onRemoteBook(book) }
                            }
                        }
                    }
                }
            }
        } else {
            if (local.isEmpty()) item { OnlineMessage("没有找到匹配的作品") }
            items(local, key = Book::id) { book ->
                BookRow(book, "${book.author} · ${book.genre}", Glyph.Chevron) { onBook(book) }
            }
        }
    }
}

@Composable
private fun SourceSelector(text: String, active: Boolean, select: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Label(text, 14, if (active) Backdrop else TextMain, FontWeight.SemiBold,
        Modifier.clip(shape).background(if (active) Accent else Surface)
            .selectable(active, role = Role.RadioButton, onClick = select).padding(horizontal = 15.dp, vertical = 9.dp))
}

@Composable
private fun OnlineMessage(text: String, action: String? = null, click: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(Surface, RoundedCornerShape(16.dp)).padding(15.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(text, 15, TextMuted)
        if (action != null) TextAction(action, click)
    }
}

@Composable
private fun OnlineBookRow(book: OnlineBook, click: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(Modifier.fillMaxWidth().clip(shape).background(Surface)
        .clickable(role = Role.Button, onClick = click).padding(11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        OnlineCover(book.cover, Modifier.size(49.dp, 67.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Label(book.title, 16, weight = FontWeight.SemiBold)
            if (book.status.isNotBlank()) Label(book.status, 13, TextMuted)
        }
        Symbol(Glyph.Chevron, Accent, size = 18.dp)
    }
}

private val coverCache = object : LruCache<String, Bitmap>(4 * 1024 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
}

@Composable
private fun OnlineCover(url: String?, modifier: Modifier) {
    var cover by remember(url) { mutableStateOf(url?.let(coverCache::get)) }
    LaunchedEffect(url) {
        if (url != null && cover == null) cover = withContext(Dispatchers.IO) { fetchCover(url) }
    }
    Box(modifier.clip(RoundedCornerShape(9.dp)).background(Raised), contentAlignment = Alignment.Center) {
        val image = cover
        if (image == null) Symbol(Glyph.Library, TextMuted)
        else Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
    }
}

private fun fetchCover(url: String): Bitmap? {
    val limit = 1_000_000
    val connection = URL(url).openConnection() as HttpsURLConnection
    try {
        connection.connectTimeout = 5000
        connection.readTimeout = 5000
        connection.instanceFollowRedirects = false
        if (connection.responseCode != 200 || connection.contentType?.startsWith("image/") != true) return null
        val data = connection.inputStream.use { input ->
            val buffer = ByteArray(8192)
            val bytes = java.io.ByteArrayOutputStream()
            while (bytes.size() <= limit) {
                val count = input.read(buffer)
                if (count < 0) break
                bytes.write(buffer, 0, count)
            }
            if (bytes.size() > limit) return null
            bytes.toByteArray()
        }
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
        val longest = maxOf(bounds.outWidth, bounds.outHeight)
        if (longest !in 1..8192) return null
        val options = BitmapFactory.Options().apply { inSampleSize = (longest / 320).coerceAtLeast(1) }
        return BitmapFactory.decodeByteArray(data, 0, data.size, options)?.also { coverCache.put(url, it) }
    } catch (_: IOException) {
        return null
    } finally {
        connection.disconnect()
    }
}

@Composable
internal fun OnlineDetailPage(
    padding: PaddingValues,
    bookId: String,
    entryTitle: String,
    detail: SourceResult<OnlineDetail>,
    retry: () -> Unit,
    open: (OnlineChapter) -> Unit,
) {
    var reverse by rememberSaveable(bookId) { mutableStateOf(false) }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = padding, verticalArrangement = Arrangement.spacedBy(9.dp)) {
        when (detail) {
            SourceResult.Waiting, SourceResult.Loading -> item { OnlineMessage("正在加载章节…") }
            is SourceResult.Problem -> item { OnlineMessage(detail.message, "重试", retry) }
            is SourceResult.Ready -> {
                val data = detail.data
                item {
                    Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(15.dp)) {
                        OnlineCover(data.book.cover, Modifier.size(98.dp, 135.dp))
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                            Label(data.book.title.ifBlank { entryTitle }, 24, weight = FontWeight.Bold)
                            Label(data.book.status.ifBlank { "漫画柜" }, 13, TextMuted)
                        }
                    }
                    if (data.description.isNotBlank()) Label(data.description, 14, TextMuted, lines = 5)
                }
                item {
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Label("章节 · ${data.chapters.size}", 19, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        TextAction(if (reverse) "最早优先" else "最新优先", { reverse = !reverse })
                    }
                }
                val chapters = if (reverse) data.chapters.asReversed() else data.chapters
                if (chapters.isEmpty()) item { OnlineMessage("该作品暂无可显示的章节") }
                items(chapters, key = OnlineChapter::id) { chapter ->
                    val shape = RoundedCornerShape(14.dp)
                    Row(Modifier.fillMaxWidth().clip(shape).background(Surface)
                        .clickable(role = Role.Button) { open(chapter) }.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Label(chapter.title, 15, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        if (chapter.group.isNotEmpty()) Label(chapter.group, 12, TextMuted)
                        Symbol(Glyph.Chevron, Accent, size = 16.dp)
                    }
                }
            }
        }
    }
}

@Suppress("SetJavaScriptEnabled")
@Composable
internal fun OnlineReaderPage(
    padding: PaddingValues,
    bookId: String,
    chapterId: String,
    onChapter: (String) -> Unit,
) {
    val onChapterChanged by rememberUpdatedState(onChapter)
    var requestedChapter by remember(bookId) { mutableStateOf("") }
    var progress by remember(bookId) { mutableIntStateOf(0) }
    var problem by remember(bookId) { mutableStateOf<String?>(null) }
    var retry by remember(bookId) { mutableIntStateOf(0) }
    Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding() - 16.dp)) {
        androidx.compose.runtime.key(retry) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    WebView(context).apply {
                        setBackgroundColor(android.graphics.Color.rgb(12, 22, 27))
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.allowFileAccess = false
                        settings.allowContentAccess = false
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
                        settings.javaScriptCanOpenWindowsAutomatically = false
                        settings.setSupportMultipleWindows(false)
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, false)
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean =
                                request.isForMainFrame && Manhuagui.chapterAt(request.url, bookId) == null

                            override fun onPageStarted(view: WebView, url: String, favicon: Bitmap?) {
                                val openedChapter = Manhuagui.chapterAt(Uri.parse(url), bookId) ?: return
                                requestedChapter = openedChapter
                                onChapterChanged(openedChapter)
                                problem = null
                            }

                            override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                                if (request.isForMainFrame) problem = "章节未能加载，请检查网络后重试。"
                            }

                            override fun onReceivedHttpError(view: WebView, request: WebResourceRequest, errorResponse: WebResourceResponse) {
                                if (request.isForMainFrame) problem = "漫画柜返回 HTTP ${errorResponse.statusCode}。"
                            }
                        }
                        webChromeClient = object : WebChromeClient() {
                            override fun onProgressChanged(view: WebView, percent: Int) { progress = percent }
                        }
                        requestedChapter = chapterId
                        loadUrl(Manhuagui.readerUrl(bookId, chapterId))
                    }
                },
                onRelease = { view -> view.stopLoading(); view.destroy() },
                update = { view ->
                    if (requestedChapter != chapterId) {
                        requestedChapter = chapterId
                        view.loadUrl(Manhuagui.readerUrl(bookId, chapterId))
                    }
                },
            )
        }
        Crossfade(progress in 1..99, animationSpec = tween(150), label = "阅读加载") { loading ->
            if (loading && problem == null) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(1, 100) / 100f).height(2.dp).background(Accent))
            }
        }
        problem?.let { message ->
            Box(Modifier.fillMaxSize().background(Backdrop).padding(20.dp), contentAlignment = Alignment.Center) {
                OnlineMessage(message, "重试") { progress = 0; problem = null; retry++ }
            }
        }
    }
}
