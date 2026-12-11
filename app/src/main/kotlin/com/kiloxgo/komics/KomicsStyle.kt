package com.kiloxgo.komics

import androidx.compose.runtime.setValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.draw.drawBehind
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.mutableFloatStateOf
import android.util.Log
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.miglasskit.MiGlassMaterial
import dev.miglasskit.compose.MiGlassSurface

internal val Backdrop = Color(0xFF0D0D0F)
internal val Surface = Color(0xFF1C1C20)
internal val Raised = Color(0xFF2B2B30)
internal val Accent = Color(0xFF8AB4F8)
internal val TextMain = Color(0xFFF5F5F7)
internal val TextMuted = Color(0xFF9B9BA3)
internal val Hairline = Color.White.copy(alpha = 0.09f)

internal val cardShape = RoundedCornerShape(16.dp)
internal val panelShape = RoundedCornerShape(22.dp)
internal val pillShape = RoundedCornerShape(100)
internal val coverShape = RoundedCornerShape(6.dp)

@Composable
internal fun Label(
    text: String,
    size: Int = 14,
    color: Color = TextMain,
    weight: FontWeight = FontWeight.Normal,
    modifier: Modifier = Modifier,
    lines: Int = Int.MAX_VALUE,
    align: TextAlign = TextAlign.Start,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = TextStyle(color = color, fontWeight = weight, fontSize = size.sp,
            lineHeight = (size * 1.3f).sp, textAlign = align),
        maxLines = lines,
        overflow = if (lines == Int.MAX_VALUE) TextOverflow.Clip else TextOverflow.Ellipsis,
    )
}

/** 柔光玻璃面板。原生材质不可用时退回半透明深色。 */
@Composable
internal fun GlassPanel(
    enabled: Boolean,
    name: String,
    radius: Dp,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val shape = RoundedCornerShape(radius)
    MiGlassSurface(
        modifier = modifier,
        material = MiGlassMaterial.Soft.takeIf { enabled },
        cornerRadius = radius,
        fallbackColor = Color(0xF0222226),
        onStatusChanged = { Log.i("KomicsGlass", "$name: $it") },
    ) {
        Box(Modifier.matchParentSize()
            .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.08f), Color.Transparent)), shape)
            .border(0.7.dp, Color.White.copy(alpha = 0.14f), shape))
        content()
    }
}

/** 按下时轻微缩小，松开回弹。 */
internal fun Modifier.pressable(
    role: Role = Role.Button,
    description: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(if (pressed) 0.95f else 1f,
        spring(dampingRatio = 0.55f, stiffness = 700f), label = "按压")
    this.graphicsLayer { scaleX = scale; scaleY = scale }
        .clickable(interaction, indication = null, role = role, onClick = onClick)
        .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)
}

/** 加载中的骨架闪光。 */
internal fun Modifier.shimmer(active: Boolean = true, strength: () -> Float = { 1f }): Modifier = composed {
    val screen = with(LocalDensity.current) { LocalConfiguration.current.screenWidthDp.dp.toPx() }
    var phase by remember { mutableFloatStateOf(0f) }
    var left by remember { mutableFloatStateOf(0f) }
    // 所有骨架共用帧时钟，按屏幕坐标同步扫过，相邻封面连成一道光；
    // 光带在屏幕外开始和结束，并缓入缓出，循环衔接处看不出跳变。
    if (active) LaunchedEffect(Unit) {
        while (true) withFrameMillis { now -> phase = (now % shimmerPeriod) / shimmerPeriod.toFloat() }
    }
    this.onGloballyPositioned { left = it.positionInRoot().x }.drawBehind {
        drawRect(Surface)
        val amount = if (active) strength() else 0f
        if (amount <= 0f) return@drawBehind
        val band = screen * 0.55f
        val sweep = (phase / 0.8f).coerceAtMost(1f)
        val eased = sweep * sweep * (3f - 2f * sweep)
        val center = -band + (screen + band * 2f) * eased - left
        drawRect(Brush.horizontalGradient(
            listOf(Color.Transparent, Color.White.copy(alpha = 0.075f * amount), Color.Transparent),
            startX = center - band / 2f, endX = center + band / 2f,
        ))
    }
}

