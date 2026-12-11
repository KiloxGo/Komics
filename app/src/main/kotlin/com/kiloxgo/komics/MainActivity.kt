package com.kiloxgo.komics

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import dev.miglasskit.MiGlassView
import java.io.IOException

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        setContent { KomicsApp(remember { KomicsStore(applicationContext) }) }
    }
}

internal enum class Tab(val title: String, val glyph: Glyph) {
    Discover("推荐", Glyph.Discover),
    Categories("分类", Glyph.Category),
    Library("书库", Glyph.Library),
    Search("搜索", Glyph.Search),
}

private enum class Overlay { None, Detail, Reader, Account, Sources, About, OnlineDetail, OnlineReader }

@Composable
private fun KomicsApp(store: KomicsStore) {
    var tab by rememberSaveable { mutableStateOf(Tab.Discover) }
    var overlay by rememberSaveable { mutableStateOf(Overlay.None) }
    var sourcesFromAccount by rememberSaveable { mutableStateOf(false) }
    var openedId by rememberSaveable { mutableStateOf("") }
    var currentPage by rememberSaveable { mutableIntStateOf(0) }
    var genre by rememberSaveable { mutableStateOf("全部") }
    var onlineSearch by rememberSaveable { mutableStateOf(true) }
    var remoteId by rememberSaveable { mutableStateOf("") }
    var remoteTitle by rememberSaveable { mutableStateOf("") }
    var chapterId by rememberSaveable { mutableStateOf("") }
    var chapterTitle by rememberSaveable { mutableStateOf("") }
    var remoteRetry by remember { mutableIntStateOf(0) }
    var remoteDetail by remember { mutableStateOf<SourceResult<OnlineDetail>>(SourceResult.Waiting) }
    var glass by remember { mutableStateOf(store.glass()) }
    var glassStatus by remember { mutableStateOf<MiGlassView.Status>(MiGlassView.Status.Pending) }
    var favorites by remember { mutableStateOf(store.favorites()) }
    var history by remember { mutableStateOf(store.history()) }
    val tabState = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
    val selected = catalog.find { it.id == openedId }
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navigationBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val keyboardShown = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val onTabs = overlay == Overlay.None

    LaunchedEffect(remoteId, remoteRetry) {
        if (remoteId.isBlank()) return@LaunchedEffect
        remoteDetail = SourceResult.Loading
        remoteDetail = try {
            SourceResult.Ready(Manhuagui.detail(remoteId))
        } catch (error: IOException) {
            SourceResult.Problem(error.message.orEmpty())
        }
    }

    fun closeOverlay() {
        overlay = when (overlay) {
            Overlay.Reader -> Overlay.Detail
            Overlay.OnlineReader -> Overlay.OnlineDetail
            Overlay.Sources -> if (sourcesFromAccount) Overlay.Account else Overlay.None
            Overlay.About -> Overlay.Account
            else -> Overlay.None
        }
    }

    fun openBook(book: Book) {
        openedId = book.id
        overlay = Overlay.Detail
    }

    fun openReader(book: Book) {
        openedId = book.id
        currentPage = store.page(book)
        history = store.savePage(book, currentPage)
        overlay = Overlay.Reader
    }

    fun updatePage(page: Int) {
        val book = selected ?: return
        currentPage = page.coerceIn(0, 2)
        history = store.savePage(book, currentPage)
    }

    fun openSources(fromAccount: Boolean = false) {
        sourcesFromAccount = fromAccount
        overlay = Overlay.Sources
    }

    BackHandler(enabled = !onTabs || tab != Tab.Discover) {
        if (!onTabs) closeOverlay() else tab = Tab.Discover
    }

    val padding = PaddingValues(
        top = statusTop + 75.dp,
        bottom = when {
            onTabs && keyboardShown -> 20.dp
            onTabs -> navigationBottom + 97.dp
            else -> navigationBottom + 22.dp
        },
    )
    val title = when (overlay) {
        Overlay.None -> null
        Overlay.Detail -> "作品详情"
        Overlay.Reader -> selected?.let { "${it.title} · 试读" }
        Overlay.Account -> "我的"
        Overlay.Sources -> "漫画来源"
        Overlay.About -> "关于 Komics"
        Overlay.OnlineDetail -> "漫画柜"
        Overlay.OnlineReader -> "${remoteTitle} · ${chapterTitle}"
    }
    val glassLabel = when {
        !glass -> "已关闭"
        glassStatus is MiGlassView.Status.Applied -> "小米原生柔光已应用"
        glassStatus is MiGlassView.Status.Unavailable -> "原生柔光不可用，使用静态背景"
        else -> "正在初始化柔光"
    }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(
        Color(0xFF31565B), Color(0xFF12232A), Backdrop, Backdrop, Color(0xFF244449),
    )))) {
        when (overlay) {
            Overlay.None -> {
                Crossfade(targetState = tab, animationSpec = tween(180), label = "切换标签") { currentTab ->
                    tabState.SaveableStateProvider(currentTab.name) {
                        when (currentTab) {
                            Tab.Discover -> DiscoverPage(
                                padding, onBook = ::openBook, onBrowse = { tab = Tab.Categories },
                                onSources = { openSources() },
                            )
                            Tab.Categories -> CategoryPage(padding, genre, { genre = it }, ::openBook)
                            Tab.Library -> LibraryPage(padding, history, favorites, store::page, ::openBook, ::openReader) {
                                tab = Tab.Discover
                            }
                            Tab.Search -> RemoteSearchPage(
                                padding, onlineSearch, { onlineSearch = it },
                                Manhuagui.id in store.enabledSources(), { openSources() },
                                ::openBook,
                            ) { book ->
                                if (remoteId != book.id) remoteDetail = SourceResult.Loading
                                remoteId = book.id
                                remoteTitle = book.title
                                overlay = Overlay.OnlineDetail
                            }
                        }
                    }
                }
            }
            Overlay.Detail -> selected?.let { book ->
                DetailPage(
                    book = book,
                    favorite = book.id in favorites,
                    page = store.page(book),
                    started = book.id in history,
                    padding = padding,
                    read = { openReader(book) },
                    toggleFavorite = {
                        favorites = if (book.id in favorites) favorites - book.id else favorites + book.id
                        store.saveFavorites(favorites)
                    },
                )
            }
            Overlay.Reader -> selected?.let { ReaderPage(it, currentPage, padding, glass, ::updatePage) }
            Overlay.Account -> AccountPage(padding, glass, glassLabel, { openSources(true) },
                { overlay = Overlay.About }, { glass = it; store.setGlass(it) })
            Overlay.Sources -> SourcesPage(store, padding) {
                onlineSearch = true
                tab = Tab.Search
                overlay = Overlay.None
            }
            Overlay.About -> AboutPage(padding)
            Overlay.OnlineDetail -> EnterPage {
                OnlineDetailPage(padding, remoteId, remoteTitle, remoteDetail, { remoteRetry++ }) { chapter ->
                    chapterId = chapter.id
                    chapterTitle = chapter.title
                    overlay = Overlay.OnlineReader
                }
            }
            Overlay.OnlineReader -> OnlineReaderPage(padding, remoteId, chapterId) { id ->
                chapterId = id
                val detail = (remoteDetail as? SourceResult.Ready)?.data
                chapterTitle = detail?.chapters?.find { it.id == id }?.title ?: "漫画柜"
            }
        }

        Header(glass, title, Modifier.align(Alignment.TopCenter).padding(top = statusTop + 5.dp),
            onBack = ::closeOverlay, onAccount = { overlay = Overlay.Account },
            onStatus = { glassStatus = it })
        AnimatedVisibility(
            visible = onTabs && !keyboardShown,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = navigationBottom + 12.dp),
            enter = fadeIn(tween(180)),
            exit = fadeOut(tween(120)),
            label = "底部导航",
        ) {
            TabDock(tab, glass, { tab = it; overlay = Overlay.None })
        }
    }
}

