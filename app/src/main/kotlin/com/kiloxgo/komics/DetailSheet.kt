package com.kiloxgo.komics

import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyColumn
import kotlinx.coroutines.launch
import android.graphics.Bitmap
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.io.IOException
import kotlin.math.absoluteValue

private val sheetShape = RoundedCornerShape(30.dp)

/** 作品详情卡片。左右滑动切换到同一列表里的相邻作品。 */
@Composable
internal fun DetailSheet(
    books: List<OnlineBook>,
    start: Int,
    store: KomicsStore,
    glass: Boolean,
    topInset: androidx.compose.ui.unit.Dp,
    bottomInset: androidx.compose.ui.unit.Dp,
    close: () -> Unit,
    read: (OnlineBook, List<OnlineChapter>, OnlineChapter, Int) -> Unit,
) {
    val pager = rememberPagerState(start.coerceIn(0, (books.size - 1).coerceAtLeast(0))) { books.size }
    LaunchedEffect(pager.settledPage) { books.getOrNull(pager.settledPage)?.let(store::addHistory) }
    // 卡片从底部弹出约 400 毫秒；这段时间只显示当前卡片的封面区，减少每帧的工作量。
    var settled by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(420)
        settled = true
    }
    HorizontalPager(pager, Modifier.fillMaxSize().padding(top = topInset + 8.dp),
        contentPadding = PaddingValues(horizontal = 12.dp), pageSpacing = 8.dp, beyondViewportPageCount = 1,
        key = { books[it].key }) { index ->
        val layer = Modifier.graphicsLayer {
            // 在绘制阶段读取翻页偏移，滑动时只重绘，不重组整张卡片。
            val offset = ((pager.currentPage - index) + pager.currentPageOffsetFraction).absoluteValue.coerceIn(0f, 1f)
            scaleY = 1f - offset * 0.05f
            alpha = 1f - offset * 0.35f
        }
        // 弹出动画期间两侧的卡片只画底色，动画结束后再组合完整内容。
        if (!settled && index != pager.currentPage) Box(layer.fillMaxSize().clip(sheetShape).background(Backdrop))
        else DetailCard(books[index], store, glass, bottomInset, close, read, layer, settled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun DetailCard(
    book: OnlineBook,
    store: KomicsStore,
    glass: Boolean,
    bottomInset: androidx.compose.ui.unit.Dp,
    close: () -> Unit,
    read: (OnlineBook, List<OnlineChapter>, OnlineChapter, Int) -> Unit,
    modifier: Modifier,
    ready: Boolean,
) {
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(book.key) {
        mutableStateOf<SourceResult<OnlineDetail>>(Feeds.cachedDetail(book)?.let { SourceResult.Ready(it) } ?: SourceResult.Loading)
    }
    LaunchedEffect(book.key, attempt) {
        if (result is SourceResult.Ready) return@LaunchedEffect
        result = SourceResult.Loading
        result = try {
            SourceResult.Ready(Feeds.detail(book))
        } catch (error: IOException) {
            SourceResult.Problem(error.message ?: "加载失败")
        }
    }
    var theme by remember(book.key) { mutableStateOf(Raised) }
    val colorScope = androidx.compose.runtime.rememberCoroutineScope()
    val tint by animateColorAsState(theme, tween(400), label = "主题色")
    val detail = (result as? SourceResult.Ready)?.data
    val shown = detail?.book ?: book
    val chapters = detail?.chapters.orEmpty()
    val progress = store.progressOf(book)
    val favorite = store.isFavorite(book)
    var reverse by remember(book.key) { mutableStateOf(false) }
    val remote = Sources.get(book.source) as? AccountFavorites
    val remoteName = Sources.get(book.source)?.name.orEmpty()
    val syncScope = androidx.compose.runtime.rememberCoroutineScope()
    var syncMessage by remember(book.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(syncMessage) {
        if (syncMessage != null) {
            kotlinx.coroutines.delay(2600)
            syncMessage = null
        }
    }
    // 卡片展开后查一次账户收藏状态；网站上已收藏的书在本机也标为已收藏。
    LaunchedEffect(book.key, ready) {
        if (!ready || remote?.favoritesReady != true) return@LaunchedEffect
        if (runCatching { remote.isFavorite(book.id) }.getOrDefault(false)) store.setFavorite(shown, true)
    }
    var coverBounds by remember(book.key) { mutableStateOf(androidx.compose.ui.geometry.Rect.Zero) }
    // 进入阅读器前记下封面位置，供放大过渡使用。
    fun open(chapter: OnlineChapter, page: Int) {
        ReaderHero.launch(shown.cover?.let(Images::cached), coverBounds)
        read(shown, chapters, chapter, page)
    }

    Box(modifier.fillMaxSize().clip(sheetShape).background(Backdrop)) {
        // 章节可能有几百话，用懒加载列表，只组合屏幕上看得到的行。
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = bottomInset + 30.dp)) {
            item(key = "header") { Column(Modifier.fillMaxWidth()
                .background(Brush.verticalGradient(listOf(tint, lerp(tint, Backdrop, 0.35f))))
                .padding(horizontal = 18.dp).padding(top = 74.dp, bottom = 22.dp),
                horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                CoverImage(shown.cover, book.source, Modifier.fillMaxWidth(0.56f).aspectRatio(0.72f)
                    .onGloballyPositioned { coverBounds = it.boundsInRoot() }) { bitmap ->
                    // 取色要缩放整张封面，放到后台线程，避免卡住打开动画。
                    colorScope.launch { theme = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) { themeColor(bitmap) } }
                }
                Spacer(Modifier.height(10.dp))
                Label(shown.title, 21, weight = FontWeight.Bold, align = TextAlign.Center, lines = 4)
                if (shown.author.isNotBlank()) Label(shown.author, 16, TextMain.copy(alpha = 0.8f),
                    align = TextAlign.Center, lines = 2)
                detail?.tags?.take(3)?.takeIf { it.isNotEmpty() }?.let {
                    Label(it.joinToString(" / "), 15, TextMain.copy(alpha = 0.6f), align = TextAlign.Center, lines = 1)
                }
                Spacer(Modifier.height(8.dp))
                Column(Modifier.fillMaxWidth().clip(panelShape).background(Color.White.copy(alpha = 0.09f)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Label(Sources.get(book.source)?.name.orEmpty(), 17, weight = FontWeight.Bold)
                        val meta = listOfNotNull(shown.status.takeIf(String::isNotBlank),
                            chapters.size.takeIf { it > 1 }?.let { "$it 话" }).joinToString(" · ")
                        if (meta.isNotBlank()) Label(meta, 14, TextMain.copy(alpha = 0.7f), lines = 2)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        val resumeChapter = progress?.let { entry -> chapters.find { it.id == entry.chapterId } }
                        PrimaryButton(if (resumeChapter != null) "继续阅读" else "开始阅读", Glyph.Book,
                            Modifier.weight(1f), filled = false) {
                            when {
                                resumeChapter != null -> open(resumeChapter, progress.page)
                                chapters.isNotEmpty() -> open(chapters.last(), 0)
                            }
                        }
                        PrimaryButton(if (favorite) "已收藏" else "收藏", if (favorite) Glyph.StarFilled else Glyph.Star,
                            Modifier.weight(1f), filled = !favorite) {
                            val target = !favorite
                            store.setFavorite(shown, target)
                            // 登录了来源账户时，同时加入或移出网站收藏。
                            if (remote?.favoritesReady == true) syncScope.launch {
                                syncMessage = try {
                                    remote.setFavorite(book.id, target)
                                    if (target) "已同步到${remoteName}账户收藏" else "已从${remoteName}账户收藏移除"
                                } catch (error: IOException) {
                                    "账户收藏同步失败：${error.message ?: "请稍后重试"}"
                                }
                            }
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(syncMessage != null) {
                        Label(syncMessage.orEmpty(), 13, TextMain.copy(alpha = 0.7f), lines = 2)
                    }
                }
            } }
            item(key = "body") { Column(Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 20.dp, bottom = 4.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // 详情可能在弹出动画中途返回，等动画结束再展开正文，避免中途重排。
                when (val current = if (ready) result else SourceResult.Loading) {
                    SourceResult.Waiting, SourceResult.Loading -> repeat(4) {
                        Box(Modifier.fillMaxWidth(if (it % 2 == 0) 0.9f else 0.6f).height(16.dp).clip(pillShape).shimmer())
                    }
                    is SourceResult.Problem -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Label(current.message, 15, TextMuted)
                        TextAction("重试", { attempt++ })
                    }
                    is SourceResult.Ready -> {
                        val data = current.data
                        if (data.description.isNotBlank()) {
                            Label("漫画简介", 19, weight = FontWeight.Bold)
                            Label(data.description, 15, TextMuted)
                        }
                        if (data.tags.isNotEmpty()) FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            data.tags.forEach { tag ->
                                Label(tag, 13, TextMain, modifier = Modifier.clip(pillShape).background(Surface)
                                    .padding(horizontal = 13.dp, vertical = 7.dp))
                            }
                        }
                        Row(Modifier.fillMaxWidth().padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Label("章节目录", 19, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                            if (chapters.size > 1) TextAction(if (reverse) "正序" else "倒序", { reverse = !reverse }, color = TextMuted)
                            Label("全部 ${chapters.size} 话", 14, TextMuted)
                        }
                    }
                }
            } }
            if (ready && result is SourceResult.Ready) {
                // 来源给出的顺序是新到旧，默认按旧到新展示。
                val ordered = if (reverse) chapters else chapters.asReversed()
                itemsIndexed(ordered, key = { _, chapter -> chapter.id }) { index, chapter ->
                            val reading = progress?.chapterId == chapter.id
                            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp).clip(cardShape).pressable {
                                open(chapter, if (reading) progress.page else 0)
                            }.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                Label("${if (reverse) chapters.size - index else index + 1}", 14, TextMuted,
                                    modifier = Modifier.size(28.dp, 20.dp))
                                Column(Modifier.weight(1f)) {
                                    Label(chapter.title, 15, if (reading) Accent else TextMain, lines = 1)
                                    if (chapter.group.isNotBlank()) Label(chapter.group, 12, TextMuted, lines = 1)
                                }
                                Symbol(Glyph.Chevron, TextMuted, size = 16.dp)
                            }
                }
            }
        }
        Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
            RoundButton(Glyph.Close, "关闭", glass, onClick = close)
        }
    }
}

/** 封面的平均色，压暗后作为卡片顶部背景。 */
private fun themeColor(bitmap: Bitmap): Color {
    // 先缩到 24 像素宽再取平均，避免直接对大图滤波。
    val small = Bitmap.createScaledBitmap(bitmap, 24, (24f * bitmap.height / bitmap.width.coerceAtLeast(1)).toInt().coerceAtLeast(1), true)
    val pixel = Bitmap.createScaledBitmap(small, 1, 1, true).getPixel(0, 0)
    val color = Color(pixel)
    return lerp(color, Color(0xFF1A1A1E), 0.55f)
}
