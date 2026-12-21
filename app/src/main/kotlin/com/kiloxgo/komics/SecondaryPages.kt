package com.kiloxgo.komics

import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

private val iconShape = RoundedCornerShape(8.dp)

@Composable
private fun MenuGroup(content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().padding(horizontal = pageGutter).clip(panelShape).background(Surface), content = content)
}

@Composable
private fun MenuRow(glyph: Glyph, color: Color, title: String, detail: String? = null, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(onClick = onClick).padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
        Box(Modifier.size(30.dp).background(color, iconShape), contentAlignment = Alignment.Center) {
            Symbol(glyph, Color.White, size = 18.dp)
        }
        Label(title, 16, modifier = Modifier.weight(1f))
        detail?.let { Label(it, 14, TextMuted) }
        Symbol(Glyph.Chevron, TextMuted, size = 16.dp)
    }
}

@Composable
internal fun MePage(
    store: KomicsStore,
    padding: PaddingValues,
    openSources: () -> Unit,
    openHistory: () -> Unit,
    openStorage: () -> Unit,
    openAbout: () -> Unit,
) {
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(padding),
        verticalArrangement = Arrangement.spacedBy(22.dp)) {
        PageTitle("我的")
        MenuGroup {
            MenuRow(Glyph.Source, Color(0xFF3B82F6), "数据源", "${store.enabledSources.size} 个已启用", openSources)
        }
        MenuGroup {
            MenuRow(Glyph.Clock, Color(0xFF34C759), "浏览记录", store.history.size.takeIf { it > 0 }?.toString(), openHistory)
            MenuRow(Glyph.Storage, Color(0xFF7C6CF2), "存储空间", null, openStorage)
        }
        MenuGroup {
            Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                Box(Modifier.size(30.dp).background(Color(0xFFFF9F0A), iconShape), contentAlignment = Alignment.Center) {
                    Symbol(Glyph.Sparkle, Color.White, size = 18.dp)
                }
                Column(Modifier.weight(1f)) {
                    Label("柔光玻璃", 16)
                    Label("导航和按钮使用 MiGlassKit 柔光材质", 12, TextMuted)
                }
                Toggle("柔光玻璃", store.glass, store::updateGlass)
            }
            MenuRow(Glyph.Info, Color(0xFF8E8E93), "关于", null, openAbout)
        }
        RepositoryCard()
    }
}

/** GitHub 标志（24×24 坐标的矢量路径）。 */
private val gitHubMarkPath by lazy {
    androidx.compose.ui.graphics.vector.PathParser().parsePathString(
        "M12 .297c-6.63 0-12 5.373-12 12 0 5.303 3.438 9.8 8.205 11.385.6.113.82-.258.82-.577 0-.285-.01-1.04-.015-2.04" +
            "-3.338.724-4.042-1.61-4.042-1.61C4.422 18.07 3.633 17.7 3.633 17.7c-1.087-.744.084-.729.084-.729 1.205.084 1.838 " +
            "1.236 1.838 1.236 1.07 1.835 2.809 1.305 3.495.998.108-.776.417-1.305.76-1.605-2.665-.3-5.466-1.332-5.466-5.93 " +
            "0-1.31.465-2.38 1.235-3.22-.135-.303-.54-1.523.105-3.176 0 0 1.005-.322 3.3 1.23.96-.267 1.98-.399 3-.405 1.02.006 " +
            "2.04.138 3 .405 2.28-1.552 3.285-1.23 3.285-1.23.645 1.653.24 2.873.12 3.176.765.84 1.23 1.91 1.23 3.22 0 4.61-2.805 " +
            "5.625-5.475 5.92.42.36.81 1.096.81 2.22 0 1.606-.015 2.896-.015 3.286 0 .315.21.69.825.57C20.565 22.092 24 17.592 " +
            "24 12.297c0-6.627-5.373-12-12-12"
    ).toPath()
}

@Composable
private fun GitHubMark(tint: Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val scale = size.minDimension / 24f
        scale(scale, scale, androidx.compose.ui.geometry.Offset.Zero) {
            drawPath(gitHubMarkPath, tint)
        }
    }
}

private const val repositoryUrl = "https://github.com/KiloxGo/Komics"

