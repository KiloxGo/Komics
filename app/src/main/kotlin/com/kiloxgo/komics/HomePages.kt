package com.kiloxgo.komics

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.compose.rememberLauncherForActivityResult
import android.graphics.BitmapFactory
import android.net.Uri
import android.content.Intent
import androidx.compose.ui.graphics.Brush
import android.graphics.Bitmap
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.io.IOException

internal val pageGutter = 20.dp

/** 封面：加载时显示骨架闪光，到达后淡入。 */
@Composable
internal fun CoverImage(url: String?, source: String, modifier: Modifier = Modifier,
                        fallback: (@Composable () -> Unit)? = null, onLoaded: (Bitmap) -> Unit = {}) {
    var image by remember(url) { mutableStateOf(url?.let(Images::cached)) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        image?.let(onLoaded)
        if (url != null && image == null) try {
            image = Images.load(url, ImageRequest(url,
                if (ImageSearch.isThumbnail(url)) emptyMap() else Sources.get(source)?.coverHeaders().orEmpty()), 540)
                .also(onLoaded)
        } catch (_: IOException) {
            failed = true
        }
    }
    val alpha by animateFloatAsState(if (image != null) 1f else 0f,
        tween(320, easing = androidx.compose.animation.core.FastOutSlowInEasing), label = "封面淡入")
    // 封面淡入的同时骨架光带淡出，两段动画交叠，不会突然切断。
    val loading = !failed && url != null && (image == null || alpha < 1f)
    Box(modifier.clip(coverShape).shimmer(loading) { 1f - alpha }, contentAlignment = Alignment.Center) {
        val current = image
        if (current != null) {
            Image(current.asImageBitmap(), null, Modifier.fillMaxSize().graphicsLayer { this.alpha = alpha },
                contentScale = ContentScale.Crop)
        } else if (failed || url == null) {
            if (fallback != null) fallback() else Symbol(Glyph.Book, TextMuted.copy(alpha = 0.6f), size = 26.dp)
        }
    }
}

@Composable
internal fun BookTile(book: OnlineBook, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.pressable(onClick = onClick), verticalArrangement = Arrangement.spacedBy(7.dp)) {
        CoverImage(book.cover, book.source, Modifier.fillMaxWidth().aspectRatio(0.72f))
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(book.title, 15, weight = FontWeight.SemiBold, lines = 1)
            Label(book.author.ifBlank { book.status }.ifBlank { " " }, 13, TextMuted, lines = 1)
        }
    }
}

@Composable
private fun SkeletonTile(modifier: Modifier = Modifier) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(7.dp)) {
        Box(Modifier.fillMaxWidth().aspectRatio(0.72f).clip(coverShape).shimmer())
        Box(Modifier.fillMaxWidth(0.85f).height(14.dp).clip(pillShape).shimmer())
        Box(Modifier.fillMaxWidth(0.5f).height(12.dp).clip(pillShape).shimmer())
    }
}

/** 顶部大标题。 */
@Composable
internal fun PageTitle(title: String, subtitle: String? = null, trailing: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(horizontal = pageGutter).padding(top = 6.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Label(title, 34, weight = FontWeight.Bold, lines = 2)
            subtitle?.let { Label(it, 13, TextMuted, lines = 1) }
        }
        trailing()
    }
}

@Composable
internal fun EmptyState(glyph: Glyph, title: String, text: String, action: String? = null, onAction: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().padding(horizontal = 32.dp, vertical = 90.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Symbol(glyph, TextMuted, size = 46.dp)
        Spacer(Modifier.height(4.dp))
        Label(title, 17, weight = FontWeight.SemiBold, align = TextAlign.Center)
        Label(text, 14, TextMuted, align = TextAlign.Center)
        action?.let { TextAction(it, onAction) }
    }
}

@Composable
internal fun MessageCard(text: String, action: String? = null, modifier: Modifier = Modifier, onAction: () -> Unit = {}) {
    Column(modifier.fillMaxWidth().padding(horizontal = pageGutter).background(Surface, panelShape).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Label(text, 14, TextMuted)
        action?.let { TextAction(it, onAction, Modifier.padding(start = 0.dp)) }
    }
}

// ───────────── 推荐 ─────────────

