package app.mora.ui.adaptive

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

enum class MoraWidthClass {
    COMPACT,
    MEDIUM,
    EXPANDED,
}

enum class MoraHeightClass {
    COMPACT,
    REGULAR,
}

enum class MoraSection {
    LOOKUP,
    WORDBOOK,
}

@Immutable
data class MoraWindowLayout(
    val widthDp: Dp,
    val heightDp: Dp,
    val widthClass: MoraWidthClass,
    val heightClass: MoraHeightClass,
) {
    val isTwoPane: Boolean
        get() = widthClass != MoraWidthClass.COMPACT

    val showNavigationRail: Boolean
        get() = widthClass == MoraWidthClass.EXPANDED && heightClass == MoraHeightClass.REGULAR

    val showInlineSettingsPane: Boolean
        get() = widthDp >= 1160.dp && heightClass == MoraHeightClass.REGULAR

    val listPaneWidth: Dp
        get() = when {
            widthDp >= 1200.dp -> 364.dp
            widthDp >= 960.dp -> 336.dp
            widthDp >= 840.dp && showNavigationRail -> 304.dp
            widthDp >= 840.dp -> 320.dp
            else -> (widthDp * 0.40f).coerceIn(264.dp, 320.dp)
        }
}

/**
 * 基于当前容器像素尺寸与屏幕密度响应式计算窗口尺寸类，支持折叠屏展开/合盖与多窗口实时切换。
 */
@Composable
fun rememberMoraWindowLayout(): MoraWindowLayout {
    val density = LocalDensity.current
    val containerSize = LocalWindowInfo.current.containerSize
    val widthDp = with(density) { containerSize.width.toDp() }
    val heightDp = with(density) { containerSize.height.toDp() }
    return remember(widthDp, heightDp) {
        val widthClass = when {
            widthDp < 600.dp -> MoraWidthClass.COMPACT
            widthDp < 840.dp -> MoraWidthClass.MEDIUM
            else -> MoraWidthClass.EXPANDED
        }
        val heightClass = if (heightDp < 480.dp) {
            MoraHeightClass.COMPACT
        } else {
            MoraHeightClass.REGULAR
        }
        MoraWindowLayout(
            widthDp = widthDp,
            heightDp = heightDp,
            widthClass = widthClass,
            heightClass = heightClass,
        )
    }
}
