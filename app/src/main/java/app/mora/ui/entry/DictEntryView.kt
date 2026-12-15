@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
    androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class,
)

package app.mora.ui.entry

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.EditNote
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.ClipboardManager
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.mora.core.model.CocaFreq
import app.mora.core.model.DefinitionLine
import app.mora.core.model.DictEntry
import app.mora.core.model.EpfdFreq
import app.mora.core.model.LdoceCollocation
import app.mora.core.model.LdoceExample
import app.mora.core.model.LdocePhrasalVerb
import app.mora.core.model.LdoceSense
import app.mora.core.model.LdoceVariant
import app.mora.core.model.LookupResult
import app.mora.core.model.SenseRatio
import app.mora.core.search.WordNormalizer
import app.mora.data.audio.PronunciationState
import app.mora.data.store.MoraSettings
import app.mora.data.store.PronAccent
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.ExpressiveTabBar
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.components.TonalMetaPill
import java.text.NumberFormat
import java.util.Locale

private const val DEFAULT_VISIBLE_SENSES = 3
private const val DEFAULT_VISIBLE_COLLOCATIONS = 6
private const val DEFAULT_VISIBLE_PHRASAL_VERBS = 6

/**
 * 词条页面页内交互状态（提升至宿主层以配合 `LazyColumn` 虚拟化与快速切词复位）。
 */
class EntryViewState {
    var selectedVariantByEntry by mutableStateOf<Map<Int, Int>>(emptyMap())
    var expandedSensesKeys by mutableStateOf<Set<String>>(emptySet())
    var expandedExamplesKeys by mutableStateOf<Set<String>>(emptySet())
    var showExamples by mutableStateOf(true)
    var expandedCollocKeys by mutableStateOf<Set<String>>(emptySet())
    var showAllCollocKeys by mutableStateOf<Set<String>>(emptySet())
    var expandedPhrasalKeys by mutableStateOf<Set<String>>(emptySet())
    var showAllPhrasalKeys by mutableStateOf<Set<String>>(emptySet())
    var showNoteEditor by mutableStateOf(false)

    fun selectedVariant(entryIndex: Int, size: Int): Int =
        (selectedVariantByEntry[entryIndex] ?: 0).coerceIn(0, (size - 1).coerceAtLeast(0))

    fun selectVariant(entryIndex: Int, variantIndex: Int) {
        selectedVariantByEntry = selectedVariantByEntry + (entryIndex to variantIndex)
    }

    fun toggleSet(current: Set<String>, key: String): Set<String> =
        if (key in current) current - key else current + key
}

@Composable
fun rememberEntryViewState(resetKey: Any): EntryViewState =
    remember(resetKey) { EntryViewState() }

/**
 * 主页面 `LazyColumn` 虚拟化词条项集合：
 *   - 速查层（音标发音合一胶囊、考纲/朗文词频、原型指向、释义占比、TLD 简明释义、词形变化）首屏直出；
 *   - 学习层（朗文双解）按词性切分，并将每条义项作为独立懒加载项，展开数十条义项仍保持 120fps。
 */
