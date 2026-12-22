package com.kiloxgo.komics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.geometry.Rect
import androidx.compose.animation.core.snap
import androidx.compose.animation.togetherWith
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.AnimatedContent
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Stable
import androidx.compose.runtime.key
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.border
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import kotlin.math.roundToInt

internal sealed interface SourceResult<out T> {
    data object Waiting : SourceResult<Nothing>
    data object Loading : SourceResult<Nothing>
    data class Ready<T>(val data: T) : SourceResult<T>
    data class Problem(val message: String) : SourceResult<Nothing>
}

/** 封面和阅读页共用的图片解码与内存缓存。 */
internal object Images {
    private const val DEFAULT_CACHE = 512 * 1024 * 1024

    private val cache = object : LruCache<String, Bitmap>(DEFAULT_CACHE) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }

    private val thumbnails = object : LruCache<String, Bitmap>(16 * 1024 * 1024) {
        override fun sizeOf(key: String, value: Bitmap) = value.allocationByteCount
    }
    private val raw = object : LruCache<String, ByteArray>(32 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val downloads = SharedLoads<ByteArray>(scope)
    private val decodes = SharedLoads<Bitmap>(scope)
    private val thumbnailSlot = Semaphore(1)

    private fun bitmaps(key: String) = if (key.endsWith("#thumb")) thumbnails else cache
    fun cached(key: String): Bitmap? = bitmaps(key).get(key)

    /** 图片的宽高比。位图被挤出缓存后仍然保留，翻页时靠它确定图片的位置。 */
    private val ratios = java.util.concurrent.ConcurrentHashMap<String, Float>()

    fun ratio(key: String): Float? = ratios[key]

    fun clear() {
        cache.evictAll()
        thumbnails.evictAll()
        raw.evictAll()
        ratios.clear()
    }

    /** 位图存放在原生内存里，不占 Java 堆。默认 512 MB，内存小的手机最多用总内存的八分之一。 */
    fun configure(context: android.content.Context) {
        val info = android.app.ActivityManager.MemoryInfo()
        context.getSystemService(android.app.ActivityManager::class.java).getMemoryInfo(info)
        cache.resize(minOf(DEFAULT_CACHE.toLong(), info.totalMem / 8).toInt())
    }

    /** 应用在后台时只留一小部分，避免因占用内存过多被系统结束。 */
    fun trim() {
        cache.trimToSize(64 * 1024 * 1024)
        thumbnails.evictAll()
        raw.evictAll()
    }

    private suspend fun download(key: String, request: ImageRequest): ByteArray = downloads.load(key) {
        raw.get(key)?.let { return@load it }
        val urls = listOf(request.url) + request.fallbackUrls
        var error: IOException? = null
        for (url in urls) {
            try {
                val data = Http.bytes(url, request.headers, client = if (urls.size > 1) Http.cdn else Http.client)
                raw.put(key, data)
                request.onLoaded(url)
                return@load data
            } catch (failure: IOException) {
                if (failure is HttpStatusException && failure.code in listOf(401, 403, 429)) throw failure
                error = failure
            }
        }
        throw error ?: IOException("图片加载失败")
    }

    suspend fun loadThumbnail(page: PageImage): Bitmap = thumbnailSlot.withPermit {
        val key = "${page.key}#thumb"
        cached(key)?.let { return@withPermit it }
        cached(page.key)?.let { full ->
            return@withPermit withContext(Dispatchers.Default) {
                Bitmap.createScaledBitmap(full, 120, (full.height * 120L / full.width).toInt().coerceAtLeast(1), true)
                    .also { thumbnails.put(key, it) }
            }
        }
        load(key, page.resolve(), 120, page.key)
    }

    suspend fun load(key: String, request: ImageRequest, maxWidth: Int, rawKey: String = key): Bitmap =
        decodes.load(key) {
            cached(key)?.let { return@load it }
            val data = download(rawKey, request)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(data, 0, data.size, bounds)
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) {
                raw.remove(rawKey)
                throw IOException("图片无法解码")
            }
            val transform = request.transform
            var sample = 1
            // 需要还原切片的图片先按原尺寸还原，避免降采样后切片边界错位。
            while ((transform == null && bounds.outWidth / (sample * 2) >= maxWidth) ||
                (bounds.outWidth / sample).toLong() * (bounds.outHeight / sample) * 4 > 48_000_000L) sample *= 2
            val decoded = BitmapFactory.decodeByteArray(data, 0, data.size,
                BitmapFactory.Options().apply { inSampleSize = sample })
                ?: run {
                    raw.remove(rawKey)
                    throw IOException("图片无法解码")
                }
            val result = if (transform == null) decoded else {
                val restored = transform(decoded)
                if (restored !== decoded) decoded.recycle()
                if (restored.width <= maxWidth) restored else {
                    val scaled = Bitmap.createScaledBitmap(restored, maxWidth,
                        (restored.height.toLong() * maxWidth / restored.width).toInt().coerceAtLeast(1), true)
                    if (scaled !== restored) restored.recycle()
                    scaled
                }
            }
            ratios[key] = result.width.toFloat() / result.height
            bitmaps(key).put(key, result)
            // 提前把位图交给渲染线程上传，首次绘制时不必在主线程等待。
            result.prepareToDraw()
            result
        }
}


