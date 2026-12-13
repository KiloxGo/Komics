package com.kiloxgo.komics

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.key
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp

class MainActivity : ComponentActivity() {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= TRIM_MEMORY_BACKGROUND) Images.trim()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        Http.cacheDir = cacheDir
        Images.configure(this)
        val store = KomicsStore(applicationContext)
        Sources.native.mapNotNull { it.account }.distinctBy { it.id }.forEach { it.restore(store.account(it.id)) }
        store.applyOptions()
        preferHighRefreshRate()
        setContent { KomicsApp(store) }
    }

    /** 请求屏幕支持的最高刷新率；部分系统默认把应用限制在 60Hz。 */
    private fun preferHighRefreshRate() {
        val display = if (android.os.Build.VERSION.SDK_INT >= 30) display else @Suppress("DEPRECATION") windowManager.defaultDisplay
        display ?: return
        val currentMode = display.mode
        val best = display.supportedModes
            .filter { it.physicalWidth == currentMode.physicalWidth && it.physicalHeight == currentMode.physicalHeight }
            .maxByOrNull { it.refreshRate } ?: return
        window.attributes = window.attributes.apply { preferredDisplayModeId = best.modeId }
    }
}

internal enum class Tab(val title: String, val glyph: Glyph) {
    Discover("推荐", Glyph.Sparkle),
    Categories("分类", Glyph.Category),
    Library("书库", Glyph.Library),
    Me("我的", Glyph.Person),
    Search("搜索", Glyph.Search),
}

/** 推入导航栈的页面。标签页本身是栈底。 */
private sealed interface Screen {
    val key: String

    data object Tabs : Screen { override val key = "tabs" }
    data class Browse(val source: String, val category: SourceCategory) : Screen {
        override val key = "browse:$source:${category.id}"
    }
    data class Reader(val book: OnlineBook, val chapters: List<OnlineChapter>, val chapter: OnlineChapter, val page: Int) : Screen {
        override val key = "reader:${book.key}"
    }
    data object Sources : Screen { override val key = "sources" }
    data class SourceSettings(val id: String) : Screen { override val key = "source-settings:$id" }
    data object History : Screen { override val key = "history" }
    data object Storage : Screen { override val key = "storage" }
    data object About : Screen { override val key = "about" }
}

private data class DetailRequest(val books: List<OnlineBook>, val index: Int)

