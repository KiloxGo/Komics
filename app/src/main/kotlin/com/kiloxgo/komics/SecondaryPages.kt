package com.kiloxgo.komics

import android.content.ActivityNotFoundException
import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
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
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import java.util.UUID

private val panelShape = RoundedCornerShape(19.dp)

@Composable
internal fun EnterPage(content: @Composable () -> Unit) {
    var visible by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { visible = true }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(200)) + slideInVertically(tween(240, easing = FastOutSlowInEasing)) { it / 55 },
        label = "页面进入",
    ) { content() }
}

@Composable
internal fun DetailPage(
    book: Book,
    favorite: Boolean,
    page: Int,
    started: Boolean,
    padding: PaddingValues,
    read: () -> Unit,
    toggleFavorite: () -> Unit,
) {
    EnterPage {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            item {
                val shape = RoundedCornerShape(25.dp)
                Box(Modifier.fillMaxWidth().height(338.dp).clip(shape).background(Surface)) {
                    Image(painterResource(book.cover), null, Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop)
                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                        0.42f to Color.Transparent, 1f to Backdrop,
                    )))
                    Column(Modifier.align(Alignment.BottomStart).padding(19.dp),
                        verticalArrangement = Arrangement.spacedBy(5.dp)) {
                        Tag(book.genre, Accent)
                        Label(book.title, 33, weight = FontWeight.Bold)
                        Label(book.author, 14, TextMuted)
                    }
                }
            }
            item {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    PrimaryButton(if (started) "从第 ${page + 1} 页继续" else "开始试读",
                        Glyph.Play, Modifier.weight(1f), read)
                    ActionIcon(if (favorite) Glyph.Check else Glyph.Bookmark,
                        if (favorite) "取消收藏" else "收藏", tint = Accent, onClick = toggleFavorite)
                }
            }
            item {
                Column(Modifier.fillMaxWidth().background(Surface, panelShape).padding(17.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Label("简介", 18, weight = FontWeight.SemiBold)
                    Label(book.description, 15, TextMuted)
                }
            }
        }
    }
}

@Composable
internal fun ReaderPage(
    book: Book,
    currentPage: Int,
    padding: PaddingValues,
    glass: Boolean,
    updatePage: (Int) -> Unit,
) {
    val bottom = padding.calculateBottomPadding() - 22.dp
    val alignment = listOf(Alignment.TopCenter, Alignment.Center, Alignment.BottomCenter)[currentPage]
    Box {
        Box(Modifier.fillMaxSize().background(Color(0xFF090E11))) {
            Box(Modifier.fillMaxSize().padding(top = padding.calculateTopPadding(), bottom = bottom + 79.dp)
                .padding(horizontal = 16.dp).clip(panelShape)
                .pointerInput(currentPage) {
                    var distance = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { distance = 0f },
                        onDragEnd = {
                            if (distance > 42.dp.toPx() && currentPage > 0) updatePage(currentPage - 1)
                            if (distance < -42.dp.toPx() && currentPage < 2) updatePage(currentPage + 1)
                        },
                    ) { _, delta -> distance += delta }
                }) {
                Image(painterResource(book.cover), "试读插图", Modifier.fillMaxSize(),
                    alignment = alignment, contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0.67f to Color.Transparent, 1f to Color.Black.copy(alpha = 0.84f),
                )))
                val captions = remember(book) { book.description.split('。').filter(String::isNotBlank) }
                val caption = captions.getOrNull(currentPage)?.plus("。")
                if (caption != null) {
                    Label(caption, 16, modifier = Modifier.align(Alignment.BottomStart).padding(18.dp))
                }
            }
            GlassPanel(glass, "reader", 24.dp, Modifier.align(Alignment.BottomCenter)
                .padding(start = 17.dp, end = 17.dp, bottom = bottom + 9.dp)
                .fillMaxWidth().height(58.dp)) {
                Row(Modifier.fillMaxSize().padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween) {
                    PageButton(Glyph.Previous, "上一页", currentPage > 0) { updatePage(currentPage - 1) }
                    Label("${currentPage + 1} / 3", 14, Accent, FontWeight.SemiBold)
                    PageButton(Glyph.Next, "下一页", currentPage < 2) { updatePage(currentPage + 1) }
                }
            }
        }
    }
}