/**
 * 阅读器。支持垂直滚动和纸质翻页两种模式。点按中间切换工具栏；
 * 右上角菜单调整阅读设置；翻页模式缩略图在底部，滚动模式缩略图竖排在右侧。
 */
@Composable
internal fun ReaderScreen(
    book: OnlineBook,
    chapters: List<OnlineChapter>,
    chapter: OnlineChapter,
    startPage: Int,
    store: KomicsStore,
    glass: Boolean,
    top: Dp,
    bottom: Dp,
    back: () -> Unit,
    switchChapter: (OnlineChapter) -> Unit,
) {
    val source = Sources.get(book.source)
    var retry by remember(chapter.id) { mutableIntStateOf(0) }
    var pages by remember(chapter.id) { mutableStateOf<SourceResult<List<PageImage>>>(SourceResult.Loading) }
    var chrome by remember { mutableStateOf(true) }
    var chapterList by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var widthIndex by remember { mutableIntStateOf(store.readerWidth) }
    var hint by remember { mutableStateOf<String?>(null) }
    val paged = store.readerPaged
    val rtl = store.readerRtl
    val listState = remember(chapter.id) { LazyListState() }
    val scope = rememberCoroutineScope()
    var catalog by remember(book.key, chapters) { mutableStateOf(chapters) }
    var catalogError by remember(book.key) { mutableStateOf<String?>(null) }
    var catalogRetry by remember(book.key) { mutableIntStateOf(0) }
    LaunchedEffect(book.key, catalogRetry) {
        catalogError = null
        try {
            catalog = Feeds.detail(book, force = catalogRetry > 0).chapters
        } catch (error: IOException) {
            catalogError = error.message ?: "章节目录加载失败"
        }
    }
    val directory = catalog.ifEmpty { listOf(chapter) }
    val activeChapter = directory.find { it.id == chapter.id } ?: chapter
    val (next, previous) = ChapterOrder.neighbours(directory, activeChapter)
    val density = LocalDensity.current
    val maxWidth = with(density) { LocalConfiguration.current.screenWidthDp.dp.roundToPx() }

    LaunchedEffect(chapter.id, retry) {
        pages = SourceResult.Loading
        pages = try {
            val list = source?.pages(book.id, chapter.id) ?: throw IOException("这个来源已不可用")
            SourceResult.Ready(list)
        } catch (error: IOException) {
            ReaderHero.ready = true
            SourceResult.Problem(error.message ?: "加载失败")
        }
    }
    val list = (pages as? SourceResult.Ready)?.data.orEmpty()
    val total = list.size
    val turner = remember(chapter.id) { PageTurner() }
    // 当前页在两种模式间共用，切换模式时停在同一页。
    var current by remember(chapter.id) { mutableIntStateOf(startPage) }
    LaunchedEffect(chapter.id, total, paged) {
        if (total == 0) return@LaunchedEffect
        val target = current.coerceIn(0, total - 1)
        current = target
        if (paged) {
            turner.jump(target)
            snapshotFlow { turner.index }.collect { current = it.coerceAtMost(total - 1) }
        } else {
            listState.scrollToItem(target)
            snapshotFlow { listState.firstVisibleItemIndex }.collect { current = it.coerceAtMost(total - 1) }
        }
    }
    LaunchedEffect(chapter.id, total) {
        if (total == 0) return@LaunchedEffect
        snapshotFlow { current.coerceIn(0, total - 1) }.distinctUntilChanged().collect { page ->
            store.saveProgress(ReadingProgress(book, chapter.id, chapter.title, page, total, System.currentTimeMillis()))
        }
    }
    // Key each load by page so it survives a turn while the page stays in the window.
    // Keep the current page in the window to hand its in-flight load to the reader.
    val preloadSlots = remember(chapter.id) { Semaphore(2) }
    for (index in current..current + 8) {
        val page = list.getOrNull(index) ?: break
        key(page.key) {
            LaunchedEffect(chapter.id, page, maxWidth) {
                preloadSlots.withPermit {
                    if (Images.cached(page.key) != null) return@withPermit
                    try {
                        Images.load(page.key, page.resolve(), maxWidth)
                    } catch (_: IOException) { page.invalidate() }
                }
            }
        }
    }
    LaunchedEffect(hint) {
        if (hint != null) {
            kotlinx.coroutines.delay(1100)
            hint = null
        }
    }
    BackHandler(chapterList || menu) { chapterList = false; menu = false }

    fun seek(target: Int) {
        if (paged) turner.jump(target.coerceIn(0, total)) else scope.launch { listState.scrollToItem(target) }
    }
    fun turn(forward: Boolean) {
        val target = turner.index + if (forward) 1 else -1
        when {
            target < 0 -> previous?.let(switchChapter) ?: run { hint = "已经是第一页" }
            target > total -> next?.let(switchChapter) ?: run { hint = "已经是最后一章" }
            else -> scope.launch { turner.turn(forward) }
        }
    }

    val widths = listOf(1f, 0.86f, 0.72f)
    Box(Modifier.fillMaxSize().background(Color.Black).pointerInput(paged, store.tapNextOnRight) {
        detectTapGestures { offset ->
            val third = size.width / 3f
            val zone = when {
                !paged -> 0
                offset.x < third -> -1
                offset.x > third * 2 -> 1
                else -> 0
            }
            if (zone == 0) chrome = !chrome
            else {
                chrome = false
                menu = false
                turn(forward = (zone == 1) == store.tapNextOnRight)
            }
        }
    }) {
        val end: @Composable () -> Unit = {
            Column(Modifier.fillMaxWidth().padding(28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Label("「${chapter.title}」读完了", 15, TextMuted)
                if (next != null) PrimaryButton("下一章 · ${next.title}", Glyph.Next) { switchChapter(next) }
                else if (catalogError != null) TextAction("章节目录加载失败 · 重试", { catalogRetry++ })
                else Label(if (catalog.isEmpty()) "正在获取章节目录…" else "已经是本组最后一章", 13, TextMuted)
            }
        }
        when (val result = pages) {
            SourceResult.Waiting, SourceResult.Loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Label("正在读取「${chapter.title}」…", 15, TextMuted)
            }
            is SourceResult.Problem -> Column(Modifier.fillMaxSize().padding(32.dp), verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally) {
                Label(result.message, 15, TextMuted)
                TextAction("重试", { retry++ })
            }
            is SourceResult.Ready -> if (paged) {
                PaperPages(turner, total + 1, rtl, Modifier.fillMaxSize(), bounds = { number, size ->
                    // 按图片比例算出它在页面里的实际位置（宽度受「大小」设置限制，居中显示）。
                    // 还没加载出来的页面用占位框的比例。
                    val ratio = result.data.getOrNull(number)?.let { Images.ratio(it.key) } ?: 0.7f
                    val shownWidth = minOf(size.width * widths[widthIndex], size.height * ratio)
                    val shown = Size(shownWidth, shownWidth / ratio)
                    Rect(Offset((size.width - shown.width) / 2f, (size.height - shown.height) / 2f), shown)
                }) { number ->
                    Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
                        if (number < total) ReaderImage(result.data[number], maxWidth, number + 1,
                            Modifier.fillMaxWidth(widths[widthIndex]), fit = true,
                            reload = { if (book.source == Manhuagui.id) retry++ }) { ReaderHero.ready = true }
                        else end()
                    }
                }
            } else LazyColumn(Modifier.fillMaxSize(), state = listState,
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(top = top, bottom = bottom + 40.dp)) {
                itemsIndexed(result.data, key = { _, page -> page.key }) { number, page ->
                    ReaderImage(page, maxWidth, number + 1, Modifier.fillMaxWidth(widths[widthIndex]),
                        reload = { if (book.source == Manhuagui.id) retry++ }) {
                        ReaderHero.ready = true
                    }
                }
                item(key = "end") { end() }
            }
        }

        val enter = fadeIn(tween(180)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) { -it / 3 }
        val exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { -it / 3 }
        AnimatedVisibility(chrome, Modifier.align(Alignment.TopStart), enter = enter, exit = exit) {
            Column(Modifier.fillMaxWidth().padding(top = top + 6.dp, start = 14.dp, end = 14.dp),
                horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    RoundButton(Glyph.Back, "返回", glass, onClick = back)
                    RoundButton(Glyph.List, "章节目录", glass) { chapterList = true }
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Label(chapter.title, 15, weight = FontWeight.SemiBold, lines = 1)
                        Label(book.title, 12, TextMuted, lines = 1)
                    }
                    GlassPanel(glass, "大小", 23.dp, Modifier.size(46.dp).pressable(description = "页面大小") {
                        widthIndex = (widthIndex + 1) % widths.size
                        store.updateReaderWidth(widthIndex)
                        hint = "页面宽度 ${(widths[widthIndex] * 100).roundToInt()}%"
                    }) {
                        Label("大小", 13, weight = FontWeight.SemiBold, modifier = Modifier.align(Alignment.Center))
                    }
                    RoundButton(Glyph.More, "阅读设置", glass) { menu = !menu }
                }
                if (total > 0) GlassPanel(glass, "页码", 16.dp, Modifier.height(32.dp)) {
                    Label("${(current + 1).coerceAtMost(total)}/$total 页", 13, weight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.Center).padding(horizontal = 12.dp))
                }
            }
        }
        // 翻页模式：缩略图横排在底部。
        AnimatedVisibility(chrome && total > 0 && paged, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(180)) + slideInVertically(spring(dampingRatio = 0.9f, stiffness = 500f)) { it / 3 },
            exit = fadeOut(tween(150)) + slideOutVertically(tween(180)) { it / 3 }) {
            GlassPanel(glass, "缩略图", 26.dp, Modifier.fillMaxWidth()
                .padding(start = 12.dp, end = 12.dp, bottom = bottom + 10.dp).height(84.dp)) {
                ThumbnailStrip(list, current, vertical = false, reverse = rtl, seek = ::seek,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(26.dp)))
            }
        }
        // 滚动模式：缩略图竖排在右侧。
        AnimatedVisibility(chrome && total > 0 && !paged, Modifier.align(Alignment.CenterEnd),
            enter = fadeIn(tween(180)) + slideInHorizontally(spring(dampingRatio = 0.9f, stiffness = 500f)) { it / 2 },
            exit = fadeOut(tween(150)) + slideOutHorizontally(tween(180)) { it / 2 }) {
            GlassPanel(glass, "缩略图", 24.dp, Modifier.padding(end = 10.dp, top = top + 120.dp, bottom = bottom + 30.dp)
                .width(64.dp).fillMaxHeight()) {
                ThumbnailStrip(list, current, vertical = true, reverse = false, seek = ::seek,
                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(24.dp)))
            }
        }
        AnimatedVisibility(hint != null, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Label(hint.orEmpty(), 15, weight = FontWeight.SemiBold, modifier = Modifier
                .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(14.dp)).padding(horizontal = 18.dp, vertical = 11.dp))
        }

        // 阅读设置菜单：从右上角按钮处展开，子菜单在左侧单独弹出，主菜单尺寸不变。
        if (menu) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { menu = false } })
        AnimatedVisibility(menu, Modifier.align(Alignment.TopEnd).padding(top = top + 60.dp, end = 14.dp),
            enter = fadeIn(tween(140)) + scaleIn(spring(dampingRatio = 0.82f, stiffness = 650f), initialScale = 0.88f,
                transformOrigin = TransformOrigin(1f, 0f)),
            exit = fadeOut(tween(120)) + scaleOut(tween(140), targetScale = 0.92f, transformOrigin = TransformOrigin(1f, 0f))) {
            ReaderMenu(store, glass) { message -> hint = message }
        }

        AnimatedVisibility(chapterList, Modifier.fillMaxSize(), enter = fadeIn(tween(200)), exit = fadeOut(tween(180))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.5f)).pointerInput(Unit) {
                detectTapGestures { chapterList = false }
            })
        }
        AnimatedVisibility(chapterList, Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring(dampingRatio = 0.88f, stiffness = 420f)) { it },
            exit = slideOutVertically(tween(220)) { it }) {
            ChapterSheet(directory, activeChapter, bottom, catalogError, { catalogRetry++ }) { target ->
                chapterList = false
                if (target.id != chapter.id) switchChapter(target)
            }
        }
    }
}

