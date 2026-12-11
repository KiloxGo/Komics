package com.kiloxgo.komics

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/**
 * 从详情卡片进入阅读器时，封面从原位置放大到整屏宽度，等第一页图片就绪后淡出。
 * 详情卡片记录封面位置，阅读器在第一页显示时标记 ready。
 */
internal object ReaderHero {
    var cover by mutableStateOf<Bitmap?>(null)
        private set
    var from by mutableStateOf(Rect.Zero)
        private set
    var ready by mutableStateOf(false)
    private var generation by mutableStateOf(0)

    val active get() = cover != null

    fun launch(bitmap: Bitmap?, bounds: Rect) {
        if (bitmap == null || bounds.isEmpty) return
        cover = bitmap
        from = bounds
        ready = false
        generation++
    }

    fun finish() {
        cover = null
    }

    @Composable
    fun Overlay() {
        val bitmap = cover ?: return
        val start = from
        val progress = remember(generation) { Animatable(0f) }
        val fade = remember(generation) { Animatable(1f) }
        LaunchedEffect(generation) {
            progress.animateTo(1f, spring(dampingRatio = 0.86f, stiffness = 260f))
            // 第一页最多再等 1.5 秒，之后无论如何淡出，避免挡住加载提示。
            withTimeoutOrNull(1500) { snapshotFlow { ready }.first { it } }
            fade.animateTo(0f, tween(280))
            finish()
        }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val width = constraints.maxWidth.toFloat()
            val height = constraints.maxHeight.toFloat()
            val aspect = bitmap.width.toFloat() / bitmap.height.coerceAtLeast(1)
            val targetHeight = (width / aspect).coerceAtMost(height)
            val targetWidth = targetHeight * aspect
            val end = Rect(Offset((width - targetWidth) / 2, (height - targetHeight) / 2), Size(targetWidth, targetHeight))
            val image = remember(bitmap) { bitmap.asImageBitmap() }
            Canvas(Modifier.fillMaxSize()) {
                val t = progress.value
                val alpha = fade.value
                drawRect(Color.Black.copy(alpha = (t * 1.4f).coerceAtMost(1f) * alpha))
                val rect = Rect(lerp(start.left, end.left, t), lerp(start.top, end.top, t),
                    lerp(start.right, end.right, t), lerp(start.bottom, end.bottom, t))
                val radius = lerp(8f.dp2px(density), 0f, t)
                val clip = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(rect, CornerRadius(radius))) }
                clipPath(clip) {
                    // 封面原本是裁切显示的，按 Crop 方式铺满当前矩形。
                    val scale = maxOf(rect.width / bitmap.width, rect.height / bitmap.height)
                    val drawWidth = bitmap.width * scale
                    val drawHeight = bitmap.height * scale
                    drawImage(image, srcOffset = IntOffset.Zero, srcSize = IntSize(bitmap.width, bitmap.height),
                        dstOffset = IntOffset((rect.center.x - drawWidth / 2).toInt(), (rect.center.y - drawHeight / 2).toInt()),
                        dstSize = IntSize(drawWidth.toInt(), drawHeight.toInt()), alpha = alpha)
                }
            }
        }
    }
}

private fun Float.dp2px(density: Float) = this * density
