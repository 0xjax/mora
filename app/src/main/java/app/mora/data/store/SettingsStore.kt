package app.mora.data.store

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }

enum class ColorSource { WALLPAPER, TEAL, BLUE, BRAND, VIOLET, AMBER }

enum class PronAccent(val code: String, val label: String) {
    US("us", "美"),
    UK("uk", "英"),
}

enum class SearchBarPlacement { BOTTOM, TOP }

enum class RandomWordRange(val maxRank: Int?) {
    HIGH_FREQUENCY(2_000),
    COMMON(5_000),
    EXTENDED(12_000),
    ALL(null),
}

data class MoraSettings(
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    val colorSource: ColorSource = ColorSource.TEAL,
    val pureBlack: Boolean = false,
    val primaryAccent: PronAccent = PronAccent.US,
    val autoPronounce: Boolean = false,
    val autoFocusSearch: Boolean = false,
    val clipboardQuickLookup: Boolean = true,
    val showLookupMetrics: Boolean = false,
    val searchBarPlacement: SearchBarPlacement = SearchBarPlacement.BOTTOM,
    val randomWordRange: RandomWordRange = RandomWordRange.EXTENDED,
    val showExams: Boolean = true,
    val showSenseRatio: Boolean = true,
    val showLdoce: Boolean = true,
    val showCoca: Boolean = true,
    val showEpfd: Boolean = true,
    val showWebDefs: Boolean = true,
    val eudicCategoryId: String = "0",
    val eudicCategoryName: String = "默认生词本",
)

/**
 * 全局轻量偏好存储（同步到 StateFlow，设置变更即刻生效且不重建 Activity）。
 */
class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(read())
    val state: StateFlow<MoraSettings> = _state.asStateFlow()

    fun current(): MoraSettings = _state.value

    fun update(transform: (MoraSettings) -> MoraSettings) {
        val next = transform(_state.value)
        if (next == _state.value) return
        _state.value = next
        prefs.edit {
            putString(KEY_THEME, next.themeMode.name)
            putString(KEY_COLOR, next.colorSource.name)
            putBoolean(KEY_PURE_BLACK, next.pureBlack)
            putString(KEY_ACCENT, next.primaryAccent.name)
            putBoolean(KEY_AUTO_PRON, next.autoPronounce)
            putBoolean(KEY_AUTO_FOCUS, next.autoFocusSearch)
            putBoolean(KEY_CLIPBOARD_QUICK, next.clipboardQuickLookup)
            putBoolean(KEY_SHOW_METRICS, next.showLookupMetrics)
            putString(KEY_SEARCH_POS, next.searchBarPlacement.name)
            putString(KEY_RANDOM_RANGE, next.randomWordRange.name)
            putBoolean(KEY_SHOW_EXAMS, next.showExams)
            putBoolean(KEY_SHOW_RATIO, next.showSenseRatio)
            putBoolean(KEY_SHOW_LDOCE, next.showLdoce)
            putBoolean(KEY_SHOW_COCA, next.showCoca)
            putBoolean(KEY_SHOW_EPFD, next.showEpfd)
            putBoolean(KEY_SHOW_WEB, next.showWebDefs)
            putString(KEY_EUDIC_CAT_ID, next.eudicCategoryId)
            putString(KEY_EUDIC_CAT_NAME, next.eudicCategoryName)
        }
    }

    private fun read(): MoraSettings = MoraSettings(
        themeMode = enumOrDefault(prefs.getString(KEY_THEME, null), ThemeMode.SYSTEM),
        colorSource = enumOrDefault(prefs.getString(KEY_COLOR, null), ColorSource.TEAL),
        pureBlack = prefs.getBoolean(KEY_PURE_BLACK, false),
        primaryAccent = enumOrDefault(prefs.getString(KEY_ACCENT, null), PronAccent.US),
        autoPronounce = prefs.getBoolean(KEY_AUTO_PRON, false),
        autoFocusSearch = prefs.getBoolean(KEY_AUTO_FOCUS, false),
        clipboardQuickLookup = prefs.getBoolean(KEY_CLIPBOARD_QUICK, true),
        showLookupMetrics = prefs.getBoolean(KEY_SHOW_METRICS, false),
        searchBarPlacement = enumOrDefault(prefs.getString(KEY_SEARCH_POS, null), SearchBarPlacement.BOTTOM),
        randomWordRange = enumOrDefault(prefs.getString(KEY_RANDOM_RANGE, null), RandomWordRange.EXTENDED),
        showExams = prefs.getBoolean(KEY_SHOW_EXAMS, true),
        showSenseRatio = prefs.getBoolean(KEY_SHOW_RATIO, true),
        showLdoce = prefs.getBoolean(KEY_SHOW_LDOCE, true),
        showCoca = prefs.getBoolean(KEY_SHOW_COCA, true),
        showEpfd = prefs.getBoolean(KEY_SHOW_EPFD, true),
        showWebDefs = prefs.getBoolean(KEY_SHOW_WEB, true),
        eudicCategoryId = prefs.getString(KEY_EUDIC_CAT_ID, "0") ?: "0",
        eudicCategoryName = prefs.getString(KEY_EUDIC_CAT_NAME, "默认生词本") ?: "默认生词本",
    )

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, fallback: T): T =
        name?.let { runCatching { enumValueOf<T>(it) }.getOrNull() } ?: fallback

    private companion object {
        const val PREFS = "mora:settings"
        const val KEY_THEME = "theme_mode"
        const val KEY_COLOR = "color_source"
        const val KEY_PURE_BLACK = "pure_black"
        const val KEY_ACCENT = "primary_accent"
        const val KEY_AUTO_PRON = "auto_pronounce"
        const val KEY_AUTO_FOCUS = "auto_focus_search"
        const val KEY_CLIPBOARD_QUICK = "clipboard_quick_lookup"
        const val KEY_SHOW_METRICS = "show_lookup_metrics"
        const val KEY_SEARCH_POS = "search_placement"
        const val KEY_RANDOM_RANGE = "random_word_range"
        const val KEY_SHOW_EXAMS = "show_exams"
        const val KEY_SHOW_RATIO = "show_ratio"
        const val KEY_SHOW_LDOCE = "show_ldoce"
        const val KEY_SHOW_COCA = "show_coca"
        const val KEY_SHOW_EPFD = "show_epfd"
        const val KEY_SHOW_WEB = "show_web"
        const val KEY_EUDIC_CAT_ID = "eudic_cat_id"
        const val KEY_EUDIC_CAT_NAME = "eudic_cat_name"
    }
}