/**
 * 纸质翻页状态。index 是停留的页；progress 为 0..1 表示把 index 页翻过去的进度，
 * 负值表示把上一页翻回来。
 */
@Stable
internal class PageTurner {
    var index by mutableIntStateOf(0)
        private set
    var count by mutableIntStateOf(1)
    val progress = Animatable(0f)

    fun jump(target: Int) {
        index = target.coerceIn(0, (count - 1).coerceAtLeast(0))
    }

    private val spec = spring<Float>(dampingRatio = 1f, stiffness = 500f)

    // 点按翻页很快（Shiro 约 150 毫秒），拖动松手后按剩余距离补完。
    private val quick = tween<Float>(230, easing = FastOutSlowInEasing)

    suspend fun turn(forward: Boolean) {
        if (forward && index >= count - 1 || !forward && index <= 0) return
        progress.animateTo(if (forward) 1f else -1f, quick)
        index += if (forward) 1 else -1
        progress.snapTo(0f)
    }

    suspend fun drag(delta: Float) {
        val min = if (index > 0) -1f else 0f
        val max = if (index < count - 1) 1f else 0f
        progress.snapTo((progress.value + delta).coerceIn(min, max))
    }

    suspend fun release(velocity: Float) {
        val value = progress.value
        val forward = value > 0f
        val commit = kotlin.math.abs(value) > 0.32f || kotlin.math.abs(velocity) > 1.2f && (velocity > 0f) == forward
        if (value != 0f && commit) turn(forward) else progress.animateTo(0f, spec)
    }
}

