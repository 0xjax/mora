package app.mora.ui.wordbook

import android.content.Context
import android.content.Intent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.mora.core.eudic.EudicWordItem
import app.mora.data.AppDependencies
import app.mora.data.store.HistoryItem
import app.mora.data.store.SavedWord
import app.mora.data.store.SavedWordUpsert
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

private const val EUDIC_PAGE_SIZE = 100
private const val EUDIC_MAX_SYNC_PAGES = 50

/**
 * 生词本导出、欧路双向分页同步与可撤销删除逻辑控制器（供窄屏与宽屏工作台共享）。
 */
@Stable
class WordbookController(
    private val deps: AppDependencies,
    private val snackbarHostState: SnackbarHostState,
    private val scope: CoroutineScope,
) {
    var syncing by mutableStateOf(false)
        private set
    var syncStatus by mutableStateOf<String?>(null)
        private set
    var confirmClearHistory by mutableStateOf(false)
        private set

    fun dismissSyncStatus() {
        syncStatus = null
    }

    fun requestClearHistory() {
        confirmClearHistory = true
    }

    fun dismissClearHistory() {
        confirmClearHistory = false
    }

    fun clearHistory() {
        confirmClearHistory = false
        scope.launch {
            deps.userDatabase.clearHistory()
        }
    }

    fun exportWordbook(context: Context, savedWords: List<SavedWord>) {
        if (savedWords.isEmpty()) return
        val tsv = buildString {
            savedWords.forEach { item ->
                append(item.word.replace('\t', ' '))
                append('\t')
                append(item.brief.replace('\t', ' ').replace('\n', ' '))
                if (item.note.isNotBlank()) {
                    append('\t')
                    append(item.note.replace('\t', ' ').replace('\n', ' '))
                }
                append('\n')
            }
        }
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, "Mora 生词本 (${savedWords.size} 词)")
            putExtra(Intent.EXTRA_TEXT, tsv)
        }
        context.startActivity(Intent.createChooser(share, "导出 Mora 生词本"))
    }

    fun syncWithEudic(savedWords: List<SavedWord>, categoryId: String) {
        if (syncing) return
        val token = deps.tokenStore.loadToken()
        if (token.isNullOrBlank()) {
            syncStatus = "请先在「偏好与词库」中配置欧路 OpenAPI Token"
            return
        }
        scope.launch {
            syncing = true
            syncStatus = "正在同步欧路生词本…"

            // 1. 推送本地未同步生词并单事务标记
            val unsynced = savedWords.filterNot { it.eudicSynced }.map { it.word }
            if (unsynced.isNotEmpty()) {
                val pushRes = deps.eudicClient.addWords(token, categoryId, unsynced)
                if (pushRes.isSuccess) {
                    deps.userDatabase.markEudicSyncedBatch(unsynced, true)
                }
            }

            // 2. 分页全量拉取欧路生词本（自动翻页，解决旧版只拉前 100 词截断问题）
            val allRemote = ArrayList<EudicWordItem>()
            val seenWords = HashSet<String>()
            var page = 0
            var failureMessage: String? = null
            while (page < EUDIC_MAX_SYNC_PAGES) {
                val pullRes = deps.eudicClient.listWords(
                    token = token,
                    categoryId = categoryId,
                    page = page,
                    pageSize = EUDIC_PAGE_SIZE,
                )
                val pageItems = pullRes.getOrElse { err ->
                    failureMessage = err.message ?: "同步失败"
                    null
                } ?: break

                if (pageItems.isEmpty()) break
                var addedInPage = 0
                for (item in pageItems) {
                    if (seenWords.add(item.word.lowercase())) {
                        allRemote.add(item)
                        addedInPage++
                    }
                }
                if (pageItems.size < EUDIC_PAGE_SIZE || addedInPage == 0) break
                page++
                syncStatus = "已拉取 ${allRemote.size} 条欧路生词…"
            }

            if (failureMessage != null) {
                syncStatus = failureMessage
            } else {
                // 3. 批量补全本地离线简明释义并单事务落盘（仅触发 1 次 UI 刷新）
                val upserts = allRemote.map { item ->
                    val localBrief = deps.dictionaryEngine.lookup(item.word)
                        .entries.firstOrNull()?.brief
                        ?: item.exp.orEmpty()
                    SavedWordUpsert(word = item.word, brief = localBrief)
                }
                deps.userDatabase.upsertSavedBatch(upserts, eudicSynced = true)
                syncStatus = "同步完成：共合并 ${upserts.size} 条欧路生词"
            }
            syncing = false
        }
    }

    fun deleteSavedWithUndo(item: SavedWord, categoryId: String) {
        scope.launch {
            deps.userDatabase.removeSaved(item.norm)
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "已移除 “${item.word}”",
                actionLabel = "撤销",
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                deps.userDatabase.restoreSaved(item)
            } else {
                // 仅在撤销窗口结束后同步删除欧路云端生词，防止误触不可逆删云端词
                val token = deps.tokenStore.loadToken()
                if (!token.isNullOrBlank()) {
                    deps.eudicClient.removeWords(
                        token = token,
                        categoryId = categoryId,
                        words = listOf(item.word),
                    )
                }
            }
        }
    }

    fun deleteHistoryWithUndo(item: HistoryItem) {
        scope.launch {
            deps.userDatabase.removeHistory(item.norm)
            snackbarHostState.currentSnackbarData?.dismiss()
            val result = snackbarHostState.showSnackbar(
                message = "已删除 “${item.word}”",
                actionLabel = "撤销",
                withDismissAction = true,
                duration = SnackbarDuration.Short,
            )
            if (result == SnackbarResult.ActionPerformed) {
                deps.userDatabase.restoreHistory(item)
            }
        }
    }
}

@Composable
fun rememberWordbookController(
    deps: AppDependencies,
    snackbarHostState: SnackbarHostState,
): WordbookController {
    val scope = rememberCoroutineScope()
    return remember(deps, snackbarHostState, scope) {
        WordbookController(
            deps = deps,
            snackbarHostState = snackbarHostState,
            scope = scope,
        )
    }
}

@Composable
fun WordbookSyncBanner(
    message: String,
    syncing: Boolean,
    onOpenSettings: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
        modifier = modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            if (message.contains("Token")) {
                TextButton(onClick = onOpenSettings) { Text("去配置") }
            }
            if (!syncing) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "关闭提示",
                        tint = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun ClearHistoryConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("清空查词历史？") },
        text = { Text("只清空本地查询历史，不影响收藏生词本与欧路同步。") },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text("清空", color = MaterialTheme.colorScheme.error)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
