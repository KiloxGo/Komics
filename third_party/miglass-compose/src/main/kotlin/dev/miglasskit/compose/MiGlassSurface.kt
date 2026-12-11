package dev.miglasskit.compose

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import dev.miglasskit.MiGlassMaterial
import dev.miglasskit.MiGlassView

/**
 * Places the native Android material layer below Compose content in the same window.
 * Size the surface with [modifier] or its foreground [content].
 */
@Composable
fun MiGlassSurface(
    modifier: Modifier = Modifier,
    material: MiGlassMaterial? = MiGlassMaterial.Soft,
    cornerRadius: Dp = 24.dp,
    fallbackColor: Color = Color(0xFF20242C),
    onStatusChanged: ((MiGlassView.Status) -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit = {},
) {
    val currentListener by rememberUpdatedState(onStatusChanged)
    Box(modifier) {
        AndroidView(
            modifier = Modifier.matchParentSize(),
            factory = { context ->
                MiGlassView(context).apply {
                    this.onStatusChanged = { currentListener?.invoke(it) }
                }
            },
            onRelease = { it.onStatusChanged = null },
            update = { view ->
                view.cornerRadiusDp = cornerRadius.value
                view.fallbackColor = fallbackColor.toArgb()
                view.material = material
            },
        )
        content()
    }
}
