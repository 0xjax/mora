@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
    androidx.compose.ui.ExperimentalComposeUiApi::class,
)

package app.mora

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
import android.view.WindowManager
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsBottomHeight
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.Casino
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPasteSearch
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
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
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.core.model.DictEntry
import app.mora.core.model.DictSuggestion
import app.mora.core.model.LookupResult
import app.mora.core.search.WordNormalizer
import app.mora.data.AppDependencies
import app.mora.data.store.HistoryItem
import app.mora.data.store.SearchBarPlacement
import app.mora.data.store.ThemeMode
import app.mora.ui.adaptive.rememberMoraWindowLayout
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.entry.EntryNoteEditorHost
import app.mora.ui.entry.dictEntryLazyItems
import app.mora.ui.entry.rememberEntryViewState
import app.mora.ui.theme.MoraTheme
import app.mora.ui.theme.themeBackgroundColor
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

private enum class QuickLaunchMode { SEARCH, RANDOM }

private data class QuickLaunchRequest(
    val mode: QuickLaunchMode,
    val seq: Long,
)

/**
 * 桌面搜索小组件专用的独立不透明极简快捷查词页（遵循 Android 12+ 原生小组件展开/收回转场范式）：
 *   - 独立任务栈（`taskAffinity` + `excludeFromRecents`），不拉起、不覆盖主应用阅读栈，不污染最近任务；
 *   - 首帧提前匹配主题底色，零 `NavHost` / Backdrop 开销，点开即输入，退出直交系统原生预测返回无缝缩回小组件；
 *   - 自动跟随「搜索框置底 / 置顶」偏好：置底单手时联想倒序紧贴键盘上方，置顶呈 Google 搜索页布局；
 *   - 支持点骰子随机一词、连查词栈、发音收藏记笔记，以及一键「在 Mora 中打开」接力主应用。
 */
class QuickLookupActivity : ComponentActivity() {
    private val requestSeq = AtomicLong(0L)
    private val launchRequest = mutableStateOf(QuickLaunchRequest(QuickLaunchMode.SEARCH, 1L))
    private val clipboardCandidate = mutableStateOf<String?>(null)
    private var lastSeenClipTimestamp = Long.MIN_VALUE
    private var handingOffToMain = false