@Composable
private fun PageButton(glyph: Glyph, description: String, enabled: Boolean, click: () -> Unit) {
    Box(Modifier.size(44.dp).clip(CircleShape).background(Color.White.copy(alpha = 0.055f))
        .clickable(enabled = enabled, role = Role.Button, onClick = click)
        .semantics { contentDescription = description }, contentAlignment = Alignment.Center) {
        Symbol(glyph, if (enabled) TextMain else TextMuted.copy(alpha = 0.29f), size = 20.dp)
    }
}

@Composable
internal fun AccountPage(
    padding: PaddingValues,
    glass: Boolean,
    nativeGlassStatus: String,
    onSources: () -> Unit,
    onAbout: () -> Unit,
    onGlass: (Boolean) -> Unit,
) {
    EnterPage {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item { MenuRow(Glyph.Source, "漫画来源", "管理预设和自定义网页", onSources) }
            item {
                Row(Modifier.fillMaxWidth().background(Surface, panelShape).padding(13.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    Symbol(Glyph.Layers, Accent)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Label("柔光玻璃", 16, weight = FontWeight.SemiBold)
                        Label(nativeGlassStatus, 12, TextMuted)
                    }
                    SettingSwitch("柔光玻璃", glass, onGlass)
                }
            }
            item { MenuRow(Glyph.Menu, "关于 Komics", "版本与试读说明", onAbout) }
        }
    }
}

@Composable
private fun MenuRow(glyph: Glyph, title: String, description: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(panelShape).background(Surface)
        .clickable(role = Role.Button, onClick = onClick).padding(13.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(11.dp)) {
        Symbol(glyph, Accent)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Label(title, 16, weight = FontWeight.SemiBold)
            Label(description, 12, TextMuted)
        }
        Symbol(Glyph.Chevron, TextMuted, size = 18.dp)
    }
}