@Composable
internal fun DiscoverPage(
    store: KomicsStore,
    padding: PaddingValues,
    openBook: (List<OnlineBook>, Int) -> Unit,
    openMore: (OnlineSource, SourceCategory) -> Unit,
    resume: (ReadingProgress) -> Unit,
    openSources: () -> Unit,
    active: Boolean = true,
) {
    val sources = Sources.native.filter { it.id in store.enabledSources }
    val scope = rememberCoroutineScope()
    LaunchedEffect(sources.map { it.id }, active) { if (active) Feeds.home.refresh(sources) }
    val failed = sources.mapNotNull { source ->
        (Feeds.home.results[source.id] as? SourceResult.Problem)?.let { source to it.message }
    }
    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(26.dp)) {
        item(key = "title") { PageTitle("推荐") }
        if (store.progress.isNotEmpty()) item(key = "continue") {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Label("继续阅读", 22, weight = FontWeight.Bold, modifier = Modifier.padding(horizontal = pageGutter))
                LazyRow(contentPadding = PaddingValues(horizontal = pageGutter),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(store.progress.take(60), key = { it.book.key }) { entry ->
                        ContinueCard(entry, Modifier.animateItem(), { resume(entry) }) { store.removeProgress(entry.book) }
                    }
                }
            }
        }
        if (sources.isEmpty()) item(key = "empty") {
            EmptyState(Glyph.Source, "还没有启用数据源", "在「我的 → 数据源」里打开想看的来源。", "管理数据源", openSources)
        }
        if (failed.isNotEmpty()) item(key = "failed") {
            Column(Modifier.fillMaxWidth().padding(horizontal = pageGutter).background(Surface, panelShape)
                .padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Symbol(Glyph.Warning, TextMain, size = 20.dp)
                    Label("未能加载推荐", 16, weight = FontWeight.SemiBold)
                }
                failed.forEach { (source, message) ->
                    Label(source.name, 15, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 4.dp))
                    Label(message, 14, TextMuted)
                }
                TextAction("重试失败的数据源", { scope.launch { Feeds.home.refresh(sources, onlyFailed = true) } },
                    Modifier.padding(top = 4.dp))
            }
        }
        sources.forEach { source ->
            when (val result = Feeds.home.results[source.id]) {
                null, SourceResult.Waiting, SourceResult.Loading -> item(key = "loading-${source.id}") {
                    SkeletonRow()
                }
                is SourceResult.Ready -> result.data.forEachIndexed { index, section ->
                    item(key = "${source.id}-$index-${section.title}") {
                        SectionRow(section, Modifier.animateItem(), { section.more?.let { openMore(source, it) } }, openBook)
                    }
                }
                is SourceResult.Problem -> Unit
            }
        }
    }
}

@Composable
private fun ContinueCard(entry: ReadingProgress, modifier: Modifier, open: () -> Unit, remove: () -> Unit) {
    var menu by remember { mutableStateOf(false) }
    Row(modifier.width(300.dp).clip(cardShape).background(Raised).pressable(onClick = open).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoverImage(entry.book.cover, entry.book.source, Modifier.size(46.dp, 64.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(entry.book.title, 15, weight = FontWeight.SemiBold, lines = 1)
            Label(entry.book.author.ifBlank { entry.chapterTitle }, 13, TextMuted, lines = 1)
            Label(if (entry.pageCount > 0) "${entry.page + 1}/${entry.pageCount} 页" else entry.chapterTitle,
                13, TextMuted, lines = 1)
        }
        if (menu) TextAction("移除", { menu = false; remove() })
        else Box(Modifier.size(36.dp).clip(pillShape).pressable(description = "更多") { menu = true },
            contentAlignment = Alignment.Center) { Symbol(Glyph.More, TextMuted, size = 20.dp) }
    }
}

@Composable
private fun SkeletonRow() {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.padding(horizontal = pageGutter).size(120.dp, 22.dp).clip(pillShape).shimmer())
        Row(Modifier.padding(horizontal = pageGutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            repeat(3) { SkeletonTile(Modifier.width(140.dp)) }
        }
    }
}