@Suppress("DEPRECATION")
fun LazyListScope.dictEntryLazyItems(
    result: LookupResult,
    settings: MoraSettings,
    savedNorms: Set<String>,
    note: String,
    pronunciationState: PronunciationState?,
    viewState: EntryViewState,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onPronounceSentence: (String, PronAccent) -> Unit,
    onToggleSave: (DictEntry) -> Unit,
    onJumpWord: (String) -> Unit,
    onSaveNote: ((String, String) -> Unit)?,
    onNotice: ((String) -> Unit)?,
) {
    val primaryEntry = result.entries.firstOrNull() ?: return

    if (result.resolvedViaLemma != null) {
        item(key = "lemma-banner", contentType = "lemma-banner") {
            Box(modifier = Modifier.padding(bottom = 12.dp)) {
                LemmaResolvedBanner(
                    original = result.query,
                    lemma = result.resolvedViaLemma!!,
                    primaryAccent = settings.primaryAccent,
                    pronunciationState = pronunciationState,
                    onPronounce = onPronounce,
                )
            }
        }
    }

    result.entries.forEachIndexed { entryIdx, entry ->
        val entryPrefix = "e$entryIdx"
        if (entryIdx > 0) {
            item(key = "$entryPrefix-sep", contentType = "entry-divider") {
                HorizontalDivider(
                    modifier = Modifier.padding(vertical = 16.dp),
                    color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
                )
            }
        }

        val entrySaved = WordNormalizer.normalizeKey(entry.word) in savedNorms
        val hasLdoce = entry.ldoceVariants.isNotEmpty()
        val showLdoceBlock = hasLdoce && (settings.showLdoce || entry.definitions.isEmpty())

        // 1. Hero 头部（词头 + 音标发音合一胶囊 + 考纲/朗文词频/柯林斯 + 原型指向）
        item(key = "$entryPrefix-header", contentType = "entry-header") {
            EntryHeaderBlock(
                entry = entry,
                settings = settings,
                isSaved = entrySaved,
                pronunciationState = pronunciationState,
                clipboard = clipboard,
                haptic = haptic,
                onPronounce = onPronounce,
                onToggleSave = { onToggleSave(entry) },
                onJumpWord = onJumpWord,
                onSelectAlternateVariant = if (showLdoceBlock && entry.ldoceVariants.size > 1) {
                    {
                        val nextIdx = (viewState.selectedVariant(entryIdx, entry.ldoceVariants.size) + 1) %
                            entry.ldoceVariants.size
                        viewState.selectVariant(entryIdx, nextIdx)
                        val target = entry.ldoceVariants[nextIdx]
                        onNotice?.invoke("已切换朗文双解至 ${DictEntry.compactPosAbbr(target.partOfSpeech).ifBlank { target.partOfSpeech }}")
                    }
                } else {
                    null
                },
                onNotice = onNotice,
            )
        }

        // 2. 常用释义占比（速查层）
        if (settings.showSenseRatio && entry.senseRatios.isNotEmpty()) {
            item(key = "$entryPrefix-ratios", contentType = "sense-ratios") {
                Box(modifier = Modifier.padding(top = 16.dp)) {
                    SenseRatioSection(ratios = entry.senseRatios)
                }
            }
        }

        // 3. TLD 简明释义（速查层核心）
        val visibleDefs = if (settings.showWebDefs) {
            entry.definitions
        } else {
            entry.definitions.filterNot { it.isWeb }.ifEmpty { entry.definitions }
        }
        if (visibleDefs.isNotEmpty()) {
            item(key = "$entryPrefix-defs", contentType = "concise-defs") {
                Box(modifier = Modifier.padding(top = 16.dp)) {
                    DefinitionsSection(
                        definitions = visibleDefs,
                        clipboard = clipboard,
                        haptic = haptic,
                        onJumpWord = onJumpWord,
                        onNotice = onNotice,
                    )
                }
            }
        }

        // 4. 词形变化与比较级（放在核心简明释义后，避免把首屏释义挤出视口）
        val linkedForms = (entry.forms + entry.grades).distinct()
        if (linkedForms.isNotEmpty()) {
            item(key = "$entryPrefix-forms", contentType = "word-forms") {
                Box(modifier = Modifier.padding(top = 12.dp)) {
                    WordFormsStrip(
                        headword = entry.word,
                        forms = linkedForms,
                        onJumpWord = onJumpWord,
                    )
                }
            }
        }

        // 5. 朗文双解学习层（虚拟化分片：区块头 + 词性切换 + 当前词目逐条义项 + 搭配 + 动词短语）
        if (showLdoceBlock) {
            val activeVarIdx = viewState.selectedVariant(entryIdx, entry.ldoceVariants.size)
            val activeVariant = entry.ldoceVariants[activeVarIdx]
            val varKey = "$entryPrefix-v$activeVarIdx"
            val expandAllSenses = varKey in viewState.expandedSensesKeys
            val visibleSenses = if (expandAllSenses || activeVariant.senses.size <= DEFAULT_VISIBLE_SENSES) {
                activeVariant.senses
            } else {
                activeVariant.senses.take(DEFAULT_VISIBLE_SENSES)
            }

            item(key = "$entryPrefix-ldoce-head", contentType = "ldoce-header") {
                Box(modifier = Modifier.padding(top = 18.dp, bottom = 8.dp)) {
                    LdoceSectionHeaderBlock(
                        entry = entry,
                        variants = entry.ldoceVariants,
                        selectedIndex = activeVarIdx,
                        showExamples = viewState.showExamples,
                        pronunciationState = pronunciationState,
                        settings = settings,
                        haptic = haptic,
                        onSelectVariant = { idx -> viewState.selectVariant(entryIdx, idx) },
                        onToggleExamples = { viewState.showExamples = !viewState.showExamples },
                        onPronounce = onPronounce,
                        onNotice = onNotice,
                    )
                }
            }

            itemsIndexed(
                items = visibleSenses,
                key = { sIdx, _ -> "$varKey-s$sIdx" },
                contentType = { _, _ -> "ldoce-sense" },
            ) { sIdx, sense ->
                val isLastSense = sIdx == visibleSenses.lastIndex
                val hasMoreSensesButton = !expandAllSenses && activeVariant.senses.size > DEFAULT_VISIBLE_SENSES
                val senseKey = "$varKey-s$sIdx"
                val shape = groupedCardShape(
                    index = sIdx,
                    total = visibleSenses.size + if (hasMoreSensesButton) 1 else 0,
                )
                Column {
                    LdoceSenseCardItem(
                        index = sIdx,
                        sense = sense,
                        shape = shape,
                        showTopDivider = sIdx > 0,
                        showExamples = viewState.showExamples,
                        examplesExpanded = senseKey in viewState.expandedExamplesKeys,
                        pronunciationState = pronunciationState,
                        primaryAccent = settings.primaryAccent,
                        clipboard = clipboard,
                        haptic = haptic,
                        onToggleMoreExamples = {
                            viewState.expandedExamplesKeys =
                                viewState.toggleSet(viewState.expandedExamplesKeys, senseKey)
                        },
                        onPronounceSentence = onPronounceSentence,
                        onJumpWord = onJumpWord,
                        onNotice = onNotice,
                    )
                    if (isLastSense && hasMoreSensesButton) {
                        // 底部展开按钮紧贴最后一条义项，合并为连贯卡片尾部
                        LdoceExpandSensesFooter(
                            totalCount = activeVariant.senses.size,
                            onClick = {
                                viewState.expandedSensesKeys = viewState.expandedSensesKeys + varKey
                            },
                        )
                    }
                }
            }

            if (activeVariant.collocations.isNotEmpty()) {
                item(key = "$varKey-colloc", contentType = "ldoce-colloc") {
                    Box(modifier = Modifier.padding(top = 10.dp)) {
                        LdoceCollocationsCard(
                            collocations = activeVariant.collocations,
                            expanded = varKey in viewState.expandedCollocKeys,
                            showAll = varKey in viewState.showAllCollocKeys,
                            onToggleExpanded = {
                                viewState.expandedCollocKeys = viewState.toggleSet(viewState.expandedCollocKeys, varKey)
                            },
                            onShowAll = {
                                viewState.showAllCollocKeys = viewState.showAllCollocKeys + varKey
                            },
                            onJumpWord = onJumpWord,
                            haptic = haptic,
                        )
                    }
                }
            }

            if (activeVariant.phrasalVerbs.isNotEmpty()) {
                item(key = "$varKey-phrasal", contentType = "ldoce-phrasal") {
                    Box(modifier = Modifier.padding(top = 10.dp)) {
                        LdocePhrasalVerbsCard(
                            phrasalVerbs = activeVariant.phrasalVerbs,
                            expanded = varKey in viewState.expandedPhrasalKeys,
                            showAll = varKey in viewState.showAllPhrasalKeys,
                            onToggleExpanded = {
                                viewState.expandedPhrasalKeys = viewState.toggleSet(viewState.expandedPhrasalKeys, varKey)
                            },
                            onShowAll = {
                                viewState.showAllPhrasalKeys = viewState.showAllPhrasalKeys + varKey
                            },
                            onJumpWord = onJumpWord,
                        )
                    }
                }
            }
        }

        // 6. COCA 语料词频
        if (settings.showCoca && entry.coca.isNotEmpty()) {
            item(key = "$entryPrefix-coca", contentType = "coca-freq") {
                Box(modifier = Modifier.padding(top = 18.dp)) {
                    CocaFrequencySection(wordKey = entry.word, cocaList = entry.coca)
                }
            }
        }

        // 7. EPFD 短语词频
        if (settings.showEpfd && entry.phraseFreq != null) {
            item(key = "$entryPrefix-epfd", contentType = "epfd-freq") {
                Box(modifier = Modifier.padding(top = 16.dp)) {
                    EpfdSection(epfd = entry.phraseFreq!!)
                }
            }
        }
    }

    if (onSaveNote != null) {
        item(key = "personal-note", contentType = "personal-note") {
            Box(modifier = Modifier.padding(top = 18.dp)) {
                PersonalNoteCard(
                    note = note,
                    onClick = { viewState.showNoteEditor = true },
                )
            }
        }
    }

    if (settings.showLookupMetrics && result.elapsedMicros > 0L) {
        item(key = "lookup-metrics", contentType = "lookup-metrics") {
            val ms = result.elapsedMicros / 1000.0
            val formatted = String.format(Locale.US, "%.2f ms", ms)
            Text(
                text = "离线原生渲染 · 检索耗时 $formatted",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 14.dp),
            )
        }
    }
    voidPrimaryRef(primaryEntry)
}

private fun voidPrimaryRef(entry: DictEntry) {
    // 占位保证主词条非空断言清晰
    entry.word
}

