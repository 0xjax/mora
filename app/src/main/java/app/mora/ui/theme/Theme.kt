package app.mora.ui.theme

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialExpressiveTheme
import androidx.compose.material3.MotionScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.graphics.drawable.toDrawable
import androidx.core.view.WindowCompat
import app.mora.data.store.ColorSource

val LocalDarkTheme = staticCompositionLocalOf { false }

internal fun resolveColorScheme(
    context: Context,
    darkTheme: Boolean,
    colorSource: ColorSource,
): ColorScheme {
    if (colorSource == ColorSource.WALLPAPER && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        return if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
    }
    return colorSource.staticColorScheme(darkTheme)
}

fun themeBackgroundColor(
    context: Context,
    darkTheme: Boolean,
    colorSource: ColorSource,
    pureBlack: Boolean = false,
): Color {
    val resolved = resolveColorScheme(context, darkTheme, colorSource)
    return if (darkTheme && pureBlack) resolved.withPureBlack().background else resolved.background
}

@Composable
fun MoraTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    colorSource: ColorSource = ColorSource.TEAL,
    pureBlack: Boolean = false,
    syncWindowBackground: Boolean = true,
    content: @Composable () -> Unit,
) {
    val context = LocalContext.current
    val resolved = resolveColorScheme(context, darkTheme, colorSource)
    val colorScheme = if (darkTheme && pureBlack) resolved.withPureBlack() else resolved

    SystemBarAppearance(darkTheme)
    if (syncWindowBackground) {
        WindowBackground(colorScheme.background)
    }

    CompositionLocalProvider(LocalDarkTheme provides darkTheme) {
        MaterialExpressiveTheme(
            colorScheme = colorScheme,
            motionScheme = MotionScheme.expressive(),
            typography = MoraTypography,
            content = content,
        )
    }
}

@Composable
private fun WindowBackground(color: Color) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.findActivity()?.window ?: return
    SideEffect { window.setBackgroundDrawable(color.toArgb().toDrawable()) }
}

@Composable
private fun SystemBarAppearance(darkTheme: Boolean) {
    val view = LocalView.current
    if (view.isInEditMode) return
    val window = view.context.findActivity()?.window ?: return
    SideEffect {
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
