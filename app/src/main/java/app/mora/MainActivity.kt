package app.mora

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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.drawable.toDrawable
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import app.mora.data.AppDependencies
import app.mora.data.LocalAppDependencies
import app.mora.data.store.ThemeMode
import app.mora.ui.lookup.LookupScreen
import app.mora.ui.lookup.LookupViewModel
import app.mora.ui.settings.SettingsSheet
import app.mora.ui.theme.MoraTheme
import app.mora.ui.theme.themeBackgroundColor
import app.mora.ui.wordbook.WordbookScreen

class MainActivity : ComponentActivity() {
    private val pendingLookupWord = mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        applyWindowBackground()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val deps = AppDependencies.get(applicationContext)
        setContent {
            MoraRoot(
                deps = deps,
                externalWord = pendingLookupWord.value,
                onExternalWordConsumed = { pendingLookupWord.value = null },
            )
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val word = intent?.getStringExtra(EXTRA_LOOKUP_WORD)?.trim()
        if (!word.isNullOrEmpty()) {
            pendingLookupWord.value = word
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
    }
}

@Composable
private fun MoraRoot(
    deps: AppDependencies,
    externalWord: String?,
    onExternalWordConsumed: () -> Unit,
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
                MoraNavHost(
                    deps = deps,
                    externalWord = externalWord,
                    onExternalWordConsumed = onExternalWordConsumed,
                )
            }
        }
    }
}

@Composable
private fun MoraNavHost(
    deps: AppDependencies,
    externalWord: String?,
    onExternalWordConsumed: () -> Unit,
) {
    val navController = rememberNavController()
    val lookupViewModel: LookupViewModel = viewModel(factory = LookupViewModel.Factory(deps))
    var showSettings by remember { mutableStateOf(false) }

    LaunchedEffect(externalWord) {
        if (!externalWord.isNullOrBlank()) {
            navController.popBackStack("lookup", inclusive = false)
            lookupViewModel.submitQuery(externalWord, pushStack = false)
            onExternalWordConsumed()
        }
    }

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
                onOpenWordbook = { navController.navigate("wordbook") },
                onOpenSettings = { showSettings = true },
            )
        }
        composable("wordbook") {
            WordbookScreen(
                onBack = { navController.popBackStack() },
                onSelectWord = { word ->
                    lookupViewModel.submitQuery(word, pushStack = false)
                    navController.popBackStack()
                },
                onOpenSettings = { showSettings = true },
            )
        }
    }

    if (showSettings) {
        SettingsSheet(onDismiss = { showSettings = false })
    }
}