    override fun onCreate(savedInstanceState: Bundle?) {
        applyWindowBackground()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        applyLaunchIntent(intent)

        val deps = AppDependencies.get(applicationContext)
        deps.startBackgroundWarmUp()

        setContent {
            val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MoraTheme(
                darkTheme = darkTheme,
                colorSource = settings.colorSource,
                pureBlack = settings.pureBlack,
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    QuickLookupScreen(
                        deps = deps,
                        request = launchRequest.value,
                        clipboardCandidate = clipboardCandidate.value,
                        onDismissClipboardCandidate = { clipboardCandidate.value = null },
                        onClose = { finish() },
                        onOpenInMain = { word ->
                            handingOffToMain = true
                            startActivity(
                                Intent(this, MainActivity::class.java).apply {
                                    if (word.isNotBlank()) {
                                        putExtra(MainActivity.EXTRA_LOOKUP_WORD, word)
                                    } else {
                                        action = MainActivity.ACTION_QUICK_SEARCH
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                },
                            )
                            finish()
                        },
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handingOffToMain = false
        applyLaunchIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return
        val settings = AppDependencies.get(applicationContext).settingsStore.current()
        if (!settings.clipboardQuickLookup) {
            clipboardCandidate.value = null
            return
        }
        val cm = getSystemService(ClipboardManager::class.java) ?: return
        val desc = cm.primaryClipDescription ?: return
        if (!desc.hasMimeType(ClipDescription.MIMETYPE_TEXT_PLAIN)) return
        val ts = desc.timestamp
        if (ts == lastSeenClipTimestamp) return
        lastSeenClipTimestamp = ts

        val raw = runCatching {
            val clip = cm.primaryClip ?: return@runCatching null
            if (clip.itemCount > 0) clip.getItemAt(0)?.coerceToText(this)?.toString() else null
        }.getOrNull()
        clipboardCandidate.value = WordNormalizer.extractClipboardCandidate(raw)
    }

    override fun onDestroy() {
        if (isFinishing && !handingOffToMain) {
            AppDependencies.get(applicationContext).pronunciationPlayer.stop()
        }
        super.onDestroy()
    }

    private fun applyLaunchIntent(intent: Intent?) {
        val mode = when (intent?.action) {
            ACTION_RANDOM -> QuickLaunchMode.RANDOM
            else -> QuickLaunchMode.SEARCH
        }
        val imeState = if (mode == QuickLaunchMode.SEARCH) {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE
        } else {
            WindowManager.LayoutParams.SOFT_INPUT_STATE_HIDDEN
        }
        @Suppress("DEPRECATION")
        window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or imeState)
        launchRequest.value = QuickLaunchRequest(mode = mode, seq = requestSeq.incrementAndGet())
    }

    private fun applyWindowBackground() {
        val cfg = AppDependencies.get(applicationContext).settingsStore.current()
        val nightMask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        val darkTheme = when (cfg.themeMode) {
            ThemeMode.SYSTEM -> nightMask == Configuration.UI_MODE_NIGHT_YES
            ThemeMode.LIGHT -> false
            ThemeMode.DARK -> true
        }
        val color = themeBackgroundColor(
            context = applicationContext,
            darkTheme = darkTheme,
            colorSource = cfg.colorSource,
            pureBlack = cfg.pureBlack,
        )
        window.setBackgroundDrawable(color.toArgb().toDrawable())
    }

    companion object {
        const val ACTION_SEARCH = "app.mora.action.OVERLAY_SEARCH"
        const val ACTION_RANDOM = "app.mora.action.OVERLAY_RANDOM"
    }
}

@Composable
private fun QuickLookupScreen(
    deps: AppDependencies,
    request: QuickLaunchRequest,
    clipboardCandidate: String?,
    onDismissClipboardCandidate: () -> Unit,
    onClose: () -> Unit,
    onOpenInMain: (String) -> Unit,
) {
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val history by deps.userDatabase.history.collectAsStateWithLifecycle()
    val historyLoaded by deps.userDatabase.historyLoaded.collectAsStateWithLifecycle()
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val pronState by deps.pronunciationPlayer.state.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val haptic = LocalHapticFeedback.current
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val isBottom = settings.searchBarPlacement == SearchBarPlacement.BOTTOM
    val layout = rememberMoraWindowLayout()
    val imeInsets = WindowInsets.ime
    val isImeVisible by remember(imeInsets, density) {
        derivedStateOf { imeInsets.getBottom(density) > 0 }
    }

    val stack = remember { mutableStateListOf<String>() }
    var textFieldValue by remember { mutableStateOf(TextFieldValue("")) }
    var searchFocused by remember { mutableStateOf(false) }
    var queryEditedSinceLookup by remember { mutableStateOf(true) }
    var suggestions by remember { mutableStateOf<List<DictSuggestion>>(emptyList()) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var resultVersion by remember { mutableLongStateOf(0L) }
    var notice by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(Unit) {
        deps.userDatabase.warmUpIfNeeded()
    }

    val savedNorms = remember(savedWords) {
        savedWords.mapTo(HashSet(savedWords.size * 2)) { it.norm }
    }
    val activeWord = result?.entries?.firstOrNull()?.word ?: result?.query.orEmpty()
    val activeSavedEntry = remember(savedWords, activeWord) {
        if (activeWord.isBlank()) return@remember null
        val norm = WordNormalizer.normalizeKey(activeWord)
        savedWords.firstOrNull { it.norm == norm }
    }
    val recentHistory = remember(history) { history.take(8) }
    val showSuggestions = searchFocused && queryEditedSinceLookup && suggestions.isNotEmpty()
    val visibleClipboardWord = clipboardCandidate?.takeIf {
        result == null && !showSuggestions
    }

    fun executeLookup(word: String, pushStack: Boolean) {
        val clean = word.trim()
        if (clean.isEmpty()) return
        if (pushStack && activeWord.isNotBlank() && !clean.equals(activeWord, ignoreCase = true)) {
            stack.add(activeWord)
        }
        keyboard?.hide()
        focusManager.clearFocus()
        queryEditedSinceLookup = false
        suggestions = emptyList()
        textFieldValue = TextFieldValue(text = clean, selection = TextRange(clean.length))

        scope.launch {
            val res = deps.dictionaryEngine.lookup(clean)
            result = res
            resultVersion++
            val first = res.entries.firstOrNull()
            if (first != null) {
                textFieldValue = TextFieldValue(text = first.word, selection = TextRange(first.word.length))
                scope.launch { deps.userDatabase.recordLookup(first.word, first.brief) }
                if (settings.autoPronounce) {
                    deps.pronunciationPlayer.speak(first.word, settings.primaryAccent)
                }
            }
        }
    }

    fun lookupRandomWord() {
        keyboard?.hide()
        focusManager.clearFocus()
        scope.launch {
            val picked = deps.dictionaryEngine.randomWord(
                maxRank = deps.settingsStore.current().randomWordRange.maxRank,
            ) ?: return@launch
            stack.clear()
            executeLookup(picked, pushStack = false)
        }
    }

    fun popOrClose() {
        when {
            showSuggestions && result != null -> {
                queryEditedSinceLookup = false
                suggestions = emptyList()
                textFieldValue = TextFieldValue(activeWord, TextRange(activeWord.length))
                focusManager.clearFocus()
                keyboard?.hide()
            }

            stack.isNotEmpty() -> {
                val prev = stack.removeAt(stack.lastIndex)
                executeLookup(prev, pushStack = false)
            }

            else -> {
                keyboard?.hide()
                focusManager.clearFocus()
                onClose()
            }
        }
    }

    // 仅在页内有联想态或词栈时拦截返回，根态交还系统原生预测返回，丝滑缩回桌面小组件
    BackHandler(enabled = (showSuggestions && result != null) || stack.isNotEmpty()) {
        popOrClose()
    }

    // 尚未查出词且键盘展开时，以 PRIORITY_OVERLAY 抢在 IME 前接管返回，单次侧滑即收键盘并退回桌面
    val interceptBackBeforeIme = result == null && isImeVisible
    DisposableEffect(context, interceptBackBeforeIme) {
        val activity = context as? ComponentActivity
        if (!interceptBackBeforeIme || activity == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            return@DisposableEffect onDispose {}
        }
        val callback = OnBackInvokedCallback {
            keyboard?.hide()
            focusManager.clearFocus()
            onClose()
        }
        activity.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_OVERLAY,
            callback,
        )
        onDispose {
            runCatching { activity.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(callback) }
        }
    }

    LaunchedEffect(request.seq) {
        stack.clear()
        suggestions = emptyList()
        notice = null
        when (request.mode) {
            QuickLaunchMode.SEARCH -> {
                result = null
                queryEditedSinceLookup = true
                textFieldValue = TextFieldValue("")
                searchFocusRequester.requestFocus()
                keyboard?.show()
            }

            QuickLaunchMode.RANDOM -> {
                result = null
                queryEditedSinceLookup = false
                textFieldValue = TextFieldValue("")
                keyboard?.hide()
                focusManager.clearFocus()
                val picked = deps.dictionaryEngine.randomWord(
                    maxRank = deps.settingsStore.current().randomWordRange.maxRank,
                )
                if (picked != null) {
                    executeLookup(picked, pushStack = false)
                }
            }
        }
    }

    LaunchedEffect(textFieldValue.text, searchFocused, queryEditedSinceLookup) {
        val raw = textFieldValue.text.trim()
        if (!searchFocused || !queryEditedSinceLookup || raw.isEmpty()) {
            suggestions = emptyList()
            return@LaunchedEffect
        }
        suggestions = deps.dictionaryEngine.suggestPrefix(raw, limit = 12)
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(1800L)
            notice = null
        }
    }

    fun toggleSave(entry: DictEntry) {
        scope.launch {
            val nowSaved = deps.userDatabase.toggleSaved(entry.word, entry.brief)
            val token = deps.tokenStore.loadToken() ?: return@launch
            val catId = settings.eudicCategoryId
            val sync = if (nowSaved) {
                deps.eudicClient.addWords(token, catId, listOf(entry.word))
            } else {
                deps.eudicClient.removeWords(token, catId, listOf(entry.word))
            }
            if (sync.isSuccess && nowSaved) {
                deps.userDatabase.markEudicSynced(entry.word, true)
            }
        }
    }

    fun saveNote(word: String, updated: String) {
        scope.launch {
            val brief = result?.entries?.firstOrNull {
                it.word.equals(word, ignoreCase = true)
            }?.brief ?: result?.entries?.firstOrNull()?.brief.orEmpty()
            deps.userDatabase.upsertSaved(word = word, brief = brief, note = updated, eudicSynced = false)
            val token = deps.tokenStore.loadToken()
            if (token == null) {
                notice = if (updated.isBlank()) "已清空笔记" else "笔记已保存"
                return@launch
            }
            val catId = settings.eudicCategoryId
            deps.eudicClient.addWords(token, catId, listOf(word))
            val res = deps.eudicClient.saveNote(token, word, updated)
            if (res.isSuccess) {
                deps.userDatabase.markEudicSynced(word, true)
                notice = "笔记已同步到欧路"
            } else {
                notice = "已存本地（欧路同步失败）"
            }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        // 1. 静态主体层：只吃状态栏与导航栏 inset，与 WindowInsets.ime 彻底解耦，键盘升降时「最近查询」与词条正文 0px 位移
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                )
                .windowInsetsPadding(WindowInsets.navigationBars),
        ) {
            if (isBottom) {
                // 置底单手模式：顶部轻量操作栏（返回 / 词栈回退 + 随机一词 + 在 Mora 中打开）
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = ::popOrClose)
                                .padding(start = 8.dp, end = 12.dp, top = 8.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(21.dp),
                            )
                            Text(
                                text = stack.lastOrNull() ?: stringResource(R.string.qs_tile_label),
                                style = MaterialTheme.typography.titleSmall,
                                color = if (stack.isNotEmpty()) {
                                    MaterialTheme.colorScheme.onSurface
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 160.dp),
                            )
                        }

                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { lookupRandomWord() },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.Casino,
                                    contentDescription = stringResource(R.string.action_random_word),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                            IconButton(
                                onClick = { onOpenInMain(activeWord) },
                                modifier = Modifier.size(42.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = stringResource(R.string.action_open_in_mora),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
            } else {
                // 置顶搜索模式：仿原生 Google Search Activity，顶栏直合返回 + 搜索胶囊 + 随机 + 主应用接力
                Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Row(
                        modifier = Modifier
                            .widthIn(max = 720.dp)
                            .fillMaxWidth()
                            .padding(start = 6.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        IconButton(onClick = ::popOrClose, modifier = Modifier.size(44.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "返回",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                        QuickSearchInputPill(
                            value = textFieldValue,
                            focused = searchFocused,
                            focusRequester = searchFocusRequester,
                            onFocusChanged = { focused ->
                                searchFocused = focused
                                if (focused && result != null && textFieldValue.text.isNotEmpty() && !queryEditedSinceLookup) {
                                    textFieldValue = textFieldValue.copy(
                                        selection = TextRange(0, textFieldValue.text.length),
                                    )
                                }
                            },
                            onValueChange = { next ->
                                queryEditedSinceLookup = true
                                textFieldValue = next
                            },
                            onSubmit = { executeLookup(textFieldValue.text, pushStack = true) },
                            onClear = {
                                queryEditedSinceLookup = true
                                suggestions = emptyList()
                                textFieldValue = TextFieldValue("")
                                searchFocusRequester.requestFocus()
                                keyboard?.show()
                            },
                            onRequestFocus = {
                                searchFocusRequester.requestFocus()
                                keyboard?.show()
                            },
                            exitOnBackBeforeIme = result == null,
                            onExitBeforeIme = {
                                keyboard?.hide()
                                focusManager.clearFocus()
                                onClose()
                            },
                            modifier = Modifier.weight(1f),
                        )
                        IconButton(
                            onClick = { lookupRandomWord() },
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
                            onClick = { onOpenInMain(activeWord) },
                            modifier = Modifier.size(40.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = stringResource(R.string.action_open_in_mora),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    }
                }
            }

            // 中央主内容区（统一顶对齐；宽屏 Spotlight 对称限宽 720dp，全宽区域均可滚）
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                val contentHorizontalPadding = if (layout.isTwoPane) {
                    ((maxWidth - 720.dp) / 2f).coerceAtLeast(16.dp)
                } else {
                    16.dp
                }
                when {
                    !isBottom && showSuggestions -> {
                        QuickSuggestionList(
                            query = textFieldValue.text,
                            suggestions = suggestions,
                            reverseOrder = false,
                            onPick = { picked -> executeLookup(picked, pushStack = true) },
                            horizontalPadding = contentHorizontalPadding,
                            modifier = Modifier.fillMaxSize(),
                        )
                    }

                    result != null -> {
                        val currentResult = result!!
                        key(resultVersion) {
                            val entryViewState = rememberEntryViewState(resultVersion)
                            val primaryWord = currentResult.entries.firstOrNull()?.word.orEmpty()
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = contentHorizontalPadding,
                                    end = contentHorizontalPadding,
                                    top = 10.dp,
                                    bottom = 10.dp,
                                ),
                            ) {
                                if (!isBottom && stack.isNotEmpty()) {
                                    item(key = "quick-back-hint", contentType = "back-hint") {
                                        Text(
                                            text = "返回上一个词：${stack.last()}",
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier
                                                .padding(bottom = 10.dp)
                                                .clip(CircleShape)
                                                .clickable(onClick = ::popOrClose)
                                                .padding(horizontal = 4.dp, vertical = 2.dp),
                                        )
                                    }
                                }

                                if (currentResult.entries.isEmpty()) {
                                    item(key = "quick-missed", contentType = "missed") {
                                        QuickMissedBody(
                                            query = currentResult.query,
                                            suggestions = currentResult.suggestions,
                                            onPick = { picked -> executeLookup(picked, pushStack = true) },
                                        )
                                    }
                                } else {
                                    dictEntryLazyItems(
                                        result = currentResult,
                                        settings = settings,
                                        savedNorms = savedNorms,
                                        note = activeSavedEntry?.note.orEmpty(),
                                        pronunciationState = pronState,
                                        viewState = entryViewState,
                                        clipboard = clipboard,
                                        haptic = haptic,
                                        onPronounce = deps.pronunciationPlayer::speak,
                                        onPronounceSentence = deps.pronunciationPlayer::speakSentence,
                                        onToggleSave = ::toggleSave,
                                        onJumpWord = { next -> executeLookup(next, pushStack = true) },
                                        onSaveNote = ::saveNote,
                                        onNotice = { notice = it },
                                    )
                                }
                                item(key = "quick-bottom-reserve", contentType = "spacer") {
                                    Column {
                                        Spacer(Modifier.height(if (isBottom) 80.dp else 16.dp))
                                        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
                                    }
                                }
                            }
                            if (primaryWord.isNotBlank()) {
                                EntryNoteEditorHost(
                                    word = primaryWord,
                                    initialNote = activeSavedEntry?.note.orEmpty(),
                                    visible = entryViewState.showNoteEditor,
                                    onDismiss = { entryViewState.showNoteEditor = false },
                                    onSave = { updated ->
                                        saveNote(primaryWord, updated)
                                        entryViewState.showNoteEditor = false
                                    },
                                )
                            }
                        }
                    }

                    else -> {
                        QuickIdleBody(
                            clipboardWord = visibleClipboardWord,
                            recentHistory = recentHistory,
                            historyLoaded = historyLoaded,
                            savedNorms = savedNorms,
                            extraBottomReserve = if (isBottom) 80.dp else 16.dp,
                            horizontalPadding = contentHorizontalPadding,
                            onPickWord = { picked -> executeLookup(picked, pushStack = false) },
                            onPickClipboard = { clip ->
                                onDismissClipboardCandidate()
                                executeLookup(clip, pushStack = false)
                            },
                            onDismissClipboard = onDismissClipboardCandidate,
                            onRandom = { lookupRandomWord() },
                        )
                    }
                }
            }
        }

        // 2. 置底单手浮层：仅搜索胶囊与倒序联想浮卡跟随键盘升降，不牵动主体内容
        if (isBottom) {
            if (showSuggestions) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                focusManager.clearFocus()
                                keyboard?.hide()
                            },
                        ),
                )
            }
            val bg = MaterialTheme.colorScheme.background
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            0f to bg.copy(alpha = 0f),
                            0.35f to bg.copy(alpha = 0.88f),
                            1f to bg,
                        ),
                    )
                    .windowInsetsPadding(
                        WindowInsets.navigationBars
                            .union(WindowInsets.ime)
                            .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (showSuggestions) {
                    OverlaySuggestionPanel(
                        query = textFieldValue.text,
                        suggestions = suggestions,
                        reverseOrder = true,
                        onPick = { picked -> executeLookup(picked, pushStack = true) },
                        maxHeight = 276.dp,
                        modifier = Modifier.widthIn(max = 720.dp),
                    )
                }
                QuickSearchInputPill(
                    value = textFieldValue,
                    focused = searchFocused,
                    focusRequester = searchFocusRequester,
                    onFocusChanged = { focused ->
                        searchFocused = focused
                        if (focused && result != null && textFieldValue.text.isNotEmpty() && !queryEditedSinceLookup) {
                            textFieldValue = textFieldValue.copy(
                                selection = TextRange(0, textFieldValue.text.length),
                            )
                        }
                    },
                    onValueChange = { next ->
                        queryEditedSinceLookup = true
                        textFieldValue = next
                    },
                    onSubmit = { executeLookup(textFieldValue.text, pushStack = true) },
                    onClear = {
                        queryEditedSinceLookup = true
                        suggestions = emptyList()
                        textFieldValue = TextFieldValue("")
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                    },
                    onRequestFocus = {
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                    },
                    exitOnBackBeforeIme = result == null,
                    onExitBeforeIme = {
                        keyboard?.hide()
                        focusManager.clearFocus()
                        onClose()
                    },
                    modifier = Modifier
                        .widthIn(max = 720.dp)
                        .fillMaxWidth(),
                )
            }
        }

        // 轻提示气泡
        AnimatedVisibility(
            visible = notice != null,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(top = 60.dp),
        ) {
            notice?.let { msg ->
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
private fun QuickSearchInputPill(
    value: TextFieldValue,
    focused: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onRequestFocus: () -> Unit,
    exitOnBackBeforeIme: Boolean,
    onExitBeforeIme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 0.5.dp,
            color = if (focused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
            },
        ),
        modifier = modifier
            .height(52.dp)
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
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = if (focused) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.size(20.dp),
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
                        .onFocusChanged { onFocusChanged(it.isFocused) }
                        .onPreInterceptKeyBeforeSoftKeyboard { event ->
                            if (exitOnBackBeforeIme && event.nativeKeyEvent.keyCode == KeyEvent.KEYCODE_BACK) {
                                if (event.type == KeyEventType.KeyUp) {
                                    onExitBeforeIme()
                                }
                                true
                            } else {
                                false
                            }
                        },
                )
            }
            if (value.text.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.size(38.dp)) {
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
}