@Composable
private fun SectionRow(
    section: HomeSection,
    modifier: Modifier,
    more: () -> Unit,
    openBook: (List<OnlineBook>, Int) -> Unit,
) {
    Column(modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.padding(horizontal = pageGutter)
            .then(if (section.more != null) Modifier.pressable(onClick = more) else Modifier)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Label(section.title, 22, weight = FontWeight.Bold, lines = 1)
                if (section.more != null) Symbol(Glyph.Chevron, TextMuted, size = 20.dp)
            }
            Label(section.subtitle, 14, TextMuted, lines = 1)
        }
        LazyRow(contentPadding = PaddingValues(horizontal = pageGutter), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            itemsIndexed(section.books, key = { _, book -> book.key }) { index, book ->
                BookTile(book, Modifier.width(140.dp)) { openBook(section.books, index) }
            }
        }
    }
}

// ───────────── 分类 ─────────────

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoriesPage(
    store: KomicsStore,
    padding: PaddingValues,
    open: (OnlineSource, SourceCategory) -> Unit,
    openSources: () -> Unit,
    active: Boolean = true,
) {
    val sources = Sources.native.filter { it.id in store.enabledSources }
    val scope = rememberCoroutineScope()
    LaunchedEffect(sources.map { it.id }, active) { if (active) Feeds.categories.refresh(sources) }
    LazyColumn(Modifier.fillMaxSize(), state = rememberLazyListState(), contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item(key = "title") { PageTitle("分类") }
        if (sources.isEmpty()) item(key = "empty") {
            EmptyState(Glyph.Category, "还没有启用数据源", "启用数据源后，这里会列出各来源的分类和榜单。", "管理数据源", openSources)
        }
        sources.forEach { source ->
            item(key = "head-${source.id}") {
                Label(source.name, 21, weight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = pageGutter).padding(top = 10.dp))
            }
            val result = Feeds.categories.results[source.id]
            if (result !is SourceResult.Ready) item(key = "body-${source.id}") {
                when (result) {
                    is SourceResult.Problem -> MessageCard(result.message, "重试") {
                        scope.launch { Feeds.categories.refresh(listOf(source), onlyFailed = true) }
                    }
                    else -> FlowRow(Modifier.padding(horizontal = pageGutter),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        repeat(6) { Box(Modifier.size(86.dp, 38.dp).clip(pillShape).shimmer()) }
                    }
                }
            } else {
                val withCovers = result.data.filter { it.cover != null }
                val plain = result.data.filter { it.cover == null }
                if (plain.isNotEmpty()) item(key = "chips-${source.id}") {
                    FlowRow(Modifier.padding(horizontal = pageGutter), horizontalArrangement = Arrangement.spacedBy(9.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        plain.forEach { category ->
                            Label(category.title, 14, Accent, FontWeight.Medium, lines = 1,
                                modifier = Modifier.clip(pillShape).background(Surface)
                                    .pressable { open(source, category) }
                                    .padding(horizontal = 16.dp, vertical = 9.dp))
                        }
                    }
                }
                // 带封面的分类每 4 个一行，作为独立的懒加载项，滚到才组合。
                withCovers.chunked(4).forEachIndexed { row, categories ->
                    item(key = "grid-${source.id}-$row") {
                        CategoryRow(source, categories) { open(source, it) }
                    }
                }
            }
        }
    }
}

@Composable
private fun CategoryInitial(title: String) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(Accent.copy(alpha = 0.32f), Accent.copy(alpha = 0.08f)))),
        contentAlignment = Alignment.Center) {
        Label(title.trim().take(1), 26, TextMain.copy(alpha = 0.9f), FontWeight.Bold)
    }
}

@Composable
private fun CategoryRow(source: OnlineSource, categories: List<SourceCategory>, open: (SourceCategory) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = pageGutter), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        categories.forEach { category ->
            Column(Modifier.weight(1f).pressable { open(category) }, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                // 部分分类（如哔咔的「大家都在看」）图片地址已失效，改用渐变色块和首字。
                CoverImage(category.cover, source.id, Modifier.fillMaxWidth().aspectRatio(1.4f),
                    fallback = { CategoryInitial(category.title) })
                Label(category.title, 13, lines = 1)
            }
        }
        // 最后一行补齐，保持格子宽度一致。
        repeat(4 - categories.size) { Spacer(Modifier.weight(1f)) }
    }
}

// ───────────── 书库、记录、分类列表 ─────────────