/** 「我的」最下面的项目仓库卡片，点按用浏览器打开 GitHub。 */
@Composable
private fun RepositoryCard() {
    val context = LocalContext.current
    MenuGroup {
        Row(Modifier.fillMaxWidth().pressable(description = "在 GitHub 上打开 Komics") {
            runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(repositoryUrl))) }
        }.padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(13.dp)) {
            Box(Modifier.size(42.dp).background(Color(0xFF24292F), RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
                GitHubMark(Color.White, Modifier.size(24.dp))
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Label("KiloxGo/Komics", 16, TextMain, FontWeight.SemiBold, lines = 1)
                Label("在 GitHub 上查看源码、反馈问题", 12, TextMuted, lines = 1)
            }
            Symbol(Glyph.Chevron, TextMuted, size = 16.dp)
        }
    }
}

@Composable
internal fun SourcesPage(store: KomicsStore, padding: PaddingValues, open: (String) -> Unit) {
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(10.dp)) {
        item { PageTitle("数据源", "启用后出现在推荐、分类和搜索里。点按来源可登录和调整设置。") }
        item { Label("内置数据源", 13, TextMuted, modifier = Modifier.padding(horizontal = pageGutter + 4.dp)) }
        // ExHentai 不单独列出，在 E-Hentai 的设置里开关。
        items(presetSources.filter { it.id != "exhentai" }, key = { it.id }) { preset ->
            val account = Sources.get(preset.id)?.account
            val summary = account?.summary()
            Row(Modifier.fillMaxWidth().padding(horizontal = pageGutter).clip(cardShape).background(Surface)
                .pressable(description = preset.name) { open(preset.id) }
                .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SourceAvatar(preset.id, preset.name, 40.dp)
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Label(preset.name, 16, weight = FontWeight.SemiBold, lines = 1)
                        if (preset.adult) AdultBadge()
                    }
                    Label(when {
                        account == null -> "无需登录"
                        summary != null -> summary
                        else -> "未登录"
                    }, 13, if (summary != null) Accent else TextMuted, lines = 1)
                }
                Toggle("启用${preset.name}", preset.id in store.enabledSources) { active ->
                    store.setSourceEnabled(preset.id, active)
                }
                Symbol(Glyph.Chevron, TextMuted, Modifier.size(14.dp))
            }
        }
    }
}

@Composable
private fun AdultBadge() {
    Label("18+", 11, Accent, FontWeight.Bold, modifier = Modifier.background(Accent.copy(alpha = 0.14f), pillShape)
        .padding(horizontal = 6.dp, vertical = 1.dp))
}

private val sourceColors = mapOf(
    "manhuagui" to Color(0xFF3E8EF7), "pica" to Color(0xFFF06C9B), "jmcomic" to Color(0xFFF2A33A),
    "nhentai" to Color(0xFFEC2854), "ehentai" to Color(0xFF8E2A2A), "exhentai" to Color(0xFF34353B),
)

/** 来源图标：品牌色圆角方块加名称首字。 */
@Composable
internal fun SourceAvatar(id: String, name: String, size: Dp) {
    Box(Modifier.size(size).clip(RoundedCornerShape(size * 0.28f)).background(sourceColors[id] ?: Raised),
        contentAlignment = Alignment.Center) {
        Label(name.take(1).uppercase(), (size.value * 0.42f).toInt(), Color.White, FontWeight.Bold)
    }
}

