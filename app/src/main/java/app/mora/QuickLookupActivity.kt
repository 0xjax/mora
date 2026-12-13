@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.mora

import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.core.model.DictEntry
import app.mora.core.model.DictSuggestion
import app.mora.core.model.LookupResult
import app.mora.core.search.WordNormalizer
import app.mora.data.AppDependencies
import app.mora.data.audio.PronunciationState
import app.mora.data.store.HistoryItem
import app.mora.data.store.MoraSettings
import app.mora.data.store.PronAccent
import app.mora.data.store.SearchBarPlacement
import app.mora.data.store.ThemeMode
import app.mora.ui.entry.DictEntryContent
import app.mora.ui.theme.MoraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.abs

private enum class QuickLaunchMode { SEARCH, RANDOM }

private data class QuickLaunchRequest(
    val mode: QuickLaunchMode,
    val seq: Long,
)

/**
 * 桌面小组件与控制中心磁贴专用的独立透明悬浮快捷查词窗：
 *   - 独立任务栈（`taskAffinity` + `excludeFromRecents`），绝不拉起或覆盖主应用阅读上下文；
 *   - 保留桌面壁纸呼吸感（Android 12+ 自动启用轻度背景模糊，低版本与省电模式下优雅回退柔暗幕）；
 *   - 自动跟随「搜索框置底 / 置顶」偏好：置底贴键盘上方且联想倒序零跳动，置顶呈 Spotlight 风格；
 *   - 查完下滑/上滑或点外秒回桌面，需要深度阅读或管理词本时一键「在 Mora 中打开」。
 */
class QuickLookupActivity : ComponentActivity() {
    private val requestSeq = AtomicLong(0L)
    private val launchRequest = mutableStateOf(QuickLaunchRequest(QuickLaunchMode.SEARCH, 1L))
    private val clipboardCandidate = mutableStateOf<String?>(null)
    private var lastSeenClipTimestamp = Long.MIN_VALUE

    private lateinit var blurController: OverlayBlurController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        disableOverlayTransitions()

        blurController = OverlayBlurController(this).also { it.attach() }
        applyLaunchIntent(intent)

        val deps = AppDependencies.get(applicationContext)
        deps.startBackgroundWarmUp()