/**
 * 紧凑模式词条视图（供 `LookupOverlayActivity` 跨应用瞬查底卡使用）：
 *   - 默认仅渲染速查层，保持轻盈；
 *   - 遇到 LDOCE 独有词条（无 TLD `definitions`）时自动兜底展示前 3 条朗文双解义项，杜绝空白底卡。
 */
@Composable
fun DictEntryContent(
    result: LookupResult,
    settings: MoraSettings,
    savedNorms: Set<String>,
    note: String,
    pronunciationState: PronunciationState?,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onToggleSave: (DictEntry) -> Unit,
    onJumpWord: (String) -> Unit,
    onSaveNote: ((String, String) -> Unit)? = null,
    onPronounceSentence: ((String, PronAccent) -> Unit)? = null,
    onNotice: ((String) -> Unit)? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val primaryEntry = result.entries.firstOrNull() ?: return
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    var showNoteEditor by rememberSaveable(primaryEntry.word) { mutableStateOf(false) }

    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 16.dp),
    ) {
        if (result.resolvedViaLemma != null) {
            LemmaResolvedBanner(
                original = result.query,
                lemma = result.resolvedViaLemma!!,
                primaryAccent = settings.primaryAccent,
                pronunciationState = pronunciationState,
                onPronounce = onPronounce,
            )
        }

        result.entries.forEachIndexed { idx, entry ->
            if (idx > 0) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            }
            val entrySaved = WordNormalizer.normalizeKey(entry.word) in savedNorms
            EntryHeaderBlock(
                entry = entry,
                settings = settings,
                isSaved = entrySaved,
                pronunciationState = pronunciationState,
                clipboard = clipboard,
                haptic = haptic,
                onPronounce = onPronounce,
                onToggleSave = { onToggleSave(entry) },
                onJumpWord = onJumpWord,
                onSelectAlternateVariant = null,
                onNotice = onNotice,
            )

            if (settings.showSenseRatio && entry.senseRatios.isNotEmpty()) {
                SenseRatioSection(ratios = entry.senseRatios)
            }

            val visibleDefs = remember(entry.definitions, settings.showWebDefs) {
                if (settings.showWebDefs) {
                    entry.definitions
                } else {
                    entry.definitions.filterNot { it.isWeb }.ifEmpty { entry.definitions }
                }
            }
            if (visibleDefs.isNotEmpty()) {
                DefinitionsSection(
                    definitions = visibleDefs,
                    clipboard = clipboard,
                    haptic = haptic,
                    onJumpWord = onJumpWord,
                    onNotice = onNotice,
                )
            } else if (entry.ldoceVariants.isNotEmpty()) {
                // LDOCE 独有词条在瞬查底卡内兜底展示前 3 条双解核心义项，绝不出现空白底卡
                CompactLdoceFallbackSection(
                    variants = entry.ldoceVariants,
                    clipboard = clipboard,
                    haptic = haptic,
                    onJumpWord = onJumpWord,
                    onNotice = onNotice,
                )
            }

            val linkedForms = remember(entry.forms, entry.grades) { (entry.forms + entry.grades).distinct() }
            if (linkedForms.isNotEmpty()) {
                WordFormsStrip(headword = entry.word, forms = linkedForms, onJumpWord = onJumpWord)
            }

            if (!compact && entry.ldoceVariants.isNotEmpty() && settings.showLdoce && visibleDefs.isNotEmpty()) {
                var selectedIdx by rememberSaveable(entry.word) { mutableIntStateOf(0) }
                val variant = entry.ldoceVariants[selectedIdx.coerceIn(0, entry.ldoceVariants.lastIndex)]
                LdoceSectionHeaderBlock(
                    entry = entry,
                    variants = entry.ldoceVariants,
                    selectedIndex = selectedIdx,
                    showExamples = true,
                    pronunciationState = pronunciationState,
                    settings = settings,
                    haptic = haptic,
                    onSelectVariant = { selectedIdx = it },
                    onToggleExamples = {},
                    onPronounce = onPronounce,
                    onNotice = onNotice,
                )
                val preview = variant.senses.take(DEFAULT_VISIBLE_SENSES)
                preview.forEachIndexed { sIdx, sense ->
                    LdoceSenseCardItem(
                        index = sIdx,
                        sense = sense,
                        shape = groupedCardShape(sIdx, preview.size),
                        showTopDivider = sIdx > 0,
                        showExamples = true,
                        examplesExpanded = false,
                        pronunciationState = pronunciationState,
                        primaryAccent = settings.primaryAccent,
                        clipboard = clipboard,
                        haptic = haptic,
                        onToggleMoreExamples = {},
                        onPronounceSentence = { text, accent -> onPronounceSentence?.invoke(text, accent) },
                        onJumpWord = onJumpWord,
                        onNotice = onNotice,
                    )
                }
            }

            if (settings.showCoca && entry.coca.isNotEmpty() && !compact) {
                CocaFrequencySection(wordKey = entry.word, cocaList = entry.coca)
            }

            if (settings.showEpfd && entry.phraseFreq != null) {
                EpfdSection(epfd = entry.phraseFreq!!)
            }
        }

        if (onSaveNote != null && (!compact || note.isNotBlank())) {
            PersonalNoteCard(
                note = note,
                onClick = { showNoteEditor = true },
            )
        }

        if (settings.showLookupMetrics && result.elapsedMicros > 0L) {
            val ms = result.elapsedMicros / 1000.0
            val formatted = String.format(Locale.US, "%.2f ms", ms)
            Text(
                text = "离线原生渲染 · 检索耗时 $formatted",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }

    if (showNoteEditor && onSaveNote != null) {
        NoteEditorDialog(
            word = primaryEntry.word,
            initialNote = note,
            onDismiss = { showNoteEditor = false },
            onSave = { updated ->
                onSaveNote(primaryEntry.word, updated)
                showNoteEditor = false
            },
        )
    }
}

@Composable
fun EntryNoteEditorHost(
    word: String,
    initialNote: String,
    visible: Boolean,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    if (visible) {
        NoteEditorDialog(
            word = word,
            initialNote = initialNote,
            onDismiss = onDismiss,
            onSave = onSave,
        )
    }
}

