package app.mora.ui.lookup

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.mora.core.model.DictEntry
import app.mora.core.model.DictSuggestion
import app.mora.core.model.LookupResult
import app.mora.data.AppDependencies
import app.mora.data.store.PronAccent
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class LookupUiState(
    val query: String = "",
    val suggestions: List<DictSuggestion> = emptyList(),
    val result: LookupResult? = null,
    val resultVersion: Long = 0L,
    val stackDepth: Int = 0,
    val previousWord: String? = null,
    val statusNotice: String? = null,
)

/**
 * 查词主状态机：亚毫秒本地检索 + 词栈连查 + 欧路 OpenAPI 后台静默同步。
 */
class LookupViewModel(private val deps: AppDependencies) : ViewModel() {

    private val _uiState = MutableStateFlow(LookupUiState())
    val uiState: StateFlow<LookupUiState> = _uiState.asStateFlow()

    val history = deps.userDatabase.history
    val historyLoaded = deps.userDatabase.historyLoaded
    val savedWords = deps.userDatabase.savedWords
    val settings = deps.settingsStore.state
    val pronunciationState = deps.pronunciationPlayer.state

    private val wordStack = ArrayDeque<String>()
    private var suggestJob: Job? = null
    private var lookupJob: Job? = null
    private var resultSeq: Long = 0L

    init {
        // 并发兜底预热（Application.onCreate 已提前触发，此处保证进程恢复等边缘场景也互不串行阻塞）
        deps.startBackgroundWarmUp()
        viewModelScope.launch { deps.userDatabase.warmUpIfNeeded() }
        viewModelScope.launch { deps.dictionaryEngine.warmUp() }
    }

    fun onQueryChange(input: String) {
        _uiState.value = _uiState.value.copy(query = input)
        suggestJob?.cancel()
        val trimmed = input.trim()
        if (trimmed.isEmpty()) {
            _uiState.value = _uiState.value.copy(suggestions = emptyList())
            return
        }
        suggestJob = viewModelScope.launch {
            val hits = deps.dictionaryEngine.suggestPrefix(trimmed, limit = 12)
            if (_uiState.value.query == input) {
                _uiState.value = _uiState.value.copy(suggestions = hits)
            }
        }
    }

    fun submitQuery(word: String = _uiState.value.query, pushStack: Boolean = true) {
        val clean = word.trim()
        if (clean.isEmpty()) return

        val prevWord = _uiState.value.result?.entries?.firstOrNull()?.word
            ?: _uiState.value.result?.query
        if (pushStack && !prevWord.isNullOrBlank() && !prevWord.equals(clean, ignoreCase = true)) {
            wordStack.addLast(prevWord)
        }

        suggestJob?.cancel()
        lookupJob?.cancel()
        _uiState.value = _uiState.value.copy(
            query = clean,
            suggestions = emptyList(),
            stackDepth = wordStack.size,
            previousWord = wordStack.lastOrNull(),
        )

        lookupJob = viewModelScope.launch {
            val res = deps.dictionaryEngine.lookup(clean)
            val version = ++resultSeq
            _uiState.value = _uiState.value.copy(
                result = res,
                resultVersion = version,
                stackDepth = wordStack.size,
                previousWord = wordStack.lastOrNull(),
            )

            val first = res.entries.firstOrNull()
            if (first != null) {
                deps.userDatabase.recordLookup(first.word, first.brief)
                val cfg = deps.settingsStore.current()
                if (cfg.autoPronounce) {
                    deps.pronunciationPlayer.speak(first.word, cfg.primaryAccent)
                }
            }
        }
    }

    fun popWordStack(): Boolean {
        if (wordStack.isNotEmpty()) {
            val prev = wordStack.removeLast()
            submitQuery(prev, pushStack = false)
            return true
        }
        if (_uiState.value.result != null) {
            clearResult()
            return true
        }
        return false
    }

    fun dismissSuggestions() {
        suggestJob?.cancel()
        if (_uiState.value.suggestions.isNotEmpty()) {
            _uiState.value = _uiState.value.copy(suggestions = emptyList())
        }
    }

    fun clearQuery() {
        suggestJob?.cancel()
        _uiState.value = _uiState.value.copy(query = "", suggestions = emptyList())
    }

    fun clearResult() {
        suggestJob?.cancel()
        lookupJob?.cancel()
        wordStack.clear()
        deps.pronunciationPlayer.stop()
        _uiState.value = LookupUiState()
    }

    fun lookupRandom() {
        viewModelScope.launch {
            val word = deps.dictionaryEngine.randomWord(
                maxRank = deps.settingsStore.current().randomWordRange.maxRank,
            ) ?: return@launch
            wordStack.clear()
            submitQuery(word, pushStack = false)
        }
    }

    fun pronounce(word: String, accent: PronAccent, slow: Boolean = false) {
        deps.pronunciationPlayer.speak(word, accent, slow = slow)
    }

    fun pronounceSentence(sentence: String, accent: PronAccent) {
        deps.pronunciationPlayer.speakSentence(sentence, accent)
    }

    fun toggleFavorite(entry: DictEntry) {
        viewModelScope.launch {
            val nowSaved = deps.userDatabase.toggleSaved(entry.word, entry.brief)
            val token = deps.tokenStore.loadToken() ?: return@launch
            val catId = deps.settingsStore.current().eudicCategoryId
            val syncResult = if (nowSaved) {
                deps.eudicClient.addWords(token, catId, listOf(entry.word))
            } else {
                deps.eudicClient.removeWords(token, catId, listOf(entry.word))
            }
            if (syncResult.isSuccess && nowSaved) {
                deps.userDatabase.markEudicSynced(entry.word, true)
            }
        }
    }

    fun saveNote(word: String, note: String) {
        viewModelScope.launch {
            val brief = _uiState.value.result?.entries?.firstOrNull {
                it.word.equals(word, ignoreCase = true)
            }?.brief ?: _uiState.value.result?.entries?.firstOrNull()?.brief.orEmpty()
            deps.userDatabase.upsertSaved(word = word, brief = brief, note = note, eudicSynced = false)
            val token = deps.tokenStore.loadToken()
            if (token == null) {
                setNotice(if (note.isBlank()) "已清空笔记" else "笔记已保存")
                return@launch
            }
            val catId = deps.settingsStore.current().eudicCategoryId
            deps.eudicClient.addWords(token, catId, listOf(word))
            val res = deps.eudicClient.saveNote(token, word, note)
            if (res.isSuccess) {
                deps.userDatabase.markEudicSynced(word, true)
                setNotice("笔记已同步到欧路")
            } else {
                setNotice("已存本地（欧路同步失败）")
            }
        }
    }

    fun removeHistory(norm: String) {
        viewModelScope.launch {
            deps.userDatabase.removeHistory(norm)
        }
    }

    fun setNotice(message: String?) {
        _uiState.value = _uiState.value.copy(statusNotice = message)
    }

    class Factory(private val deps: AppDependencies) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = LookupViewModel(deps) as T
    }
}
