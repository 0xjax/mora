@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.lookup

import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPasteSearch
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
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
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
import app.mora.ui.entry.EntryNoteEditorHost
import app.mora.ui.entry.dictEntryLazyItems
import app.mora.ui.entry.rememberEntryViewState
import com.kyant.backdrop.backdrops.layerBackdrop
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

@Composable
fun LookupScreen(
    viewModel: LookupViewModel,
    focusTriggerSeq: Long = 0L,
    clipboardCandidate: String? = null,
    onDismissClipboardCandidate: () -> Unit = {},
    onOpenWordbook: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val historyLoaded by viewModel.historyLoaded.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pronState by viewModel.pronunciationState.collectAsStateWithLifecycle()

    val backdrop = rememberLiquidBackdrop()
    val glassPillStyle = rememberLiquidGlassStyle(CircleShape)
    val glassSearchStyle = rememberLiquidGlassStyle(RoundedCornerShape(28.dp))
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val searchFocusRequester = remember { FocusRequester() }

    var searchFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(ui.query)) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    // 外部操作（点历史/随机/返回词栈/清空）更新 query 时同步输入框光标到末尾
    if (textFieldValue.text != ui.query) {
        textFieldValue = TextFieldValue(text = ui.query, selection = TextRange(ui.query.length))
    }

    val savedNorms = remember(savedWords) {
        savedWords.mapTo(HashSet(savedWords.size * 2)) { it.norm }
    }
    val currentWord = ui.result?.entries?.firstOrNull()?.word
    val savedEntry = remember(savedWords, currentWord) {
        currentWord?.let { w ->
            val norm = WordNormalizer.normalizeKey(w)
            savedWords.firstOrNull { it.norm == norm }
        }
    }

    val showSuggestions = searchFocused && ui.suggestions.isNotEmpty()
    val visibleClipboardWord = clipboardCandidate?.takeIf {
        !showSuggestions && !it.equals(currentWord, ignoreCase = true)
    }

    // 桌面搜索框组件 / 快捷方式触发的自动聚焦（带全选旧词）
    LaunchedEffect(focusTriggerSeq) {
        if (focusTriggerSeq > 0L) {
            if (textFieldValue.text.isNotEmpty()) {
                textFieldValue = textFieldValue.copy(selection = TextRange(0, textFieldValue.text.length))
            }
            searchFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    // 若用户开启「启动自动聚焦搜索框」，首次进入空态首页时自动拉起键盘
    LaunchedEffect(Unit) {
        if (settings.autoFocusSearch && ui.result == null && ui.query.isEmpty()) {
            searchFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    // 页内词栈系统预测返回：侧滑跟手微缩放，松手逐层退回上一个连查词或空态首页
    PredictiveBackHandler(enabled = ui.result != null || showSuggestions) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = event.progress
            }
            backProgress = 0f
            if (showSuggestions) {
                focusManager.clearFocus()
                keyboard?.hide()
                viewModel.dismissSuggestions()
            } else {
                viewModel.popWordStack()
            }
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    // 轻提示自动淡出
    LaunchedEffect(ui.statusNotice) {
        if (ui.statusNotice != null) {
            delay(2200L)
            viewModel.setNotice(null)
        }
    }

    val dismissInputAndSuggestions = remember(focusManager, keyboard, viewModel) {
        {
            focusManager.clearFocus()
            keyboard?.hide()
            viewModel.dismissSuggestions()
        }
    }

    val submitAndHideKeyboard: (String) -> Unit = { word ->
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.submitQuery(word, pushStack = true)
    }

    val clearAndFocusSearch: () -> Unit = {
        viewModel.clearQuery()
        textFieldValue = TextFieldValue("")
        searchFocusRequester.requestFocus()
        keyboard?.show()
    }

    val clearAllToHome: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.clearResult()
    }

    // 滑动正文或首页列表时自动收起键盘与联想浮层
    val dismissOnScrollConnection = remember(dismissInputAndSuggestions) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                if (source == NestedScrollSource.UserInput && searchFocused && available.y != 0f) {
                    dismissInputAndSuggestions()
                }
                return Offset.Zero
            }
        }
    }

    val isBottomBar = settings.searchBarPlacement == SearchBarPlacement.BOTTOM

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        // 1. 内容主体：作为 Backdrop 采样源，滚动时穿过液态玻璃底/顶栏下方
        Box(
            modifier = Modifier
                .fillMaxSize()
                .nestedScroll(dismissOnScrollConnection)
                .graphicsLayer {
                    val p = backProgress
                    if (p > 0f) {
                        val scale = 1f - 0.045f * p
                        scaleX = scale
                        scaleY = scale
                        translationX = size.width * 0.04f * p
                        alpha = 1f - 0.12f * p
                    }
                }
                .layerBackdrop(backdrop),
        ) {
            val topPadding = if (isBottomBar) 80.dp else 148.dp
            val bottomPadding = if (isBottomBar) 104.dp else 28.dp
            val contentBottomInsets = if (isBottomBar) {
                WindowInsets.navigationBars
            } else {
                WindowInsets.navigationBars.union(WindowInsets.ime)
            }

            when {
                ui.result == null -> {
                    IdleLookupContent(
                        history = history,
                        historyLoaded = historyLoaded,
                        savedNorms = savedNorms,
                        onSelectWord = submitAndHideKeyboard,
                        onOpenAllHistory = onOpenWordbook,
                        onRandom = {
                            keyboard?.hide()
                            focusManager.clearFocus()
                            viewModel.lookupRandom()
                        },
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                        bottomInsets = contentBottomInsets,
                    )
                }

                ui.result!!.entries.isEmpty() -> {
                    MissedLookupContent(
                        query = ui.result!!.query,
                        suggestions = ui.result!!.suggestions,
                        onSelectWord = submitAndHideKeyboard,
                        topPadding = topPadding,
                        bottomPadding = bottomPadding,
                        bottomInsets = contentBottomInsets,
                    )
                }

                else -> {
                    // 按 resultVersion 重建 LazyColumn 与页内折叠态，保证每次查新词首帧在顶部零跳动且大词条 120fps 虚拟化
                    key(ui.resultVersion) {
                        val entryResult = ui.result!!
                        val entryViewState = rememberEntryViewState(ui.resultVersion)
                        val primaryWord = entryResult.entries.firstOrNull()?.word.orEmpty()
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .windowInsetsPadding(WindowInsets.statusBars)
                                .windowInsetsPadding(contentBottomInsets),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = topPadding,
                                bottom = bottomPadding,
                            ),
                        ) {
                            dictEntryLazyItems(
                                result = entryResult,
                                settings = settings,
                                savedNorms = savedNorms,
                                note = savedEntry?.note.orEmpty(),
                                pronunciationState = pronState,
                                viewState = entryViewState,
                                clipboard = clipboard,
                                haptic = haptic,
                                onPronounce = viewModel::pronounce,
                                onPronounceSentence = viewModel::pronounceSentence,
                                onToggleSave = viewModel::toggleFavorite,
                                onJumpWord = { next ->
                                    keyboard?.hide()
                                    focusManager.clearFocus()
                                    viewModel.submitQuery(next, pushStack = true)
                                },
                                onSaveNote = viewModel::saveNote,
                                onNotice = viewModel::setNotice,
                            )
                        }
                        if (primaryWord.isNotBlank()) {
                            EntryNoteEditorHost(
                                word = primaryWord,
                                initialNote = savedEntry?.note.orEmpty(),
                                visible = entryViewState.showNoteEditor,
                                onDismiss = { entryViewState.showNoteEditor = false },
                                onSave = { updated ->
                                    viewModel.saveNote(primaryWord, updated)
                                    entryViewState.showNoteEditor = false
                                },
                            )
                        }
                    }
                }
            }
        }

        // 联想浮层展开时，点内容空白区轻触即收起键盘与联想浮层
        if (showSuggestions) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = dismissInputAndSuggestions,
                    ),
            )
        }

        // 2. 顶栏区域：渐隐底衬只包裹顶栏与置顶搜索框，不再被联想列表拉长遮挡半屏
        val bg = MaterialTheme.colorScheme.background
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            0f to bg.copy(alpha = 0.92f),
                            0.74f to bg.copy(alpha = 0.72f),
                            1f to bg.copy(alpha = 0f),
                        ),
                    )
                    .windowInsetsPadding(WindowInsets.statusBars)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (ui.result != null) {
                        // 返回胶囊：词栈非空时展示上一个词，长按一键清栈回首页
                        Row(
                            modifier = Modifier
                                .height(44.dp)
                                .elasticPress(swellScale = 1.04f)
                                .liquidGlass(backdrop, glassPillStyle)
                                .clip(CircleShape)
                                .combinedClickable(
                                    role = Role.Button,
                                    onClickLabel = ui.previousWord?.let { "返回 $it" } ?: "返回首页",
                                    onLongClickLabel = "返回首页",
                                    onClick = { viewModel.popWordStack() },
                                    onLongClick = clearAllToHome,
                                )
                                .padding(
                                    start = 11.dp,
                                    end = if (ui.previousWord != null) 14.dp else 11.dp,
                                ),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                            ui.previousWord?.let { prev ->
                                Text(
                                    text = prev,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.widthIn(max = 132.dp),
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

                    // 右侧双按钮悬浮液态玻璃岛（按压反馈独立作用于单个按钮）
                    Row(
                        modifier = Modifier
                            .height(48.dp)
                            .liquidGlass(backdrop, glassPillStyle)
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        IconButton(
                            onClick = {
                                dismissInputAndSuggestions()
                                onOpenWordbook()
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .elasticPress(swellScale = 1.08f),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.BookmarkBorder,
                                contentDescription = "词本与历史",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        IconButton(
                            onClick = {
                                dismissInputAndSuggestions()
                                onOpenSettings()
                            },
                            modifier = Modifier
                                .size(44.dp)
                                .elasticPress(swellScale = 1.08f),
                        ) {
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
                        value = textFieldValue,
                        focusRequester = searchFocusRequester,
                        onFocusChanged = { focused ->
                            searchFocused = focused
                            if (focused && ui.result != null && textFieldValue.text.isNotEmpty()) {
                                textFieldValue = textFieldValue.copy(
                                    selection = TextRange(0, textFieldValue.text.length),
                                )
                            }
                        },
                        onValueChange = { next ->
                            textFieldValue = next
                            viewModel.onQueryChange(next.text)
                        },
                        onSubmit = { submitAndHideKeyboard(ui.query) },
                        onClear = clearAndFocusSearch,
                        onLongClear = clearAllToHome,
                        onRequestFocus = {
                            searchFocusRequester.requestFocus()
                            keyboard?.show()
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .liquidGlass(backdrop, glassSearchStyle),
                    )
                }
            }

            if (!isBottomBar) {
                AnimatedVisibility(
                    visible = visibleClipboardWord != null,
                    enter = fadeIn() + slideInVertically { -it / 4 },
                    exit = fadeOut() + slideOutVertically { -it / 4 },
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    visibleClipboardWord?.let { word ->
                        ClipboardQuickLookupChip(
                            word = word,
                            onLookup = {
                                onDismissClipboardCandidate()
                                submitAndHideKeyboard(word)
                            },
                            onDismiss = onDismissClipboardCandidate,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showSuggestions,
                    enter = fadeIn() + slideInVertically { -it / 4 },
                    exit = fadeOut() + slideOutVertically { -it / 4 },
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    SuggestionCard(
                        query = ui.query,
                        suggestions = ui.suggestions,
                        reverseOrder = false,
                        onPick = submitAndHideKeyboard,
                    )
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
                    visible = visibleClipboardWord != null,
                    enter = fadeIn() + slideInVertically { it / 4 },
                    exit = fadeOut() + slideOutVertically { it / 4 },
                ) {
                    visibleClipboardWord?.let { word ->
                        ClipboardQuickLookupChip(
                            word = word,
                            onLookup = {
                                onDismissClipboardCandidate()
                                submitAndHideKeyboard(word)
                            },
                            onDismiss = onDismissClipboardCandidate,
                        )
                    }
                }

                AnimatedVisibility(
                    visible = showSuggestions,
                    enter = fadeIn() + slideInVertically { it / 4 },
                    exit = fadeOut() + slideOutVertically { it / 4 },
                ) {
                    // 底栏单手模式：最佳命中倒序贴紧搜索框正上方，拇指零长距离移动
                    SuggestionCard(
                        query = ui.query,
                        suggestions = ui.suggestions,
                        reverseOrder = true,
                        onPick = submitAndHideKeyboard,
                    )
                }

                FloatingSearchField(
                    value = textFieldValue,
                    focusRequester = searchFocusRequester,
                    onFocusChanged = { focused ->
                        searchFocused = focused
                        if (focused && ui.result != null && textFieldValue.text.isNotEmpty()) {
                            textFieldValue = textFieldValue.copy(
                                selection = TextRange(0, textFieldValue.text.length),
                            )
                        }
                    },
                    onValueChange = { next ->
                        textFieldValue = next
                        viewModel.onQueryChange(next.text)
                    },
                    onSubmit = { submitAndHideKeyboard(ui.query) },
                    onClear = clearAndFocusSearch,
                    onLongClear = clearAllToHome,
                    onRequestFocus = {
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                    },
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
private fun ClipboardQuickLookupChip(
    word: String,
    onLookup: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.secondaryContainer,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onLookup),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.ContentPasteSearch,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = "查剪贴板 “$word”",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 220.dp),
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier.size(28.dp),
            ) {
                Icon(
                    imageVector = Icons.Outlined.Close,
                    contentDescription = "关闭剪贴板提示",
                    tint = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.78f),
                    modifier = Modifier.size(15.dp),
                )
            }
        }
    }
}

@Composable
private fun FloatingSearchField(
    value: TextFieldValue,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onLongClear: () -> Unit,
    onRequestFocus: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .height(54.dp)
            .clip(RoundedCornerShape(28.dp))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRequestFocus,
            )
            .padding(start = 16.dp, end = 8.dp),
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
            if (value.text.isEmpty()) {
                Text(
                    text = stringResource(R.string.search_placeholder),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(
                    color = MaterialTheme.colorScheme.onSurface,
                ),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Search,
                ),
                keyboardActions = KeyboardActions(onSearch = { onSubmit() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
                    .onFocusChanged { onFocusChanged(it.isFocused) },
            )
        }
        if (value.text.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .combinedClickable(
                        role = Role.Button,
                        onClickLabel = "清除输入",
                        onLongClickLabel = "清空并返回首页",
                        onClick = onClear,
                        onLongClick = onLongClear,
                    ),
                contentAlignment = Alignment.Center,
            ) {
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
    query: String,
    suggestions: List<DictSuggestion>,
    reverseOrder: Boolean,
    onPick: (String) -> Unit,
) {
    val cleanQuery = query.trim()
    val highlightColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.onSurface

    Surface(
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 4.dp,
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 276.dp),
    ) {
        LazyColumn(
            reverseLayout = reverseOrder,
            contentPadding = PaddingValues(vertical = 6.dp),
        ) {
            itemsIndexed(
                items = suggestions,
                key = { _, item -> item.word },
                contentType = { _, _ -> "suggestion" },
            ) { idx, item ->
                Column {
                    if (idx > 0 && !reverseOrder) GroupDivider(start = 16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(item.word) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        val wordText = remember(item.word, cleanQuery, highlightColor, baseColor) {
                            highlightPrefix(item.word, cleanQuery, highlightColor, baseColor)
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

private fun highlightPrefix(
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

@Composable
private fun IdleLookupContent(
    history: List<HistoryItem>,
    historyLoaded: Boolean,
    savedNorms: Set<String>,
    onSelectWord: (String) -> Unit,
    onOpenAllHistory: () -> Unit,
    onRandom: () -> Unit,
    topPadding: Dp,
    bottomPadding: Dp,
    bottomInsets: WindowInsets,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(bottomInsets),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        when {
            history.isEmpty() && !historyLoaded -> {
                // 首次安装尚无快照时留白等待 1~2ms 数据库读完，避免闪现空态后再跳变
                item(key = "idle-loading", contentType = "spacer") {
                    Spacer(Modifier.height(12.dp))
                }
            }

            history.isEmpty() -> {
                item(key = "idle-empty", contentType = "empty") {
                    Spacer(Modifier.height(56.dp))
                    EmptyHint(
                        icon = Icons.Outlined.Search,
                        title = "输入英文单词、短语或中文",
                        subtitle = "离线亚毫秒检索，零等待直出释义与词频；在任意应用选中文字也可点「Mora 查词」悬浮瞬查。",
                        actionLabel = stringResource(R.string.action_random_word),
                        onAction = onRandom,
                    )
                }
            }

            else -> {
                item(key = "recent-title", contentType = "section-header") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        EditorialSectionHeader(title = "最近查询")
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onRandom),
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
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
                item(key = "recent-list", contentType = "recent-group") {
                    GroupSurface {
                        history.take(15).forEachIndexed { idx, item ->
                            if (idx > 0) GroupDivider(start = 48.dp)
                            val isSaved = item.norm in savedNorms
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
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = item.word,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (isSaved) {
                                            Icon(
                                                imageVector = Icons.Filled.Bookmark,
                                                contentDescription = "已收藏",
                                                tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                                                modifier = Modifier.size(13.dp),
                                            )
                                        }
                                    }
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
                        if (history.size > 15) {
                            GroupDivider()
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(onClick = onOpenAllHistory)
                                    .padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    text = "查看全部 ${history.size} 条记录",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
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
    topPadding: Dp,
    bottomPadding: Dp,
    bottomInsets: WindowInsets,
) {
    val isChinese = remember(query) { WordNormalizer.containsHan(query) }
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.statusBars)
            .windowInsetsPadding(bottomInsets),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topPadding,
            bottom = bottomPadding,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item(key = "missed-hint", contentType = "empty") {
            EmptyHint(
                icon = Icons.Outlined.SearchOff,
                title = if (isChinese && suggestions.isNotEmpty()) {
                    "“$query” 的相关英文词条"
                } else {
                    "未收录 “$query”"
                },
                subtitle = if (suggestions.isNotEmpty()) {
                    if (isChinese) "点击下方任意词条查看完整释义与词频" else "可以看看下面相近拼写的词条"
                } else {
                    "已覆盖全部朗文词条与常用高频词，极冷门专科词可结合浏览器或 AI 检索"
                },
            )
        }
        if (suggestions.isNotEmpty()) {
            item(key = "missed-header", contentType = "section-header") {
                EditorialSectionHeader(title = if (isChinese) "中文反查结果" else "相近词条")
            }
            items(
                items = suggestions,
                key = { it.word },
                contentType = { "missed-suggestion" },
            ) { item ->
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