@Composable
private fun LemmaResolvedBanner(
    original: String,
    lemma: String,
    primaryAccent: PronAccent,
    pronunciationState: PronunciationState?,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
) {
    val active = pronunciationState != null &&
        !pronunciationState.isSentence &&
        pronunciationState.word.equals(original, ignoreCase = true)
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = "词形归并：$original → $lemma",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f),
            )
            IconButton(
                onClick = { onPronounce(original, primaryAccent, false) },
                modifier = Modifier.size(36.dp),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = "朗读 $original",
                    tint = if (active) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSecondaryContainer
                    },
                    modifier = Modifier.size(18.dp),
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun EntryHeaderBlock(
    entry: DictEntry,
    settings: MoraSettings,
    isSaved: Boolean,
    pronunciationState: PronunciationState?,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onToggleSave: () -> Unit,
    onJumpWord: (String) -> Unit,
    onSelectAlternateVariant: (() -> Unit)?,
    onNotice: ((String) -> Unit)?,
) {
    val accentOrder = remember(settings.primaryAccent) {
        if (settings.primaryAccent == PronAccent.US) {
            listOf(PronAccent.US, PronAccent.UK)
        } else {
            listOf(PronAccent.UK, PronAccent.US)
        }
    }
    val entryPron = pronunciationState?.takeIf {
        !it.isSentence && it.word.equals(entry.word, ignoreCase = true)
    }

    val ukClean = remember(entry.ukIpa) { formatIpaDisplay(entry.ukIpa) }
    val usClean = remember(entry.usIpa) { formatIpaDisplay(entry.usIpa) }
    val samePron = ukClean != null && usClean != null && ukClean == usClean
    val hasDistinctPron = entry.hasDistinctVariantPronunciations
    val firstPosHint = remember(entry.ldoceVariants, hasDistinctPron) {
        if (hasDistinctPron) {
            DictEntry.compactPosAbbr(entry.ldoceVariants.first().partOfSpeech)
        } else {
            ""
        }
    }
    val altPosHint = remember(entry.ldoceVariants, hasDistinctPron) {
        if (hasDistinctPron) {
            entry.ldoceVariants.drop(1)
                .map { DictEntry.compactPosAbbr(it.partOfSpeech).ifBlank { it.partOfSpeech } }
                .distinct()
                .joinToString("/")
        } else {
            ""
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        // 词头 + 复制/收藏操作
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = entry.word,
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.weight(1f),
            )

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        clipboard.setText(AnnotatedString(entry.word))
                        onNotice?.invoke("已复制 “${entry.word}”")
                    },
                ) {
                    Icon(
                        imageVector = Icons.Outlined.ContentCopy,
                        contentDescription = "复制词头",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp),
                    )
                }
                IconButton(
                    onClick = {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onToggleSave()
                    },
                ) {
                    Icon(
                        imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                        contentDescription = if (isSaved) "取消收藏" else "收藏生词",
                        tint = if (isSaved) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        // 音标与发音合一胶囊区（消除双音标+独立按钮的视觉冗余，严格按 primaryAccent 排序并保留长按 0.7× 慢速）
        PhoneticAudioBar(
            word = entry.word,
            ukIpa = ukClean,
            usIpa = usClean,
            samePron = samePron,
            posPrefix = firstPosHint,
            altPosHint = altPosHint,
            accentOrder = accentOrder,
            entryPron = entryPron,
            haptic = haptic,
            onPronounce = onPronounce,
            onSelectAlternateVariant = onSelectAlternateVariant,
            onNotice = onNotice,
        )

        // 考纲标签 + 朗文 S/W/AWL 词频 + 柯林斯星级（语义分色区分考纲与朗文词频）
        val longmanTags = remember(entry.ldoceVariants) {
            buildList {
                addAll(entry.longmanFrequencyLabels)
                if (entry.isAcademicWord) add("AWL")
            }
        }
        val showMetaRow = settings.showExams &&
            (entry.exams.isNotEmpty() || longmanTags.isNotEmpty() || entry.collinsStars > 0)
        if (showMetaRow) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                longmanTags.forEach { tag ->
                    val isAwl = tag == "AWL"
                    Surface(
                        shape = CircleShape,
                        color = if (isAwl) {
                            MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.85f)
                        } else {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f)
                        },
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                onNotice?.invoke(describeLongmanTag(tag))
                            },
                    ) {
                        Text(
                            text = tag,
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = if (isAwl) {
                                MaterialTheme.colorScheme.onTertiaryContainer
                            } else {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            },
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
                        )
                    }
                }
                entry.exams.forEach { tag ->
                    TonalMetaPill(
                        text = tag,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                if (entry.collinsStars > 0) {
                    Box(modifier = Modifier.padding(start = 2.dp)) {
                        CollinsStarDots(stars = entry.collinsStars)
                    }
                }
            }
        }

        // 原型指向条（点击直跳原型）
        entry.lemma?.let { lem ->
            val canJump = lem.target.isNotBlank() && !lem.target.equals(entry.word, ignoreCase = true)
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(MaterialTheme.shapes.medium)
                    .clickable(enabled = canJump) { onJumpWord(lem.target) },
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = lem.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    if (canJump) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "跳转到 ${lem.target}",
                            tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PhoneticAudioBar(
    word: String,
    ukIpa: String?,
    usIpa: String?,
    samePron: Boolean,
    posPrefix: String,
    altPosHint: String,
    accentOrder: List<PronAccent>,
    entryPron: PronunciationState?,
    haptic: HapticFeedback,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onSelectAlternateVariant: (() -> Unit)?,
    onNotice: ((String) -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (samePron && ukIpa != null) {
            // 英美同音：展示一行公共 IPA，并保留美/英两颗发声胶囊（支持分别听美音/英音人声与 0.7× 慢速）
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (posPrefix.isNotBlank()) {
                    PosMicroBadge(text = posPrefix)
                }
                Text(
                    text = ukIpa,
                    style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.SansSerif),
                    color = MaterialTheme.colorScheme.primary,
                )
                accentOrder.forEach { accent ->
                    UnifiedPhoneticPill(
                        word = word,
                        accent = accent,
                        ipaText = null,
                        entryPron = entryPron,
                        haptic = haptic,
                        onPronounce = onPronounce,
                        onNotice = onNotice,
                    )
                }
                if (altPosHint.isNotBlank() && onSelectAlternateVariant != null) {
                    AlternatePronHintChip(altPosHint = altPosHint, onClick = onSelectAlternateVariant)
                }
            }
        } else {
            // 英美异音或仅含单侧音标：按主口音顺序渲染音标发音合一胶囊
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
            ) {
                if (posPrefix.isNotBlank()) {
                    PosMicroBadge(text = posPrefix)
                }
                accentOrder.forEach { accent ->
                    val ipaForAccent = if (accent == PronAccent.US) usIpa else ukIpa
                    UnifiedPhoneticPill(
                        word = word,
                        accent = accent,
                        ipaText = ipaForAccent,
                        entryPron = entryPron,
                        haptic = haptic,
                        onPronounce = onPronounce,
                        onNotice = onNotice,
                    )
                }
                if (altPosHint.isNotBlank() && onSelectAlternateVariant != null) {
                    AlternatePronHintChip(altPosHint = altPosHint, onClick = onSelectAlternateVariant)
                }
            }
        }
    }
}