/**
 * 纸质翻页：上层页面从外侧边缘被掀起，翻起的部分露出纸背，折线处投下阴影，下一页在下面逐渐露出。
 * 往回翻时把上一页按同样的方式翻回来。从右到左阅读时整体镜像。
 */
@Composable
private fun PaperPages(turner: PageTurner, count: Int, rtl: Boolean, modifier: Modifier,
                       bounds: (Int, Size) -> Rect = { _, size -> Rect(Offset.Zero, size) },
                       page: @Composable (Int) -> Unit) {
    turner.count = count
    val scope = rememberCoroutineScope()
    BoxWithConstraints(modifier.pointerInput(rtl) {
        val tracker = VelocityTracker()
        detectHorizontalDragGestures(
            onDragStart = { tracker.resetTracking() },
            onDragEnd = {
                val speed = tracker.calculateVelocity().x / size.width
                scope.launch { turner.release(if (rtl) speed else -speed) }
            },
            onDragCancel = { scope.launch { turner.release(0f) } },
        ) { change, amount ->
            tracker.addPosition(change.uptimeMillis, change.position)
            change.consume()
            scope.launch { turner.drag((if (rtl) amount else -amount) / size.width) }
        }
    }) {
        val raw = turner.progress.value
        // 往回翻等同于把上一页翻到 1 - |p| 的位置。
        val topIndex = if (raw < 0f) turner.index - 1 else turner.index
        val underIndex = if (raw < 0f) turner.index else turner.index + 1
        val p = if (raw < 0f) 1f + raw else raw
        val turning = raw != 0f
        val layer = rememberGraphicsLayer()

        // 两页图片大小不同时，下一页超出本页图片的部分也跟着折线露出，不会一开始就整块出现。
        if (turning && underIndex < count) Box(Modifier.fillMaxSize().drawWithContent {
            val paper = bounds(topIndex, size)
            val margin = if (rtl) size.width - paper.right else paper.left
            val edge = (margin + curlReach(paper.width, p) - margin * p).coerceIn(0f, size.width)
            clipRect(left = if (rtl) 0f else edge, right = if (rtl) size.width - edge else size.width) {
                this@drawWithContent.drawContent()
            }
        }) { key(underIndex) { page(underIndex) } }
        if (topIndex in 0 until count) Box(Modifier.fillMaxSize().drawWithContent {
            if (!turning) drawContent() else {
                layer.record { this@drawWithContent.drawContent() }
                drawPaperCurl(layer, p, rtl, bounds(topIndex, size))
            }
        }) { key(topIndex) { page(topIndex) } }
    }
}

