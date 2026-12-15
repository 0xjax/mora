@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.mora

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
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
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
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.ContentPasteSearch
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.core.model.DictEntry
import app.mora.core.model.DictSuggestion
import app.mora.core.model.LookupResult
import app.mora.core.search.WordNormalizer
import app.mora.data.AppDependencies
import app.mora.data.store.ThemeMode
import app.mora.ui.adaptive.MoraHeightClass
import app.mora.ui.adaptive.rememberMoraWindowLayout
import app.mora.ui.entry.DictEntryContent
import app.mora.ui.theme.MoraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicLong

private data class OverlaySelectionRequest(
    val word: String,
    val startInSearchMode: Boolean,
    val seq: Long,
)

/**
 * 跨应用划词透明悬浮底卡 Activity：
 *   - 接收系统文本选中上下文菜单 `ACTION_PROCESS_TEXT`（「Mora 查词」）与 `ACTION_SEND` 划词直查；
 *   - 留在原阅读 App 任务栈顶部（`taskAffinity=""`），配合 Android 12+ 背后模糊与弹簧入场实现无感瞬查；
 *   - 支持顶部把手跟手下滑关闭、底栏改词（联想向上生长防输入框跳动）及一键查剪贴板。
 */
class LookupOverlayActivity : ComponentActivity() {
    private val requestSeq = AtomicLong(0L)
    private val selectionRequest = mutableStateOf(OverlaySelectionRequest("", false, 0L))
    private lateinit var blurController: OverlayBlurController

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        disableOverlayTransitions()

        val initial = parseIntent(intent)
        if (initial.word.isBlank() && !initial.startInSearchMode) {
            finish()
            disableOverlayTransitions()
            return
        }
        selectionRequest.value = initial
        if (initial.startInSearchMode) {
            @Suppress("DEPRECATION")
            window.setSoftInputMode(
                WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE,
            )
        }

        blurController = OverlayBlurController(this).also { it.attach() }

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
                OverlayLookupCard(
                    deps = deps,
                    request = selectionRequest.value,
                    blurActive = blurActive,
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
        val parsed = parseIntent(intent)
        if (parsed.word.isNotBlank() || parsed.startInSearchMode) {
            selectionRequest.value = parsed
        }
    }

    override fun onDestroy() {
        if (::blurController.isInitialized) {
            blurController.detach()
        }
        super.onDestroy()
    }

    private fun parseIntent(intent: Intent?): OverlaySelectionRequest {
        val startInSearchMode = intent?.getBooleanExtra(EXTRA_START_IN_SEARCH_MODE, false) == true
        val raw = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
        val word = WordNormalizer.sanitizeSelectedText(raw)
        return OverlaySelectionRequest(
            word = word,
            startInSearchMode = startInSearchMode,
            seq = requestSeq.incrementAndGet(),
        )
    }

    companion object {
        const val EXTRA_START_IN_SEARCH_MODE = "mora_overlay_search_mode"
    }
}