        setContent {
            val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
            val blurActive by blurController.isBlurActive
            val darkTheme = when (settings.themeMode) {
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
            }
            MoraTheme(
                darkTheme = darkTheme,
                colorSource = settings.colorSource,
                pureBlack = settings.pureBlack,
                syncWindowBackground = false,
            ) {
                QuickLookupOverlay(
                    deps = deps,
                    request = launchRequest.value,
                    blurActive = blurActive,
                    clipboardCandidate = clipboardCandidate.value,
                    onDismissClipboardCandidate = { clipboardCandidate.value = null },
                    onDismiss = {
                        blurController.clear()
                        finish()
                        disableOverlayTransitions()
                    },
                    onOpenInMain = { word ->
                        blurController.clear()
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
                        disableOverlayTransitions()
                    },
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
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
        if (::blurController.isInitialized) {
            blurController.detach()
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

    companion object {
        const val ACTION_SEARCH = "app.mora.action.OVERLAY_SEARCH"
        const val ACTION_RANDOM = "app.mora.action.OVERLAY_RANDOM"
    }
}

@Composable
private fun QuickLookupOverlay(
    deps: AppDependencies,
    request: QuickLaunchRequest,
    blurActive: Boolean,
    clipboardCandidate: String?,
    onDismissClipboardCandidate: () -> Unit,
    onDismiss: () -> Unit,
    onOpenInMain: (String) -> Unit,
) {
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val history by deps.userDatabase.history.collectAsStateWithLifecycle()
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val pronState by deps.pronunciationPlayer.state.collectAsStateWithLifecycle()

    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val searchFocusRequester = remember { FocusRequester() }
    val containerHeightPx = LocalWindowInfo.current.containerSize.height
    val maxCardHeight = with(density) { (containerHeightPx * 0.62f).toDp() }.coerceIn(240.dp, 560.dp)

    val isBottom = settings.searchBarPlacement == SearchBarPlacement.BOTTOM
    val enterSlidePx = with(density) { 40.dp.toPx() }
    val dismissThresholdPx = with(density) { 88.dp.toPx() }
    val dismissDistancePx = with(density) { 420.dp.toPx() }
    val enterProgress = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    var dismissing by remember { mutableStateOf(false) }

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
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 480f),
        )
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
    val recentChips = remember(history) { history.take(6) }
    val showSuggestions = searchFocused && queryEditedSinceLookup && suggestions.isNotEmpty()
    val showResultCard = result != null && !showSuggestions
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

    fun lookupRandomWord(pushStack: Boolean) {
        keyboard?.hide()
        focusManager.clearFocus()
        scope.launch {
            val picked = deps.dictionaryEngine.randomWord() ?: return@launch
            executeLookup(picked, pushStack = pushStack)
        }
    }

    fun dismissSmoothly(stopAudio: Boolean = true) {
        if (dismissing) return
        dismissing = true
        keyboard?.hide()
        focusManager.clearFocus()
        if (stopAudio) {
            deps.pronunciationPlayer.stop()
        }
        scope.launch {
            enterProgress.animateTo(0f, animationSpec = tween(140))
            onDismiss()
        }
    }

    // 响应桌面组件/磁贴的新一轮唤起（支持 singleTask 复用）
    LaunchedEffect(request.seq) {
        stack.clear()
        suggestions = emptyList()
        notice = null
        dragOffsetY.snapTo(0f)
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
                val picked = deps.dictionaryEngine.randomWord()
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
        suggestions = deps.dictionaryEngine.suggestPrefix(raw, limit = 8)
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

    BackHandler {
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

            else -> dismissSmoothly()
        }
    }

    val dragState = rememberDraggableState { delta ->
        scope.launch {
            val next = if (isBottom) {
                (dragOffsetY.value + delta).coerceAtLeast(0f)
            } else {
                (dragOffsetY.value + delta).coerceAtMost(0f)
            }
            dragOffsetY.snapTo(next)
        }
    }

    val handleDragStopped: suspend (Float) -> Unit = { velocity ->
        val shouldDismiss = if (isBottom) {
            dragOffsetY.value > dismissThresholdPx || velocity > 850f
        } else {
            dragOffsetY.value < -dismissThresholdPx || velocity < -850f
        }
        if (shouldDismiss) {
            dismissing = true
            keyboard?.hide()
            focusManager.clearFocus()
            deps.pronunciationPlayer.stop()
            val target = if (isBottom) dismissDistancePx else -dismissDistancePx
            dragOffsetY.animateTo(target, animationSpec = tween(150))
            onDismiss()
        } else {
            dragOffsetY.animateTo(
                0f,
                animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
            )
        }
    }

    val scrimTargetAlpha = if (blurActive) 0.28f else 0.44f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = enterProgress.value.coerceIn(0f, 1f)
                val dragFade = 1f - (abs(dragOffsetY.value) / dismissDistancePx).coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = scrimTargetAlpha * p * dragFade))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = { dismissSmoothly() },
            ),
        contentAlignment = if (isBottom) Alignment.BottomCenter else Alignment.TopCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .graphicsLayer {
                    val p = enterProgress.value.coerceIn(0f, 1f)
                    val enterTranslation = (1f - p) * if (isBottom) enterSlidePx else -enterSlidePx
                    translationY = enterTranslation + dragOffsetY.value
                    alpha = p
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (!isBottom) {
                QuickSearchPill(
                    value = textFieldValue,
                    focused = searchFocused,
                    hasResult = result != null,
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
                    onRandom = { lookupRandomWord(pushStack = result != null) },
                    onRequestFocus = {
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                    },
                )
            }

            // 中央动态内容区：搜索框始终保持锚定，词条卡 / 联想列表 / 最近查词胶囊皆不引发搜索框跳动
            when {
                showSuggestions -> {
                    OverlaySuggestionPanel(
                        query = textFieldValue.text,
                        suggestions = suggestions,
                        reverseOrder = isBottom,
                        onPick = { picked -> executeLookup(picked, pushStack = true) },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }

                showResultCard -> {
                    val currentResult = result!!
                    QuickResultCard(
                        result = currentResult,
                        resultVersion = resultVersion,
                        settings = settings,
                        savedNorms = savedNorms,
                        note = activeSavedEntry?.note.orEmpty(),
                        pronState = pronState,
                        previousWord = stack.lastOrNull(),
                        notice = notice,
                        isBottomAnchored = isBottom,
                        maxCardHeight = maxCardHeight,
                        dragModifier = Modifier.draggable(
                            state = dragState,
                            orientation = Orientation.Vertical,
                            onDragStopped = { velocity -> scope.launch { handleDragStopped(velocity) } },
                        ),
                        onPopStack = {
                            if (stack.isNotEmpty()) {
                                val prev = stack.removeAt(stack.lastIndex)
                                executeLookup(prev, pushStack = false)
                            }
                        },
                        onRandom = { lookupRandomWord(pushStack = true) },
                        onOpenInMain = { onOpenInMain(activeWord) },
                        onDismiss = { dismissSmoothly() },
                        onPronounce = deps.pronunciationPlayer::speak,
                        onToggleSave = ::toggleSave,
                        onJumpWord = { next -> executeLookup(next, pushStack = true) },
                        onSaveNote = ::saveNote,
                        onNotice = { notice = it },
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }

                else -> {
                    QuickIdleStrip(
                        clipboardWord = visibleClipboardWord,
                        recentHistory = recentChips,
                        onPickWord = { picked -> executeLookup(picked, pushStack = false) },
                        onPickClipboard = { clip ->
                            onDismissClipboardCandidate()
                            executeLookup(clip, pushStack = false)
                        },
                        onDismissClipboard = onDismissClipboardCandidate,
                    )
                }
            }

            if (isBottom) {
                QuickSearchPill(
                    value = textFieldValue,
                    focused = searchFocused,
                    hasResult = result != null,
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
                    onRandom = { lookupRandomWord(pushStack = result != null) },
                    onRequestFocus = {
                        searchFocusRequester.requestFocus()
                        keyboard?.show()
                    },
                )
            }
        }
    }
}

