@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.mora.ui.lookup

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.R
import app.mora.core.model.DictSuggestion
import app.mora.core.search.WordNormalizer
import app.mora.data.store.HistoryItem
import app.mora.data.store.SearchBarPlacement
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.components.elasticPress
import app.mora.ui.components.liquidGlass
import app.mora.ui.components.rememberLiquidBackdrop
import app.mora.ui.components.rememberLiquidGlassStyle
import app.mora.ui.entry.DictEntryContent
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlinx.coroutines.delay
import java.text.NumberFormat
import java.util.Locale

@Composable
fun LookupScreen(
    viewModel: LookupViewModel,
    onOpenWordbook: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val meta by viewModel.dictMeta.collectAsStateWithLifecycle()
    val isFull by viewModel.isFullEdition.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val playingAccent by viewModel.playingAccent.collectAsStateWithLifecycle()

    val backdrop = rememberLiquidBackdrop()
    val glassPillStyle = rememberLiquidGlassStyle(CircleShape)
    val glassSearchStyle = rememberLiquidGlassStyle(RoundedCornerShape(28.dp))
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current

    val currentWord = ui.result?.entries?.firstOrNull()?.word
    val savedEntry = remember(savedWords, currentWord) {
        currentWord?.let { w ->
            val norm = WordNormalizer.normalizeKey(w)
            savedWords.firstOrNull { it.norm == norm }
        }
    }

    // 页内词栈回退：逐层退回上一个连查单词，再退回空态首页
    BackHandler(enabled = ui.result != null || ui.suggestions.isNotEmpty()) {
        if (ui.suggestions.isNotEmpty()) {
            viewModel.clearQuery()
        } else {
            viewModel.popWordStack()
        }
    }

    // 轻提示自动淡出
    LaunchedEffect(ui.statusNotice) {
        if (ui.statusNotice != null) {
            delay(2200L)
            viewModel.setNotice(null)
        }
    }

    val submitAndHideKeyboard: (String) -> Unit = { word ->
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.submitQuery(word, pushStack = true)
    }

    val isBottomBar = settings.searchBarPlacement == SearchBarPlacement.BOTTOM

    Box(modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        // 1. 内容主体：作为 Backdrop 采样源，滚动时穿过液态玻璃底/顶栏下方
        Box(
            modifier = Modifier
                .fillMaxSize()
                .layerBackdrop(backdrop),
        ) {
            val topPadding = if (isBottomBar) 80.dp else 148.dp
            val bottomPadding = if (isBottomBar) 104.dp else 28.dp

            when {
                ui.result == null -> {
                    IdleLookupContent(
                        history = history,
                        dictLabel = meta?.let {
                            val fmt = NumberFormat.getIntegerInstance(Locale.US)
                            val tag = if (isFull) "完整版" else "核心版"
                            "${it.title} · $tag ${fmt.format(it.entryCount)} 词"
                        },
                        onSelectWord = submitAndHideKeyboard,
                        onRandom = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                            viewModel.lookupRandom()
                        },
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                    )
                }

                ui.result!!.entries.isEmpty() -> {
                    MissedLookupContent(
                        query = ui.result!!.query,
                        suggestions = ui.result!!.suggestions,
                        onSelectWord = submitAndHideKeyboard,
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                    )
                }

                else -> {
                    val scrollState = rememberScrollState()
                    LaunchedEffect(currentWord) {
                        scrollState.scrollTo(0)
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(scrollState)
                            .windowInsetsPadding(WindowInsets.statusBars)
                            .windowInsetsPadding(WindowInsets.navigationBars)
                            .padding(horizontal = 16.dp)
                            .padding(top = topPadding, bottom = bottomPadding),
                    ) {
                        DictEntryContent(
                            result = ui.result!!,
                            settings = settings,
                            isSaved = savedEntry != null,
                            note = savedEntry?.note.orEmpty(),
                            playingAccent = playingAccent,
                            onPronounce = viewModel::pronounce,
                            onToggleSave = viewModel::toggleFavorite,
                            onJumpWord = { next -> viewModel.submitQuery(next, pushStack = true) },
                            onSaveNote = viewModel::saveNote,
                        )
                    }
                }
            }
        }

        // 2. 顶部极简渐隐底衬 + 顶栏（品牌字标/返回 + 词本/偏好玻璃胶囊）
        val bg = MaterialTheme.colorScheme.background
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(
                    Brush.verticalGradient(
                        0f to bg.copy(alpha = 0.92f),
                        0.72f to bg.copy(alpha = 0.72f),
                        1f to bg.copy(alpha = 0f),
                    ),
                )
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 16.dp, vertical = 10.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (ui.result != null) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0f),
                            modifier = Modifier
                                .size(44.dp)
                                .elasticPress()
                                .liquidGlass(backdrop, glassPillStyle)
                                .clip(CircleShape)
                                .clickable { viewModel.popWordStack() },
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                    contentDescription = "返回",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(22.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }

                    // 右侧双按钮悬浮液态玻璃岛（词本 + 偏好）
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .elasticPress(swellScale = 1.03f)
                            .liquidGlass(backdrop, glassPillStyle)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(onClick = onOpenWordbook, modifier = Modifier.size(44.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.BookmarkBorder,
                                contentDescription = "词本与历史",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(onClick = onOpenSettings, modifier = Modifier.size(44.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Tune,
                                contentDescription = "偏好与词库",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }

                if (!isBottomBar) {
                    FloatingSearchField(
                        query = ui.query,
                        onQueryChange = viewModel::onQueryChange,
                        onSubmit = { submitAndHideKeyboard(ui.query) },
                        onClear = viewModel::clearQuery,
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(backdrop, glassSearchStyle),
                    )
                    if (ui.suggestions.isNotEmpty()) {
                        SuggestionCard(
                            suggestions = ui.suggestions,
                            onPick = submitAndHideKeyboard,
                        )
                    }
                }
            }
        }

        // 3. 底部悬浮液态玻璃搜索岛（默认拇指友好位，自动避让输入法与系统手势栏）
        if (isBottomBar) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                AnimatedVisibility(
                    visible = ui.suggestions.isNotEmpty(),
                    enter = fadeIn() + slideInVertically { it / 4 },
                    exit = fadeOut() + slideOutVertically { it / 4 },
                ) {
                    SuggestionCard(
                        suggestions = ui.suggestions,
                        onPick = submitAndHideKeyboard,
                    )
                }

                FloatingSearchField(
                    query = ui.query,
                    onQueryChange = viewModel::onQueryChange,
                    onSubmit = { submitAndHideKeyboard(ui.query) },
                    onClear = viewModel::clearQuery,
                    modifier = Modifier
                        .fillMaxWidth()
                        .liquidGlass(backdrop, glassSearchStyle),
                )
            }
        }

        // 4. 状态轻提示气泡
        AnimatedVisibility(
            visible = ui.statusNotice != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 68.dp),
        ) {
            ui.statusNotice?.let { msg ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.inverseSurface,
                ) {
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.inverseOnSurface,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun FloatingSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(54.dp)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(21.dp),
        )
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_placeholder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                )
            }
            BasicTextField(
                value = query,
                onValueChange = onQueryChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        if (query.isNotEmpty()) {
            IconButton(onClick = onClear, modifier = Modifier.size(36.dp)) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "清除输入",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp),
                )
            }
        }
    }
}