@Composable
internal fun BookGrid(
    padding: PaddingValues,
    header: LazyGridScope.() -> Unit,
    books: List<OnlineBook>,
    openBook: (List<OnlineBook>, Int) -> Unit,
    footer: LazyGridScope.() -> Unit = {},
    onNearEnd: (() -> Unit)? = null,
) {
    val state = rememberLazyGridState()
    if (onNearEnd != null) LaunchedEffect(state, books.size) {
        snapshotFlow { state.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0 }
            .collect { last -> if (last >= state.layoutInfo.totalItemsCount - 6) onNearEnd() }
    }
    LazyVerticalGrid(GridCells.Adaptive(150.dp), Modifier.fillMaxSize(), state = state,
        contentPadding = PaddingValues(start = pageGutter, end = pageGutter,
            top = padding.calculateTopPadding(), bottom = padding.calculateBottomPadding()),
        horizontalArrangement = Arrangement.spacedBy(16.dp), verticalArrangement = Arrangement.spacedBy(20.dp)) {
        header()
        itemsIndexed(books, key = { _, book -> book.key }) { index, book ->
            BookTile(book, Modifier.animateItem()) { openBook(books, index) }
        }
        footer()
    }
}

internal fun LazyGridScope.fullWidth(key: String, content: @Composable () -> Unit) {
    item(key = key, span = { GridItemSpan(maxLineSpan) }) { content() }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun LibraryPage(store: KomicsStore, padding: PaddingValues, openBook: (List<OnlineBook>, Int) -> Unit,
                         open: (OnlineSource, SourceCategory) -> Unit) {
    // 已登录、支持收藏同步的来源，各给一个入口查看网站上的收藏。
    store.accountsRevision
    val accounts = Sources.native.filter { it.id in store.enabledSources && (it as? AccountFavorites)?.favoritesReady == true }
    BookGrid(padding, {
        fullWidth("title") { GridTitle("书库") }
        if (accounts.isNotEmpty()) fullWidth("accounts") {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Label("账户收藏", 13, TextMuted)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(9.dp), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    accounts.forEach { source ->
                        Row(Modifier.clip(pillShape).background(Surface)
                            .pressable(description = "${source.name}收藏") {
                                open(source, SourceCategory(accountFavoritesCategory, "${source.name}收藏"))
                            }.padding(horizontal = 14.dp, vertical = 9.dp),
                            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Symbol(Glyph.StarFilled, Accent, size = 15.dp)
                            Label(source.name, 14, TextMain, FontWeight.Medium, lines = 1)
                        }
                    }
                }
                Label("本机收藏", 13, TextMuted, modifier = Modifier.padding(top = 8.dp))
            }
        }
        if (store.favorites.isEmpty()) fullWidth("empty") {
            EmptyState(Glyph.Library, "书库中暂无漫画", "添加到书库的漫画会显示在这里。")
        }
    }, store.favorites, openBook)
}

@Composable
private fun ImageQueryCard(preview: ImageBitmap?, progress: String?, error: String?, matches: List<ImageMatch>?,
                           retry: () -> Unit, close: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(Surface).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(54.dp, 72.dp).clip(RoundedCornerShape(10.dp)).background(Backdrop), contentAlignment = Alignment.Center) {
            if (preview != null) Image(preview, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
            else Symbol(Glyph.Image, TextMuted, size = 22.dp)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label("以图搜图", 16, TextMain, FontWeight.SemiBold)
            val openable = matches?.count { it.book != null } ?: 0
            Label(when {
                progress != null -> progress
                error != null -> error
                matches == null -> ""
                matches.isEmpty() -> "没有找到相似的作品"
                else -> "找到 ${matches.size} 个结果，其中 $openable 个可以直接打开"
            }, 13, if (error != null) Color(0xFFFF8A80) else TextMuted, lines = 2)
            if (error != null) TextAction("重试", retry)
        }
        RoundButton(Glyph.Close, "关闭以图搜图", glass = false, size = 36.dp, tint = TextMuted, onClick = close)
    }
}

/** 来源不在 Komics 里的搜图结果，点按用浏览器打开。 */
@Composable
private fun OtherMatchRow(match: ImageMatch) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Surface)
        .pressable(description = match.title) {
            runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(match.url))) }
        }.padding(10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        CoverImage(match.thumbnail, "", Modifier.size(40.dp, 54.dp))
        Column(Modifier.weight(1f)) {
            Label(match.title, 14, TextMain, lines = 2)
            Label("${match.site} · 相似度 ${match.score}%", 12, TextMuted, lines = 1)
        }
        Symbol(Glyph.Chevron, TextMuted, size = 16.dp)
    }
}

