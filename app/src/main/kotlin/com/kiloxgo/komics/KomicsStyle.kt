package com.kiloxgo.komics

import android.util.Log
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.miglasskit.MiGlassMaterial
import dev.miglasskit.MiGlassView
import dev.miglasskit.compose.MiGlassSurface

internal val Backdrop = Color(0xFF0C161B)
internal val Surface = Color(0xFF16242B)
internal val Raised = Color(0xFF1D3037)
internal val Accent = Color(0xFFBAECDC)
internal val TextMain = Color(0xFFF4F5EA)
internal val TextMuted = Color(0xFFA7BABD)
internal val Hairline = Color.White.copy(alpha = 0.11f)

@Composable
internal fun Label(
    text: String,
    size: Int = 14,
    color: Color = TextMain,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    family: FontFamily = FontFamily.SansSerif,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(
            color = color,
            fontFamily = family,
            fontWeight = weight,
            fontSize = size.sp,
            lineHeight = (size * 1.28f).sp,
        ),
        maxLines = lines,
        overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

@Composable
internal fun Wordmark() {
    Label("Komics", 25, TextMain, FontWeight.Bold, family = FontFamily.SansSerif)
}

@Composable
internal fun GlassPanel(
    enabled: Boolean,
    name: String,
    radius: Dp,
    modifier: Modifier = Modifier,
    onStatus: (MiGlassView.Status) -> Unit = {},
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    // Match the native sample: leave the carrier unclipped by Compose.
    MiGlassSurface(
        modifier = modifier,
        material = MiGlassMaterial.Soft.takeIf { enabled },
        cornerRadius = radius,
        fallbackColor = Surface,
        onStatusChanged = {
            Log.i("KomicsGlass", "$name: $it")
            onStatus(it)
        },
    ) {
        Box(Modifier.matchParentSize()
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.11f), Color.Transparent)), shape)
            .border(1.dp, Color.White.copy(alpha = 0.18f), shape))
        content()
    }
}

internal enum class Glyph {
    Discover, Category, Library, Search, Person, Source, Chevron, Play, Back,
    Bookmark, Globe, Add, Close, Check, Menu, Next, Previous, Layers,
}

@Composable
internal fun ActionIcon(
    glyph: Glyph,
    description: String,
    modifier: Modifier = Modifier,
    tint: Color = TextMain,
    onClick: () -> Unit,
) {
    Box(
        modifier = modifier.size(44.dp).clip(CircleShape)
            .background(Color.White.copy(alpha = 0.055f))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Symbol(glyph, tint)
    }
}