/**
 * 把页面当成一张纸卷起来：折线左侧的部分平铺不动，折线右侧的部分绕一根半径为 R 的圆柱卷起，
 * 卷过半圈后以纸背朝上平铺回本页上方。按竖条把页面图像映射到圆柱上：
 * 弧长 s 处的内容画到 x = 折线 + R·sin(s/R)，过了四分之一圈就是纸背（左右镜像，并盖上一层纸色）。
 * 所有位置先在「从外侧边缘翻起」的坐标 u 里算，从右到左阅读时再镜像成屏幕坐标。
 */
private fun DrawScope.drawPaperCurl(layer: GraphicsLayer, p: Float, rtl: Boolean, paperRect: Rect) {
    // 只有图片本身是纸，图片外的黑边不参与翻页。
    clipRect(paperRect.left, paperRect.top, paperRect.right, paperRect.bottom) {
        translate(paperRect.left, paperRect.top) { curlPaper(layer, p, rtl, paperRect) }
    }
}

private fun curlRadius(width: Float) = width * 0.17f

private fun curlFold(width: Float, p: Float) = (width + curlRadius(width)) * (1f - p) - curlRadius(width)

/** 圆柱最外侧的位置：再往外就是已经露出来的下一页。 */
private fun curlReach(width: Float, p: Float): Float {
    val radius = curlRadius(width)
    val fold = curlFold(width, p)
    val angle = ((width - fold) / radius).coerceIn(0f, Math.PI.toFloat() / 2f)
    return fold + radius * kotlin.math.sin(angle)
}