@Composable
internal fun GridTitle(title: String, subtitle: String? = null) {
    Column(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 2.dp)) {
        Label(title, 34, weight = FontWeight.Bold, lines = 2)
        subtitle?.let { Label(it, 13, TextMuted, lines = 1) }
    }
}

@Composable
internal fun HistoryPage(store: KomicsStore, padding: PaddingValues, openBook: (List<OnlineBook>, Int) -> Unit) {
    BookGrid(padding, {
        fullWidth("title") {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f)) { GridTitle("浏览记录") }
                if (store.history.isNotEmpty()) TextAction("清空", store::clearHistory)
            }
        }
        if (store.history.isEmpty()) fullWidth("empty") {
            EmptyState(Glyph.Clock, "还没有浏览记录", "打开过的漫画会按时间显示在这里。")
        }
    }, store.history, openBook)
}

/** 分页加载的作品列表，用于分类、榜单和搜索结果。 */
@Composable
internal fun PagedBooks(
    key: Any,
    padding: PaddingValues,
    header: LazyGridScope.() -> Unit,
    openBook: (List<OnlineBook>, Int) -> Unit,
    emptyText: String = "这里还没有作品",
    visible: (List<OnlineBook>) -> List<OnlineBook> = { it },
    load: suspend (Int) -> List<OnlineBook>,
) {
    var books by remember(key) { mutableStateOf<List<OnlineBook>>(emptyList()) }
    var page by remember(key) { mutableIntStateOf(0) }
    var loading by remember(key) { mutableStateOf(false) }
    var error by remember(key) { mutableStateOf<String?>(null) }
    var ended by remember(key) { mutableStateOf(false) }
    var request by remember(key) { mutableIntStateOf(1) }
    LaunchedEffect(key, request) {
        if (ended) return@LaunchedEffect
        loading = true
        error = null
        try {
            while (!ended) {
                val found = load(page + 1)
                page++
                if (found.isEmpty()) {
                    ended = true
                    break
                }
                val merged = (books + visible(found)).distinctBy(OnlineBook::key)
                if (merged.size > books.size) {
                    books = merged
                    break
                }
            }
        } catch (failure: IOException) {
            error = failure.message ?: "加载失败"
        } finally {
            loading = false
        }
    }
    BookGrid(padding, {
        header()
        if (books.isEmpty() && error == null && !ended) {
            items(6) { SkeletonTile() }
        }
    }, books, openBook, footer = {
        fullWidth("footer") {
            Box(Modifier.fillMaxWidth().padding(vertical = 8.dp), contentAlignment = Alignment.Center) {
                when {
                    error != null -> MessageCard(error.orEmpty(), "重试") { request++ }
                    ended && books.isEmpty() -> EmptyState(Glyph.Book, emptyText, "换个分类或关键词试试。")
                    ended -> Label("没有更多了", 13, TextMuted)
                    else -> Unit
                }
            }
        }
    }, onNearEnd = { if (!ended && !loading && error == null) request++ })
}

@Composable
internal fun BrowsePage(source: OnlineSource, category: SourceCategory, padding: PaddingValues,
                        openBook: (List<OnlineBook>, Int) -> Unit) {
    PagedBooks("${source.id}:${category.id}", padding, {
        fullWidth("title") { GridTitle(category.title, source.name) }
    }, openBook, visible = { Blocking.filter(source.id, it) }) { page ->
        if (category.id == accountFavoritesCategory) {
            (source as? AccountFavorites)?.favorites(page) ?: emptyList()
        } else source.browse(category.id, page)
    }
}

// ───────────── 搜索 ─────────────