/** 单个来源的设置：账户、启用、画质或分流、屏蔽关键词。 */
@Composable
internal fun SourceSettingsPage(id: String, store: KomicsStore, padding: PaddingValues) {
    val preset = presetSources.firstOrNull { it.id == id } ?: return
    val source = Sources.get(id)
    val account = source?.account
    var signingIn by remember { mutableStateOf(false) }
    var revision by remember { mutableIntStateOf(0) }
    val summary = remember(revision) { account?.summary() }
    var profile by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    var profileError by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(summary, revision) {
        profile = emptyList()
        profileError = null
        if (summary == null || account == null) return@LaunchedEffect
        try {
            profile = account.profile()
        } catch (error: IOException) {
            profileError = error.message ?: "个人信息加载失败"
        }
    }
    fun changed() {
        Sources.native.filter { it.account?.id == account?.id }.forEach { Feeds.invalidate(it.id) }
        revision++
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = padding, verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Column(Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 4.dp), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                SourceAvatar(id, preset.name, 76.dp)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Label(preset.name, 24, weight = FontWeight.Bold)
                    if (preset.adult) AdultBadge()
                }
                Label(when {
                    account == null -> "无需登录"
                    summary != null -> summary
                    else -> "未登录"
                }, 14, if (summary != null) Accent else TextMuted)
            }
        }
        item {
            MenuGroup {
                ToggleRow("启用", "关闭后不出现在推荐、分类和搜索里", id in store.enabledSources) {
                    store.setSourceEnabled(id, it)
                }
                if (id == "ehentai") ToggleRow("使用 ExHentai", if (summary != null) "里站内容更全，需要账户有访问权限"
                    else "登录 E-Hentai 账户后可用", "exhentai" in store.enabledSources, enabled = summary != null) {
                    store.setSourceEnabled("exhentai", it)
                }
            }
        }
        when (id) {
            "manhuagui" -> item {
                ChoiceGroup("图片线路", "自动记住成功线路；失败时尝试其他线路。",
                    listOf("auto" to "自动") + Manhuagui.imageHosts.map { it to "$it.hamreus.com" },
                    store.option("manhuagui", "host") ?: "auto", revision) {
                    store.setOption("manhuagui", "host", it.takeUnless { host -> host == "auto" })
                    revision++
                }
            }
            "pica" -> item {
                ChoiceGroup("图片画质", "画质越高越清晰，加载也越慢。",
                    listOf("original" to "原图", "high" to "高", "medium" to "中", "low" to "低"),
                    store.option("pica", "quality") ?: "original", revision) {
                    store.setOption("pica", "quality", it)
                    Images.clear()
                    revision++
                }
            }
            "jmcomic" -> item { JmHostGroup(store) }
        }
        item { BlockingGroup(id, store) }
        if (account != null) {
            profileError?.let { message -> item {
                SectionLabel("个人信息")
                MenuGroup {
                    Row(Modifier.fillMaxWidth().pressable(description = "重新加载个人信息") { revision++ }
                        .padding(horizontal = 16.dp, vertical = 13.dp), verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Label(message, 14, TextMuted, lines = 2, modifier = Modifier.weight(1f))
                        Label("重试", 14, Accent)
                    }
                }
            } }
            if (profile.isNotEmpty()) item {
                SectionLabel("个人信息")
                MenuGroup {
                    profile.forEach { (label, value) ->
                        Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 13.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Label(label, 15, modifier = Modifier.width(76.dp))
                            Label(value, 14, TextMuted, lines = 2, align = androidx.compose.ui.text.style.TextAlign.End,
                                modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
            item {
                Column(Modifier.padding(horizontal = pageGutter), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (summary == null) PrimaryButton("登录", Glyph.Person, Modifier.fillMaxWidth()) { signingIn = true }
                    else Box(Modifier.fillMaxWidth().height(50.dp).clip(cardShape).background(Surface)
                        .pressable(description = "退出登录") {
                            account.signOut()
                            store.saveAccount(account.id, emptyMap())
                            if (id == "ehentai") store.setSourceEnabled("exhentai", false)
                            changed()
                        }, contentAlignment = Alignment.Center) {
                        Label("退出登录", 16, Color(0xFFFF5B5B), FontWeight.SemiBold)
                    }
                    Label(account.hint, 12, TextMuted, modifier = Modifier.padding(horizontal = 4.dp))
                }
            }
        }
        item { Box(Modifier.height(20.dp)) }
    }
    if (signingIn && account != null) AccountDialog(preset.name, account, store) {
        signingIn = false
        changed()
    }
}

@Composable
private fun SectionLabel(text: String) {
    Label(text, 13, TextMuted, modifier = Modifier.padding(start = pageGutter + 4.dp, bottom = 6.dp))
}

@Composable
private fun ToggleRow(title: String, detail: String, checked: Boolean, enabled: Boolean = true, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp).graphicsLayer { alpha = if (enabled) 1f else 0.45f },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Label(title, 16)
            Label(detail, 12, TextMuted)
        }
        Toggle(title, checked) { if (enabled) change(it) }
    }
}