private fun DrawScope.curlPaper(layer: GraphicsLayer, p: Float, rtl: Boolean, paperRect: Rect) {
    val w = paperRect.width
    val h = paperRect.height
    fun drawPage() = translate(-paperRect.left, -paperRect.top) { drawLayer(layer) }
    // 纸从外侧边缘卷成一根圆柱，向内滚动；卷进去的部分看不见，只露出圆柱这一条（宽度约为 R）。
    val radius = curlRadius(w)
    val fold = curlFold(w, p)
    val lifted = w - fold
    if (lifted <= 0f) { drawPage(); return }
    fun x(u: Float) = if (rtl) w - u else u
    fun band(from: Float, to: Float) = minOf(x(from), x(to)) to maxOf(x(from), x(to))

    /** 把内容 [srcFrom, srcTo] 线性映射到 [dstFrom, dstTo]（都在 u 坐标里），可能镜像。 */
    fun strip(srcFrom: Float, srcTo: Float, dstFrom: Float, dstTo: Float, paper: Float, shade: Float) {
        if (kotlin.math.abs(dstTo - dstFrom) < 0.3f || srcTo - srcFrom < 0.01f) return
        val k = (dstTo - dstFrom) / (srcTo - srcFrom)
        val offset = if (rtl) w - dstFrom - k * (w - srcFrom) else dstFrom - k * srcFrom
        // 边界对齐到整像素，相邻竖条既不重叠也不留缝，纸背上不会出现细线。
        val (from, to) = band(dstFrom, dstTo)
        val left = kotlin.math.round(from)
        val right = kotlin.math.round(to)
        if (right <= left) return
        clipRect(left, 0f, right, h) {
            withTransform({ translate(offset, 0f); scale(k, 1f, Offset.Zero) }) { drawPage() }
            if (paper > 0f) drawRect(Color(0xFFF6F4F0).copy(alpha = paper), Offset(left, 0f), Size(right - left, h))
            if (shade > 0f) drawRect(Color.Black.copy(alpha = shade), Offset(left, 0f), Size(right - left, h))
        }
    }

    // 1. 还平铺着的部分。
    if (fold > 0f) {
        val (left, right) = band(0f, fold)
        clipRect(left, 0f, right, h) { drawPage() }
    }
    // 2. 圆柱在下一页上的投影。
    val reach = fold + radius
    val (shadowLeft, shadowRight) = band(reach, reach + radius * 0.5f + 12f)
    val shadowStrength = 0.38f * (1f - p * 0.5f)
    drawRect(Brush.horizontalGradient(
        if (rtl) listOf(Color.Transparent, Color.Black.copy(alpha = shadowStrength)) else listOf(Color.Black.copy(alpha = shadowStrength), Color.Transparent),
        startX = shadowLeft, endX = shadowRight), Offset(shadowLeft, 0f), Size(shadowRight - shadowLeft, h))
    val half = Math.PI.toFloat() / 2f
    val arc = minOf(lifted / radius, 2f * half)
    val steps = 16
    // 3. 圆柱正面：内容沿圆柱向上卷，越往顶部越压缩、越暗。
    for (i in 0 until steps) {
        val t0 = minOf(arc, half) / steps * i
        val t1 = minOf(arc, half) / steps * (i + 1)
        strip(fold + radius * t0, fold + radius * t1, fold + radius * kotlin.math.sin(t0), fold + radius * kotlin.math.sin(t1),
            0f, 0.28f * (t1 / half) * (t1 / half))
    }
    // 4. 圆柱背面：纸背朝外，内容左右镜像、透过纸色可见；顶部最亮，往回卷处渐暗。
    if (arc > half) for (i in 0 until steps) {
        val t0 = half + (arc - half) / steps * i
        val t1 = half + (arc - half) / steps * (i + 1)
        strip(fold + radius * t0, fold + radius * t1, fold + radius * kotlin.math.sin(t0), fold + radius * kotlin.math.sin(t1),
            0.5f, 0.22f * ((t1 - half) / half))
    }
    // 5. 卷起处的细高光。
    if (arc > half) {
        val (left, right) = band(fold + radius - 3f, fold + radius)
        drawRect(Color.White.copy(alpha = 0.35f), Offset(left, 0f), Size(right - left, h))
    }
}

