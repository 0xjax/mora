package app.mora

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.core.model.DictEntry
import app.mora.core.model.LookupResult
import app.mora.core.search.WordNormalizer
import app.mora.data.AppDependencies
import app.mora.data.store.ThemeMode
import app.mora.ui.entry.DictEntryContent
import app.mora.ui.theme.MoraTheme
import kotlinx.coroutines.launch

/**
 * 跨应用透明悬浮瞬查 Activity：接收系统 `ACTION_PROCESS_TEXT` / `ACTION_SEND`，
 * 不切出原阅读界面，底部浮出圆角卡片 0ms 呈现原生 TLD 释义、发音与收藏。
 */
class LookupOverlayActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)

        val initialWord = extractSelectedText(intent)
        if (initialWord.isBlank()) {
            finish()
            return
        }

        val deps = AppDependencies.get(applicationContext)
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
                    onDismiss = { finish() },
                    onOpenInMain = { word ->
                        startActivity(
                            Intent(this, MainActivity::class.java).apply {
                                putExtra(MainActivity.EXTRA_LOOKUP_WORD, word)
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
}

@Composable
private fun OverlayLookupCard(
    deps: AppDependencies,
    initialWord: String,
    onDismiss: () -> Unit,
    onOpenInMain: (String) -> Unit,
) {
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val playingAccent by deps.pronunciationPlayer.playingAccent.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    val stack = remember { mutableStateListOf<String>() }
    var currentQuery by remember { mutableStateOf(initialWord) }
    var result by remember { mutableStateOf<LookupResult?>(null) }

    LaunchedEffect(currentQuery) {
        deps.userDatabase.warmUp()
        val res = deps.dictionaryEngine.lookup(currentQuery)
        result = res
        val first = res.entries.firstOrNull()
        if (first != null) {
            deps.userDatabase.recordLookup(first.word, first.brief)
            if (settings.autoPronounce) {
                deps.pronunciationPlayer.speak(first.word, settings.primaryAccent)
            }
        }
    }

    BackHandler {
        if (stack.isNotEmpty()) {
            currentQuery = stack.removeAt(stack.lastIndex)
        } else {
            onDismiss()
        }
    }

    val activeWord = result?.entries?.firstOrNull()?.word ?: currentQuery
    val saved = remember(savedWords, activeWord) {
        val norm = WordNormalizer.normalizeKey(activeWord)
        savedWords.any { it.norm == norm }
    }

    fun jumpWord(next: String) {
        if (!next.equals(currentQuery, ignoreCase = true)) {
            stack.add(currentQuery)
            currentQuery = next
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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.42f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss,
            ),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(horizontal = 14.dp, vertical = 12.dp)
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
                // 顶部把手与操作行
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    if (stack.isNotEmpty()) {
                        IconButton(
                            onClick = { currentQuery = stack.removeAt(stack.lastIndex) },
                            modifier = Modifier.size(36.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Outlined.ArrowBack,
                                contentDescription = "上一个词",
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    } else {
                        Text(
                            text = "Mora",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }

                    Box(
                        modifier = Modifier
                            .size(width = 32.dp, height = 4.dp)
                            .background(
                                MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f),
                                RoundedCornerShape(2.dp),
                            ),
                    )

                    IconButton(onClick = onDismiss, modifier = Modifier.size(36.dp)) {
                        Icon(
                            imageVector = Icons.Outlined.Close,
                            contentDescription = "关闭",
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // 词条正文区（最大 58% 高度可滚动，不遮全屏）
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    val res = result
                    when {
                        res == null -> Spacer(Modifier.size(80.dp))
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
                                isSaved = saved,
                                note = "",
                                playingAccent = playingAccent,
                                onPronounce = deps.pronunciationPlayer::speak,
                                onToggleSave = ::toggleSave,
                                onJumpWord = ::jumpWord,
                                compact = true,
                            )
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
