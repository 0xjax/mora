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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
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
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import app.mora.core.model.CocaFreq
import app.mora.core.model.DefinitionLine
import app.mora.core.model.DictEntry
import app.mora.core.model.EpfdFreq
import app.mora.core.model.LookupResult
import app.mora.core.model.SenseRatio
import app.mora.core.search.WordNormalizer
import app.mora.data.audio.PronunciationState
import app.mora.data.store.MoraSettings
import app.mora.data.store.PronAccent
import app.mora.ui.components.EditorialSectionHeader
import app.mora.ui.components.GroupDivider
import app.mora.ui.components.GroupSurface
import app.mora.ui.components.TonalMetaPill
import java.text.NumberFormat
import java.util.Locale

/**
 * 0ms 纯原生 Jetpack Compose TLD 词条视图。
 *
 * 首帧即终态，无任何 WebView / CSS / JS 跳动；所有英文词、词形变化与原型均可点击连查，
 * 支持单击音标直读、长按发音胶囊 0.7× 慢速朗读与长按复制单条释义。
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
    onNotice: ((String) -> Unit)? = null,
    compact: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val primaryEntry = result.entries.firstOrNull() ?: return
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
                onPronounce = onPronounce,
                onToggleSave = { onToggleSave(entry) },
                onJumpWord = onJumpWord,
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
                    onJumpWord = onJumpWord,
                    onNotice = onNotice,
                )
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
private fun LemmaResolvedBanner(
    original: String,
    lemma: String,
    primaryAccent: PronAccent,
    pronunciationState: PronunciationState?,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
) {
    val active = pronunciationState?.word.equals(original, ignoreCase = true)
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

@Composable
private fun EntryHeaderBlock(
    entry: DictEntry,
    settings: MoraSettings,
    isSaved: Boolean,
    pronunciationState: PronunciationState?,
    onPronounce: (String, PronAccent, Boolean) -> Unit,
    onToggleSave: () -> Unit,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val accentOrder = remember(settings.primaryAccent) {
        if (settings.primaryAccent == PronAccent.US) {
            listOf(PronAccent.US, PronAccent.UK)
        } else {
            listOf(PronAccent.UK, PronAccent.US)
        }
    }
    val entryPron = pronunciationState?.takeIf { it.word.equals(entry.word, ignoreCase = true) }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = entry.word,
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground,
                )
                if (!entry.ipa.isNullOrBlank()) {
                    // NOTE: TLD 原始词库单音标以英式 RP 为主，标注「英」避免与默认美音胶囊产生错位困惑，且支持单击直读。
                    Row(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .clickable(
                                role = Role.Button,
                                onClickLabel = "朗读 ${entry.word}",
                            ) {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onPronounce(entry.word, settings.primaryAccent, false)
                            }
                            .padding(vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(4.dp),
                            color = MaterialTheme.colorScheme.surfaceContainerHighest,
                        ) {
                            Text(
                                text = "英",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp),
                            )
                        }
                        Text(
                            text = entry.ipa!!,
                            style = MaterialTheme.typography.bodyMedium.copy(fontFamily = FontFamily.SansSerif),
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }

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

        // 发音胶囊（单击正常读，长按 0.7× 慢速读）+ 柯林斯星级
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            accentOrder.forEach { accent ->
                val matched = entryPron?.takeIf { it.accent == accent }
                val isThisAccent = matched != null
                val isLoading = matched?.loading == true
                val isSlow = matched?.slow == true
                Surface(
                    shape = CircleShape,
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
                        .heightIn(min = 38.dp)
                        .clip(CircleShape)
                        .combinedClickable(
                            role = Role.Button,
                            onClickLabel = "${accent.label}音朗读",
                            onLongClickLabel = "${accent.label}音慢速朗读",
                            onClick = { onPronounce(entry.word, accent, false) },
                            onLongClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                onPronounce(entry.word, accent, true)
                                onNotice?.invoke("${accent.label}音 0.7× 慢速朗读")
                            },
                        ),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 13.dp, vertical = 8.dp),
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
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Text(
                            text = if (isSlow) "${accent.label} 0.7×" else accent.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isThisAccent) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            },
                        )
                    }
                }
            }

            if (settings.showExams && entry.collinsStars > 0) {
                Spacer(Modifier.weight(1f))
                CollinsStarDots(stars = entry.collinsStars)
            }
        }

        // 考纲标签
        if (settings.showExams && entry.exams.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                entry.exams.forEach { tag ->
                    TonalMetaPill(
                        text = tag,
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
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

        // 词形变化与比较级（每项可点跳）
        val linkedForms = entry.forms + entry.grades
        if (linkedForms.isNotEmpty()) {
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                linkedForms.distinct().forEach { form ->
                    val same = form.equals(entry.word, ignoreCase = true)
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

@Composable
private fun DefinitionsSection(
    definitions: List<DefinitionLine>,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        EditorialSectionHeader(title = "释义")
        GroupSurface {
            definitions.forEachIndexed { index, line ->
                if (index > 0) GroupDivider(start = 16.dp)
                DefinitionRow(line = line, onJumpWord = onJumpWord, onNotice = onNotice)
            }
        }
    }
}

@Composable
private fun DefinitionRow(
    line: DefinitionLine,
    onJumpWord: (String) -> Unit,
    onNotice: ((String) -> Unit)?,
) {
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val haptic = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    val quoteBarColor = MaterialTheme.colorScheme.outlineVariant
    val textColor = if (line.isQuote) {
        MaterialTheme.colorScheme.onSurfaceVariant
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val linkBaseStyle = remember(line.isQuote, accent, textColor) {
        if (line.isQuote) {
            SpanStyle(color = textColor)
        } else {
            SpanStyle(
                color = accent,
                textDecoration = TextDecoration.Underline,
            )
        }
    }
    val annotated = remember(line.text, accent, linkBaseStyle) {
        buildAnnotatedString {
            val tokens = WordNormalizer.tokenizeEnglishWords(line.text)
            for (token in tokens) {
                val target = token.lookupWord
                if (target != null) {
                    withLink(
                        LinkAnnotation.Clickable(
                            tag = "word",
                            styles = TextLinkStyles(
                                style = linkBaseStyle,
                                pressedStyle = SpanStyle(
                                    color = accent,
                                    background = accent.copy(alpha = 0.14f),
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