@Composable
internal fun Symbol(
    glyph: Glyph,
    tint: Color = TextMain,
    modifier: Modifier = Modifier,
    size: Dp = 22.dp,
) {
    Canvas(modifier.size(size)) {
        when (glyph) {
            Glyph.Discover -> {
                outline(tint, 12f to 2.7f, 14.4f to 9.5f, 21.2f to 12f,
                    14.4f to 14.5f, 12f to 21.3f, 9.6f to 14.5f, 2.8f to 12f, 9.6f to 9.5f, close = true)
            }
            Glyph.Category -> {
                listOf(3.7f, 13.1f).forEach { x ->
                    listOf(3.7f, 13.1f).forEach { y ->
                        square(tint, x, y, 7.2f, 1.1f)
                    }
                }
            }
            Glyph.Library -> {
                outline(tint, 4f to 4f, 8.2f to 4f, 8.2f to 20f, 4f to 20f, close = true)
                outline(tint, 11f to 5.5f, 14.7f to 5.5f, 14.7f to 20f, 11f to 20f, close = true)
                outline(tint, 17f to 7f, 19.5f to 6.2f, 23f to 19.1f, 20.4f to 20f, close = true)
            }
            Glyph.Search -> {
                ring(tint, 10.8f, 10.7f, 5.9f)
                stroke(tint, 15.1f to 15.0f, 20f to 20f)
            }
            Glyph.Person -> {
                ring(tint, 12f, 8.5f, 3.1f)
                val path = Path().apply {
                    moveTo(p(5.3f), p(20f))
                    cubicTo(p(5.5f), p(13.4f), p(18.5f), p(13.4f), p(18.7f), p(20f))
                }
                drawPath(path, tint, style = Stroke(width = p(1.6f), cap = StrokeCap.Round))
            }
            Glyph.Source -> {
                stroke(tint, 4f to 6f, 20f to 6f)
                stroke(tint, 4f to 12f, 16f to 12f)
                stroke(tint, 4f to 18f, 12f to 18f)
                drawCircle(tint, p(1.5f), Offset(p(20f), p(12f)))
            }
            Glyph.Chevron, Glyph.Next -> outline(tint, 9f to 5f, 16f to 12f, 9f to 19f)
            Glyph.Previous -> outline(tint, 15f to 5f, 8f to 12f, 15f to 19f)
            Glyph.Play -> {
                val triangle = Path().apply {
                    moveTo(p(8f), p(5f))
                    lineTo(p(19f), p(12f))
                    lineTo(p(8f), p(19f))
                    close()
                }
                drawPath(triangle, tint)
            }
            Glyph.Back -> {
                stroke(tint, 5f to 12f, 20f to 12f)
                outline(tint, 11f to 6f, 5f to 12f, 11f to 18f)
            }
            Glyph.Bookmark -> outline(tint, 6.5f to 4.2f, 17.5f to 4.2f,
                17.5f to 20f, 12f to 16.2f, 6.5f to 20f, close = true)
            Glyph.Globe -> {
                ring(tint, 12f, 12f, 8f)
                drawOval(tint, Offset(p(8f), p(4f)), Size(p(8f), p(16f)), style = Stroke(p(1.4f)))
                stroke(tint, 4f to 12f, 20f to 12f)
            }
            Glyph.Add -> {
                stroke(tint, 12f to 5f, 12f to 19f)
                stroke(tint, 5f to 12f, 19f to 12f)
            }
            Glyph.Close -> {
                stroke(tint, 6f to 6f, 18f to 18f)
                stroke(tint, 18f to 6f, 6f to 18f)
            }
            Glyph.Check -> outline(tint, 5f to 12f, 10f to 17f, 19f to 7f)
            Glyph.Menu -> {
                listOf(6f, 12f, 18f).forEach { y -> stroke(tint, 4f to y, 20f to y) }
            }
            Glyph.Layers -> {
                outline(tint, 3f to 9f, 12f to 4f, 21f to 9f, 12f to 14f, close = true)
                outline(tint, 4f to 14f, 12f to 18.5f, 20f to 14f)
            }
        }
    }
}

private fun DrawScope.p(value: Float) = value * size.minDimension / 24f

private fun DrawScope.stroke(tint: Color, a: Pair<Float, Float>, b: Pair<Float, Float>) {
    drawLine(tint, Offset(p(a.first), p(a.second)), Offset(p(b.first), p(b.second)), p(1.7f), StrokeCap.Round)
}

private fun DrawScope.outline(tint: Color, vararg points: Pair<Float, Float>, close: Boolean = false) {
    val path = Path()
    path.moveTo(p(points[0].first), p(points[0].second))
    points.drop(1).forEach { (x, y) -> path.lineTo(p(x), p(y)) }
    if (close) path.close()
    drawPath(path, tint, style = Stroke(p(1.7f), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.ring(tint: Color, x: Float, y: Float, radius: Float) {
    drawCircle(tint, p(radius), Offset(p(x), p(y)), style = Stroke(p(1.6f)))
}

private fun DrawScope.square(tint: Color, x: Float, y: Float, side: Float, radius: Float) {
    drawRoundRect(tint, Offset(p(x), p(y)), Size(p(side), p(side)), CornerRadius(p(radius)),
        style = Stroke(p(1.5f)))
}
