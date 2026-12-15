package app.mora

import android.app.SearchManager
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.mora.core.search.WordNormalizer
import app.mora.data.AppDependencies
import app.mora.data.LocalAppDependencies
import app.mora.data.store.ThemeMode
import app.mora.ui.adaptive.MoraSection
import app.mora.ui.adaptive.rememberMoraWindowLayout
import app.mora.ui.lookup.LookupScreen
import app.mora.ui.lookup.LookupViewModel
import app.mora.ui.lookup.WideWorkspaceScreen
import app.mora.ui.settings.SettingsSheet
import app.mora.ui.theme.MoraTheme
import app.mora.ui.theme.themeBackgroundColor
import app.mora.ui.wordbook.WordbookScreen
import java.util.concurrent.atomic.AtomicLong

private sealed interface MainCommand {
    val seq: Long

    data class LookupWord(val word: String, override val seq: Long) : MainCommand
    data class FocusSearch(val notice: String? = null, override val seq: Long) : MainCommand
    data class LookupRandom(override val seq: Long) : MainCommand
    data class OpenWordbook(override val seq: Long) : MainCommand
}

class MainActivity : ComponentActivity() {
    private val commandSeq = AtomicLong(0L)
    private val pendingCommand = mutableStateOf<MainCommand?>(null)
    private val clipboardCandidate = mutableStateOf<String?>(null)

    private var pendingExplicitClipboardLookup = false
    private var lastSeenClipTimestamp = Long.MIN_VALUE

    override fun onCreate(savedInstanceState: Bundle?) {
        applyWindowBackground()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val deps = AppDependencies.get(applicationContext)
        deps.startBackgroundWarmUp()
        setContent {
            MoraRoot(
                deps = deps,
                pendingCommand = pendingCommand.value,
                onCommandConsumed = { consumed ->
                    if (pendingCommand.value?.seq == consumed.seq) {
                        pendingCommand.value = null
                    }
                },
                clipboardCandidate = clipboardCandidate.value,
                onDismissClipboardCandidate = { clipboardCandidate.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) return

        // Android 10+ 要求窗口真正获得焦点后再读剪贴板，否则会静默返回空
        if (pendingExplicitClipboardLookup) {
            pendingExplicitClipboardLookup = false
            val candidate = readClipboardText()?.let(WordNormalizer::extractClipboardCandidate)
            if (candidate != null) {
                clipboardCandidate.value = null
                pendingCommand.value = MainCommand.LookupWord(candidate, commandSeq.incrementAndGet())
            } else {
                pendingCommand.value = MainCommand.FocusSearch(
                    notice = "剪贴板暂无适合查词的英文或中文短语",
                    seq = commandSeq.incrementAndGet(),
                )
            }
            return
        }

        // 克制检测：仅在开启开关且剪贴板时间戳变化时读取一次，杜绝切回 App 反复触发系统粘贴提示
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

        val candidate = readClipboardText()?.let(WordNormalizer::extractClipboardCandidate)
        clipboardCandidate.value = candidate
    }

    private fun readClipboardText(): String? = runCatching {
        val cm = getSystemService(ClipboardManager::class.java) ?: return null
        val clip = cm.primaryClip ?: return null
        if (clip.itemCount <= 0) return null
        clip.getItemAt(0)?.coerceToText(this)?.toString()
    }.getOrNull()

    private fun handleIntent(intent: Intent?) {
        if (intent == null) return
        when (intent.action) {
            ACTION_QUICK_SEARCH -> {
                pendingCommand.value = MainCommand.FocusSearch(seq = commandSeq.incrementAndGet())
                return
            }

            ACTION_CLIPBOARD_LOOKUP -> {
                pendingExplicitClipboardLookup = true
                if (hasWindowFocus()) {
                    onWindowFocusChanged(true)
                }
                return
            }

            ACTION_RANDOM_LOOKUP -> {
                pendingCommand.value = MainCommand.LookupRandom(commandSeq.incrementAndGet())
                return
            }

            ACTION_OPEN_WORDBOOK -> {
                pendingCommand.value = MainCommand.OpenWordbook(commandSeq.incrementAndGet())
                return
            }

            Intent.ACTION_SEARCH -> {
                val query = intent.getStringExtra(SearchManager.QUERY)?.trim()
                if (!query.isNullOrEmpty()) {
                    pendingCommand.value = MainCommand.LookupWord(query, commandSeq.incrementAndGet())
                    return
                }
            }
        }

        val word = intent.getStringExtra(EXTRA_LOOKUP_WORD)?.trim()
        if (!word.isNullOrEmpty()) {
            pendingCommand.value = MainCommand.LookupWord(word, commandSeq.incrementAndGet())
        }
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
        const val EXTRA_LOOKUP_WORD = "mora_lookup_word"
        const val ACTION_QUICK_SEARCH = "app.mora.action.QUICK_SEARCH"
        const val ACTION_CLIPBOARD_LOOKUP = "app.mora.action.CLIPBOARD_LOOKUP"
        const val ACTION_RANDOM_LOOKUP = "app.mora.action.RANDOM_LOOKUP"
        const val ACTION_OPEN_WORDBOOK = "app.mora.action.OPEN_WORDBOOK"
    }
}

@Composable
private fun MoraRoot(
    deps: AppDependencies,
    pendingCommand: MainCommand?,
    onCommandConsumed: (MainCommand) -> Unit,
    clipboardCandidate: String?,
    onDismissClipboardCandidate: () -> Unit,
) {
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
            CompositionLocalProvider(LocalAppDependencies provides deps) {
                MoraAppShell(
                    deps = deps,
                    pendingCommand = pendingCommand,
                    onCommandConsumed = onCommandConsumed,
                    clipboardCandidate = clipboardCandidate,
                    onDismissClipboardCandidate = onDismissClipboardCandidate,
                )
            }
        }
    }
}

