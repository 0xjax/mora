@file:OptIn(
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ButtonGroupDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.R
import app.mora.core.eudic.EudicCategory
import app.mora.data.LocalAppDependencies
import app.mora.data.store.ColorSource
import app.mora.data.store.PronAccent
import app.mora.data.store.RandomWordRange
import app.mora.data.store.SearchBarPlacement
import app.mora.data.store.ThemeMode
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.components.MoraBottomSheet
import app.mora.ui.theme.LocalDarkTheme
import app.mora.ui.theme.staticColorScheme
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

@Composable
fun SettingsSheet(
    onDismiss: () -> Unit,
) {
    val deps = LocalAppDependencies.current
    val context = LocalContext.current
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val meta by deps.dictionaryEngine.meta.collectAsStateWithLifecycle()
    val isFull by deps.dictionaryEngine.isFullEdition.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }

    // 轻量查密文存在性，杜绝打开设置抽屉首帧在主线程同步触发 Keystore 解密
    var hasToken by remember { mutableStateOf(deps.tokenStore.hasStoredToken()) }
    var showTokenDialog by remember { mutableStateOf(false) }
    var categories by remember { mutableStateOf<List<EudicCategory>>(emptyList()) }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var audioCacheStats by remember { mutableStateOf<Pair<Int, Long>?>(null) }

    LaunchedEffect(Unit) {
        audioCacheStats = deps.pronunciationPlayer.cacheStats()
    }

    val importPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            busy = true
            statusMessage = "正在导入并校验完整词库…"
            val res = runCatching {
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    deps.dictionaryEngine.importFullDatabase(stream).getOrThrow()
                } ?: error("无法读取所选文件")
            }
            res.onSuccess { imported ->
                statusMessage = "已切换至完整词库（${numFmt.format(imported.entryCount)} 词）"
            }.onFailure { err ->
                statusMessage = "导入失败：${err.message}"
            }
            busy = false
        }
    }

    MoraBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(
                text = stringResource(R.string.tune_title),
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            statusMessage?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    )
                }
            }

            // 1. 词条展示开关（对应 TLD config.ini）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("词条显示模块")
                GroupSurface {
                    ToggleRow("考纲标签与柯林斯星级", settings.showExams) { v ->
                        deps.settingsStore.update { it.copy(showExams = v) }
                    }
                    GroupDivider()
                    ToggleRow("常用释义占比", settings.showSenseRatio) { v ->
                        deps.settingsStore.update { it.copy(showSenseRatio = v) }
                    }
                    GroupDivider()
                    ToggleRow("COCA 五维语料词频", settings.showCoca) { v ->
                        deps.settingsStore.update { it.copy(showCoca = v) }
                    }
                    GroupDivider()
                    ToggleRow("短语词频（EPFD）", settings.showEpfd) { v ->
                        deps.settingsStore.update { it.copy(showEpfd = v) }
                    }
                    GroupDivider()
                    ToggleRow("网络释义", settings.showWebDefs) { v ->
                        deps.settingsStore.update { it.copy(showWebDefs = v) }
                    }
                    GroupDivider()
                    ToggleRow("词条底部显示检索耗时", settings.showLookupMetrics) { v ->
                        deps.settingsStore.update { it.copy(showLookupMetrics = v) }
                    }
                }
            }

            // 2. 发音与搜索布局（采用 M3E Connected ToggleButton 组）
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("发音与操作")
                ConnectedSingleChoiceRow(
                    options = listOf(PronAccent.US to "美音优先", PronAccent.UK to "英音优先"),
                    selected = settings.primaryAccent,
                    onSelect = { accent -> deps.settingsStore.update { it.copy(primaryAccent = accent) } },
                )
                ConnectedSingleChoiceRow(
                    options = listOf(
                        SearchBarPlacement.BOTTOM to "搜索框置底（单手）",
                        SearchBarPlacement.TOP to "搜索框置顶",
                    ),
                    selected = settings.searchBarPlacement,
                    onSelect = { pos -> deps.settingsStore.update { it.copy(searchBarPlacement = pos) } },
                )
                GroupSurface {
                    ToggleRow("查词后自动发音", settings.autoPronounce) { v ->
                        deps.settingsStore.update { it.copy(autoPronounce = v) }
                    }
                    GroupDivider()
                    ToggleRow("启动时自动聚焦搜索框", settings.autoFocusSearch) { v ->
                        deps.settingsStore.update { it.copy(autoFocusSearch = v) }
                    }
                    GroupDivider()
                    ToggleRow("新剪贴板词条浮现直查胶囊", settings.clipboardQuickLookup) { v ->
                        deps.settingsStore.update { it.copy(clipboardQuickLookup = v) }
                    }
                    GroupDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "离线发音缓存",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            val stats = audioCacheStats
                            val subtitle = if (stats == null) {
                                "统计中…"
                            } else {
                                val mb = stats.second / (1024.0 * 1024.0)
                                "已缓存 ${stats.first} 条 · ${String.format(Locale.US, "%.2f MB", mb)}"
                            }
                            Text(
                                text = subtitle,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        TextButton(
                            enabled = !busy && (audioCacheStats?.first ?: 0) > 0,
                            onClick = {
                                scope.launch {
                                    busy = true
                                    deps.pronunciationPlayer.clearCache()
                                    audioCacheStats = deps.pronunciationPlayer.cacheStats()
                                    statusMessage = "已清理离线发音缓存"
                                    busy = false
                                }
                            },
                        ) {
                            Text("清理")
                        }
                    }
                }
            }

            // 3. 随机词范围
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("随机词范围")
                Column(verticalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween)) {
                    ConnectedSingleChoiceRow(
                        options = listOf(
                            RandomWordRange.HIGH_FREQUENCY to "前 2 千",
                            RandomWordRange.COMMON to "前 5 千",
                        ),
                        selected = settings.randomWordRange,
                        onSelect = { range -> deps.settingsStore.update { it.copy(randomWordRange = range) } },
                    )
                    ConnectedSingleChoiceRow(
                        options = listOf(
                            RandomWordRange.EXTENDED to "前 1.2 万",
                            RandomWordRange.ALL to "全部词条",
                        ),
                        selected = settings.randomWordRange,
                        onSelect = { range -> deps.settingsStore.update { it.copy(randomWordRange = range) } },
                    )
                }
            }

            // 4. 欧路官方 OpenAPI 同步
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("欧路官方 OpenAPI 同步")
                GroupSurface {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text(
                            text = if (hasToken) {
                                "已加密保存 Token · 目标词本：${settings.eudicCategoryName}"
                            } else {
                                "未配置。可在 my.eudic.net 开放平台获取个人 Token，用于同步收藏生词与笔记。"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                onClick = { showTokenDialog = true },
                                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                            ) {
                                Text(if (hasToken) "更换 Token" else "填入 Token")
                            }
                            if (hasToken) {
                                TextButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            val tk = deps.tokenStore.loadToken().orEmpty()
                                            deps.eudicClient.listCategories(tk)
                                                .onSuccess { list ->
                                                    categories = list
                                                    statusMessage = "验证成功，读取到 ${list.size} 个欧路生词本"
                                                }
                                                .onFailure { err ->
                                                    statusMessage = err.message ?: "连接失败"
                                                }
                                            busy = false
                                        }
                                    },
                                ) { Text("拉取词本") }

                                TextButton(
                                    onClick = {
                                        deps.tokenStore.clear()
                                        hasToken = false
                                        categories = emptyList()
                                        statusMessage = "已清除欧路 Token"
                                    },
                                ) { Text("清除", color = MaterialTheme.colorScheme.error) }
                            }
                        }

                        if (categories.isNotEmpty()) {
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                categories.forEach { cat ->
                                    SelectableChip(
                                        label = cat.name,
                                        selected = settings.eudicCategoryId == cat.id,
                                        onClick = {
                                            deps.settingsStore.update {
                                                it.copy(eudicCategoryId = cat.id, eudicCategoryName = cat.name)
                                            }
                                        },
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 5. 离线词库包管理
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("本地词库")
                GroupSurface {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        val sizeMb = (meta?.fileSizeBytes ?: 0L) / (1024.0 * 1024.0)
                        Text(
                            text = if (meta != null) {
                                val editionText = if (isFull) "完整版" else "内置核心版"
                                "${meta!!.title}（$editionText）· ${numFmt.format(meta!!.entryCount)} 词 · ${
                                    String.format(Locale.US, "%.1f MB", sizeMb)
                                }"
                            } else {
                                "尚未装载词库，请编译内置核心库或导入 tld-full.db"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            FilledTonalButton(
                                enabled = !busy,
                                onClick = { importPicker.launch(arrayOf("application/octet-stream", "*/*")) },
                                shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                            ) { Text("导入完整词库 (.db)") }
                            if (isFull) {
                                TextButton(
                                    enabled = !busy,
                                    onClick = {
                                        scope.launch {
                                            busy = true
                                            deps.dictionaryEngine.removeFullDatabase()
                                            statusMessage = "已切回内置核心词库"
                                            busy = false
                                        }
                                    },
                                ) { Text("切回核心库") }
                            }
                        }
                    }
                }
            }

            // 6. 外观主题
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                EditorialSectionHeader("外观与主题色")
                ConnectedSingleChoiceRow(
                    options = listOf(
                        ThemeMode.SYSTEM to "跟随系统",
                        ThemeMode.LIGHT to "浅色",
                        ThemeMode.DARK to "深色",
                    ),
                    selected = settings.themeMode,
                    onSelect = { mode -> deps.settingsStore.update { it.copy(themeMode = mode) } },
                )
                val dark = LocalDarkTheme.current
                val colorOptions = remember {
                    buildList {
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(ColorSource.WALLPAPER to "壁纸取色")
                        add(ColorSource.TEAL to "青绿")
                        add(ColorSource.BLUE to "蔚蓝")
                        add(ColorSource.BRAND to "玫瑰")
                        add(ColorSource.VIOLET to "暮紫")
                        add(ColorSource.AMBER to "琥珀")
                    }
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    colorOptions.forEach { (src, label) ->
                        val swatchColor = if (src == ColorSource.WALLPAPER) null else src.staticColorScheme(dark).primary
                        SelectableChip(
                            label = label,
                            selected = settings.colorSource == src,
                            swatchColor = swatchColor,
                            isDynamic = src == ColorSource.WALLPAPER,
                            onClick = { deps.settingsStore.update { it.copy(colorSource = src) } },
                        )
                    }
                }
                GroupSurface {
                    ToggleRow("深色下使用 OLED 纯黑背景", settings.pureBlack) { v ->
                        deps.settingsStore.update { it.copy(pureBlack = v) }
                    }
                }
            }

            Spacer(Modifier.height(6.dp))
        }
    }

    if (showTokenDialog) {
        EudicTokenDialog(
            onDismiss = { showTokenDialog = false },
            onSave = { token ->
                deps.tokenStore.saveToken(token)
                hasToken = deps.tokenStore.hasStoredToken()
                showTokenDialog = false
                statusMessage = if (hasToken) "Token 已通过 Keystore 加密保存" else "已清空 Token"
            },
        )
    }
}