@Composable
private fun Header(
    enabled: Boolean,
    title: String?,
    modifier: Modifier = Modifier,
    onBack: () -> Unit,
    onAccount: () -> Unit,
    onStatus: (MiGlassView.Status) -> Unit,
) {
    GlassPanel(enabled, "header", 24.dp,
        modifier.fillMaxWidth().padding(horizontal = 15.dp).height(57.dp), onStatus) {
        Crossfade(title, animationSpec = tween(170), label = "标题") { current ->
            Row(
                modifier = Modifier.fillMaxSize().padding(start = 11.dp, end = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (current == null) {
                    Box(
                        Modifier.size(32.dp).border(1.dp, Accent.copy(alpha = 0.32f), RoundedCornerShape(11.dp))
                            .background(Accent.copy(alpha = 0.13f), RoundedCornerShape(11.dp)),
                        contentAlignment = Alignment.Center,
                    ) { Symbol(Glyph.Layers, Accent, size = 18.dp) }
                    Box(Modifier.weight(1f)) { Wordmark() }
                    ActionIcon(Glyph.Person, "我的", onClick = onAccount)
                } else {
                    ActionIcon(Glyph.Back, "返回", onClick = onBack)
                    Label(current, 17, weight = FontWeight.SemiBold, lines = 1)
                }
            }
        }
    }
}

@Composable
private fun TabDock(tab: Tab, enabled: Boolean, select: (Tab) -> Unit, modifier: Modifier = Modifier) {
    GlassPanel(enabled, "navigation", 27.dp,
        modifier.fillMaxWidth().padding(horizontal = 16.dp).height(65.dp)) {
        Row(Modifier.fillMaxSize().padding(horizontal = 6.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            Tab.entries.forEach { destination ->
                val selected = tab == destination
                val tint by animateColorAsState(if (selected) Accent else TextMuted, tween(190), label = "标签颜色")
                val highlight by animateColorAsState(
                    if (selected) Accent.copy(alpha = 0.18f) else Color.Transparent, tween(190), label = "标签选中色",
                )
                Column(
                    Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(21.dp))
                        .background(highlight)
                        .selectable(selected, role = Role.Tab) { select(destination) },
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Symbol(destination.glyph, tint, size = 21.dp)
                    Label(destination.title, 11, tint, if (selected) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier.padding(top = 3.dp))
                }
            }
        }
    }
}