@Composable
internal fun SourcesPage(store: KomicsStore, padding: PaddingValues, onlineSearch: () -> Unit) {
    val context = LocalContext.current
    var enabled by remember { mutableStateOf(store.enabledSources()) }
    var custom by remember { mutableStateOf(store.customSources()) }
    var addOpen by rememberSaveable { mutableStateOf(false) }
    var removingId by rememberSaveable { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }

    fun openSource(source: ComicSource) {
        val uri = websiteUri(source.url) ?: return
        status = try {
            context.startActivity(Intent(Intent.ACTION_VIEW, uri))
            null
        } catch (_: ActivityNotFoundException) {
            "找不到能打开此网址的浏览器。"
        }
    }

    fun setEnabled(id: String, active: Boolean) {
        enabled = if (active) enabled + id else enabled - id
        store.saveEnabledSources(enabled)
    }

    EnterPage {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(9.dp)) {
            item {
                Column(Modifier.padding(bottom = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label("预设来源", 22, weight = FontWeight.Bold)
                    Label("漫画柜支持应用内搜索和阅读。", 13, TextMuted)
                    status?.let { Label(it, 13, Accent) }
                }
            }
            items(presetSources.size, key = { presetSources[it].id }) { index ->
                val source = presetSources[index]
                SourceRow(source, source.id in enabled,
                    { setEnabled(source.id, it) },
                    if (source.id == Manhuagui.id) onlineSearch else { { openSource(source) } })
            }
            item {
                Row(Modifier.fillMaxWidth().padding(top = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label("自定义来源", 20, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    ActionIcon(Glyph.Add, "添加来源", tint = Accent) { addOpen = true }
                }
            }
            if (custom.isEmpty()) {
                item { Label("添加你常用的漫画网站。", 13, TextMuted) }
            }
            items(custom.size, key = { custom[it].id }) { index ->
                val source = custom[index]
                SourceRow(source, source.id in enabled,
                    { setEnabled(source.id, it) }, { openSource(source) }, { removingId = source.id })
            }
        }
        if (addOpen) {
            AddSourceDialog(close = { addOpen = false }) { name, url ->
                val newSource = ComicSource(UUID.randomUUID().toString(), name, url)
                custom = custom + newSource
                store.saveCustomSources(custom)
                setEnabled(newSource.id, true)
                addOpen = false
            }
        }
        custom.find { it.id == removingId }?.let { source ->
            Dialog(onDismissRequest = { removingId = null }) {
                Column(Modifier.fillMaxWidth().background(Raised, panelShape).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(11.dp)) {
                    Label("移除「${source.name}」？", 18, weight = FontWeight.SemiBold)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                        verticalAlignment = Alignment.CenterVertically) {
                        TextAction("取消", { removingId = null })
                        PrimaryButton("移除", Glyph.Check) {
                            custom = custom.filter { it.id != source.id }
                            store.saveCustomSources(custom)
                            setEnabled(source.id, false)
                            removingId = null
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SourceRow(
    source: ComicSource,
    enabled: Boolean,
    toggle: (Boolean) -> Unit,
    open: () -> Unit,
    remove: (() -> Unit)? = null,
) {
    Row(Modifier.fillMaxWidth().background(Surface, panelShape).padding(horizontal = 11.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(7.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(source.name, 15, weight = FontWeight.SemiBold, lines = 1)
            Label(when {
                source.id == Manhuagui.id -> "应用内搜索和阅读"
                source.adult -> "网页 · 18+"
                else -> "网页"
            }, 12, TextMuted)
        }
        if (enabled) ActionIcon(if (source.id == Manhuagui.id) Glyph.Search else Glyph.Globe,
            "打开${source.name}", tint = Accent, onClick = open)
        remove?.let { ActionIcon(Glyph.Close, "移除${source.name}", onClick = it) }
        SettingSwitch("启用${source.name}", enabled, toggle)
    }
}

@Composable
private fun SettingSwitch(label: String, active: Boolean, setActive: (Boolean) -> Unit) {
    Box(Modifier.size(48.dp, 44.dp).clip(CircleShape)
        .toggleable(value = active, role = Role.Switch, onValueChange = setActive)
        .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Box(Modifier.size(39.dp, 23.dp).background(if (active) Accent else Raised, CircleShape)
            .border(1.dp, Hairline, CircleShape).padding(horizontal = 3.dp),
            contentAlignment = if (active) Alignment.CenterEnd else Alignment.CenterStart) {
            Box(Modifier.size(16.dp).background(if (active) Backdrop else TextMuted, CircleShape))
        }
    }
}

@Composable
private fun AddSourceDialog(close: () -> Unit, save: (String, String) -> Unit) {
    var name by rememberSaveable { mutableStateOf("") }
    var url by rememberSaveable { mutableStateOf("") }
    var message by rememberSaveable { mutableStateOf("") }
    Dialog(onDismissRequest = close) {
        Column(Modifier.fillMaxWidth().background(Raised, panelShape).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(11.dp)) {
            Label("添加来源", 20, weight = FontWeight.SemiBold)
            TextInput(name, { name = it.take(60) }, "来源名称")
            TextInput(url, { url = it }, "网站地址", Glyph.Globe)
            if (message.isNotEmpty()) Label(message, 13, Accent)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically) {
                TextAction("取消", close)
                PrimaryButton("保存", Glyph.Check) {
                    val uri = websiteUri(url)
                    if (name.isBlank() || uri == null) message = "请输入名称和有效的网址。"
                    else save(name.trim(), uri.toString())
                }
            }
        }
    }
}

@Composable
internal fun AboutPage(padding: PaddingValues) {
    EnterPage {
        LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp), contentPadding = padding,
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            item {
                Column(Modifier.fillMaxWidth().background(Surface, panelShape).padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Wordmark()
                    Label("0.2.0 · Android", 13, Accent)
                    Label("漫画柜可在应用内搜索、选章节和阅读。试读书目随应用提供。", 14, TextMuted)
                    Label("柔光玻璃由 MiGlassKit 提供。", 14, TextMuted)
                }
            }
        }
    }
}
