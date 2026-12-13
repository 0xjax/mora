package app.mora

import android.app.Activity
import android.os.Build
import android.view.WindowManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.mora.core.model.DictSuggestion
import app.mora.ui.components.GroupDivider
import java.util.function.Consumer
import kotlin.math.roundToInt

/**
 * 关闭系统默认的透明窗口切换动画，改由 Compose 内部弹簧动效接管，避免双层过渡闪屏。
 */
internal fun Activity.disableOverlayTransitions() {
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(Activity.OVERRIDE_TRANSITION_CLOSE, 0, 0)
    } else {
        @Suppress("DEPRECATION")
        overridePendingTransition(0, 0)
    }
}

/**
 * Android 12+ 透明窗口背后高斯模糊控制器：
 *   - 设备与系统支持跨窗口模糊时自动启用轻度壁纸/底层界面模糊；
 *   - 省电模式、减少透明度或低版本系统上自动回退，并通过 [isBlurActive] 通知 Compose 加深暗幕以保证可读性。
 */
internal class OverlayBlurController(
    private val activity: Activity,
    private val radiusDp: Float = 20f,
) {
    private val _isBlurActive = mutableStateOf(false)
    val isBlurActive: State<Boolean> = _isBlurActive

    private var blurListener: Consumer<Boolean>? = null

    fun attach() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching {
            val wm = activity.windowManager
            val listener = Consumer<Boolean> { enabled -> applyBlur(enabled) }
            blurListener = listener
            wm.addCrossWindowBlurEnabledListener(activity.mainExecutor, listener)
            applyBlur(wm.isCrossWindowBlurEnabled)
        }
    }

    fun clear() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        runCatching { applyBlur(false) }
    }

    fun detach() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val listener = blurListener ?: return
        blurListener = null
        runCatching {
            activity.windowManager.removeCrossWindowBlurEnabledListener(listener)
        }
    }

    private fun applyBlur(enabled: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val window = activity.window ?: return
        val lp = window.attributes
        if (enabled) {
            val radiusPx = (radiusDp * activity.resources.displayMetrics.density).roundToInt().coerceAtLeast(1)
            window.addFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            lp.blurBehindRadius = radiusPx
            window.attributes = lp
            _isBlurActive.value = true
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_BLUR_BEHIND)
            lp.blurBehindRadius = 0
            window.attributes = lp
            _isBlurActive.value = false
        }
    }
}

/**
 * 悬浮窗共用的实时联想列表卡片：
 *   - [reverseOrder] 为 true 时最佳命中紧贴下方搜索框（置底单手零位移）；
 *   - [reverseOrder] 为 false 时自上而下展开（置顶 Spotlight 零位移）。
 */
@Composable
internal fun OverlaySuggestionPanel(
    query: String,
    suggestions: List<DictSuggestion>,
    reverseOrder: Boolean,
    onPick: (String) -> Unit,
    modifier: Modifier = Modifier,
    maxHeight: Dp = 264.dp,
) {
    val cleanQuery = query.trim()
    val highlightColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.onSurface

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxHeight),
    ) {
        LazyColumn(
            reverseLayout = reverseOrder,
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            itemsIndexed(
                items = suggestions,
                key = { _, item -> item.word },
                contentType = { _, _ -> "overlay-suggestion" },
            ) { idx, item ->
                Column {
                    if (idx > 0 && !reverseOrder) GroupDivider(start = 16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(item.word) }
                            .padding(horizontal = 16.dp, vertical = 11.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val wordText = remember(item.word, cleanQuery, highlightColor, baseColor) {
                            buildPrefixHighlight(item.word, cleanQuery, highlightColor, baseColor)
                        }
                        Text(
                            text = wordText,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (item.brief.isNotBlank()) {
                            Text(
                                text = item.brief,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (idx > 0 && reverseOrder) GroupDivider(start = 16.dp)
                }
            }
        }
    }
}

private fun buildPrefixHighlight(
    word: String,
    prefix: String,
    highlightColor: Color,
    baseColor: Color,
) = buildAnnotatedString {
    if (prefix.isNotEmpty() && word.startsWith(prefix, ignoreCase = true)) {
        withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)) {
            append(word.substring(0, prefix.length))
        }
        withStyle(SpanStyle(color = baseColor)) {
            append(word.substring(prefix.length))
        }
    } else {
        withStyle(SpanStyle(color = baseColor)) {
            append(word)
        }
    }
}