private const val shimmerPeriod = 1700L

/** 圆形玻璃按钮。 */
@Composable
internal fun RoundButton(
    glyph: Glyph,
    description: String,
    glass: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp,
    tint: Color = TextMain,
    onClick: () -> Unit,
) {
    GlassPanel(glass, description, size / 2, modifier.size(size).pressable(description = description, onClick = onClick)) {
        Box(Modifier.matchParentSize(), contentAlignment = Alignment.Center) { Symbol(glyph, tint, size = size * 0.46f) }
    }
}

@Composable
internal fun TextAction(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Accent) {
    Label(text, 15, color, FontWeight.SemiBold,
        modifier.clip(pillShape).pressable(onClick = onClick).padding(horizontal = 6.dp, vertical = 8.dp))
}

@Composable
internal fun PrimaryButton(
    text: String,
    glyph: Glyph?,
    modifier: Modifier = Modifier,
    filled: Boolean = true,
    onClick: () -> Unit,
) {
    val color = if (filled) Color.White else Color.White.copy(alpha = 0.12f)
    val content = if (filled) Color(0xFF111113) else TextMain
    Row(modifier.clip(pillShape).background(color).pressable(onClick = onClick)
        .padding(horizontal = 18.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally)) {
        glyph?.let { Symbol(it, content, size = 19.dp) }
        Label(text, 16, content, FontWeight.SemiBold, lines = 1)
    }
}