@Composable
private fun QuickSearchPill(
    value: TextFieldValue,
    focused: Boolean,
    hasResult: Boolean,
    focusRequester: FocusRequester,
    onFocusChanged: (Boolean) -> Unit,
    onValueChange: (TextFieldValue) -> Unit,
    onSubmit: () -> Unit,
    onClear: () -> Unit,
    onRandom: () -> Unit,
    onRequestFocus: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(
            width = 0.5.dp,
            color = if (focused) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            } else {
                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)
            },
        ),
        shadowElevation = 8.dp,
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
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
                IconButton(onClick = onClear, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清除输入",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(19.dp),
                    )
                }
            } else if (!hasResult) {
                IconButton(onClick = onRandom, modifier = Modifier.size(40.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Casino,
                        contentDescription = stringResource(R.string.action_random_word),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickIdleStrip(
    clipboardWord: String?,
    recentHistory: List<HistoryItem>,
    onPickWord: (String) -> Unit,
    onPickClipboard: (String) -> Unit,
    onDismissClipboard: () -> Unit,
) {
    if (clipboardWord == null && recentHistory.isEmpty()) return

    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (clipboardWord != null) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.secondaryContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                shadowElevation = 2.dp,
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
                    IconButton(
                        onClick = onDismissClipboard,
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

        if (recentHistory.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                contentPadding = PaddingValues(horizontal = 2.dp),
            ) {
                items(items = recentHistory, key = { it.norm }) { item ->
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.94f),
                        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                        shadowElevation = 2.dp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable { onPickWord(item.word) },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.History,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f),
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = item.word,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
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

@Composable
private fun QuickResultCard(
    result: LookupResult,
    resultVersion: Long,
    settings: MoraSettings,
    savedNorms: Set<String>,
    note: String,
    pronState: PronunciationState?,
    previousWord: String?,
    notice: String?,
    isBottomAnchored: Boolean,
    maxCardHeight: Dp,
    dragModifier: Modifier,
    onPopStack: () -> Unit,
    onRandom: () -> Unit,
    onOpenInMain: () -> Unit,
    onDismiss: () -> Unit,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onToggleSave: (DictEntry) -> Unit,
    onJumpWord: (String) -> Unit,
    onSaveNote: (String, String) -> Unit,
    onNotice: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = maxCardHeight),
        shape = MaterialTheme.shapes.extraLarge,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shadowElevation = 10.dp,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (isBottomAnchored) dragModifier else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (isBottomAnchored) {
                    DragHandlePill(modifier = Modifier.padding(top = 2.dp, bottom = 6.dp))
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (previousWord != null) {
                        Row(
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable(onClick = onPopStack)
                                .padding(horizontal = 6.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "上一个词",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = previousWord,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.widthIn(max = 128.dp),
                            )
                        }
                    } else {
                        Text(
                            text = stringResource(R.string.qs_tile_label),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(start = 2.dp),
                        )
                    }

                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = onRandom, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Casino,
                                contentDescription = stringResource(R.string.action_random_word),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(onClick = onOpenInMain, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                contentDescription = stringResource(R.string.action_open_in_mora),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                        IconButton(onClick = onDismiss, modifier = Modifier.size(38.dp)) {
                            Icon(
                                imageVector = Icons.Outlined.Close,
                                contentDescription = stringResource(R.string.common_close),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp),
                            )
                        }
                    }
                }
            }

            AnimatedVisibility(visible = notice != null, enter = fadeIn(), exit = fadeOut()) {
                notice?.let { msg ->
                    Surface(
                        shape = MaterialTheme.shapes.small,
                        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        )
                    }
                }
            }

            key(resultVersion) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f, fill = false)
                        .verticalScroll(rememberScrollState()),
                ) {
                    if (result.entries.isEmpty()) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.SearchOff,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(28.dp),
                            )
                            Text(
                                text = "未找到 “${result.query}”",
                                style = MaterialTheme.typography.titleSmall,
                            )
                            result.suggestions.take(4).forEach { sug ->
                                TextButton(onClick = { onJumpWord(sug.word) }) {
                                    Text("${sug.word}  ${sug.brief}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    } else {
                        DictEntryContent(
                            result = result,
                            settings = settings,
                            savedNorms = savedNorms,
                            note = note,
                            pronunciationState = pronState,
                            onPronounce = onPronounce,
                            onToggleSave = onToggleSave,
                            onJumpWord = onJumpWord,
                            onSaveNote = onSaveNote,
                            onNotice = onNotice,
                            compact = true,
                        )
                    }
                }
            }

            if (!isBottomAnchored) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(dragModifier)
                        .padding(top = 2.dp, bottom = 2.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    DragHandlePill()
                }
            }
        }
    }
}

@Composable
private fun DragHandlePill(modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .size(width = 36.dp, height = 4.dp)
            .background(
                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.36f),
                RoundedCornerShape(2.dp),
            ),
    )
}