@Composable
private fun <T> ConnectedSingleChoiceRow(
    options: List<Pair<T, String>>,
    selected: T,
    onSelect: (T) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(ButtonGroupDefaults.ConnectedSpaceBetween),
    ) {
        options.forEachIndexed { idx, (value, label) ->
            val checked = value == selected
            val shapes = when (idx) {
                0 -> ButtonGroupDefaults.connectedLeadingButtonShapes()
                options.lastIndex -> ButtonGroupDefaults.connectedTrailingButtonShapes()
                else -> ButtonGroupDefaults.connectedMiddleButtonShapes()
            }
            FilledTonalToggleButton(
                checked = checked,
                onCheckedChange = { if (it) onSelect(value) },
                shapes = shapes,
                modifier = Modifier
                    .weight(1f)
                    .semantics { role = Role.RadioButton },
            ) {
                Text(
                    text = label,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f),
        )
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun SelectableChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    swatchColor: Color? = null,
    isDynamic: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.secondaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp),
        ) {
            if (swatchColor != null) {
                Box(
                    modifier = Modifier
                        .size(14.dp)
                        .clip(CircleShape)
                        .background(swatchColor)
                        .border(
                            width = 1.dp,
                            color = MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                            shape = CircleShape,
                        ),
                )
            } else if (isDynamic) {
                Icon(
                    imageVector = Icons.Outlined.Palette,
                    contentDescription = null,
                    tint = if (selected) {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) {
                    MaterialTheme.colorScheme.onSecondaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                },
            )
        }
    }
}

@Composable
private fun EudicTokenDialog(
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var input by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("配置欧路 OpenAPI Token") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = "登录 my.eudic.net → 开放平台获取 Authorization Token（以 NIS 开头）。Token 仅存本机 Android Keystore，不上传任何第三方。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it },
                    placeholder = { Text("NIS ...") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(input) }, enabled = input.isNotBlank()) {
                Text("保存")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