@Composable
private fun UnifiedPhoneticPill(
    word: String,
    accent: PronAccent,
    ipaText: String?,
    entryPron: PronunciationState?,
    haptic: HapticFeedback,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    val matched = entryPron?.takeIf { it.accent == accent }
    val isThisAccent = matched != null
    val isLoading = matched?.loading == true
    val isSlow = matched?.slow == true

    Surface(
        shape = RoundedCornerShape(14.dp),
        color = if (isThisAccent) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        border = if (isThisAccent) {
            BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f))
        } else {
            null
        },
        modifier = Modifier
            .heightIn(min = 36.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(
                role = Role.Button,
                onClickLabel = "${accent.label}音朗读",
                onLongClickLabel = "${accent.label}音慢速朗读",
                onClick = { onPronounce(word, accent, false) },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onPronounce(word, accent, true)
                    onNotice?.invoke("${accent.label}音 0.7× 慢速朗读")
                },
            ),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            if (isLoading) {
                CircularProgressIndicator(
                    modifier = Modifier.size(14.dp),
                    strokeWidth = 1.8.dp,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            } else {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.VolumeUp,
                    contentDescription = null,
                    tint = if (isThisAccent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.primary
                    },
                    modifier = Modifier.size(15.dp),
                )
            }
            Text(
                text = if (isSlow) "${accent.label} 0.7×" else accent.label,
                style = MaterialTheme.typography.labelMedium,
                color = if (isThisAccent) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
            if (!ipaText.isNullOrBlank()) {
                Text(
                    text = ipaText,
                    style = MaterialTheme.typography.bodySmall.copy(fontFamily = FontFamily.SansSerif),
                    color = if (isThisAccent) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun PosMicroBadge(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.75f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(
                fontWeight = FontWeight.SemiBold,
                fontStyle = FontStyle.Italic,
            ),
            color = MaterialTheme.colorScheme.onSecondaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun AlternatePronHintChip(
    altPosHint: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.7f),
        modifier = Modifier
            .clip(CircleShape)
            .clickable(onClick = onClick),
    ) {
        Text(
            text = "另有 $altPosHint 异音",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun WordFormsStrip(
    headword: String,
    forms: List<String>,
    onJumpWord: (String) -> Unit,
) {
    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        forms.forEach { form ->
            val same = form.equals(headword, ignoreCase = true)
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = MaterialTheme.colorScheme.surfaceContainer,
                border = BorderStroke(0.5.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier
                    .heightIn(min = 32.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(enabled = !same) { onJumpWord(form) },
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Text(
                        text = form,
                        style = MaterialTheme.typography.labelSmall,
                        color = if (same) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun CollinsStarDots(stars: Int) {
    Row(
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = "柯林斯 $stars 星常用词"
        },
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "柯林斯",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.78f),
            modifier = Modifier.padding(end = 2.dp),
        )
        repeat(5) { idx ->
            val filled = idx < stars
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(
                        if (filled) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
                        },
                    ),
            )
        }
    }
}

@Composable
private fun SenseRatioSection(ratios: List<SenseRatio>) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "常用释义占比")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ratios.take(10).forEach { item ->
                val fraction = (item.percent / 100f).coerceIn(0.06f, 1f)
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Column(
                        modifier = Modifier
                            .width(IntrinsicSize.Max)
                            .widthIn(min = 68.dp)
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.meaning,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = "${item.percent}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(fraction)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun DefinitionsSection(
    definitions: List<DefinitionLine>,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "释义")
        GroupSurface {
            definitions.forEachIndexed { index, line ->
                if (index > 0) GroupDivider(start = 16.dp)
                DefinitionRow(
                    line = line,
                    clipboard = clipboard,
                    haptic = haptic,
                    onJumpWord = onJumpWord,
                    onNotice = onNotice,
                )
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun DefinitionRow(
    line: DefinitionLine,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    val accent = MaterialTheme.colorScheme.primary
    val quoteBarColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = if (line.isQuote) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val annotated = rememberClickableEnglishText(
        text = line.text,
        underlineLinks = !line.isQuote,
        baseColor = textColor,
        accentColor = accent,
        haptic = haptic,
        onJumpWord = onJumpWord,
    )

    val copyLine: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val full = if (line.pos.isNullOrBlank()) line.text else "${line.pos} ${line.text}"
        clipboard.setText(AnnotatedString(full))
        onNotice?.invoke("已复制释义")
    }

    if (line.isQuote) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {},
                    onLongClick = copyLine,
                    onLongClickLabel = "复制引语",
                )
                .padding(horizontal = 16.dp, vertical = 10.dp)
                .drawBehind {
                    val barW = 2.dp.toPx()
                    drawRoundRect(
                        color = quoteBarColor,
                        topLeft = Offset(0f, 2.dp.toPx()),
                        size = Size(barW, (size.height - 4.dp.toPx()).coerceAtLeast(barW)),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                    )
                }
                .padding(start = 12.dp),
        ) {
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium.copy(fontStyle = FontStyle.Italic),
                color = textColor,
            )
        }
    } else {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {},
                    onLongClick = copyLine,
                    onLongClickLabel = "复制释义",
                )
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (!line.pos.isNullOrBlank()) {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = if (line.isWeb) {
                        MaterialTheme.colorScheme.surfaceContainerHighest
                    } else {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                    },
                    modifier = Modifier.padding(top = 2.dp),
                ) {
                    Text(
                        text = line.pos!!,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontStyle = if (line.isWeb) FontStyle.Normal else FontStyle.Italic,
                        ),
                        color = if (line.isWeb) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onPrimaryContainer
                        },
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    )
                }
            }
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

// ============================= 朗文双解学习层 =============================

