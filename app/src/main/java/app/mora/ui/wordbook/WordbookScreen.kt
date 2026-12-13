@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.wordbook

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.CloudDone
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.DeleteSweep
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.mora.R
import app.mora.data.LocalAppDependencies
import app.mora.ui.components.EmptyHint
import app.mora.ui.components.ExpressiveTabBar
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import kotlinx.coroutines.launch

@Composable
fun WordbookScreen(
    onBack: () -> Unit,
    onSelectWord: (String) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val deps = LocalAppDependencies.current
    val savedWords by deps.userDatabase.savedWords.collectAsStateWithLifecycle()
    val history by deps.userDatabase.history.collectAsStateWithLifecycle()
    val settings by deps.settingsStore.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    var syncing by remember { mutableStateOf(false) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }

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
            // 1. 推送本地未同步生词
            val unsynced = savedWords.filterNot { it.eudicSynced }.map { it.word }
            if (unsynced.isNotEmpty()) {
                val pushRes = deps.eudicClient.addWords(token, catId, unsynced)
                if (pushRes.isSuccess) {
                    unsynced.forEach { deps.userDatabase.markEudicSynced(it, true) }
                }
            }
            // 2. 拉取欧路生词本合并到本地
            val pullRes = deps.eudicClient.listWords(token, catId, page = 0, pageSize = 100)
            pullRes.onSuccess { remoteWords ->
                for (item in remoteWords) {
                    val localBrief = deps.dictionaryEngine.lookup(item.word)
                        .entries.firstOrNull()?.brief
                        ?: item.exp.orEmpty()
                    deps.userDatabase.upsertSaved(
                        word = item.word,
                        brief = localBrief,
                        eudicSynced = true,
                    )
                }
                syncStatus = "同步完成：已合并 ${remoteWords.size} 条欧路生词"
            }.onFailure { err ->
                syncStatus = err.message ?: "同步失败"
            }
            syncing = false
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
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
                        IconButton(onClick = ::syncWithEudic, enabled = !syncing) {
                            Icon(Icons.Outlined.Sync, contentDescription = stringResource(R.string.action_sync_eudic))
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
                .windowInsetsPadding(WindowInsets.navigationBars)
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

            syncStatus?.let { msg ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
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
                    }
                }
            }

            if (tabIndex == 0) {
                if (savedWords.isEmpty()) {
                    EmptyHint(
                        icon = Icons.Outlined.BookmarkBorder,
                        title = "还没有收藏的生词",
                        subtitle = "查词时点右上角书签即可加入生词本；绑定欧路 OpenAPI Token 后支持一键双向同步。",
                        actionLabel = "配置欧路同步",
                        onAction = onOpenSettings,
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        item {
                            GroupSurface {
                                savedWords.forEachIndexed { idx, item ->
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
                                                scope.launch {
                                                    deps.userDatabase.removeSaved(item.norm)
                                                    val token = deps.tokenStore.loadToken()
                                                    if (!token.isNullOrBlank()) {
                                                        deps.eudicClient.removeWords(
                                                            token,
                                                            settings.eudicCategoryId,
                                                            listOf(item.word),
                                                        )
                                                    }
                                                }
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
            } else {
                if (history.isEmpty()) {
                    EmptyHint(
                        icon = Icons.Outlined.History,
                        title = "暂无查词历史",
                        subtitle = "每次离线查词都会自动记录在这里，按最近查询排序。",
                    )
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp),
                    ) {
                        item {
                            GroupSurface {
                                history.forEachIndexed { idx, item ->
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
                                        IconButton(
                                            onClick = { scope.launch { deps.userDatabase.removeHistory(item.norm) } },
                                        ) {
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