@Composable
private fun ChoiceGroup(title: String, note: String, choices: List<Pair<String, String>>, selected: String,
                       revision: Int, choose: (String) -> Unit) {
    Column {
        SectionLabel(title)
        MenuGroup {
            choices.forEach { (value, label) ->
                Row(Modifier.fillMaxWidth().pressable(description = label) { choose(value) }
                    .padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Label(label, 16, modifier = Modifier.weight(1f))
                    if (value == selected) Symbol(Glyph.Check, Accent, Modifier.size(18.dp))
                }
            }
        }
        Label(note, 12, TextMuted, modifier = Modifier.padding(start = pageGutter + 4.dp, top = 6.dp, end = pageGutter))
    }
}

/** 禁漫图片分流：自动或指定一个，可以测速后自动选最快的。 */
@Composable
private fun JmHostGroup(store: KomicsStore) {
    val scope = rememberCoroutineScope()
    var selected by remember { mutableStateOf(store.option("jmcomic", "host")) }
    val timings = remember { mutableStateMapOf<String, Long?>() }
    var testing by remember { mutableStateOf(false) }
    fun choose(host: String?) {
        selected = host
        store.setOption("jmcomic", "host", host)
        Images.clear()
        Feeds.invalidate("jmcomic")
    }
    Column {
        SectionLabel("图片分流")
        MenuGroup {
            HostRow("自动", "使用服务器推荐的分流", selected == null, null) { choose(null) }
            JmComic.imageHostChoices.forEachIndexed { index, host ->
                val timing = timings[host]
                val tested = host in timings
                HostRow("分流 ${index + 1}", host, selected == host,
                    when {
                        !tested -> null
                        timing == null -> "超时"
                        else -> "$timing ms"
                    }) { choose(host) }
            }
            Row(Modifier.fillMaxWidth().pressable(description = "测速并自动选择") {
                if (testing) return@pressable
                testing = true
                timings.clear()
                scope.launch {
                    val results = JmComic.imageHostChoices.map { host -> async { host to JmComic.measure(host) } }.awaitAll()
                    results.forEach { (host, time) -> timings[host] = time }
                    results.filter { it.second != null }.minByOrNull { it.second!! }?.let { choose(it.first) }
                    testing = false
                }
            }.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Symbol(Glyph.Refresh, Accent, Modifier.size(18.dp))
                Label(if (testing) "正在测速…" else "测速并自动选择", 16, Accent)
            }
        }
        Label("图片加载慢或失败时，换一个分流试试。", 12, TextMuted,
            modifier = Modifier.padding(start = pageGutter + 4.dp, top = 6.dp))
    }
}

@Composable
private fun HostRow(title: String, detail: String, selected: Boolean, timing: String?, choose: () -> Unit) {
    Row(Modifier.fillMaxWidth().pressable(description = title, onClick = choose).padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Column(Modifier.weight(1f)) {
            Label(title, 16)
            Label(detail, 12, TextMuted, lines = 1)
        }
        if (timing != null) Label(timing, 13, if (timing == "超时") Color(0xFFFF5B5B) else TextMuted)
        Box(Modifier.size(18.dp)) { if (selected) Symbol(Glyph.Check, Accent, Modifier.fillMaxSize()) }
    }
}

/** 屏蔽设置：标题或作者含有关键词的漫画不显示。 */
@Composable
private fun BlockingGroup(id: String, store: KomicsStore) {
    var input by remember { mutableStateOf("") }
    val words = store.blocked[id].orEmpty()
    fun add() {
        val word = input.trim()
        if (word.isNotEmpty() && word !in words) store.setBlocked(id, words + word)
        input = ""
    }
    Column {
        SectionLabel("屏蔽设置")
        Column(Modifier.fillMaxWidth().padding(horizontal = pageGutter).clip(cardShape).background(Surface).padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            TextInput(input, { input = it.take(40) }, "添加关键词，例如作者名或标签", Glyph.Add, ::add, modifier = Modifier.fillMaxWidth())
            if (words.isEmpty()) Label("还没有屏蔽关键词", 13, TextMuted)
            else FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEach { word ->
                    Row(Modifier.clip(pillShape).background(Raised).pressable(description = "移除 $word") {
                        store.setBlocked(id, words - word)
                    }.padding(start = 12.dp, end = 8.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Label(word, 14)
                        Symbol(Glyph.Close, TextMuted, Modifier.size(12.dp))
                    }
                }
            }
        }
        Label("标题或作者含有这些关键词的漫画不会出现在推荐、分类和搜索结果里。", 12, TextMuted,
            modifier = Modifier.padding(start = pageGutter + 4.dp, top = 6.dp, end = pageGutter))
    }
}

