package com.kiloxgo.komics

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val cardShape = RoundedCornerShape(17.dp)
private val chipShape = RoundedCornerShape(100)

@Composable
internal fun DiscoverPage(
    padding: PaddingValues,
    onBook: (Book) -> Unit,
    onBrowse: () -> Unit,
    onSources: () -> Unit,
) {
    val hero = catalog.first()
    LazyColumn(
        Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = padding,
        verticalArrangement = Arrangement.spacedBy(15.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("推荐", 30, weight = FontWeight.Bold, modifier = Modifier.weight(1f))
                ActionIcon(Glyph.Source, "漫画来源", tint = Accent, onClick = onSources)
            }
        }
        item {
            val shape = RoundedCornerShape(26.dp)
            Box(Modifier.fillMaxWidth().height(305.dp).clip(shape).background(Surface)
                .clickable(role = Role.Button) { onBook(hero) }) {
                Image(painterResource(hero.cover), null, Modifier.fillMaxSize(),
                    alignment = Alignment.Center, contentScale = ContentScale.Crop)
                Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
                    0f to Color.Transparent, 0.38f to Color.Transparent,
                    0.72f to Backdrop.copy(alpha = 0.74f), 1f to Backdrop,
                )))
                Column(Modifier.align(Alignment.BottomStart).padding(19.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Tag("编辑精选", Accent)
                    Label(hero.title, 33, weight = FontWeight.Bold)
                    Label("${hero.genre}  ·  ${hero.author}", 12, TextMuted)
                    Spacer(Modifier.height(2.dp))
                    PrimaryButton("查看作品", Glyph.Chevron) { onBook(hero) }
                }
            }
        }
        item {
            Spacer(Modifier.height(3.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Label("本周上新", 22, weight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                TextAction("全部作品", onBrowse)
            }
        }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                catalog.drop(1).forEach { book ->
                    CoverCard(book, Modifier.weight(1f)) { onBook(book) }
                }
            }
        }
    }
}

@Composable
internal fun CategoryPage(
    padding: PaddingValues,
    genre: String,
    onGenre: (String) -> Unit,
    onBook: (Book) -> Unit,
) {
    val books = catalog.filter { genre == "全部" || it.genre == genre }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = padding, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Label("分类", 30, weight = FontWeight.Bold) }
        item {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf("全部") + catalog.map(Book::genre).distinct()) { category ->
                    val active = genre == category
                    Label(category, 14, if (active) Backdrop else TextMain, FontWeight.SemiBold,
                        Modifier.clip(chipShape).background(if (active) Accent else Surface)
                            .selectable(active, role = Role.RadioButton) { onGenre(category) }
                            .padding(horizontal = 15.dp, vertical = 9.dp))
                }
            }
        }
        items(books.chunked(2)) { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(13.dp)) {
                pair.forEach { book -> CoverCard(book, Modifier.weight(1f)) { onBook(book) } }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
internal fun LibraryPage(
    padding: PaddingValues,
    history: List<String>,
    favorites: Set<String>,
    page: (Book) -> Int,
    onBook: (Book) -> Unit,
    onRead: (Book) -> Unit,
    onBrowse: () -> Unit,
) {
    val recent = history.mapNotNull { id -> catalog.find { it.id == id } }
    val saved = catalog.filter { it.id in favorites }
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 20.dp),
        contentPadding = padding, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        item { Label("书库", 30, weight = FontWeight.Bold) }
        item { Label("最近阅读", 20, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 7.dp)) }
        if (recent.isEmpty()) {
            item { EmptyCard("还没有阅读记录", "去推荐页选一本漫画", onBrowse) }
        }
        items(recent, key = { "recent-${it.id}" }) { book ->
            BookRow(book, "读到第 ${page(book) + 1} 页", Glyph.Play) { onRead(book) }
        }
        item { Label("收藏", 20, weight = FontWeight.SemiBold, modifier = Modifier.padding(top = 7.dp)) }
        if (saved.isEmpty()) {
            item { EmptyCard("收藏的作品会显示在这里") }
        }
        items(saved, key = { "saved-${it.id}" }) { book ->
            BookRow(book, "${book.genre} · ${book.author}", Glyph.Chevron) { onBook(book) }
        }
    }
}

@Composable
private fun CoverCard(book: Book, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Column(modifier.clip(cardShape).clickable(role = Role.Button, onClick = onClick),
        verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Image(painterResource(book.cover), null, Modifier.fillMaxWidth().aspectRatio(0.72f)
            .clip(cardShape).background(Surface),
            contentScale = ContentScale.Crop)
        Label(book.title, 14, weight = FontWeight.SemiBold, lines = 1,
            modifier = Modifier.padding(start = 2.dp, top = 4.dp))
        Label(book.chapter, 12, TextMuted, modifier = Modifier.padding(start = 2.dp, bottom = 3.dp))
    }
}

@Composable
internal fun BookRow(book: Book, subtitle: String, glyph: Glyph, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().clip(cardShape).background(Surface)
            .clickable(role = Role.Button, onClick = onClick).padding(10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Image(painterResource(book.cover), null, Modifier.size(45.dp, 61.dp)
            .clip(RoundedCornerShape(9.dp)), contentScale = ContentScale.Crop)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Label(book.title, 16, weight = FontWeight.SemiBold)
            Label(subtitle, 13, TextMuted)
        }
        Symbol(glyph, Accent, Modifier.padding(end = 5.dp), size = 18.dp)
    }
}

@Composable
private fun EmptyCard(text: String, action: String? = null, onClick: () -> Unit = {}) {
    Column(Modifier.fillMaxWidth().background(Surface, cardShape).padding(17.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)) {
        Label(text, 14, TextMuted)
        action?.let { TextAction(it, onClick) }
    }
}

@Composable
internal fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(modifier.clip(chipShape).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 9.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Label(text, 13, Accent, FontWeight.SemiBold)
        Symbol(Glyph.Chevron, Accent, size = 15.dp)
    }
}

@Composable
internal fun Tag(text: String, color: Color = TextMuted) {
    Label(text, 11, color, FontWeight.SemiBold,
        Modifier.background(color.copy(alpha = 0.14f), chipShape)
            .padding(horizontal = 8.dp, vertical = 4.dp))
}

@Composable
internal fun PrimaryButton(text: String, glyph: Glyph, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Row(modifier.clip(chipShape).background(Accent).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp, Alignment.CenterHorizontally)) {
        Label(text, 14, Backdrop, FontWeight.SemiBold)
        Symbol(glyph, Backdrop, size = 17.dp)
    }
}

@Composable
internal fun TextInput(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    glyph: Glyph? = null,
    onSubmit: (() -> Unit)? = null,
) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Done),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        cursorBrush = SolidColor(Accent),
        textStyle = TextStyle(color = TextMain, fontSize = 16.sp),
        decorationBox = { inner ->
            Row(
                Modifier.fillMaxWidth().clip(cardShape).background(Surface).border(1.dp, Hairline, cardShape)
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                glyph?.let { Symbol(it, TextMuted, size = 19.dp) }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Label(placeholder, 15, TextMuted)
                    inner()
                }
            }
        },
    )
}
