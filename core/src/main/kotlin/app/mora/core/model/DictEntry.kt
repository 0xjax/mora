package app.mora.core.model

/**
 * 原型指向（如 went -> go）。
 */
data class LemmaInfo(
    val target: String,
    val description: String,
)

/**
 * COCA 语料库分词性统计（编译期已按 rank 升序排好）。
 */
data class CocaFreq(
    val pos: String,
    val rank: Int,
    val total: Int,
    val spoken: Int,
    val fiction: Int,
    val magazine: Int,
    val newspaper: Int,
    val academic: Int,
) {
    val genres: List<Pair<String, Int>>
        get() = listOf(
            "Spoken" to spoken,
            "Fiction" to fiction,
            "Magazine" to magazine,
            "Newspaper" to newspaper,
            "Academic" to academic,
        )
}

/**
 * 词义占比条目（如 "跑" -> 65%）。
 */
data class SenseRatio(
    val meaning: String,
    val percent: Int,
)

/**
 * 英文短语词频（EPFD）。
 */
data class EpfdFreq(
    val rank: Int? = null,
    val freq: Int? = null,
    val dict: Int? = null,
    val cmpt: Int? = null,
    val spoken: Int? = null,
)

/**
 * 单条释义或引语行。
 */
data class DefinitionLine(
    val pos: String? = null,
    val text: String,
    val isWeb: Boolean = false,
    val isQuote: Boolean = false,
)

/**
 * 强类型结构化词条：端侧纯 Compose 直接绘制，零 HTML / CSS / JS 解析。
 */
data class DictEntry(
    val word: String,
    val ipa: String? = null,
    val forms: List<String> = emptyList(),
    val lemma: LemmaInfo? = null,
    val grades: List<String> = emptyList(),
    val exams: List<String> = emptyList(),
    val collinsStars: Int = 0,
    val coca: List<CocaFreq> = emptyList(),
    val senseRatios: List<SenseRatio> = emptyList(),
    val phraseFreq: EpfdFreq? = null,
    val definitions: List<DefinitionLine> = emptyList(),
    val hasUsAudio: Boolean = true,
    val hasUkAudio: Boolean = true,
) {
    val brief: String
        get() {
            val primary = definitions.firstOrNull { !it.isQuote && !it.isWeb }
                ?: definitions.firstOrNull { !it.isQuote }
                ?: definitions.firstOrNull()
            if (primary != null) {
                val raw = if (primary.pos.isNullOrBlank()) primary.text else "${primary.pos} ${primary.text}"
                return if (raw.length > 56) raw.take(55) + "…" else raw
            }
            if (lemma != null) return lemma.description.take(56)
            if (senseRatios.isNotEmpty()) {
                return senseRatios.take(3).joinToString("，") { "${it.meaning}(${it.percent}%)" }.take(56)
            }
            return ""
        }
}

/**
 * 前缀联想 / 拼写建议候选条目。
 */
data class DictSuggestion(
    val word: String,
    val brief: String,
    val rank: Int = 0,
)

/**
 * 单次查词结果（含耗时微秒，便于性能可观测）。
 */
data class LookupResult(
    val query: String,
    val entries: List<DictEntry>,
    val resolvedViaLemma: String? = null,
    val suggestions: List<DictSuggestion> = emptyList(),
    val elapsedMicros: Long = 0L,
)

/**
 * 已装载词库的元信息。
 */
data class DictMeta(
    val title: String,
    val edition: String,
    val entryCount: Int,
    val blockCount: Int,
    val builtAt: String,
    val fileSizeBytes: Long = 0L,
)