/** 阅读设置：主菜单固定尺寸，点开一项后子菜单在左侧对齐弹出。 */
@Composable
private fun ReaderMenu(store: KomicsStore, glass: Boolean, notify: (String) -> Unit) {
    var open by remember { mutableStateOf<Int?>(null) }
    val rowHeight = 60.dp
    val sections = listOf(
        Triple("阅读方向", Glyph.Refresh, if (store.readerRtl) "从右到左" else "从左到右"),
        Triple("阅读模式", Glyph.Book, if (store.readerPaged) "翻页" else "垂直滚动"),
        Triple("点按翻页", Glyph.Next, if (store.tapNextOnRight) "点右侧下一页" else "点左侧下一页"),
    )
    // 宽度固定：子菜单出现、消失时主菜单的位置不变。
    // 主菜单若随布局移动，系统模糊会慢一帧跟上，右侧边缘就会闪一下。
    Box(Modifier.width(228.dp + 8.dp + 176.dp)) {
        // 子菜单与所点的那一行对齐，从这一行的左侧向左展开；换一行时旧的收回、新的在对应行展开。
        AnimatedContent(open, Modifier.align(Alignment.TopStart), contentAlignment = Alignment.TopEnd, label = "子菜单",
            transitionSpec = {
                ((fadeIn(tween(130)) + scaleIn(spring(dampingRatio = 0.82f, stiffness = 650f), initialScale = 0.6f,
                    transformOrigin = TransformOrigin(1f, 0.5f)) +
                    slideInHorizontally(spring(dampingRatio = 0.85f, stiffness = 650f)) { it / 5 }) togetherWith
                    (fadeOut(tween(90)) + scaleOut(tween(120), targetScale = 0.8f, transformOrigin = TransformOrigin(1f, 0.5f))))
                    .using(SizeTransform(clip = false) { _, _ -> snap() })
            }) { section ->
            if (section == null) Box(Modifier.size(0.dp)) else
            GlassPanel(glass, "子菜单", 18.dp, Modifier.padding(top = (8.dp + rowHeight * section - 14.dp).coerceAtLeast(0.dp)).width(176.dp)) {
                run {
                    Column(Modifier.padding(6.dp).pointerInput(Unit) { detectTapGestures { } }) {
                        when (section) {
                            0 -> {
                                MenuChoice("从左到右", !store.readerRtl) { store.updateReader(rtl = false); notify("从左到右阅读") }
                                MenuChoice("从右到左", store.readerRtl) { store.updateReader(rtl = true); notify("从右到左阅读") }
                            }
                            1 -> {
                                MenuChoice("翻页", store.readerPaged) { store.updateReader(paged = true); notify("翻页模式") }
                                MenuChoice("垂直滚动", !store.readerPaged) { store.updateReader(paged = false); notify("垂直滚动") }
                            }
                            else -> {
                                MenuChoice("点右侧翻下一页", store.tapNextOnRight) { store.updateReader(nextOnRight = true) }
                                MenuChoice("点左侧翻下一页", !store.tapNextOnRight) { store.updateReader(nextOnRight = false) }
                            }
                        }
                    }
                }
            }
        }
        GlassPanel(glass, "阅读设置", 22.dp, Modifier.align(Alignment.TopEnd).width(228.dp)) {
            Column(Modifier.padding(vertical = 8.dp).pointerInput(Unit) { detectTapGestures { } }) {
                sections.forEachIndexed { number, (title, glyph, value) ->
                    MenuSection(title, glyph, value, open == number, rowHeight) { open = if (open == number) null else number }
                }
                if (!store.readerPaged) Label("方向和点按翻页在翻页模式下生效", 11, TextMuted,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
            }
        }
    }
}

@Composable
private fun MenuSection(title: String, glyph: Glyph, value: String, active: Boolean, height: Dp, toggle: () -> Unit) {
    val highlight by animateColorAsState(if (active) Color.White.copy(alpha = 0.1f) else Color.Transparent,
        tween(140), label = "菜单高亮")
    Row(Modifier.fillMaxWidth().height(height).padding(horizontal = 6.dp).clip(RoundedCornerShape(14.dp))
        .background(highlight).pressable(description = title, onClick = toggle).padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Symbol(glyph, TextMain, Modifier.size(18.dp))
        Column(Modifier.weight(1f)) {
            Label(title, 15)
            Label(value, 12, TextMuted)
        }
        Symbol(Glyph.Chevron, if (active) TextMain else TextMuted, Modifier.size(14.dp).graphicsLayer { rotationZ = 180f })
    }
}

@Composable
private fun MenuChoice(text: String, selected: Boolean, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp))
        .background(if (selected) Color.White.copy(alpha = 0.08f) else Color.Transparent)
        .pressable(description = text, onClick = choose).padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(16.dp)) { if (selected) Symbol(Glyph.Check, Accent, Modifier.fillMaxSize()) }
        Label(text, 14, if (selected) TextMain else TextMuted, lines = 1)
    }
}

/** 缩略图条：当前页高亮并保持居中，点按跳页。横排用于底部，竖排用于右侧。 */
@Composable
private fun ThumbnailStrip(pages: List<PageImage>, current: Int, vertical: Boolean, reverse: Boolean,
                           seek: (Int) -> Unit, modifier: Modifier) {
    val state = rememberLazyListState((current - 2).coerceAtLeast(0))
    LaunchedEffect(current) {
        val visible = state.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)
        state.animateScrollToItem((current - visible / 2).coerceAtLeast(0))
    }
    val item: @Composable (Int, PageImage) -> Unit = { number, page ->
        val active = number == current
        val scale by animateFloatAsState(if (active) 1f else 0.86f, spring(stiffness = 600f), label = "缩略图")
        Box(Modifier.size(42.dp, 60.dp).graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(5.dp))
            .border(if (active) 2.dp else 0.dp, if (active) Accent else Color.Transparent, RoundedCornerShape(5.dp))
            .pressable(description = "第 ${number + 1} 页") { seek(number) }) {
            Thumbnail(page, number + 1)
        }
    }
    if (vertical) LazyColumn(modifier, state = state, contentPadding = PaddingValues(vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        itemsIndexed(pages, key = { _, page -> page.key }) { number, page -> item(number, page) }
    } else LazyRow(modifier, state = state, reverseLayout = reverse, contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        itemsIndexed(pages, key = { _, page -> page.key }) { number, page -> item(number, page) }
    }
}