@Composable
private fun MoraAppShell(
    deps: AppDependencies,
    pendingCommand: MainCommand?,
    onCommandConsumed: (MainCommand) -> Unit,
    clipboardCandidate: String?,
    onDismissClipboardCandidate: () -> Unit,
) {
    val layout = rememberMoraWindowLayout()
    val lookupViewModel: LookupViewModel = viewModel(factory = LookupViewModel.Factory(deps))
    var activeSection by rememberSaveable { mutableStateOf(MoraSection.LOOKUP) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var focusTriggerSeq by remember { mutableLongStateOf(0L) }

    LaunchedEffect(pendingCommand) {
        val cmd = pendingCommand ?: return@LaunchedEffect
        when (cmd) {
            is MainCommand.LookupWord -> {
                showSettings = false
                activeSection = MoraSection.LOOKUP
                lookupViewModel.submitQuery(cmd.word, pushStack = false)
            }

            is MainCommand.FocusSearch -> {
                showSettings = false
                activeSection = MoraSection.LOOKUP
                cmd.notice?.let(lookupViewModel::setNotice)
                focusTriggerSeq = cmd.seq
            }

            is MainCommand.LookupRandom -> {
                showSettings = false
                activeSection = MoraSection.LOOKUP
                lookupViewModel.lookupRandom()
            }

            is MainCommand.OpenWordbook -> {
                showSettings = false
                activeSection = MoraSection.WORDBOOK
            }
        }
        onCommandConsumed(cmd)
    }

    if (layout.isTwoPane) {
        WideWorkspaceScreen(
            viewModel = lookupViewModel,
            layout = layout,
            activeSection = activeSection,
            onSelectSection = { activeSection = it },
            showSettings = showSettings,
            onShowSettingsChange = { showSettings = it },
            focusTriggerSeq = focusTriggerSeq,
            clipboardCandidate = clipboardCandidate,
            onDismissClipboardCandidate = onDismissClipboardCandidate,
        )
    } else {
        CompactMoraHost(
            lookupViewModel = lookupViewModel,
            activeSection = activeSection,
            onSelectSection = { activeSection = it },
            showSettings = showSettings,
            onShowSettingsChange = { showSettings = it },
            focusTriggerSeq = focusTriggerSeq,
            clipboardCandidate = clipboardCandidate,
            onDismissClipboardCandidate = onDismissClipboardCandidate,
        )
    }
}

@Composable
private fun CompactMoraHost(
    lookupViewModel: LookupViewModel,
    activeSection: MoraSection,
    onSelectSection: (MoraSection) -> Unit,
    showSettings: Boolean,
    onShowSettingsChange: (Boolean) -> Unit,
    focusTriggerSeq: Long,
    clipboardCandidate: String?,
    onDismissClipboardCandidate: () -> Unit,
) {
    val navController = rememberNavController()
    val currentSection by rememberUpdatedState(activeSection)
    val currentOnSelectSection by rememberUpdatedState(onSelectSection)
    val syncGuard = remember { object { var syncingFromSection = false } }

    NavHost(
        navController = navController,
        startDestination = "lookup",
        enterTransition = { slideInHorizontally(animationSpec = tween(280)) { it } },
        exitTransition = { slideOutHorizontally(animationSpec = tween(280)) { -it } },
        popEnterTransition = { slideInHorizontally(animationSpec = tween(260)) { -it } },
        popExitTransition = { slideOutHorizontally(animationSpec = tween(260)) { it } },
        predictivePopEnterTransition = { slideInHorizontally(animationSpec = tween(260)) { -it } },
        predictivePopExitTransition = { slideOutHorizontally(animationSpec = tween(260)) { it } },
    ) {
        composable("lookup") {
            LookupScreen(
                viewModel = lookupViewModel,
                focusTriggerSeq = focusTriggerSeq,
                clipboardCandidate = clipboardCandidate,
                onDismissClipboardCandidate = onDismissClipboardCandidate,
                onOpenWordbook = { onSelectSection(MoraSection.WORDBOOK) },
                onOpenSettings = { onShowSettingsChange(true) },
            )
        }
        composable("wordbook") {
            WordbookScreen(
                onBack = { navController.popBackStack() },
                onSelectWord = { word ->
                    lookupViewModel.submitQuery(word, pushStack = false)
                    navController.popBackStack()
                },
                onOpenSettings = { onShowSettingsChange(true) },
            )
        }
    }

    DisposableEffect(navController) {
        var skipNextInitial = navController.currentDestination?.route == "lookup" &&
            currentSection == MoraSection.WORDBOOK
        val listener = NavController.OnDestinationChangedListener { _, destination, _ ->
            if (skipNextInitial) {
                skipNextInitial = false
                return@OnDestinationChangedListener
            }
            if (syncGuard.syncingFromSection) return@OnDestinationChangedListener
            val routeSection = when (destination.route) {
                "wordbook" -> MoraSection.WORDBOOK
                "lookup" -> MoraSection.LOOKUP
                else -> null
            }
            if (routeSection != null && routeSection != currentSection) {
                currentOnSelectSection(routeSection)
            }
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }

    LaunchedEffect(activeSection) {
        val route = navController.currentDestination?.route
        syncGuard.syncingFromSection = true
        try {
            when (activeSection) {
                MoraSection.LOOKUP -> {
                    if (route != "lookup") {
                        navController.popBackStack("lookup", inclusive = false)
                    }
                }

                MoraSection.WORDBOOK -> {
                    if (route != "wordbook") {
                        navController.navigate("wordbook") { launchSingleTop = true }
                    }
                }
            }
        } finally {
            syncGuard.syncingFromSection = false
        }
    }

    if (showSettings) {
        SettingsSheet(onDismiss = { onShowSettingsChange(false) })
    }
}
