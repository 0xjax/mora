package app.mora.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import app.mora.ui.theme.LocalDarkTheme
import com.kyant.backdrop.Backdrop
import com.kyant.backdrop.backdrops.LayerBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import com.kyant.backdrop.drawBackdrop
import com.kyant.backdrop.effects.blur
import com.kyant.backdrop.effects.lens
import com.kyant.backdrop.effects.vibrancy

@Composable
internal fun rememberLiquidBackdrop(): LayerBackdrop {
    val background = MaterialTheme.colorScheme.background
    return rememberLayerBackdrop {
        drawRect(background)
        drawContent()
    }
}

internal data class LiquidGlassStyle(
    val shape: RoundedCornerShape,
    val tint: Color,
    val topRim: Color,
    val bottomRim: Color,
)

@Composable
internal fun rememberLiquidGlassStyle(
    shape: RoundedCornerShape,
    tint: Color? = null,
): LiquidGlassStyle {
    val dark = LocalDarkTheme.current
    val resolvedTint = tint ?: MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (dark) 0.40f else 0.48f)
    val topRim = if (dark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.72f)
    val bottomRim = if (dark) Color.White.copy(alpha = 0.04f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.34f)
    return remember(resolvedTint, shape, topRim, bottomRim) {
        LiquidGlassStyle(shape, resolvedTint, topRim, bottomRim)
    }
}

internal fun Modifier.liquidGlass(
    backdrop: Backdrop,
    style: LiquidGlassStyle,
): Modifier = drawBackdrop(
    backdrop = backdrop,
    shape = { style.shape },
    effects = {
        vibrancy()
        blur(10.dp.toPx())
        lens(14.dp.toPx(), 22.dp.toPx(), chromaticAberration = true)
    },
    onDrawSurface = { drawRect(style.tint) },
).border(
    width = 0.75.dp,
    brush = Brush.verticalGradient(listOf(style.topRim, style.bottomRim)),
    shape = style.shape,
)