@Composable
private fun AccountDialog(sourceName: String, account: SourceAccount, store: KomicsStore, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    val values = remember(account.id) { mutableStateMapOf<String, String>() }
    var summary by remember(account.id) { mutableStateOf(account.summary()) }
    var message by remember(account.id) { mutableStateOf("") }
    var busy by remember(account.id) { mutableStateOf(false) }
    fun changed() = Sources.native.filter { it.account?.id == account.id }.forEach { Feeds.invalidate(it.id) }
    Dialog(onDismissRequest = { if (!busy) close() }) {
        Column(Modifier.fillMaxWidth().clip(panelShape).background(Raised).padding(20.dp)
            .verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Label("$sourceName 账户", 20, weight = FontWeight.Bold)
            Label(account.hint, 13, TextMuted)
            Label(summary ?: "未登录", 14, if (summary != null) Accent else TextMuted, FontWeight.SemiBold)
            account.fields.forEach { field ->
                TextInput(values[field.key].orEmpty(), { values[field.key] = it.take(300) }, field.label,
                    secret = field.secret, modifier = Modifier.fillMaxWidth())
            }
            if (message.isNotEmpty()) Label(message, 13, Accent)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End),
                verticalAlignment = Alignment.CenterVertically) {
                if (summary != null) TextAction("退出登录", {
                    account.signOut()
                    store.saveAccount(account.id, emptyMap())
                    changed()
                    summary = null
                    message = "已退出"
                }, color = TextMuted)
                TextAction("关闭", { if (!busy) close() }, color = TextMuted)
                PrimaryButton(if (busy) "正在登录…" else "保存", null) {
                    if (busy) return@PrimaryButton
                    busy = true
                    message = ""
                    scope.launch {
                        try {
                            store.saveAccount(account.id, account.signIn(values.toMap()))
                            changed()
                            values.clear()
                            summary = account.summary()
                            message = "已保存"
                        } catch (error: IOException) {
                            message = error.message ?: "登录失败"
                        } finally {
                            busy = false
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun StoragePage(padding: PaddingValues) {
    var size by remember { mutableLongStateOf(-1L) }
    var refresh by remember { mutableStateOf(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(refresh) { size = withContext(Dispatchers.IO) { runCatching { Http.cache?.size() ?: 0L }.getOrDefault(0L) } }
    Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("存储空间")
        Column(Modifier.fillMaxWidth().padding(horizontal = pageGutter).clip(panelShape).background(Surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Label("图片与页面缓存", 15, TextMuted)
            Label(if (size < 0) "正在计算…" else formatBytes(size), 30, weight = FontWeight.Bold)
            Label("看过的封面和漫画页会缓存在本机，再次打开更快。上限 512 MB。", 13, TextMuted)
            Box(Modifier.height(6.dp))
            PrimaryButton("清除缓存", null, Modifier.fillMaxWidth(), filled = false) {
                scope.launch {
                    withContext(Dispatchers.IO) { runCatching { Http.cache?.evictAll() } }
                    Images.clear()
                    refresh++
                }
            }
        }
    }
}

private fun formatBytes(bytes: Long): String = when {
    bytes >= 1L shl 30 -> "%.2f GB".format(bytes / (1L shl 30).toDouble())
    bytes >= 1L shl 20 -> "%.1f MB".format(bytes / (1L shl 20).toDouble())
    bytes >= 1L shl 10 -> "%.0f KB".format(bytes / (1L shl 10).toDouble())
    else -> "$bytes B"
}

@Composable
internal fun AboutPage(padding: PaddingValues) {
    Column(Modifier.fillMaxSize().padding(padding), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        PageTitle("关于 Komics")
        Column(Modifier.fillMaxWidth().padding(horizontal = pageGutter).clip(panelShape).background(Surface).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Label("Komics", 24, weight = FontWeight.Bold)
            Label("0.4.0 · Android", 13, Accent)
            Label("原生漫画阅读器。内置漫画柜、哔咔漫画、禁漫天堂、nhentai、E-Hentai 和 ExHentai。", 14, TextMuted)
            Label("柔光玻璃由 MiGlassKit 提供，MIT 许可证。", 14, TextMuted)
        }
    }
}
