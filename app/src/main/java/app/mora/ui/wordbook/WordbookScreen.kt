@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.wordbook

import android.content.Intent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.SearchOff
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.R
import app.mora.core.eudic.EudicWordItem
import app.mora.data.LocalAppDependencies
import app.mora.data.store.HistoryItem
import app.mora.data.store.SavedWord
import app.mora.data.store.SavedWordUpsert
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.ExpressiveTabBar
import app.mora.ui.components.GroupDivider
import kotlinx.coroutines.launch

private const val EUDIC_PAGE_SIZE = 100
private const val EUDIC_MAX_SYNC_PAGES = 50

@Composable
fun WordbookScreen(
    onBack: () -> Unit,
    onSelectWord: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val deps = LocalAppDependencies.current
    val context = LocalContext.current
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val history by deps.userDatabase.history.collectAsStateWithLifecycle()
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var filterQuery by rememberSaveable { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }

    val cleanFilter = filterQuery.trim()
    val filteredSaved = remember(savedWords, cleanFilter) {
        if (cleanFilter.isEmpty()) {
            savedWords
        } else {
            savedWords.filter { item ->
                item.word.contains(cleanFilter, ignoreCase = true) ||
                    item.brief.contains(cleanFilter, ignoreCase = true) ||
                    item.note.contains(cleanFilter, ignoreCase = true)
            }
        }
    }
    val filteredHistory = remember(history, cleanFilter) {
        if (cleanFilter.isEmpty()) {
            history
        } else {
            history.filter { item ->
                item.word.contains(cleanFilter, ignoreCase = true) ||
                    item.brief.contains(cleanFilter, ignoreCase = true)
            }
        }
    }

    fun exportWordbook() {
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

    fun syncWithEudic() {
        val token = deps.tokenStore.loadToken()
        if (token.isNullOrBlank()) {
            syncStatus = "请先在「偏好与词库」中配置欧路 OpenAPI Token"
            return
        }
        scope.launch {
            syncing = true
            syncStatus = "正在同步欧路生词本…"
            val catId = settings.eudicCategoryId

            // 1. 推送本地未同步生词并单事务标记
            val unsynced = savedWords.filterNot { it.eudicSynced }.map { it.word }
            if (unsynced.isNotEmpty()) {
                val pushRes = deps.eudicClient.addWords(token, catId, unsynced)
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
                    categoryId = catId,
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

    fun deleteSavedWithUndo(item: SavedWord) {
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
                        categoryId = settings.eudicCategoryId,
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

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.wordbook_title)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                    scrolledContainerColor = Color.Transparent,
                ),
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Outlined.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    if (tabIndex == 0) {
                        if (savedWords.isNotEmpty()) {
                            IconButton(onClick = ::exportWordbook) {
                                Icon(Icons.Outlined.Share, contentDescription = "导出词表")
                            }
                        }
                        IconButton(onClick = ::syncWithEudic, enabled = !syncing) {
                            if (syncing) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(19.dp),
                                    strokeWidth = 2.dp,
                                )
                            } else {
                                Icon(
                                    Icons.Outlined.Sync,
                                    contentDescription = stringResource(R.string.action_sync_eudic),
                                )
                            }
                        }
                    } else if (history.isNotEmpty()) {
                        IconButton(onClick = { confirmClearHistory = true }) {
                            Icon(Icons.Outlined.DeleteSweep, contentDescription = "清空历史")
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ExpressiveTabBar(
                tabs = listOf(
                    "${stringResource(R.string.tab_favorites)} (${savedWords.size})",
                    "${stringResource(R.string.tab_history)} (${history.size})",
                ),
                selectedIndex = tabIndex,
                onSelect = { tabIndex = it },
            )

            // 页内实时过滤搜索条（仅在当前页有数据时展示，保持空态极简）
            val hasDataInTab = (tabIndex == 0 && savedWords.isNotEmpty()) || (tabIndex == 1 && history.isNotEmpty())
            if (hasDataInTab || filterQuery.isNotEmpty()) {
                WordbookFilterField(
                    query = filterQuery,
                    placeholder = if (tabIndex == 0) "筛选生词、释义或笔记…" else "筛选历史查询…",
                    onQueryChange = { filterQuery = it },
                    onClear = { filterQuery = "" },
                )
            }

            syncStatus?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(start = 14.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f),
                        )
                        if (msg.contains("Token")) {
                            TextButton(onClick = onOpenSettings) { Text("去配置") }
                        }
                        if (!syncing) {
                            IconButton(
                                onClick = { syncStatus = null },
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

            if (tabIndex == 0) {
                when {
                    savedWords.isEmpty() -> {
                        EmptyHint(
                            icon = Icons.Outlined.BookmarkBorder,
                            title = "还没有收藏的生词",
                            subtitle = "查词时点右上角书签即可加入生词本；绑定欧路 OpenAPI Token 后支持一键双向同步。",
                            actionLabel = "配置欧路同步",
                            onAction = onOpenSettings,
                        )
                    }

                    filteredSaved.isEmpty() -> {
                        EmptyHint(
                            icon = Icons.Outlined.SearchOff,
                            title = "未匹配到 “$cleanFilter”",
                            subtitle = "换个关键词或清空筛选试试。",
                            actionLabel = "清空筛选",
                            onAction = { filterQuery = "" },
                        )
                    }

                    else -> {
                        // 真虚拟化分组列表：按首/中/尾圆角拼出连贯 M3E 卡片，千条词条同样 120fps 复用
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            itemsIndexed(
                                items = filteredSaved,
                                key = { _, item -> item.norm },
                                contentType = { _, _ -> "saved-word-row" },
                            ) { idx, item ->
                                Surface(
                                    shape = groupedRowShape(idx, filteredSaved.size),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column {
                                        if (idx > 0) GroupDivider(start = 16.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectWord(item.word) }
                                                .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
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
                                                    )
                                                    if (item.eudicSynced) {
                                                        Icon(
                                                            imageVector = Icons.Outlined.CloudDone,
                                                            contentDescription = "已同步欧路",
                                                            tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.8f),
                                                            modifier = Modifier.size(14.dp),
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
                                                if (item.note.isNotBlank()) {
                                                    Text(
                                                        text = item.note,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.primary,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                    )
                                                }
                                            }
                                            IconButton(onClick = { deleteSavedWithUndo(item) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "移除生词",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                when {
                    history.isEmpty() -> {
                        EmptyHint(
                            icon = Icons.Outlined.History,
                            title = "暂无查词历史",
                            subtitle = "每次离线查词都会自动记录在这里，按最近查询排序。",
                        )
                    }

                    filteredHistory.isEmpty() -> {
                        EmptyHint(
                            icon = Icons.Outlined.SearchOff,
                            title = "未匹配到 “$cleanFilter”",
                            subtitle = "换个关键词或清空筛选试试。",
                            actionLabel = "清空筛选",
                            onAction = { filterQuery = "" },
                        )
                    }

                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = 24.dp),
                        ) {
                            itemsIndexed(
                                items = filteredHistory,
                                key = { _, item -> item.norm },
                                contentType = { _, _ -> "history-row" },
                            ) { idx, item ->
                                Surface(
                                    shape = groupedRowShape(idx, filteredHistory.size),
                                    color = MaterialTheme.colorScheme.surfaceContainer,
                                    modifier = Modifier.fillMaxWidth(),
                                ) {
                                    Column {
                                        if (idx > 0) GroupDivider(start = 16.dp)
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { onSelectWord(item.word) }
                                                .padding(start = 16.dp, end = 6.dp, top = 11.dp, bottom = 11.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        ) {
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
                                                    )
                                                    if (item.count > 1) {
                                                        Text(
                                                            text = "×${item.count}",
                                                            style = MaterialTheme.typography.labelSmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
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
                                            IconButton(onClick = { deleteHistoryWithUndo(item) }) {
                                                Icon(
                                                    imageVector = Icons.Outlined.DeleteOutline,
                                                    contentDescription = "删除记录",
                                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.size(19.dp),
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }

    if (confirmClearHistory) {
        AlertDialog(
            onDismissRequest = { confirmClearHistory = false },
            title = { Text("清空查词历史？") },
            text = { Text("只清空本地查询历史，不影响收藏生词本与欧路同步。") },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmClearHistory = false
                        scope.launch { deps.userDatabase.clearHistory() }
                    },
                ) { Text("清空", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClearHistory = false }) { Text("取消") }
            },
        )
    }
}

@Composable
private fun WordbookFilterField(
    query: String,
    placeholder: String,
    onQueryChange: (String) -> Unit,
    onClear: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(44.dp)
                .padding(start = 14.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(
                imageVector = Icons.Outlined.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        text = placeholder,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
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
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (query.isNotEmpty()) {
                IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = "清空筛选",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(17.dp),
                    )
                }
            }
        }
    }
}

private fun groupedRowShape(index: Int, total: Int): Shape {
    val radius = 20.dp
    return when {
        total <= 1 -> RoundedCornerShape(radius)
        index == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
        index == total - 1 -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        else -> RectangleShape
    }
}
