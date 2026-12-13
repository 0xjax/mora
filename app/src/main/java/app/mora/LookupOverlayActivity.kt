@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)

package app.mora

import android.content.ClipboardManager
import android.content.Intent
import android.os.Bundle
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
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
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.entry.DictEntryContent
import app.mora.ui.theme.MoraTheme
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 跨应用透明悬浮瞬查 Activity：
 *   - 接收系统 `ACTION_PROCESS_TEXT` / `ACTION_SEND` 划词直查；
 *   - 接收控制中心磁贴 `EXTRA_START_IN_SEARCH_MODE` 弹出带输入联想的瞬查底卡；
 *   - 支持顶部把手跟手下滑关闭、卡片内实时改词联想与一键查剪贴板。
 */
class LookupOverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val startInSearchMode = intent?.getBooleanExtra(EXTRA_START_IN_SEARCH_MODE, false) == true
        val initialWord = extractSelectedText(intent)
        if (initialWord.isBlank() && !startInSearchMode) {
            finish()
            return
        }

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
                syncWindowBackground = false,
            ) {
                OverlayLookupCard(
                    deps = deps,
                    initialWord = initialWord,
                    startInSearchMode = startInSearchMode,
                    onDismiss = { finish() },
                    onOpenInMain = { word ->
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

    private fun extractSelectedText(intent: Intent?): String {
        val raw = intent?.getCharSequenceExtra(Intent.EXTRA_PROCESS_TEXT)?.toString()
            ?: intent?.getStringExtra(Intent.EXTRA_TEXT)
            ?: return ""
        return raw.trim().lineSequence().firstOrNull().orEmpty().trim().take(80)
    }

    companion object {
        const val EXTRA_START_IN_SEARCH_MODE = "mora_overlay_search_mode"
    }
}

@Composable
private fun OverlayLookupCard(
    deps: AppDependencies,
    initialWord: String,
    startInSearchMode: Boolean,
    onDismiss: () -> Unit,
    onOpenInMain: (String) -> Unit,
) {
    val context = LocalContext.current
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val pronState by deps.pronunciationPlayer.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val containerHeightPx = LocalWindowInfo.current.containerSize.height
    val maxBodyHeight = with(density) { (containerHeightPx * 0.58f).toDp() }.coerceIn(220.dp, 520.dp)
    val dismissThresholdPx = with(density) { 96.dp.toPx() }
    val dismissDistancePx = with(density) { 420.dp.toPx() }
    val dragOffsetY = remember { Animatable(0f) }

    val stack = remember { mutableStateListOf<String>() }
    var currentQuery by remember { mutableStateOf(initialWord) }
    var result by remember { mutableStateOf<LookupResult?>(null) }
    var resultVersion by remember { mutableLongStateOf(0L) }
    var notice by remember { mutableStateOf<String?>(null) }
    var editingQuery by remember { mutableStateOf(startInSearchMode || initialWord.isBlank()) }
    var queryDraft by remember { mutableStateOf(initialWord) }
    var draftSuggestions by remember { mutableStateOf<List<DictSuggestion>>(emptyList()) }
    val searchFocusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    // 仅在首次并发拉起本地用户库，绝不阻塞查词热路径
    LaunchedEffect(Unit) {
        deps.userDatabase.warmUpIfNeeded()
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
        scope.launch {
            dragOffsetY.animateTo(dismissDistancePx, animationSpec = tween(160))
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .drawBehind {
                val progress = (dragOffsetY.value / dismissDistancePx).coerceIn(0f, 1f)
                drawRect(Color.Black.copy(alpha = 0.42f * (1f - progress)))
            }
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = ::dismissSmoothly,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .graphicsLayer {
                    translationY = dragOffsetY.value
                }
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                ),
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
                                text = "Mora 瞬查",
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
                                    if (editingQuery) queryDraft = currentQuery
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
                                    contentDescription = "关闭",
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }

                // 卡片内轻量搜索输入栏 + 即时联想（控制中心磁贴唤起时默认展开）
                AnimatedVisibility(visible = editingQuery) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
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

                        if (draftSuggestions.isNotEmpty()) {
                            GroupSurface {
                                draftSuggestions.forEachIndexed { idx, sug ->
                                    if (idx > 0) GroupDivider(start = 14.dp)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable { jumpWord(sug.word) }
                                            .padding(horizontal = 14.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        Text(
                                            text = sug.word,
                                            style = MaterialTheme.typography.titleSmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        if (sug.brief.isNotBlank()) {
                                            Text(
                                                text = sug.brief,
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

                // 词条正文区（最大 58% 屏高，横屏/小屏自适应不溢出）
                if (result != null || currentQuery.isNotBlank()) {
                    key(resultVersion) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                                Text("${sug.word}  ${sug.brief}", maxLines = 1)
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