@Composable
private fun KomicsApp(store: KomicsStore) {
    var tab by remember { mutableStateOf(Tab.Discover) }
    val stack = remember { mutableStateListOf<Screen>(Screen.Tabs) }
    var detail by remember { mutableStateOf<DetailRequest?>(null) }
    var pushing by remember { mutableStateOf(true) }
    val holder = rememberSaveableStateHolder()
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val top = stack.last()
    val glass = store.glass

    fun push(screen: Screen) {
        pushing = true
        if (stack.last().key == screen.key) stack[stack.lastIndex] = screen else stack.add(screen)
    }
    fun pop() {
        if (stack.size > 1) {
            pushing = false
            stack.removeAt(stack.lastIndex)
        }
    }
    val openBook: (List<OnlineBook>, Int) -> Unit = { books, index -> detail = DetailRequest(books, index) }
    fun read(book: OnlineBook, chapters: List<OnlineChapter>, chapter: OnlineChapter, page: Int) {
        detail = null
        push(Screen.Reader(book, chapters, chapter, page))
    }
    fun resume(entry: ReadingProgress) {
        val cached = Feeds.cachedDetail(entry.book)
        val chapter = cached?.chapters?.find { it.id == entry.chapterId } ?: OnlineChapter(entry.chapterId, entry.chapterTitle, "")
        push(Screen.Reader(entry.book, cached?.chapters ?: listOf(chapter), chapter, entry.page))
    }

    BackHandler(detail != null || stack.size > 1 || tab != Tab.Discover) {
        when {
            detail != null -> detail = null
            stack.size > 1 -> pop()
            else -> tab = Tab.Discover
        }
    }

    val dockVisible = top == Screen.Tabs || top is Screen.Browse || top is Screen.History
    val padding = PaddingValues(top = statusTop + if (top == Screen.Tabs) 12.dp else 70.dp,
        bottom = navBottom + if (dockVisible) 104.dp else 28.dp)

    Box(Modifier.fillMaxSize().background(Backdrop)) {
        AnimatedContent(top, Modifier.fillMaxSize(), transitionSpec = {
            // 封面放大过渡时，阅读器在遮罩下直接淡入。
            if (targetState is Screen.Reader && ReaderHero.active) {
                return@AnimatedContent fadeIn(tween(200)) togetherWith fadeOut(tween(200))
            }
            val direction = if (pushing) 1 else -1
            (slideInHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { it * direction / 3 } +
                fadeIn(tween(220))) togetherWith
                (slideOutHorizontally(spring(stiffness = Spring.StiffnessMediumLow)) { -it * direction / 4 } +
                    fadeOut(tween(160)))
        }, contentKey = { it.key }, label = "页面") { screen ->
            holder.SaveableStateProvider(screen.key) {
                Box(Modifier.fillMaxSize().background(Backdrop)) {
                    when (screen) {
                        Screen.Tabs -> TabHost(tab) { current ->
                            holder.SaveableStateProvider("tab:${current.name}") {
                                when (current) {
                                    Tab.Discover -> DiscoverPage(store, padding, openBook,
                                        { source, category -> push(Screen.Browse(source.id, category)) },
                                        ::resume) { push(Screen.Sources) }
                                    Tab.Categories -> CategoriesPage(store, padding,
                                        { source, category -> push(Screen.Browse(source.id, category)) }) { push(Screen.Sources) }
                                    Tab.Library -> LibraryPage(store, padding, openBook) { source, category ->
                                        push(Screen.Browse(source.id, category))
                                    }
                                    Tab.Me -> MePage(store, padding, { push(Screen.Sources) }, { push(Screen.History) },
                                        { push(Screen.Storage) }, { push(Screen.About) })
                                    Tab.Search -> SearchPage(store, padding, openBook) { push(Screen.Sources) }
                                }
                            }
                        }
                        is Screen.Browse -> Sources.get(screen.source)?.let { source ->
                            BrowsePage(source, screen.category, padding, openBook)
                        }
                        is Screen.Reader -> ReaderScreen(screen.book, screen.chapters, screen.chapter, screen.page, store,
                            glass, statusTop, navBottom, ::pop) { target ->
                            stack[stack.lastIndex] = screen.copy(chapter = target, page = 0)
                        }
                        Screen.Sources -> SourcesPage(store, padding) { push(Screen.SourceSettings(it)) }
                        is Screen.SourceSettings -> SourceSettingsPage(screen.id, store, padding)
                        Screen.History -> HistoryPage(store, padding, openBook)
                        Screen.Storage -> StoragePage(padding)
                        Screen.About -> AboutPage(padding)
                    }
                    if (screen != Screen.Tabs && screen !is Screen.Reader) {
                        RoundButton(Glyph.Back, "返回", glass, Modifier.padding(start = 16.dp, top = statusTop + 10.dp),
                            onClick = ::pop)
                    }
                }
            }
        }

        AnimatedVisibility(dockVisible && !keyboard && detail == null, Modifier.align(Alignment.BottomCenter),
            enter = fadeIn(tween(200)) + slideInVertically(spring(stiffness = Spring.StiffnessMediumLow)) { it },
            exit = fadeOut(tween(150)) + slideOutVertically { it }) {
            Dock(tab, glass, Modifier.padding(start = 14.dp, end = 14.dp, bottom = navBottom + 10.dp)) { selected ->
                tab = selected
                while (stack.size > 1) pop()
            }
        }

        AnimatedVisibility(detail != null, Modifier.fillMaxSize(), enter = fadeIn(tween(220)), exit = fadeOut(tween(200))) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.6f)))
        }
        AnimatedVisibility(detail != null, Modifier.fillMaxSize(),
            enter = slideInVertically(spring(dampingRatio = 0.86f, stiffness = 420f)) { it } + fadeIn(tween(150)),
            exit = slideOutVertically(tween(240)) { it } + fadeOut(tween(200))) {
            // 退出动画期间 detail 已为空，保留最后一次的内容。
            var last by remember { mutableStateOf(detail) }
            detail?.let { last = it }
            last?.let { request ->
                DetailSheet(request.books, request.index, store, glass, statusTop, navBottom, { detail = null }, ::read)
            }
        }
        ReaderHero.Overlay()
    }
}