@Composable
private fun LdoceSectionHeaderBlock(
    entry: DictEntry,
    variants: List<LdoceVariant>,
    selectedIndex: Int,
    showExamples: Boolean,
    pronunciationState: PronunciationState?,
    settings: MoraSettings,
    haptic: HapticFeedback,
    onSelectVariant: (Int) -> Unit,
    onToggleExamples: () -> Unit,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    val activeVariant = variants[selectedIndex.coerceIn(0, variants.lastIndex)]
    val hasAnyExample = remember(activeVariant) {
        activeVariant.senses.any { it.examples.isNotEmpty() }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            EditorialSectionHeader(title = "朗文双解")
            if (hasAnyExample) {
                Surface(
                    shape = CircleShape,
                    color = if (showExamples) {
                        MaterialTheme.colorScheme.secondaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(onClick = onToggleExamples),
                ) {
                    Text(
                        text = if (showExamples) "隐藏例句" else "显示例句",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (showExamples) {
                            MaterialTheme.colorScheme.onSecondaryContainer
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    )
                }
            }
        }

        // 多词性/同形词切换条（2~3 词目用 ExpressiveTabBar，4+ 用自适应换行芯片避免窄屏挤压）
        if (variants.size > 1) {
            val labels = remember(variants) {
                variants.map { v ->
                    val posLabel = DictEntry.compactPosAbbr(v.partOfSpeech).ifBlank { v.partOfSpeech }
                    val freqTag = v.frequencyLabels.firstOrNull()
                    val countSuffix = if (v.senses.size > 1) " (${v.senses.size})" else ""
                    if (freqTag != null && variants.size <= 3) {
                        "$posLabel · $freqTag"
                    } else if (v.homonym != null && variants.count { it.partOfSpeech == v.partOfSpeech } > 1) {
                        "$posLabel ${v.homonym}$countSuffix"
                    } else {
                        "$posLabel$countSuffix"
                    }
                }
            }
            if (variants.size <= 3) {
                ExpressiveTabBar(
                    tabs = labels,
                    selectedIndex = selectedIndex,
                    onSelect = onSelectVariant,
                    modifier = Modifier.widthIn(max = 440.dp),
                )
            } else {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    labels.forEachIndexed { idx, label ->
                        val selected = idx == selectedIndex
                        Surface(
                            shape = CircleShape,
                            color = if (selected) {
                                MaterialTheme.colorScheme.secondaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            },
                            modifier = Modifier
                                .clip(CircleShape)
                                .clickable { onSelectVariant(idx) },
                        ) {
                            Text(
                                text = label,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                ),
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        // 当前词目元信息条：词性全称、词目级语法、本词目独有音标（若与主词头音标不同）及 S/W/AWL
        val varUk = formatIpaDisplay(activeVariant.ukIpa)
        val varUs = formatIpaDisplay(activeVariant.usIpa)
        val headUk = formatIpaDisplay(entry.ukIpa)
        val headUs = formatIpaDisplay(entry.usIpa)
        val pronDiffersFromHead = (varUk != null && varUk != headUk) || (varUs != null && varUs != headUs)

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
            itemVerticalAlignment = Alignment.CenterVertically,
        ) {
            if (activeVariant.partOfSpeech.isNotBlank() && activeVariant.partOfSpeech != "other") {
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                ) {
                    Text(
                        text = activeVariant.partOfSpeech,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontStyle = FontStyle.Italic,
                        ),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp),
                    )
                }
            }
            activeVariant.grammar?.let { gram ->
                MicroGrammarTag(text = gram)
            }
            activeVariant.frequencyLabels.forEach { freq ->
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onNotice?.invoke(describeLongmanTag(freq)) },
                ) {
                    Text(
                        text = freq,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
            if (activeVariant.isAcademic) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.8f),
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onNotice?.invoke(describeLongmanTag("AWL")) },
                ) {
                    Text(
                        text = "AWL",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
            }
        }

        if (pronDiffersFromHead) {
            val accentOrder = remember(settings.primaryAccent) {
                if (settings.primaryAccent == PronAccent.US) {
                    listOf(PronAccent.US, PronAccent.UK)
                } else {
                    listOf(PronAccent.UK, PronAccent.US)
                }
            }
            val entryPron = pronunciationState?.takeIf {
                !it.isSentence && it.word.equals(entry.word, ignoreCase = true)
            }
            PhoneticAudioBar(
                word = entry.word,
                ukIpa = varUk,
                usIpa = varUs,
                samePron = varUk != null && varUs != null && varUk == varUs,
                posPrefix = "",
                altPosHint = "",
                accentOrder = accentOrder,
                entryPron = entryPron,
                haptic = haptic,
                onPronounce = onPronounce,
                onSelectAlternateVariant = null,
                onNotice = onNotice,
            )
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun LdoceSenseCardItem(
    index: Int,
    sense: LdoceSense,
    shape: Shape,
    showTopDivider: Boolean,
    showExamples: Boolean,
    examplesExpanded: Boolean,
    pronunciationState: PronunciationState?,
    primaryAccent: PronAccent,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onToggleMoreExamples: () -> Unit,
    onPronounceSentence: (String, PronAccent) -> Unit,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    val accent = MaterialTheme.colorScheme.primary
    val onSurface = MaterialTheme.colorScheme.onSurface
    // 朗文整段英文释义采用无下划线正文色，按下时才高亮，避免“满屏青绿下划线”视觉噪音
    val englishAnnotated = rememberClickableEnglishText(
        text = sense.english,
        underlineLinks = false,
        baseColor = onSurface,
        accentColor = accent,
        haptic = haptic,
        onJumpWord = onJumpWord,
    )

    val copySense: () -> Unit = {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        val combined = buildString {
            if (!sense.lexUnit.isNullOrBlank()) append(sense.lexUnit).append(" — ")
            append(sense.english)
            if (!sense.chinese.isNullOrBlank()) append('\n').append(sense.chinese)
        }
        clipboard.setText(AnnotatedString(combined))
        onNotice?.invoke("已复制双解释义")
    }

    Surface(
        shape = shape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column {
            if (showTopDivider) GroupDivider(start = 16.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .combinedClickable(
                        onClick = {},
                        onLongClick = copySense,
                        onLongClickLabel = "复制双解释义",
                    )
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                // 顶行：编号 + Signpost 路标 + 语法/语域微标签
                val hasMetaHeader = !sense.labelEnglish.isNullOrBlank() ||
                    !sense.grammar.isNullOrBlank() ||
                    !sense.register.isNullOrBlank() ||
                    !sense.lexUnit.isNullOrBlank()
                if (hasMetaHeader) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                        itemVerticalAlignment = Alignment.CenterVertically,
                    ) {
                        SenseNumberBadge(number = index + 1)
                        val labelEn = sense.labelEnglish
                        val labelCn = sense.labelChinese
                        if (!labelEn.isNullOrBlank()) {
                            val spText = if (!labelCn.isNullOrBlank()) {
                                "${labelEn.uppercase(Locale.US)} · $labelCn"
                            } else {
                                labelEn.uppercase(Locale.US)
                            }
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.8f),
                            ) {
                                Text(
                                    text = spText,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                )
                            }
                        }
                        if (!sense.lexUnit.isNullOrBlank()) {
                            Text(
                                text = sense.lexUnit!!,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        sense.grammar?.let { MicroGrammarTag(text = it) }
                        sense.register?.let { MicroRegisterTag(text = it) }
                    }
                }

                // 主视觉：英文释义（清晰高对比，支持点词连查）
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (!hasMetaHeader) {
                        Box(modifier = Modifier.padding(top = 3.dp)) {
                            SenseNumberBadge(number = index + 1)
                        }
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        if (sense.english.isNotBlank()) {
                            Text(
                                text = englishAnnotated,
                                style = MaterialTheme.typography.bodyLarge,
                                color = onSurface,
                            )
                        }
                        if (!sense.chinese.isNullOrBlank()) {
                            Text(
                                text = sense.chinese!!,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // 高频搭配句型条（如 insist (that) / advice on/about）
                if (sense.patterns.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        sense.patterns.forEach { pat ->
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            ) {
                                Text(
                                    text = pat,
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                )
                            }
                        }
                    }
                }

                // 双语例句区（默认展示第 1 条例句，点击“+N 条例句”展开剩余，点击小喇叭离线 TTS 朗读）
                if (showExamples && sense.examples.isNotEmpty()) {
                    val shown = if (examplesExpanded) sense.examples else sense.examples.take(1)
                    Column(
                        modifier = Modifier.padding(top = 2.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        shown.forEach { ex ->
                            LdoceExampleRow(
                                example = ex,
                                isPlaying = pronunciationState != null &&
                                    pronunciationState.isSentence &&
                                    pronunciationState.word == ex.english,
                                primaryAccent = primaryAccent,
                                haptic = haptic,
                                onPronounceSentence = onPronounceSentence,
                                onJumpWord = onJumpWord,
                            )
                        }
                        if (sense.examples.size > 1) {
                            Text(
                                text = if (examplesExpanded) {
                                    "收起其余例句"
                                } else {
                                    "展开其余 ${sense.examples.size - 1} 条例句"
                                },
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(onClick = onToggleMoreExamples)
                                    .padding(horizontal = 4.dp, vertical = 2.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LdoceExampleRow(
    example: LdoceExample,
    isPlaying: Boolean,
    primaryAccent: PronAccent,
    haptic: HapticFeedback,
    onPronounceSentence: (String, PronAccent) -> Unit,
    onJumpWord: (String) -> Unit,
) {
    val barColor = if (isPlaying) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.outlineVariant
    }
    val enColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.88f)
    val accent = MaterialTheme.colorScheme.primary
    val annotated = rememberClickableEnglishText(
        text = example.english,
        underlineLinks = false,
        baseColor = enColor,
        accentColor = accent,
        haptic = haptic,
        onJumpWord = onJumpWord,
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .drawBehind {
                val barW = 2.dp.toPx()
                drawRoundRect(
                    color = barColor,
                    topLeft = Offset(0f, 3.dp.toPx()),
                    size = Size(barW, (size.height - 6.dp.toPx()).coerceAtLeast(barW)),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f),
                )
            }
            .padding(start = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = annotated,
                style = MaterialTheme.typography.bodyMedium,
                color = enColor,
            )
            if (!example.chinese.isNullOrBlank()) {
                Text(
                    text = example.chinese!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        IconButton(
            onClick = {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onPronounceSentence(example.english, primaryAccent)
            },
            modifier = Modifier.size(30.dp),
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Outlined.Stop else Icons.AutoMirrored.Outlined.VolumeUp,
                contentDescription = if (isPlaying) "停止例句朗读" else "朗读例句",
                tint = if (isPlaying) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                },
                modifier = Modifier.size(16.dp),
            )
        }
    }
}

@Composable
private fun LdoceExpandSensesFooter(
    totalCount: Int,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(bottomStart = 20.dp, bottomEnd = 20.dp))
            .clickable(onClick = onClick),
    ) {
        Column {
            GroupDivider(start = 16.dp)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 11.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "展开全部 $totalCount 个义项",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                )
                Spacer(Modifier.width(4.dp))
                Icon(
                    imageVector = Icons.Outlined.ExpandMore,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(17.dp),
                )
            }
        }
    }
}

@Composable
private fun LdoceCollocationsCard(
    collocations: List<LdoceCollocation>,
    expanded: Boolean,
    showAll: Boolean,
    onToggleExpanded: () -> Unit,
    onShowAll: () -> Unit,
    onJumpWord: (String) -> Unit,
    haptic: HapticFeedback,
) {
    GroupSurface {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "常用搭配",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${collocations.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起搭配" else "展开搭配",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            val visible = if (showAll) collocations else collocations.take(DEFAULT_VISIBLE_COLLOCATIONS)
            Column {
                visible.forEach { item ->
                    GroupDivider(start = 16.dp)
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(3.dp),
                    ) {
                        val annotated = rememberClickableEnglishText(
                            text = item.english,
                            underlineLinks = false,
                            baseColor = MaterialTheme.colorScheme.onSurface,
                            accentColor = MaterialTheme.colorScheme.primary,
                            haptic = haptic,
                            onJumpWord = onJumpWord,
                        )
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.weight(1f),
                            )
                            if (!item.category.isNullOrBlank()) {
                                Text(
                                    text = item.category!!,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        if (!item.chinese.isNullOrBlank()) {
                            Text(
                                text = item.chinese!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        item.example?.let { ex ->
                            Text(
                                text = ex.english,
                                style = MaterialTheme.typography.bodySmall.copy(fontStyle = FontStyle.Italic),
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                            )
                        }
                    }
                }
                if (!showAll && collocations.size > DEFAULT_VISIBLE_COLLOCATIONS) {
                    GroupDivider(start = 16.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onShowAll)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "展开全部 ${collocations.size} 条搭配",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun LdocePhrasalVerbsCard(
    phrasalVerbs: List<LdocePhrasalVerb>,
    expanded: Boolean,
    showAll: Boolean,
    onToggleExpanded: () -> Unit,
    onShowAll: () -> Unit,
    onJumpWord: (String) -> Unit,
) {
    GroupSurface {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable(onClick = onToggleExpanded)
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "动词短语",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = "${phrasalVerbs.size}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                )
            }
            Icon(
                imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                contentDescription = if (expanded) "收起动词短语" else "展开动词短语",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(19.dp),
            )
        }

        AnimatedVisibility(
            visible = expanded,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            val visible = if (showAll) phrasalVerbs else phrasalVerbs.take(DEFAULT_VISIBLE_PHRASAL_VERBS)
            Column {
                visible.forEach { pv ->
                    GroupDivider(start = 16.dp)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJumpWord(pv.jumpTarget) }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            Text(
                                text = pv.headword,
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            val desc = pv.chinese?.takeIf { it.isNotBlank() } ?: pv.english
                            if (!desc.isNullOrBlank()) {
                                Text(
                                    text = desc,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                        Icon(
                            imageVector = Icons.AutoMirrored.Outlined.ArrowForward,
                            contentDescription = "查短语 ${pv.jumpTarget}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp),
                        )
                    }
                }
                if (!showAll && phrasalVerbs.size > DEFAULT_VISIBLE_PHRASAL_VERBS) {
                    GroupDivider(start = 16.dp)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onShowAll)
                            .padding(vertical = 10.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "展开全部 ${phrasalVerbs.size} 个动词短语",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun CompactLdoceFallbackSection(
    variants: List<LdoceVariant>,
    clipboard: ClipboardManager,
    haptic: HapticFeedback,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    val preview = remember(variants) {
        buildList {
            for (v in variants) {
                val abbr = DictEntry.compactPosAbbr(v.partOfSpeech)
                for (s in v.senses) {
                    if (size >= 3) break
                    add(abbr to s)
                }
                if (size >= 3) break
            }
        }
    }
    if (preview.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "朗文释义")
        GroupSurface {
            preview.forEachIndexed { idx, (posAbbr, sense) ->
                if (idx > 0) GroupDivider(start = 16.dp)
                val annotated = rememberClickableEnglishText(
                    text = sense.english,
                    underlineLinks = false,
                    baseColor = MaterialTheme.colorScheme.onSurface,
                    accentColor = MaterialTheme.colorScheme.primary,
                    haptic = haptic,
                    onJumpWord = onJumpWord,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .combinedClickable(
                            onClick = {},
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                val txt = listOfNotNull(sense.english.takeIf { it.isNotBlank() }, sense.chinese)
                                    .joinToString("\n")
                                clipboard.setText(AnnotatedString(txt))
                                onNotice?.invoke("已复制释义")
                            },
                        )
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top,
                ) {
                    if (posAbbr.isNotBlank()) {
                        PosMicroBadge(text = posAbbr)
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        if (!sense.chinese.isNullOrBlank()) {
                            Text(
                                text = sense.chinese!!,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                        if (sense.english.isNotBlank()) {
                            Text(
                                text = annotated,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SenseNumberBadge(number: Int) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        modifier = Modifier.size(20.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = number.toString(),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun MicroGrammarTag(text: String) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun MicroRegisterTag(text: String) {
    Surface(
        shape = RoundedCornerShape(5.dp),
        color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontStyle = FontStyle.Italic),
            color = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun rememberClickableEnglishText(
    text: String,
    underlineLinks: Boolean,
    baseColor: Color,
    accentColor: Color,
    haptic: HapticFeedback,
    onJumpWord: (String) -> Unit,
): AnnotatedString = remember(text, underlineLinks, baseColor, accentColor) {
    val linkStyle = if (underlineLinks) {
        SpanStyle(color = accentColor, textDecoration = TextDecoration.Underline)
    } else {
        SpanStyle(color = baseColor)
    }
    buildAnnotatedString {
        val tokens = WordNormalizer.tokenizeEnglishWords(text)
        for (token in tokens) {
            val target = token.lookupWord
            if (target != null) {
                withLink(
                    LinkAnnotation.Clickable(
                        tag = "word",
                        styles = TextLinkStyles(
                            style = linkStyle,
                            pressedStyle = SpanStyle(
                                color = accentColor,
                                background = accentColor.copy(alpha = 0.14f),
                            ),
                        ),
                        linkInteractionListener = {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onJumpWord(target)
                        },
                    ),
                ) {
                    append(token.text)
                }
            } else {
                append(token.text)
            }
        }
    }
}

private fun formatIpaDisplay(raw: String?): String? {
    val trimmed = raw?.trim().orEmpty()
    if (trimmed.isEmpty()) return null
    return if (trimmed.startsWith("/") || trimmed.startsWith("[")) trimmed else "/$trimmed/"
}

private fun describeLongmanTag(tag: String): String = when (tag) {
    "S1" -> "S1 · 朗文英语口语最高频前 1,000 词"
    "S2" -> "S2 · 朗文英语口语高频前 2,000 词"
    "S3" -> "S3 · 朗文英语口语高频前 3,000 词"
    "W1" -> "W1 · 朗文书面语最高频前 1,000 词"
    "W2" -> "W2 · 朗文书面语高频前 2,000 词"
    "W3" -> "W3 · 朗文书面语高频前 3,000 词"
    "AWL" -> "AWL · Academic Word List 学术核心词表"
    else -> tag
}

private fun groupedCardShape(index: Int, total: Int): Shape {
    val radius = 20.dp
    return when {
        total <= 1 -> RoundedCornerShape(radius)
        index == 0 -> RoundedCornerShape(topStart = radius, topEnd = radius)
        index == total - 1 -> RoundedCornerShape(bottomStart = radius, bottomEnd = radius)
        else -> RectangleShape
    }
}

// ============================= COCA / EPFD / 个人笔记 =============================

@Composable
private fun CocaFrequencySection(
    wordKey: String,
    cocaList: List<CocaFreq>,
) {
    val totalAll = remember(cocaList) { cocaList.sumOf { it.total }.coerceAtLeast(1) }
    val numFmt = remember { NumberFormat.getIntegerInstance(Locale.US) }
    // 单一词性时默认展开五维分布，减少不必要的一次点击
    var expandedPos by rememberSaveable(wordKey) {
        mutableStateOf(if (cocaList.size == 1) cocaList.first().pos else null)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "COCA 语料词频")
        GroupSurface {
            cocaList.forEachIndexed { idx, item ->
                if (idx > 0) GroupDivider(start = 16.dp)
                val expanded = expandedPos == item.pos
                val posShare = item.total.toFloat() / totalAll.toFloat()

                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { expandedPos = if (expanded) null else item.pos }
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = item.pos,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Text(
                            text = "#${numFmt.format(item.rank)}",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = numFmt.format(item.total),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (cocaList.size > 1) {
                            Spacer(Modifier.weight(1f))
                            Text(
                                text = "${(posShare * 100f).toInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        } else {
                            Spacer(Modifier.weight(1f))
                        }
                        Icon(
                            imageVector = if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                            contentDescription = if (expanded) "收起分布" else "展开五维语料分布",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                    }

                    if (cocaList.size > 1) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(posShare.coerceIn(0.03f, 1f))
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary),
                            )
                        }
                    }

                    AnimatedVisibility(
                        visible = expanded,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        CocaGenreChart(item = item)
                    }
                }
            }
        }
    }
}

@Composable
private fun CocaGenreChart(item: CocaFreq) {
    val maxVal = remember(item) { item.genres.maxOfOrNull { it.second }?.coerceAtLeast(1) ?: 1 }
    val labels = remember { listOf("口语", "小说", "杂志", "报纸", "学术") }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 6.dp, bottom = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        item.genres.forEachIndexed { idx, (_, count) ->
            val ratio = (count.toFloat() / maxVal.toFloat()).coerceIn(0.06f, 1f)
            val compactCount = remember(count) { WordNormalizer.formatCompactCount(count) }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = compactCount,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(52.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .widthIn(max = 36.dp)
                            .fillMaxWidth()
                            .fillMaxHeight(ratio)
                            .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp))
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f)),
                    )
                }
                Text(
                    text = labels.getOrElse(idx) { "" },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun EpfdSection(epfd: EpfdFreq) {
    val metrics = remember(epfd) {
        buildList {
            epfd.rank?.let { add("短语排名" to "#$it") }
            epfd.freq?.let { add("语料频次" to "$it") }
            epfd.dict?.let { add("词典收录" to "$it") }
            epfd.cmpt?.let { add("组成度" to "$it") }
            epfd.spoken?.let { add("口语频次" to "$it") }
        }
    }
    if (metrics.isEmpty()) return

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "短语词频")
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            metrics.forEach { (label, value) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = value,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PersonalNoteCard(
    note: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.largeIncreased,
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.largeIncreased)
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Icon(
                imageVector = Icons.Outlined.EditNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp),
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "笔记",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = note.ifBlank { "点击记录用法或例句（已绑定欧路时自动同步）" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (note.isBlank()) {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                )
            }
        }
    }
}

@Composable
private fun NoteEditorDialog(
    word: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit,
) {
    var draft by remember(word, initialNote) { mutableStateOf(initialNote) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("$word · 笔记") },
        text = {
            OutlinedTextField(
                value = draft,
                onValueChange = { draft = it },
                placeholder = { Text("写下语境、例句或记忆点…") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth(),
            )
        },
        confirmButton = {
            TextButton(onClick = { onSave(draft.trim()) }) { Text("保存") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("取消") }
        },
    )
}
