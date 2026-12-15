@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.wordbook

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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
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
import app.mora.data.LocalAppDependencies
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.ExpressiveTabBar
import app.mora.ui.components.GroupDivider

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
    val snackbarHostState = remember { SnackbarHostState() }
    val controller = rememberWordbookController(deps, snackbarHostState)

    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var filterQuery by rememberSaveable { mutableStateOf("") }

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
                            IconButton(onClick = { controller.exportWordbook(context, savedWords) }) {
                                Icon(Icons.Outlined.Share, contentDescription = "导出词表")
                            }
                        }
                        IconButton(
                            onClick = { controller.syncWithEudic(savedWords, settings.eudicCategoryId) },
                            enabled = !controller.syncing,
                        ) {
                            if (controller.syncing) {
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
                        IconButton(onClick = controller::requestClearHistory) {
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

            controller.syncStatus?.let { msg ->
                WordbookSyncBanner(
                    message = msg,
                    syncing = controller.syncing,
                    onOpenSettings = onOpenSettings,
                    onDismiss = controller::dismissSyncStatus,
                )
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
                                            IconButton(
                                                onClick = {
                                                    controller.deleteSavedWithUndo(item, settings.eudicCategoryId)
                                                },
                                            ) {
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
                                            IconButton(onClick = { controller.deleteHistoryWithUndo(item) }) {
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

    if (controller.confirmClearHistory) {
        ClearHistoryConfirmDialog(
            onConfirm = controller::clearHistory,
            onDismiss = controller::dismissClearHistory,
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