@Composable
internal fun TextInput(
    value: String,
    onValue: (String) -> Unit,
    placeholder: String,
    glyph: Glyph? = null,
    onSubmit: (() -> Unit)? = null,
    secret: Boolean = false,
    modifier: Modifier = Modifier,
) {
    BasicTextField(
        value = value,
        onValueChange = onValue,
        modifier = modifier,
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else VisualTransformation.None,
        keyboardOptions = KeyboardOptions(
            keyboardType = if (secret) KeyboardType.Password else KeyboardType.Text,
            autoCorrectEnabled = !secret,
            imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Done,
        ),
        keyboardActions = KeyboardActions(onSearch = { onSubmit?.invoke() }),
        cursorBrush = SolidColor(Accent),
        textStyle = TextStyle(color = TextMain, fontSize = 16.sp),
        decorationBox = { inner ->
            Row(Modifier.clip(pillShape).background(Surface).padding(horizontal = 16.dp, vertical = 13.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                glyph?.let { Symbol(it, TextMuted, size = 19.dp) }
                Box(Modifier.weight(1f)) {
                    if (value.isEmpty()) Label(placeholder, 16, TextMuted, lines = 1)
                    inner()
                }
            }
        },
    )
}

@Composable
internal fun Toggle(label: String, active: Boolean, setActive: (Boolean) -> Unit) {
    val offset by animateFloatAsState(if (active) 1f else 0f, spring(stiffness = 600f), label = "开关")
    Box(Modifier.size(52.dp, 32.dp).clip(CircleShape)
        .background(if (active) Accent else Raised)
        .pressable(Role.Switch, label) { setActive(!active) }
        .padding(3.dp)) {
        Box(Modifier.graphicsLayer { translationX = offset * 20.dp.toPx() }.size(26.dp)
            .background(Color.White, CircleShape))
    }
}

internal enum class Glyph {
    Sparkle, Category, Library, Search, Person, Chevron, Back, Globe, Add, Close, Check, Menu, Next,
    Star, StarFilled, More, Warning, Clock, Storage, Info, List, Book, Source, Refresh, Image,
}

@Composable
internal fun Symbol(glyph: Glyph, tint: Color = TextMain, modifier: Modifier = Modifier, size: Dp = 22.dp) {
    Canvas(modifier.size(size)) {
        when (glyph) {
            Glyph.Sparkle -> {
                fill(tint, 11f to 3f, 13.2f to 9.8f, 20f to 12f, 13.2f to 14.2f, 11f to 21f, 8.8f to 14.2f, 2f to 12f, 8.8f to 9.8f)
                fill(tint, 18.5f to 1.5f, 19.4f to 4.1f, 22f to 5f, 19.4f to 5.9f, 18.5f to 8.5f, 17.6f to 5.9f, 15f to 5f, 17.6f to 4.1f)
            }
            Glyph.Category -> listOf(3.5f, 13f).forEach { x ->
                listOf(3.5f, 13f).forEach { y ->
                    drawRoundRect(tint, Offset(p(x), p(y)), Size(p(7.5f), p(7.5f)), CornerRadius(p(2f)))
                }
            }
            Glyph.Library -> {
                drawRoundRect(tint, Offset(p(3f), p(4f)), Size(p(4f), p(16f)), CornerRadius(p(1f)))
                drawRoundRect(tint, Offset(p(8.5f), p(6f)), Size(p(4f), p(14f)), CornerRadius(p(1f)))
                drawRoundRect(tint, Offset(p(14f), p(3f)), Size(p(3f), p(17f)), CornerRadius(p(1f)))
                fill(tint, 18f to 5.5f, 20.5f to 5f, 22.5f to 19.5f, 20f to 20f)
            }
            Glyph.Search -> {
                ring(tint, 10.5f, 10.5f, 6.5f, 2.2f)
                stroke(tint, 15.4f to 15.4f, 20.5f to 20.5f, 2.4f)
            }
            Glyph.Person -> {
                drawCircle(tint, p(10f), Offset(p(12f), p(12f)), style = Stroke(p(1.8f)))
                drawCircle(tint, p(3.6f), Offset(p(12f), p(9.6f)))
                val path = Path().apply {
                    moveTo(p(5.6f), p(18.4f))
                    cubicTo(p(7f), p(13.6f), p(17f), p(13.6f), p(18.4f), p(18.4f))
                    close()
                }
                drawPath(path, tint)
            }
            Glyph.Chevron, Glyph.Next -> outline(tint, 9f to 5f, 16f to 12f, 9f to 19f)
            Glyph.Back -> outline(tint, 15f to 5f, 8f to 12f, 15f to 19f)
            Glyph.Globe -> {
                ring(tint, 12f, 12f, 8f)
                drawOval(tint, Offset(p(8f), p(4f)), Size(p(8f), p(16f)), style = Stroke(p(1.5f)))
                stroke(tint, 4f to 12f, 20f to 12f)
            }
            Glyph.Add -> {
                stroke(tint, 12f to 5f, 12f to 19f, 2f)
                stroke(tint, 5f to 12f, 19f to 12f, 2f)
            }
            Glyph.Close -> {
                stroke(tint, 6.5f to 6.5f, 17.5f to 17.5f, 2f)
                stroke(tint, 17.5f to 6.5f, 6.5f to 17.5f, 2f)
            }
            Glyph.Check -> outline(tint, 5f to 12.5f, 10f to 17.5f, 19f to 7f)
            Glyph.Menu -> listOf(7f, 12f, 17f).forEach { y -> stroke(tint, 4f to y, 20f to y) }
            Glyph.List -> listOf(6.5f, 12f, 17.5f).forEach { y ->
                drawCircle(tint, p(1.3f), Offset(p(4.5f), p(y)))
                stroke(tint, 8.5f to y, 20f to y)
            }
            Glyph.Star, Glyph.StarFilled -> {
                val points = (0 until 10).map { index ->
                    val radius = if (index % 2 == 0) 9.2f else 4f
                    val angle = Math.toRadians(-90.0 + index * 36.0)
                    (12f + radius * Math.cos(angle).toFloat()) to (12.6f + radius * Math.sin(angle).toFloat())
                }
                if (glyph == Glyph.StarFilled) fill(tint, *points.toTypedArray())
                else outline(tint, *points.toTypedArray(), close = true)
            }
            Glyph.More -> listOf(5f, 12f, 19f).forEach { x -> drawCircle(tint, p(1.8f), Offset(p(x), p(12f))) }
            Glyph.Warning -> {
                outline(tint, 12f to 3.5f, 21.5f to 20f, 2.5f to 20f, close = true)
                stroke(tint, 12f to 9.5f, 12f to 14f)
                drawCircle(tint, p(1.1f), Offset(p(12f), p(17f)))
            }
            Glyph.Clock -> {
                ring(tint, 12f, 12f, 8.5f)
                outline(tint, 12f to 7f, 12f to 12f, 15.5f to 14f)
            }
            Glyph.Storage -> {
                drawRoundRect(tint, Offset(p(3f), p(6f)), Size(p(18f), p(12f)), CornerRadius(p(3f)), style = Stroke(p(1.7f)))
                listOf(8f, 11f, 14f).forEach { x -> drawCircle(tint, p(0.9f), Offset(p(x), p(14f))) }
                stroke(tint, 3.5f to 11f, 20.5f to 11f)
            }
            Glyph.Info -> {
                ring(tint, 12f, 12f, 8.5f)
                stroke(tint, 12f to 11f, 12f to 16.5f)
                drawCircle(tint, p(1.1f), Offset(p(12f), p(7.8f)))
            }
            Glyph.Book -> {
                drawRoundRect(tint, Offset(p(5f), p(3f)), Size(p(14f), p(18f)), CornerRadius(p(2.5f)), style = Stroke(p(1.7f)))
                listOf(8f, 11.5f, 15f).forEach { y -> stroke(tint, 8.5f to y, 15.5f to y) }
            }
            Glyph.Source -> {
                drawCircle(tint, p(8.5f), Offset(p(12f), p(12f)), style = Stroke(p(1.7f)))
                drawCircle(tint, p(3f), Offset(p(12f), p(12f)))
            }
            Glyph.Image -> {
                drawRoundRect(tint, Offset(p(3.5f), p(5f)), Size(p(17f), p(14f)), CornerRadius(p(2.6f)), style = Stroke(p(1.7f)))
                drawCircle(tint, p(1.7f), Offset(p(9f), p(9.6f)))
                val hill = Path().apply {
                    moveTo(p(4.5f), p(17.6f)); lineTo(p(10f), p(12.4f)); lineTo(p(13f), p(15f))
                    lineTo(p(15.4f), p(12.8f)); lineTo(p(19.5f), p(17.6f)); close()
                }
                drawPath(hill, tint)
            }
            Glyph.Refresh -> {
                drawArc(tint, 40f, 290f, false, Offset(p(5f), p(5f)), Size(p(14f), p(14f)),
                    style = Stroke(p(1.8f), cap = StrokeCap.Round))
                fill(tint, 16.5f to 3.5f, 20f to 8.5f, 14.5f to 9f)
            }
        }
    }
}

private fun DrawScope.p(value: Float) = value * size.minDimension / 24f

private fun DrawScope.stroke(tint: Color, a: Pair<Float, Float>, b: Pair<Float, Float>, width: Float = 1.8f) {
    drawLine(tint, Offset(p(a.first), p(a.second)), Offset(p(b.first), p(b.second)), p(width), StrokeCap.Round)
}

private fun DrawScope.outline(tint: Color, vararg points: Pair<Float, Float>, close: Boolean = false) {
    val path = Path()
    path.moveTo(p(points[0].first), p(points[0].second))
    points.drop(1).forEach { (x, y) -> path.lineTo(p(x), p(y)) }
    if (close) path.close()
    drawPath(path, tint, style = Stroke(p(1.9f), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.fill(tint: Color, vararg points: Pair<Float, Float>) {
    val path = Path()
    path.moveTo(p(points[0].first), p(points[0].second))
    points.drop(1).forEach { (x, y) -> path.lineTo(p(x), p(y)) }
    path.close()
    drawPath(path, tint)
}

private fun DrawScope.ring(tint: Color, x: Float, y: Float, radius: Float, width: Float = 1.7f) {
    drawCircle(tint, p(radius), Offset(p(x), p(y)), style = Stroke(p(width)))
}
