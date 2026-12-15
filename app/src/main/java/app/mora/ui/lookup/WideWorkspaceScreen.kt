@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.lookup

import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.ContentPasteSearch
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.WideNavigationRail
import androidx.compose.material3.WideNavigationRailDefaults
import androidx.compose.material3.WideNavigationRailItem
import androidx.compose.material3.WideNavigationRailValue
import androidx.compose.material3.rememberWideNavigationRailState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.R
import app.mora.core.model.DictSuggestion
import app.mora.core.search.WordNormalizer
import app.mora.data.LocalAppDependencies
import app.mora.data.store.HistoryItem
import app.mora.data.store.SavedWord
import app.mora.ui.adaptive.MoraHeightClass
import app.mora.ui.adaptive.MoraSection
import app.mora.ui.adaptive.MoraWindowLayout
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.ExpressiveIconBadge
import app.mora.ui.components.ExpressiveTabBar
import app.mora.ui.components.GroupDivider
import app.mora.ui.entry.EntryNoteEditorHost
import app.mora.ui.entry.dictEntryLazyItems
import app.mora.ui.entry.rememberEntryViewState
import app.mora.ui.settings.SettingsContent
import app.mora.ui.settings.SettingsSideSheet
import app.mora.ui.wordbook.ClearHistoryConfirmDialog
import app.mora.ui.wordbook.WordbookSyncBanner
import app.mora.ui.wordbook.rememberWordbookController
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun WideWorkspaceScreen(
    viewModel: LookupViewModel,
    layout: MoraWindowLayout,
    activeSection: MoraSection,
    onSelectSection: (MoraSection) -> Unit,
    showSettings: Boolean,
    onShowSettingsChange: (Boolean) -> Unit,
    focusTriggerSeq: Long = 0L,
    clipboardCandidate: String? = null,
    onDismissClipboardCandidate: () -> Unit = {},
) {
    val deps = LocalAppDependencies.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val searchFocusRequester = remember { FocusRequester() }
    val snackbarHostState = remember { SnackbarHostState() }
    val wordbookController = rememberWordbookController(deps, snackbarHostState)

    val ui by viewModel.uiState.collectAsStateWithLifecycle()
    val history by viewModel.history.collectAsStateWithLifecycle()
    val historyLoaded by viewModel.historyLoaded.collectAsStateWithLifecycle()
    val savedWords by viewModel.savedWords.collectAsStateWithLifecycle()
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pronState by viewModel.pronunciationState.collectAsStateWithLifecycle()

    var searchFocused by remember { mutableStateOf(false) }
    var textFieldValue by remember { mutableStateOf(TextFieldValue(ui.query)) }
    var wordbookFilterQuery by rememberSaveable { mutableStateOf("") }
    var filterFieldValue by remember { mutableStateOf(TextFieldValue(wordbookFilterQuery)) }
    var backProgress by remember { mutableFloatStateOf(0f) }

    if (textFieldValue.text != ui.query) {
        textFieldValue = TextFieldValue(text = ui.query, selection = TextRange(ui.query.length))
    }
    if (filterFieldValue.text != wordbookFilterQuery) {
        filterFieldValue = TextFieldValue(
            text = wordbookFilterQuery,
            selection = TextRange(wordbookFilterQuery.length),
        )
    }

    val savedNorms = remember(savedWords) {
        savedWords.mapTo(HashSet(savedWords.size * 2)) { it.norm }
    }
    val currentHeadword = ui.result?.entries?.firstOrNull()?.word
    val activeWordKey = currentHeadword ?: ui.result?.query
    val activeWordNorm = remember(activeWordKey) {
        activeWordKey?.let(WordNormalizer::normalizeKey)?.takeIf { it.isNotEmpty() }
    }
    val savedEntry = remember(savedWords, currentHeadword) {
        currentHeadword?.let { w ->
            val norm = WordNormalizer.normalizeKey(w)
            savedWords.firstOrNull { it.norm == norm }
        }
    }

    val showSuggestions = activeSection == MoraSection.LOOKUP && searchFocused && ui.suggestions.isNotEmpty()
    val visibleClipboardWord = clipboardCandidate?.takeIf {
        !showSuggestions && !it.equals(currentHeadword, ignoreCase = true)
    }

    val cleanFilter = wordbookFilterQuery.trim()
    val filteredSaved = remember(savedWords, cleanFilter) {
        if (cleanFilter.isEmpty()) {
            savedWords
        } else {
            savedWords.filter { item ->
                item.word.contains(cleanFilter, ignoreCase = true) ||
                    item.brief.contains(cleanFilter, ignoreCase = true) ||
                    item.note.contains(cleanFilter, ignoreCase = true)
            }
        }
    }

    LaunchedEffect(focusTriggerSeq) {
        if (focusTriggerSeq > 0L) {
            onSelectSection(MoraSection.LOOKUP)
            if (textFieldValue.text.isNotEmpty()) {
                textFieldValue = textFieldValue.copy(selection = TextRange(0, textFieldValue.text.length))
            }
            searchFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    LaunchedEffect(Unit) {
        if (settings.autoFocusSearch && ui.result == null && ui.query.isEmpty() && activeSection == MoraSection.LOOKUP) {
            searchFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    LaunchedEffect(ui.statusNotice) {
        if (ui.statusNotice != null) {
            delay(2200L)
            viewModel.setNotice(null)
        }
    }

    val dismissInputAndSuggestions: () -> Unit = {
        focusManager.clearFocus()
        keyboard?.hide()
        viewModel.dismissSuggestions()
    }

    val submitLookup: (String, Boolean) -> Unit = { word, pushStack ->
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.submitQuery(word, pushStack = pushStack)
    }

    val clearAllToHome: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        keyboard?.hide()
        focusManager.clearFocus()
        viewModel.clearResult()
    }

    // 侧滑设置时由设置侧栏接管返回；内嵌设置栏或有联想/连查栈时按层级优雅退回
    BackHandler(enabled = showSettings) {
        onShowSettingsChange(false)
    }

    PredictiveBackHandler(enabled = !showSettings && (showSuggestions || ui.stackDepth > 0)) { progressFlow ->
        try {
            progressFlow.collect { event ->
                backProgress = event.progress
            }
            backProgress = 0f
            if (showSuggestions) {
                dismissInputAndSuggestions()
            } else {
                viewModel.popWordStack()
            }
        } catch (_: CancellationException) {
            backProgress = 0f
        }
    }

    val compactHeight = layout.heightClass == MoraHeightClass.COMPACT
    val railState = rememberWideNavigationRailState(initialValue = WideNavigationRailValue.Collapsed)
    val railExpanded = railState.targetValue == WideNavigationRailValue.Expanded

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surfaceContainerLow)
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                when {
                    (event.isCtrlPressed || event.isMetaPressed) &&
                        (event.key == Key.F || event.key == Key.K) -> {
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                        true
                    }

                    event.key == Key.Escape -> {
                        when {
                            showSettings -> {
                                onShowSettingsChange(false)
                                true
                            }

                            showSuggestions -> {
                                dismissInputAndSuggestions()
                                true
                            }

                            searchFocused -> {
                                focusManager.clearFocus()
                                keyboard?.hide()
                                true
                            }

                            else -> false
                        }
                    }

                    else -> false
                }
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.navigationBars)
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                ),
        ) {
            // 栏 1：Expanded 平板级 M3E WideNavigationRail（支持展开/收起 + 快捷随机一词）
            if (layout.showNavigationRail) {
                WideNavigationRail(
                    state = railState,
                    colors = WideNavigationRailDefaults.colors(
                        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                    ),
                    windowInsets = WindowInsets(0, 0, 0, 0),
                    contentPadding = PaddingValues(top = 12.dp, bottom = 16.dp),
                    header = {
                        Column(
                            horizontalAlignment = Alignment.Start,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            IconButton(
                                onClick = { scope.launch { railState.toggle() } },
                                modifier = Modifier.padding(start = 24.dp),
                            ) {
                                Icon(
                                    imageVector = if (railExpanded) {
                                        Icons.AutoMirrored.Outlined.MenuOpen
                                    } else {
                                        Icons.Outlined.Menu
                                    },
                                    contentDescription = if (railExpanded) "收起导航栏" else "展开导航栏",
                                )
                            }
                            Surface(
                                onClick = {
                                    dismissInputAndSuggestions()
                                    viewModel.lookupRandom()
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer,
                                contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier
                                    .padding(horizontal = 20.dp)
                                    .height(52.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 17.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Casino,
                                        contentDescription = if (railExpanded) {
                                            null
                                        } else {
                                            stringResource(R.string.action_random_word)
                                        },
                                        modifier = Modifier.size(22.dp),
                                    )
                                    AnimatedVisibility(visible = railExpanded) {
                                        Text(
                                            text = stringResource(R.string.action_random_word),
                                            style = MaterialTheme.typography.labelLarge,
                                            maxLines = 1,
                                            softWrap = false,
                                        )
                                    }
                                }
                            }
                        }
                    },
                ) {
                    val lookupSelected = activeSection == MoraSection.LOOKUP &&
                        (!showSettings || layout.showInlineSettingsPane)
                    WideNavigationRailItem(
                        railExpanded = railExpanded,
                        selected = lookupSelected,
                        onClick = {
                            if (activeSection != MoraSection.LOOKUP) {
                                onSelectSection(MoraSection.LOOKUP)
                            } else {
                                searchFocusRequester.requestFocus()
                                keyboard?.show()
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = if (lookupSelected) Icons.Filled.Search else Icons.Outlined.Search,
                                contentDescription = null,
                            )
                        },
                        label = { Text("查词") },
                    )

                    val wordbookSelected = activeSection == MoraSection.WORDBOOK &&
                        (!showSettings || layout.showInlineSettingsPane)
                    WideNavigationRailItem(
                        railExpanded = railExpanded,
                        selected = wordbookSelected,
                        onClick = { onSelectSection(MoraSection.WORDBOOK) },
                        icon = {
                            Icon(
                                imageVector = if (wordbookSelected) {
                                    Icons.Filled.Bookmark
                                } else {
                                    Icons.Outlined.BookmarkBorder
                                },
                                contentDescription = null,
                            )
                        },
                        label = { Text("生词本") },
                    )

                    WideNavigationRailItem(
                        railExpanded = railExpanded,
                        selected = showSettings,
                        onClick = { onShowSettingsChange(!showSettings) },
                        icon = {
                            Icon(
                                imageVector = if (showSettings) Icons.Filled.Tune else Icons.Outlined.Tune,
                                contentDescription = null,
                            )
                        },
                        label = { Text("偏好") },
                    )
                }
            }

            // 栏 2：左侧主控列表栏（常驻顶部搜索 + 联想 / 历史 / 生词本）
            Column(
                modifier = Modifier
                    .width(layout.listPaneWidth)
                    .fillMaxHeight()
                    .padding(
                        start = when {
                            layout.showNavigationRail -> 4.dp
                            compactHeight -> 10.dp
                            else -> 14.dp
                        },
                        end = if (compactHeight) 8.dp else 12.dp,
                        top = if (compactHeight) 6.dp else 10.dp,
                    ),
                verticalArrangement = Arrangement.spacedBy(if (compactHeight) 8.dp else 10.dp),
            ) {
                // 顶栏标题与动作
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (!layout.showNavigationRail) {
                        Text(
                            text = stringResource(R.string.app_name),
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = {
                                    dismissInputAndSuggestions()
                                    viewModel.lookupRandom()
                                },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Casino,
                                    contentDescription = stringResource(R.string.action_random_word),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = {
                                    dismissInputAndSuggestions()
                                    onShowSettingsChange(!showSettings)
                                },
                                modifier = Modifier.size(40.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Tune,
                                    contentDescription = stringResource(R.string.tune_title),
                                    tint = if (showSettings) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    } else {
                        Text(
                            text = if (activeSection == MoraSection.LOOKUP) {
                                "查词"
                            } else {
                                "生词本 (${savedWords.size})"
                            },
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 4.dp),
                        )
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (activeSection == MoraSection.WORDBOOK) {
                                if (savedWords.isNotEmpty()) {
                                    IconButton(
                                        onClick = { wordbookController.exportWordbook(context, savedWords) },
                                        modifier = Modifier.size(40.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Share,
                                            contentDescription = "导出词表",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        wordbookController.syncWithEudic(savedWords, settings.eudicCategoryId)
                                    },
                                    enabled = !wordbookController.syncing,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    if (wordbookController.syncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(18.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Sync,
                                            contentDescription = stringResource(R.string.action_sync_eudic),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(20.dp),
                                        )
                                    }
                                }
                            } else if (history.isNotEmpty()) {
                                IconButton(
                                    onClick = wordbookController::requestClearHistory,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.DeleteSweep,
                                        contentDescription = "清空历史",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            }
                        }
                    }
                }

                // 常驻顶部搜索胶囊
                if (activeSection == MoraSection.LOOKUP) {
                    WideSearchField(
                        value = textFieldValue,
                        placeholder = stringResource(R.string.search_placeholder),
                        focused = searchFocused,
                        compactHeight = compactHeight,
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
                        onSubmit = { submitLookup(ui.query, true) },
                        onClear = {
                            viewModel.clearQuery()
                            textFieldValue = TextFieldValue("")
                            searchFocusRequester.requestFocus()
                            keyboard?.show()
                        },
                        onLongClear = clearAllToHome,
                        onRequestFocus = {
                            searchFocusRequester.requestFocus()
                            keyboard?.show()
                        },
                    )
                } else {
                    WideSearchField(
                        value = filterFieldValue,
                        placeholder = "筛选生词、释义或笔记…",
                        focused = searchFocused,
                        compactHeight = compactHeight,
                        focusRequester = searchFocusRequester,
                        onFocusChanged = { searchFocused = it },
                        onValueChange = { next ->
                            filterFieldValue = next
                            wordbookFilterQuery = next.text
                        },
                        onSubmit = {
                            if (cleanFilter.isNotEmpty()) {
                                submitLookup(cleanFilter, true)
                            }
                        },
                        onClear = {
                            wordbookFilterQuery = ""
                            filterFieldValue = TextFieldValue("")
                            searchFocusRequester.requestFocus()
                            keyboard?.show()
                        },
                        onLongClear = {
                            wordbookFilterQuery = ""
                            filterFieldValue = TextFieldValue("")
                        },
                        onRequestFocus = {
                            searchFocusRequester.requestFocus()
                            keyboard?.show()
                        },
                    )
                }

                // Medium / 横屏矮窗（无左侧 Rail）时提供分区页签与次级动作条
                if (!layout.showNavigationRail && !showSuggestions) {
                    ExpressiveTabBar(
                        tabs = listOf(
                            "${stringResource(R.string.tab_history)} (${history.size})",
                            "${stringResource(R.string.tab_favorites)} (${savedWords.size})",
                        ),
                        selectedIndex = if (activeSection == MoraSection.LOOKUP) 0 else 1,
                        onSelect = { idx ->
                            onSelectSection(if (idx == 0) MoraSection.LOOKUP else MoraSection.WORDBOOK)
                        },
                        containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        EditorialSectionHeader(
                            title = if (activeSection == MoraSection.LOOKUP) "最近查询" else "收藏生词",
                        )
                        if (activeSection == MoraSection.LOOKUP && history.isNotEmpty()) {
                            IconButton(
                                onClick = wordbookController::requestClearHistory,
                                modifier = Modifier.size(32.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.DeleteSweep,
                                    contentDescription = "清空历史",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        } else if (activeSection == MoraSection.WORDBOOK) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (savedWords.isNotEmpty()) {
                                    IconButton(
                                        onClick = { wordbookController.exportWordbook(context, savedWords) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Outlined.Share,
                                            contentDescription = "导出词表",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = {
                                        wordbookController.syncWithEudic(savedWords, settings.eudicCategoryId)
                                    },
                                    enabled = !wordbookController.syncing,
                                    modifier = Modifier.size(32.dp),
                                ) {
                                    if (wordbookController.syncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(16.dp),
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(
                                            imageVector = Icons.Outlined.Sync,
                                            contentDescription = stringResource(R.string.action_sync_eudic),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                } else if (activeSection == MoraSection.LOOKUP && !showSuggestions && history.isNotEmpty()) {
                    EditorialSectionHeader(
                        title = "最近查询",
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                }

                // 剪贴板直查胶囊
                AnimatedVisibility(visible = visibleClipboardWord != null) {
                    visibleClipboardWord?.let { word ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            border = BorderStroke(
                                0.5.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(CircleShape)
                                .clickable {
                                    onDismissClipboardCandidate()
                                    submitLookup(word, true)
                                },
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
                                    modifier = Modifier.weight(1f),
                                )
                                IconButton(
                                    onClick = onDismissClipboardCandidate,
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
                }

                // 主控虚拟化列表（联想 / 历史 / 生词本）
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .imePadding(),
                    contentPadding = PaddingValues(top = 2.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    when {
                        showSuggestions -> {
                            itemsIndexed(
                                items = ui.suggestions,
                                key = { _, item -> "sug-${item.word}" },
                                contentType = { _, _ -> "wide-suggestion" },
                            ) { idx, item ->
                                Column {
                                    if (idx > 0) GroupDivider(start = 12.dp)
                                    WideSuggestionRow(
                                        query = ui.query,
                                        suggestion = item,
                                        onPick = { submitLookup(item.word, true) },
                                    )
                                }
                            }
                        }

                        activeSection == MoraSection.LOOKUP -> {
                            when {
                                history.isEmpty() && !historyLoaded -> {
                                    item(key = "wide-hist-loading", contentType = "spacer") {
                                        Spacer(Modifier.height(16.dp))
                                    }
                                }

                                history.isEmpty() -> {
                                    item(key = "wide-hist-empty", contentType = "left-empty") {
                                        LeftPaneEmptyCard(
                                            icon = Icons.Outlined.History,
                                            title = "暂无查词历史",
                                            subtitle = "在上方输入单词、短语或中文，释义将在右侧即时展开。",
                                        )
                                    }
                                }

                                else -> {
                                    itemsIndexed(
                                        items = history,
                                        key = { _, item -> "hist-${item.norm}" },
                                        contentType = { _, _ -> "wide-history-row" },
                                    ) { _, item ->
                                        WideHistoryRow(
                                            item = item,
                                            selected = activeWordNorm == item.norm,
                                            saved = item.norm in savedNorms,
                                            onSelect = { submitLookup(item.word, false) },
                                            onDelete = { wordbookController.deleteHistoryWithUndo(item) },
                                        )
                                    }
                                }
                            }
                        }

                        else -> {
                            wordbookController.syncStatus?.let { msg ->
                                item(key = "wide-wb-sync-banner", contentType = "sync-banner") {
                                    WordbookSyncBanner(
                                        message = msg,
                                        syncing = wordbookController.syncing,
                                        onOpenSettings = { onShowSettingsChange(true) },
                                        onDismiss = wordbookController::dismissSyncStatus,
                                        modifier = Modifier.padding(bottom = 6.dp),
                                    )
                                }
                            }

                            if (cleanFilter.isNotEmpty()) {
                                item(key = "wide-wb-lookup-filter", contentType = "lookup-filter") {
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(bottom = 4.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .clickable { submitLookup(cleanFilter, true) },
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.Outlined.Search,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                                modifier = Modifier.size(18.dp),
                                            )
                                            Text(
                                                text = "在词典中查阅 “$cleanFilter”",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                    }
                                }
                            }

                            when {
                                savedWords.isEmpty() -> {
                                    item(key = "wide-wb-empty", contentType = "left-empty") {
                                        LeftPaneEmptyCard(
                                            icon = Icons.Outlined.BookmarkBorder,
                                            title = "还没有收藏的生词",
                                            subtitle = "阅读释义时点右上角书签即可加入生词本；支持欧路双向同步。",
                                            actionLabel = "配置欧路同步",
                                            onAction = { onShowSettingsChange(true) },
                                        )
                                    }
                                }

                                filteredSaved.isEmpty() -> {
                                    item(key = "wide-wb-filter-empty", contentType = "left-empty") {
                                        LeftPaneEmptyCard(
                                            icon = Icons.Outlined.SearchOff,
                                            title = "未匹配到 “$cleanFilter”",
                                            subtitle = "换个关键词或清空筛选试试。",
                                            actionLabel = "清空筛选",
                                            onAction = {
                                                wordbookFilterQuery = ""
                                                filterFieldValue = TextFieldValue("")
                                            },
                                        )
                                    }
                                }

                                else -> {
                                    itemsIndexed(
                                        items = filteredSaved,
                                        key = { _, item -> "saved-${item.norm}" },
                                        contentType = { _, _ -> "wide-saved-row" },
                                    ) { _, item ->
                                        WideSavedWordRow(
                                            item = item,
                                            selected = activeWordNorm == item.norm,
                                            onSelect = { submitLookup(item.word, false) },
                                            onDelete = {
                                                wordbookController.deleteSavedWithUndo(item, settings.eudicCategoryId)
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 栏 3：右侧独立圆角阅读画布
            val cardShape = RoundedCornerShape(if (compactHeight) 18.dp else 24.dp)
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .padding(
                        top = if (compactHeight) 6.dp else 8.dp,
                        end = if (compactHeight) 8.dp else 12.dp,
                        bottom = if (compactHeight) 8.dp else 12.dp,
                    )
                    .graphicsLayer {
                        val p = backProgress
                        if (p > 0f) {
                            val scale = 1f - 0.03f * p
                            scaleX = scale
                            scaleY = scale
                            translationX = size.width * 0.03f * p
                            alpha = 1f - 0.1f * p
                        }
                    },
            ) {
                Surface(
                    shape = cardShape,
                    color = MaterialTheme.colorScheme.background,
                    border = BorderStroke(
                        0.5.dp,
                        MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                    ),
                    modifier = Modifier.fillMaxSize(),
                ) {
                    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                        val minPad = if (compactHeight) 18.dp else 28.dp
                        val horizontalPadding = ((maxWidth - 740.dp) / 2f).coerceAtLeast(minPad)
                        val verticalPadding = if (compactHeight) 16.dp else 24.dp

                        Column(modifier = Modifier.fillMaxSize()) {
                            // 词栈回退条（仅在连查词栈非空时出现，点按退回上一词，长按回到空态欢迎页）
                            if (ui.result != null && ui.previousWord != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(
                                            start = horizontalPadding,
                                            end = horizontalPadding,
                                            top = if (compactHeight) 10.dp else 14.dp,
                                            bottom = 4.dp,
                                        ),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                        modifier = Modifier
                                            .height(36.dp)
                                            .clip(CircleShape)
                                            .combinedClickable(
                                                role = Role.Button,
                                                onClickLabel = "返回 ${ui.previousWord}",
                                                onLongClickLabel = "清空词栈并返回主页",
                                                onClick = { viewModel.popWordStack() },
                                                onLongClick = clearAllToHome,
                                            ),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(16.dp),
                                            )
                                            Text(
                                                text = "返回 ${ui.previousWord}",
                                                style = MaterialTheme.typography.labelLarge,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.widthIn(max = 180.dp),
                                            )
                                        }
                                    }

                                    if (ui.stackDepth > 1) {
                                        Text(
                                            text = "第 ${ui.stackDepth + 1} 层",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            }

                            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                                when {
                                    ui.result == null -> {
                                        WideEmptyReadingPane(
                                            latestHistoryWord = history.firstOrNull()?.word,
                                            clipboardWord = visibleClipboardWord,
                                            onRandom = {
                                                dismissInputAndSuggestions()
                                                viewModel.lookupRandom()
                                            },
                                            onSelectWord = { word -> submitLookup(word, false) },
                                            onPickClipboard = { word ->
                                                onDismissClipboardCandidate()
                                                submitLookup(word, false)
                                            },
                                            horizontalPadding = horizontalPadding,
                                            verticalPadding = verticalPadding,
                                        )
                                    }

                                    ui.result!!.entries.isEmpty() -> {
                                        val missed = ui.result!!
                                        val isChinese = remember(missed.query) {
                                            WordNormalizer.containsHan(missed.query)
                                        }
                                        LazyColumn(
                                            modifier = Modifier.fillMaxSize(),
                                            contentPadding = PaddingValues(
                                                start = horizontalPadding,
                                                end = horizontalPadding,
                                                top = verticalPadding,
                                                bottom = verticalPadding,
                                            ),
                                            verticalArrangement = Arrangement.spacedBy(16.dp),
                                        ) {
                                            item(key = "wide-missed-hint", contentType = "empty") {
                                                EmptyHint(
                                                    icon = Icons.Outlined.SearchOff,
                                                    title = if (isChinese && missed.suggestions.isNotEmpty()) {
                                                        "“${missed.query}” 的相关英文词条"
                                                    } else {
                                                        "未收录 “${missed.query}”"
                                                    },
                                                    subtitle = if (missed.suggestions.isNotEmpty()) {
                                                        if (isChinese) {
                                                            "点击下方任意词条查看完整释义与词频"
                                                        } else {
                                                            "可以看看下面相近拼写的词条"
                                                        }
                                                    } else {
                                                        "已覆盖全部朗文词条与常用高频词，极冷门专科词可结合浏览器或 AI 检索"
                                                    },
                                                )
                                            }
                                            if (missed.suggestions.isNotEmpty()) {
                                                item(key = "wide-missed-header", contentType = "section-header") {
                                                    EditorialSectionHeader(
                                                        title = if (isChinese) "中文反查结果" else "相近词条",
                                                    )
                                                }
                                                items(
                                                    items = missed.suggestions,
                                                    key = { it.word },
                                                    contentType = { "missed-suggestion" },
                                                ) { item ->
                                                    Surface(
                                                        shape = MaterialTheme.shapes.large,
                                                        color = MaterialTheme.colorScheme.surfaceContainer,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clip(MaterialTheme.shapes.large)
                                                            .clickable { submitLookup(item.word, true) },
                                                    ) {
                                                        Column(
                                                            modifier = Modifier.padding(
                                                                horizontal = 16.dp,
                                                                vertical = 12.dp,
                                                            ),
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

                                    else -> {
                                        key(ui.resultVersion) {
                                            val entryResult = ui.result!!
                                            val entryViewState = rememberEntryViewState(ui.resultVersion)
                                            val primaryWord = entryResult.entries.firstOrNull()?.word.orEmpty()
                                            LazyColumn(
                                                modifier = Modifier.fillMaxSize(),
                                                contentPadding = PaddingValues(
                                                    start = horizontalPadding,
                                                    end = horizontalPadding,
                                                    top = if (ui.previousWord != null) 8.dp else verticalPadding,
                                                    bottom = verticalPadding,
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
                                                    onJumpWord = { next -> submitLookup(next, true) },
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
                        }

                        // 右侧阅读画布轻提示气泡
                        androidx.compose.animation.AnimatedVisibility(
                            visible = ui.statusNotice != null,
                            enter = fadeIn(),
                            exit = fadeOut(),
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp),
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
            }

            // 栏 4：超宽屏（>= 1160dp）右侧内嵌偏好设置面板
            if (layout.showInlineSettingsPane) {
                AnimatedVisibility(
                    visible = showSettings,
                    enter = expandHorizontally(expandFrom = Alignment.End) + fadeIn(),
                    exit = shrinkHorizontally(shrinkTowards = Alignment.End) + fadeOut(),
                ) {
                    Surface(
                        shape = RoundedCornerShape(24.dp),
                        color = MaterialTheme.colorScheme.background,
                        border = BorderStroke(
                            0.5.dp,
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f),
                        ),
                        modifier = Modifier
                            .width(348.dp)
                            .fillMaxHeight()
                            .padding(top = 8.dp, end = 12.dp, bottom = 12.dp),
                    ) {
                        SettingsContent(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(vertical = 8.dp),
                            isTwoPane = true,
                            onClose = { onShowSettingsChange(false) },
                        )
                    }
                }
            }
        }

        // 中等宽度或矮横屏下以右侧模态抽屉呈现偏好设置
        if (showSettings && !layout.showInlineSettingsPane) {
            SettingsSideSheet(
                onDismiss = { onShowSettingsChange(false) },
                isTwoPane = true,
            )
        }

        // 删除撤销 Snackbar
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(
                    start = if (layout.showNavigationRail) 104.dp else 16.dp,
                    bottom = 16.dp,
                )
                .widthIn(max = 420.dp),
        )
    }

    if (wordbookController.confirmClearHistory) {
        ClearHistoryConfirmDialog(
            onConfirm = wordbookController::clearHistory,
            onDismiss = wordbookController::dismissClearHistory,
        )
    }
}

@Composable
private fun WideSearchField(
    value: TextFieldValue,
    placeholder: String,
    focused: Boolean,
    compactHeight: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onLongClear: () -> Unit,
    onRequestFocus: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.background,
        border = BorderStroke(
            width = if (focused) 1.dp else 0.5.dp,
            color = if (focused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
            },
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(if (compactHeight) 44.dp else 48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onRequestFocus,
            ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = if (focused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(19.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (value.text.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodyMedium.copy(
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
                        .size(34.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "清除输入",
                            onLongClickLabel = "清空并返回主页",
                            onClick = onClear,
                            onLongClick = onLongClear,
                        ),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清除输入",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun WideSuggestionRow(
    query: String,
    suggestion: DictSuggestion,
    onPick: () -> Unit,
) {
    val cleanQuery = query.trim()
    val highlightColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.onSurface
    val wordText = remember(suggestion.word, cleanQuery, highlightColor, baseColor) {
        buildAnnotatedString {
            if (cleanQuery.isNotEmpty() && suggestion.word.startsWith(cleanQuery, ignoreCase = true)) {
                withStyle(SpanStyle(color = highlightColor, fontWeight = FontWeight.SemiBold)) {
                    append(suggestion.word.substring(0, cleanQuery.length))
                }
                withStyle(SpanStyle(color = baseColor)) {
                    append(suggestion.word.substring(cleanQuery.length))
                }
            } else {
                withStyle(SpanStyle(color = baseColor)) {
                    append(suggestion.word)
                }
            }
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onPick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            text = wordText,
            style = MaterialTheme.typography.titleSmall,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        if (suggestion.brief.isNotBlank()) {
            Text(
                text = suggestion.brief,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun WideHistoryRow(
    item: HistoryItem,
    selected: Boolean,
    saved: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val titleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.History,
                contentDescription = null,
                tint = subtitleColor.copy(alpha = 0.75f),
                modifier = Modifier.size(17.dp),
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
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (saved) {
                        Icon(
                            imageVector = Icons.Filled.Bookmark,
                            contentDescription = "已收藏",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp),
                        )
                    }
                    if (item.count > 1) {
                        Text(
                            text = "×${item.count}",
                            style = MaterialTheme.typography.labelSmall,
                            color = subtitleColor.copy(alpha = 0.8f),
                        )
                    }
                }
                if (item.brief.isNotBlank()) {
                    Text(
                        text = item.brief,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "删除记录",
                    tint = subtitleColor.copy(alpha = 0.78f),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun WideSavedWordRow(
    item: SavedWord,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    val containerColor = if (selected) {
        MaterialTheme.colorScheme.secondaryContainer
    } else {
        Color.Transparent
    }
    val titleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val subtitleColor = if (selected) {
        MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.82f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = containerColor,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onSelect),
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 2.dp, top = 10.dp, bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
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
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (item.eudicSynced) {
                        Icon(
                            imageVector = Icons.Outlined.CloudDone,
                            contentDescription = "已同步欧路",
                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.85f),
                            modifier = Modifier.size(14.dp),
                        )
                    }
                }
                if (item.brief.isNotBlank()) {
                    Text(
                        text = item.brief,
                        style = MaterialTheme.typography.bodySmall,
                        color = subtitleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (item.note.isNotBlank()) {
                    Text(
                        text = item.note,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) {
                Icon(
                    imageVector = Icons.Outlined.DeleteOutline,
                    contentDescription = "移除生词",
                    tint = subtitleColor.copy(alpha = 0.78f),
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun LeftPaneEmptyCard(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null,
) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ExpressiveIconBadge(
                icon = icon,
                shape = MaterialShapes.Cookie9Sided.toShape(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                size = 52.dp,
                iconSize = 24.dp,
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center,
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            if (actionLabel != null && onAction != null) {
                Spacer(Modifier.height(2.dp))
                FilledTonalButton(
                    onClick = onAction,
                    shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                ) {
                    Text(actionLabel)
                }
            }
        }
    }
}

@Composable
private fun WideEmptyReadingPane(
    latestHistoryWord: String?,
    clipboardWord: String?,
    onRandom: () -> Unit,
    onSelectWord: (String) -> Unit,
    onPickClipboard: (String) -> Unit,
    horizontalPadding: androidx.compose.ui.unit.Dp,
    verticalPadding: androidx.compose.ui.unit.Dp,
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = verticalPadding),
        contentAlignment = Alignment.Center,
    ) {
        Column(
            modifier = Modifier.widthIn(max = 460.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ExpressiveIconBadge(
                icon = Icons.Outlined.Search,
                shape = MaterialShapes.Cookie9Sided.toShape(),
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                contentColor = MaterialTheme.colorScheme.primary,
                size = 72.dp,
                iconSize = 32.dp,
            )
            Text(
                text = "从左侧搜索或选择词条",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onBackground,
                textAlign = TextAlign.Center,
            )
            Text(
                text = "离线亚毫秒检索完整朗文双解、释义占比与 COCA 语料词频；支持点词连查与随时调出右侧偏好设置。",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(2.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                FilledTonalButton(
                    onClick = onRandom,
                    shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Casino,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.action_random_word))
                }
                if (!latestHistoryWord.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onSelectWord(latestHistoryWord) },
                        shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                    ) {
                        Text("继续查阅 $latestHistoryWord")
                    }
                }
                if (!clipboardWord.isNullOrBlank()) {
                    OutlinedButton(
                        onClick = { onPickClipboard(clipboardWord) },
                        shapes = ButtonDefaults.shapesFor(ButtonDefaults.MinHeight),
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.ContentPasteSearch,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp),
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("查剪贴板 “$clipboardWord”")
                    }
                }
            }
        }
    }
}