@Composable
private fun OverlayLookupCard(
    deps: AppDependencies,
    request: OverlaySelectionRequest,
    blurActive: Boolean,
    onDismiss: () -> Unit,
    onOpenInMain: (String) -> Unit,
) {
    val context = LocalContext.current
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val pronState by deps.pronunciationPlayer.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val layout = rememberMoraWindowLayout()
    val containerHeightPx = LocalWindowInfo.current.containerSize.height
    val minBodyHeight = if (layout.heightClass == MoraHeightClass.COMPACT) 160.dp else 200.dp
    val maxAllowedBodyHeight = if (layout.heightClass == MoraHeightClass.COMPACT) 260.dp else 560.dp
    val maxBodyHeight = with(density) { (containerHeightPx * 0.54f).toDp() }
        .coerceIn(minBodyHeight, maxAllowedBodyHeight)
    val enterSlidePx = with(density) { 44.dp.toPx() }
    val dismissThresholdPx = with(density) { 92.dp.toPx() }
    val dismissDistancePx = with(density) { 420.dp.toPx() }
    val enterProgress = remember { Animatable(0f) }
    val dragOffsetY = remember { Animatable(0f) }
    var dismissing by remember { mutableStateOf(false) }

    val stack = remember { mutableStateListOf<String>() }
    var currentQuery by remember { mutableStateOf(request.word) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var resultVersion by remember { mutableLongStateOf(0L) }
    var notice by remember { mutableStateOf<String?>(null) }
    var editingQuery by remember { mutableStateOf(request.startInSearchMode || request.word.isBlank()) }
    var queryDraft by remember { mutableStateOf(request.word) }
    var draftSuggestions by remember { mutableStateOf<List<DictSuggestion>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // 仅在首次并发拉起本地用户库，并执行轻盈弹簧入场，绝不阻塞查词热路径
    LaunchedEffect(Unit) {
        deps.userDatabase.warmUpIfNeeded()
        enterProgress.animateTo(
            targetValue = 1f,
            animationSpec = spring(dampingRatio = 0.84f, stiffness = 480f),
        )
    }

    LaunchedEffect(request.seq) {
        if (request.word.isNotBlank()) {
            currentQuery = request.word
            queryDraft = request.word
            editingQuery = false
            draftSuggestions = emptyList()
        } else if (request.startInSearchMode) {
            editingQuery = true
        }
    }

    LaunchedEffect(currentQuery) {
        if (currentQuery.isBlank()) return@LaunchedEffect
        val res = deps.dictionaryEngine.lookup(currentQuery)
        result = res
        resultVersion++
        val first = res.entries.firstOrNull()
        if (first != null) {
            scope.launch { deps.userDatabase.recordLookup(first.word, first.brief) }
            if (settings.autoPronounce) {
                deps.pronunciationPlayer.speak(first.word, settings.primaryAccent)
            }
        }
    }

    LaunchedEffect(editingQuery, queryDraft) {
        if (!editingQuery || queryDraft.isBlank()) {
            draftSuggestions = emptyList()
            return@LaunchedEffect
        }
        draftSuggestions = deps.dictionaryEngine.suggestPrefix(queryDraft, limit = 6)
    }

    LaunchedEffect(notice) {
        if (notice != null) {
            delay(1800L)
            notice = null
        }
    }

    LaunchedEffect(editingQuery) {
        if (editingQuery) {
            if (currentQuery.isNotBlank() && queryDraft.isBlank()) {
                queryDraft = currentQuery
            }
            searchFocusRequester.requestFocus()
            keyboard?.show()
        }
    }

    fun dismissSmoothly() {
        if (dismissing) return
        dismissing = true
        keyboard?.hide()
        deps.pronunciationPlayer.stop()
        scope.launch {
            enterProgress.animateTo(0f, animationSpec = tween(140))
            onDismiss()
        }
    }

    BackHandler {
        when {
            editingQuery && result != null -> {
                editingQuery = false
                keyboard?.hide()
            }

            stack.isNotEmpty() -> {
                currentQuery = stack.removeAt(stack.lastIndex)
            }

            else -> dismissSmoothly()
        }
    }

    val savedNorms = remember(savedWords) {
        savedWords.mapTo(HashSet(savedWords.size * 2)) { it.norm }
    }
    val activeWord = result?.entries?.firstOrNull()?.word ?: currentQuery
    val activeSavedEntry = remember(savedWords, activeWord) {
        if (activeWord.isBlank()) return@remember null
        val norm = WordNormalizer.normalizeKey(activeWord)
        savedWords.firstOrNull { it.norm == norm }
    }

    fun jumpWord(next: String) {
        val clean = next.trim()
        if (clean.isEmpty()) return
        editingQuery = false
        draftSuggestions = emptyList()
        keyboard?.hide()
        if (currentQuery.isNotBlank() && !clean.equals(currentQuery, ignoreCase = true)) {
            stack.add(currentQuery)
        }
        currentQuery = clean
        queryDraft = clean
    }

    fun lookupFromClipboard() {
        val raw = runCatching {
            val cm = context.getSystemService(ClipboardManager::class.java) ?: return@runCatching null
            val clip = cm.primaryClip ?: return@runCatching null
            if (clip.itemCount > 0) clip.getItemAt(0)?.coerceToText(context)?.toString() else null
        }.getOrNull()
        val candidate = WordNormalizer.extractClipboardCandidate(raw)
        if (candidate != null) {
            jumpWord(candidate)
        } else {
            notice = "剪贴板暂无可查词条"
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

    val dragState = rememberDraggableState { delta ->
        scope.launch {
            val next = (dragOffsetY.value + delta).coerceAtLeast(0f)
            dragOffsetY.snapTo(next)
        }
    }

    val scrimTargetAlpha = if (blurActive) 0.28f else 0.44f

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val p = enterProgress.value.coerceIn(0f, 1f)
                val dragFade = 1f - (dragOffsetY.value / dismissDistancePx).coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = scrimTargetAlpha * p * dragFade))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::dismissSmoothly,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal)),
                )
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .widthIn(max = 560.dp)
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .graphicsLayer {
                    val p = enterProgress.value.coerceIn(0f, 1f)
                    translationY = (1f - p) * enterSlidePx + dragOffsetY.value
                    alpha = p
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // 改词联想浮层独立浮于底卡正上方（倒序贴底），杜绝输入过程中输入框上下跳动
            AnimatedVisibility(visible = editingQuery && draftSuggestions.isNotEmpty()) {
                OverlaySuggestionPanel(
                    query = queryDraft,
                    suggestions = draftSuggestions,
                    reverseOrder = true,
                    onPick = ::jumpWord,
                    maxHeight = 220.dp,
                )
            }

            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f, fill = false),
                shape = MaterialTheme.shapes.extraLarge,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                shadowElevation = 8.dp,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    // 顶部把手与操作行（整条支持跟手下滑关闭）
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .draggable(
                                state = dragState,
                                orientation = Orientation.Vertical,
                                onDragStopped = { velocity ->
                                    scope.launch {
                                        if (dragOffsetY.value > dismissThresholdPx || velocity > 900f) {
                                            dismissing = true
                                            keyboard?.hide()
                                            deps.pronunciationPlayer.stop()
                                            dragOffsetY.animateTo(dismissDistancePx, animationSpec = tween(150))
                                            onDismiss()
                                        } else {
                                            dragOffsetY.animateTo(
                                                0f,
                                                animationSpec = spring(dampingRatio = 0.72f, stiffness = 420f),
                                            )
                                        }
                                    }
                                },
                            ),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Box(
                            modifier = Modifier
                                .padding(top = 2.dp, bottom = 6.dp)
                                .size(width = 36.dp, height = 4.dp)
                                .background(
                                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.38f),
                                    RoundedCornerShape(2.dp),
                                ),
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            if (stack.isNotEmpty()) {
                                IconButton(
                                    onClick = { currentQuery = stack.removeAt(stack.lastIndex) },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                        contentDescription = "上一个词",
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                            } else {
                                Text(
                                    text = stringResource(R.string.qs_tile_label),
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                            }

                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = ::lookupFromClipboard,
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.ContentPasteSearch,
                                        contentDescription = "查剪贴板",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        editingQuery = !editingQuery
                                        if (editingQuery) {
                                            queryDraft = currentQuery
                                        } else {
                                            keyboard?.hide()
                                        }
                                    },
                                    modifier = Modifier.size(40.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.Search,
                                        contentDescription = "改词再查",
                                        tint = if (editingQuery) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        },
                                        modifier = Modifier.size(20.dp),
                                    )
                                }
                                IconButton(onClick = ::dismissSmoothly, modifier = Modifier.size(40.dp)) {
                                    Icon(
                                        imageVector = Icons.Outlined.Close,
                                        contentDescription = stringResource(R.string.common_close),
                                        modifier = Modifier.size(20.dp),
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

                    // 词条正文区（改词输入时收起，保证底卡与输入框始终贴合键盘零跳动）
                    if (!editingQuery && (result != null || currentQuery.isNotBlank())) {
                        key(resultVersion) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f, fill = false)
                                    .heightIn(max = maxBodyHeight)
                                    .verticalScroll(rememberScrollState()),
                            ) {
                                val res = result
                                when {
                                    res == null -> Spacer(Modifier.height(100.dp))
                                    res.entries.isEmpty() -> {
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
                                                text = "未找到 “${res.query}”",
                                                style = MaterialTheme.typography.titleSmall,
                                            )
                                            res.suggestions.take(4).forEach { sug ->
                                                TextButton(onClick = { jumpWord(sug.word) }) {
                                                    Text(
                                                        text = "${sug.word}  ${sug.brief}",
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    else -> {
                                        DictEntryContent(
                                            result = res,
                                            settings = settings,
                                            savedNorms = savedNorms,
                                            note = activeSavedEntry?.note.orEmpty(),
                                            pronunciationState = pronState,
                                            onPronounce = deps.pronunciationPlayer::speak,
                                            onPronounceSentence = deps.pronunciationPlayer::speakSentence,
                                            onToggleSave = ::toggleSave,
                                            onJumpWord = ::jumpWord,
                                            onSaveNote = ::saveNote,
                                            onNotice = { notice = it },
                                            compact = true,
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // 卡片内轻量搜索输入栏（锚定在底卡底部，联想浮在卡外上方，输入零跳动）
                    AnimatedVisibility(visible = editingQuery) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp)
                                    .padding(start = 14.dp, end = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                                    if (queryDraft.isEmpty()) {
                                        Text(
                                            text = stringResource(R.string.search_placeholder),
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                        )
                                    }
                                    BasicTextField(
                                        value = queryDraft,
                                        onValueChange = { queryDraft = it },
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
                                        keyboardActions = KeyboardActions(onSearch = { jumpWord(queryDraft) }),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .focusRequester(searchFocusRequester),
                                    )
                                }
                                TextButton(
                                    onClick = { jumpWord(queryDraft) },
                                    enabled = queryDraft.isNotBlank(),
                                ) {
                                    Text("查词")
                                }
                            }
                        }
                    }

                    if (!editingQuery) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            TextButton(onClick = { onOpenInMain(activeWord) }) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.size(6.dp))
                                Text(stringResource(R.string.action_open_in_mora))
                            }
                        }
                    }
                }
            }
        }
    }
}