@Composable
internal fun SearchPage(store: KomicsStore, padding: PaddingValues, openBook: (List<OnlineBook>, Int) -> Unit,
                        openSources: () -> Unit) {
    val sources = Sources.native.filter { it.id in store.enabledSources }
    var query by rememberSaveable { mutableStateOf("") }
    var submitted by rememberSaveable { mutableStateOf("") }
    var sourceId by rememberSaveable { mutableStateOf(sources.firstOrNull()?.id.orEmpty()) }
    var attempt by remember { mutableIntStateOf(0) }
    val source = sources.find { it.id == sourceId } ?: sources.firstOrNull()
    val focus = LocalFocusManager.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // 以图搜图：选中的图片（已缩小）、预览、进度和结果。
    var imageBytes by remember { mutableStateOf<ByteArray?>(null) }
    var imagePreview by remember { mutableStateOf<ImageBitmap?>(null) }
    var imageProgress by remember { mutableStateOf<String?>(null) }
    var imageError by remember { mutableStateOf<String?>(null) }
    var matches by remember { mutableStateOf<List<ImageMatch>?>(null) }
    var imageRun by remember { mutableIntStateOf(0) }
    var prepareJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri ?: return@rememberLauncherForActivityResult
        prepareJob?.cancel()
        imageBytes = null
        imageRun++
        prepareJob = scope.launch {
            imageError = null
            matches = null
            imageProgress = "正在读取图片…"
            try {
                val bytes = ImageSearch.prepare(context, uri)
                imagePreview = withContext(Dispatchers.Default) {
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = 4 })
                        ?.asImageBitmap()
                }
                imageBytes = bytes
                imageRun++
            } catch (error: IOException) {
                imageProgress = null
                imageError = error.message ?: "无法读取这张图片"
                imageBytes = null
            }
        }
    }
    LaunchedEffect(imageRun) {
        val bytes = imageBytes ?: return@LaunchedEffect
        imageError = null
        matches = null
        try {
            matches = ImageSearch.search(bytes) { imageProgress = it }
        } catch (error: IOException) {
            imageError = error.message ?: "搜索失败"
        } finally {
            imageProgress = null
        }
    }
    fun closeImage() {
        prepareJob?.cancel()
        imageRun++
        imageBytes = null
        imagePreview = null
        matches = null
        imageError = null
        imageProgress = null
    }
    fun submit() {
        if (query.isBlank()) return
        focus.clearFocus()
        closeImage()
        submitted = query.trim()
        attempt++
    }
    val imageMode = imageBytes != null || imageProgress != null || imageError != null
    val header: LazyGridScope.() -> Unit = {
        fullWidth("title") { GridTitle("搜索") }
        fullWidth("input") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                TextInput(query, { query = it.take(100) }, if (source != null) "在${source.name}中搜索" else "搜索",
                    Glyph.Search, ::submit, modifier = Modifier.weight(1f))
                RoundButton(Glyph.Image, "以图搜图", glass = false, size = 48.dp) {
                    focus.clearFocus()
                    picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                }
            }
        }
        if (imageMode) fullWidth("image-query") {
            ImageQueryCard(imagePreview, imageProgress, imageError, matches, retry = { if (imageBytes != null) imageRun++ },
                close = ::closeImage)
        }
        if (!imageMode) fullWidth("sources") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(sources, key = { it.id }) { item ->
                    val active = item.id == source?.id
                    Label(item.name, 14, if (active) Color(0xFF111113) else TextMain, FontWeight.SemiBold,
                        modifier = Modifier.clip(pillShape).background(if (active) Color.White else Surface)
                            .pressable(Role.RadioButton) { sourceId = item.id; if (submitted.isNotBlank()) attempt++ }
                            .padding(horizontal = 15.dp, vertical = 9.dp))
                }
            }
        }
        if (sources.isEmpty()) fullWidth("none") {
            EmptyState(Glyph.Source, "还没有启用数据源", "启用数据源后才能搜索。", "管理数据源", openSources)
        }
    }
    if (imageMode) {
        val found = matches.orEmpty()
        val books = found.mapNotNull(ImageMatch::book)
        val others = found.filter { it.book == null && it.url != null }
        BookGrid(padding, {
            header()
            if (imageProgress != null) items(6) { SkeletonTile() }
        }, books, openBook, footer = {
            if (others.isNotEmpty()) {
                fullWidth("others-title") { Label("其它站点", 13, TextMuted, modifier = Modifier.padding(top = 10.dp)) }
                others.take(20).forEachIndexed { index, match ->
                    fullWidth("other-$index") { OtherMatchRow(match) }
                }
            }
        })
    } else if (source == null || submitted.isBlank()) {
        BookGrid(padding, header, emptyList(), openBook)
    } else {
        PagedBooks("${source.id}:$submitted:$attempt", padding, header, openBook, "没有找到「$submitted」",
            visible = { Blocking.filter(source.id, it) }) { page ->
            source.search(submitted, page)
        }
    }
}