@Composable
private fun QuickSuggestionList(
    query: String,
    suggestions: List<DictSuggestion>,
    reverseOrder: Boolean,
    onPick: (String) -> Unit,
    horizontalPadding: Dp = 16.dp,
    modifier: Modifier = Modifier,
) {
    val cleanQuery = query.trim()
    val highlightColor = MaterialTheme.colorScheme.primary
    val baseColor = MaterialTheme.colorScheme.onSurface

    LazyColumn(
        modifier = modifier,
        reverseLayout = reverseOrder,
        contentPadding = PaddingValues(horizontal = horizontalPadding, vertical = 8.dp),
    ) {
        itemsIndexed(
            items = suggestions,
            key = { _, item -> item.word },
            contentType = { _, _ -> "quick-suggestion" },
        ) { idx, item ->
            Column {
                if (idx > 0 && !reverseOrder) GroupDivider(start = 12.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(MaterialTheme.shapes.medium)
                        .clickable { onPick(item.word) }
                        .padding(horizontal = 12.dp, vertical = 13.dp),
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
                if (idx > 0 && reverseOrder) GroupDivider(start = 12.dp)
            }
        }
        item(key = "ime-spacer") {
            Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
        }
    }
}

@Composable
private fun QuickIdleBody(
    clipboardWord: String?,
    recentHistory: List<HistoryItem>,
    historyLoaded: Boolean,
    savedNorms: Set<String>,
    extraBottomReserve: Dp,
    horizontalPadding: Dp = 16.dp,
    onPickWord: (String) -> Unit,
    onPickClipboard: (String) -> Unit,
    onDismissClipboard: () -> Unit,
    onRandom: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = horizontalPadding, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (clipboardWord != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable { onPickClipboard(clipboardWord) },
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
                        text = "查剪贴板 “$clipboardWord”",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.widthIn(max = 220.dp),
                    )
                    IconButton(onClick = onDismissClipboard, modifier = Modifier.size(28.dp)) {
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

        when {
            recentHistory.isEmpty() && !historyLoaded -> {
                Spacer(Modifier.height(12.dp))
            }

            recentHistory.isEmpty() -> {
                EmptyHint(
                    icon = Icons.Outlined.Search,
                    title = "快速离线查词",
                    subtitle = "输入英文单词、短语或中文立即出释义，返回即回到桌面。",
                    actionLabel = stringResource(R.string.action_random_word),
                    onAction = onRandom,
                )
            }

            else -> {
            EditorialSectionHeader(title = "最近查询")
            GroupSurface {
                recentHistory.forEachIndexed { idx, item ->
                    if (idx > 0) GroupDivider(start = 46.dp)
                    val isSaved = item.norm in savedNorms
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPickWord(item.word) }
                            .padding(horizontal = 14.dp, vertical = 11.dp),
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
                    }
                }
            }
            }
        }
        Spacer(Modifier.height(extraBottomReserve))
        Spacer(Modifier.windowInsetsBottomHeight(WindowInsets.ime))
    }
}

@Composable
private fun QuickMissedBody(
    query: String,
    suggestions: List<DictSuggestion>,
    onPick: (String) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Outlined.SearchOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(30.dp),
        )
        Text(
            text = "未找到 “$query”",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        if (suggestions.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            GroupSurface {
                suggestions.take(6).forEachIndexed { idx, sug ->
                    if (idx > 0) GroupDivider(start = 16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPick(sug.word) }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = sug.word,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        if (sug.brief.isNotBlank()) {
                            Text(
                                text = sug.brief,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        } else {
            Text(
                text = "极冷门专科词可结合浏览器或 AI 检索",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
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