@Composable
private fun Thumbnail(page: PageImage, number: Int) {
    val key = "${page.key}#thumb"
    var bitmap by remember(key) { mutableStateOf(Images.cached(key)) }
    LaunchedEffect(key) {
        if (bitmap != null) return@LaunchedEffect
        try {
            bitmap = Images.loadThumbnail(page)
        } catch (_: IOException) { page.invalidate() }
    }
    Box(Modifier.fillMaxSize().background(Color.White.copy(alpha = 0.08f)), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) Image(image.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Label("$number", 11, TextMuted)
    }
}

@Composable
private fun ChapterSheet(chapters: List<OnlineChapter>, current: OnlineChapter, bottom: Dp,
                         error: String?, retry: () -> Unit, select: (OnlineChapter) -> Unit) {
    val ordered = ChapterOrder.display(chapters)
    val state = rememberLazyListState((ordered.indexOfFirst { it.id == current.id } - 3).coerceAtLeast(0))
    Column(Modifier.fillMaxWidth().fillMaxHeight(0.62f)
        .clip(RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)).background(Surface)
        .pointerInput(Unit) { detectTapGestures { } }.padding(bottom = bottom)) {
        Box(Modifier.align(Alignment.CenterHorizontally).padding(top = 10.dp).size(38.dp, 5.dp)
            .background(Color.White.copy(alpha = 0.25f), CircleShape))
        Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Label("章节目录", 20, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
            Label("共 ${chapters.size} 话", 13, TextMuted)
        }
        LazyColumn(state = state, contentPadding = PaddingValues(bottom = 12.dp)) {
            if (error != null) item { TextAction("章节目录加载失败 · 重试", retry) }
            itemsIndexed(ordered, key = { _, item -> item.id }) { _, item ->
                val active = item.id == current.id
                Row(Modifier.fillMaxWidth().pressable { select(item) }
                    .background(if (active) Accent.copy(alpha = 0.14f) else Color.Transparent)
                    .padding(horizontal = 20.dp, vertical = 14.dp), horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Label(item.title, 15, if (active) Accent else TextMain, if (active) FontWeight.SemiBold else FontWeight.Normal, lines = 1)
                        if (item.group.isNotBlank()) Label(item.group, 12, TextMuted, lines = 1)
                    }
                    if (active) Label("正在阅读", 12, Accent)
                }
            }
        }
    }
}

@Composable
private fun ReaderImage(page: PageImage, maxWidth: Int, number: Int, modifier: Modifier, fit: Boolean = false,
                        reload: () -> Unit, onShown: () -> Unit) {
    var bitmap by remember(page.key) { mutableStateOf(Images.cached(page.key)) }
    var failed by remember(page.key) { mutableStateOf<String?>(null) }
    var attempt by remember(page.key) { mutableIntStateOf(0) }
    LaunchedEffect(page.key, attempt) {
        if (bitmap != null) {
            onShown()
            return@LaunchedEffect
        }
        failed = null
        try {
            bitmap = Images.load(page.key, page.resolve(), maxWidth)
            onShown()
        } catch (error: IOException) {
            page.invalidate()
            failed = error.message ?: "加载失败"
        }
    }
    val image = bitmap
    val alpha by animateFloatAsState(if (image != null) 1f else 0f, tween(220), label = "页面淡入")
    if (image != null) {
        if (fit) Image(image.asImageBitmap(), "第 $number 页", modifier.fillMaxHeight().graphicsLayer { this.alpha = alpha },
            contentScale = ContentScale.Fit)
        else Image(image.asImageBitmap(), "第 $number 页",
            modifier.aspectRatio(image.width.toFloat() / image.height.coerceAtLeast(1)).graphicsLayer { this.alpha = alpha },
            contentScale = ContentScale.FillWidth)
    } else {
        Box(modifier.aspectRatio(0.7f), contentAlignment = Alignment.Center) {
            val message = failed
            if (message == null) Label("$number", 30, TextMuted.copy(alpha = 0.5f), FontWeight.Bold)
            else Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Label("第 $number 页：$message", 13, TextMuted)
                TextAction("重试", { reload(); attempt++ })
            }
        }
    }
}