/** 底部悬浮导航：四个标签在一个胶囊里，搜索单独一个圆形按钮。 */
@Composable
private fun Dock(tab: Tab, glass: Boolean, modifier: Modifier = Modifier, select: (Tab) -> Unit) {
    val tabs = listOf(Tab.Discover, Tab.Categories, Tab.Library, Tab.Me)
    Row(modifier.fillMaxWidth().height(66.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        GlassPanel(glass, "导航", 33.dp, Modifier.weight(1f).fillMaxHeight()) {
            BoxWithConstraints(Modifier.matchParentSize().padding(5.dp)) {
                val slot = maxWidth / tabs.size
                val index = tabs.indexOf(tab)
                val offset by androidx.compose.animation.core.animateDpAsState(
                    slot * index.coerceAtLeast(0), spring(dampingRatio = 0.75f, stiffness = 500f), label = "选中位置")
                if (index >= 0) Box(Modifier.offset(x = offset).width(slot).fillMaxHeight()
                    .background(Color.White.copy(alpha = 0.13f), RoundedCornerShape(28.dp)))
                Row(Modifier.fillMaxSize()) {
                    tabs.forEach { item ->
                        val selected = item == tab
                        val tint by animateColorAsState(if (selected) Accent else TextMain, tween(180), label = "标签色")
                        Column(Modifier.weight(1f).fillMaxHeight().pressable(Role.Tab, item.title) { select(item) },
                            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                            Symbol(item.glyph, tint, size = 23.dp)
                            Label(item.title, 11, tint, if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
        RoundButton(Glyph.Search, "搜索", glass, size = 66.dp,
            tint = if (tab == Tab.Search) Accent else TextMain) { select(Tab.Search) }
    }
}


/**
 * 标签页容器：打开过的标签页保留在内存里，切换时只做淡入和轻微上移，
 * 不必重建列表和重新解码封面。当前页在最上层接收点按。
 */
@Composable
private fun TabHost(selected: Tab, content: @Composable (Tab) -> Unit) {
    val opened = remember { mutableStateListOf(selected) }
    if (selected !in opened) opened.add(selected)
    // 启动稍后预先组合其他标签页，第一次切换时不必现场搭建整页。
    LaunchedEffect(Unit) {
        // 一次只加一页，每页之间留出空档，避免一次组合多页造成明显掉帧。
        kotlinx.coroutines.delay(3000)
        Tab.entries.forEach {
            if (it !in opened) {
                opened.add(it)
                kotlinx.coroutines.delay(900)
            }
        }
    }
    Box(Modifier.fillMaxSize()) {
        opened.forEach { tab ->
            key(tab) {
                val active = tab == selected
                val shown by animateFloatAsState(if (active) 1f else 0f,
                    if (active) tween(220, easing = androidx.compose.animation.core.LinearOutSlowInEasing) else tween(140),
                    label = "标签")
                Box(Modifier.fillMaxSize().zIndex(if (active) 1f else 0f).graphicsLayer {
                    alpha = shown
                    translationY = (1f - shown) * 18.dp.toPx()
                }) {
                    content(tab)
                }
            }
        }
    }
}