@Composable
private fun SuggestionCard(
    suggestions: List<DictSuggestion>,
    onPick: (String) -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 276.dp),
    ) {
        LazyColumn(contentPadding = PaddingValues(vertical = 6.dp)) {
            itemsIndexed(suggestions, key = { _, item -> item.word }) { idx, item ->
                if (idx > 0) GroupDivider(start = 16.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onPick(item.word) }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = item.word,
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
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
            }
        }
    }
}

@Composable
private fun IdleLookupContent(
    history: List<HistoryItem>,
    dictLabel: String?,
    onSelectWord: (String) -> Unit,
    onRandom: () -> Unit,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "header-meta") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = dictLabel ?: "正在准备离线词库…",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onRandom),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Casino,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = stringResource(R.string.action_random_word),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
        }

        if (history.isEmpty()) {
            item(key = "idle-empty") {
                Spacer(Modifier.height(48.dp))
                EmptyHint(
                    icon = Icons.Outlined.Search,
                    title = "输入任意单词或短语",
                    subtitle = "离线亚毫秒检索，零等待直出释义与词频；在任意应用选中文字也可点「Mora 查词」悬浮瞬查。",
                    actionLabel = stringResource(R.string.action_random_word),
                    onAction = onRandom,
                )
            }
        } else {
            item(key = "recent-title") {
                EditorialSectionHeader(title = "最近查询")
            }
            item(key = "recent-list") {
                GroupSurface {
                    history.take(15).forEachIndexed { idx, item ->
                        if (idx > 0) GroupDivider(start = 48.dp)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectWord(item.word) }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                modifier = Modifier.size(18.dp),
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = item.word,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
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
                                    )
                                }
                            }
                            if (item.count > 1) {
                                Text(
                                    text = "×${item.count}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MissedLookupContent(
    query: String,
    suggestions: List<DictSuggestion>,
    onSelectWord: (String) -> Unit,
    topPadding: androidx.compose.ui.unit.Dp,
    bottomPadding: androidx.compose.ui.unit.Dp,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(WindowInsets.navigationBars),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            EmptyHint(
                icon = Icons.Outlined.SearchOff,
                title = "未收录 “$query”",
                subtitle = if (suggestions.isNotEmpty()) {
                    "可以看看下面相近拼写的词条"
                } else {
                    "如为冷门专业词，可在「偏好与词库」中导入完整 437 万词库"
                },
            )
        }
        if (suggestions.isNotEmpty()) {
            item {
                EditorialSectionHeader(title = "相近词条")
            }
            items(suggestions, key = { it.word }) { item ->
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.large)
                        .clickable { onSelectWord(item.word) },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = item.word,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (item.brief.isNotBlank()) {
                            Text(
                                text = item.brief,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}
