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
 * 单条简明释义或引语行（TLD 速查层）。
 */
data class DefinitionLine(
    val pos: String? = null,
    val text: String,
    val isWeb: Boolean = false,
    val isQuote: Boolean = false,
)

/**
 * 朗文双语例句。
 */
data class LdoceExample(
    val english: String,
    val chinese: String? = null,
)

/**
 * 朗文双解单条义项（含 Signpost 路标、语法/语域微标签、常用句型与双语例句）。
 */
data class LdoceSense(
    val english: String,
    val chinese: String? = null,
    val labelEnglish: String? = null,
    val labelChinese: String? = null,
    val lexUnit: String? = null,
    val grammar: String? = null,
    val register: String? = null,
    val patterns: List<String> = emptyList(),
    val examples: List<LdoceExample> = emptyList(),
)

/**
 * 朗文常用搭配条目。
 */
data class LdoceCollocation(
    val english: String,
    val chinese: String? = null,
    val category: String? = null,
    val example: LdoceExample? = null,
)

/**
 * 朗文动词短语（支持一键点击跳转短语词条）。
 */
data class LdocePhrasalVerb(
    val headword: String,
    val jumpTarget: String,
    val chinese: String? = null,
    val english: String? = null,
)

/**
 * 朗文同形词目 / 分词性学习区块。
 */
data class LdoceVariant(
    val partOfSpeech: String,
    val homonym: String? = null,
    val ukIpa: String? = null,
    val usIpa: String? = null,
    val grammar: String? = null,
    val frequencyLabels: List<String> = emptyList(),
    val isAcademic: Boolean = false,
    val senses: List<LdoceSense> = emptyList(),
    val collocations: List<LdoceCollocation> = emptyList(),
    val phrasalVerbs: List<LdocePhrasalVerb> = emptyList(),
)

/**
 * 强类型结构化词条：融合 TLD 速查/语料层与 LDOCE6++ 双解学习层，端侧纯 Compose 首帧直绘。
 */
data class DictEntry(
    val word: String,
    val ukIpa: String? = null,
    val usIpa: String? = null,
    val forms: List<String> = emptyList(),
    val lemma: LemmaInfo? = null,
    val grades: List<String> = emptyList(),
    val exams: List<String> = emptyList(),
    val collinsStars: Int = 0,
    val coca: List<CocaFreq> = emptyList(),
    val senseRatios: List<SenseRatio> = emptyList(),
    val phraseFreq: EpfdFreq? = null,
    val definitions: List<DefinitionLine> = emptyList(),
    val ldoceVariants: List<LdoceVariant> = emptyList(),
    val hasUsAudio: Boolean = true,
    val hasUkAudio: Boolean = true,
) {
    /** 兼容旧版单音标读取接口（优先英式音标，无则回落美式）。 */
    val ipa: String?
        get() = ukIpa ?: usIpa

    /** 跨词目去重后的朗文核心词频标签（S1..S3 / W1..W3）。 */
    val longmanFrequencyLabels: List<String>
        get() {
            if (ldoceVariants.isEmpty()) return emptyList()
            val seen = LinkedHashSet<String>()
            for (v in ldoceVariants) {
                for (tag in v.frequencyLabels) seen.add(tag)
            }
            return seen.toList()
        }

    /** 是否属于学术词表（AWL）。 */
    val isAcademicWord: Boolean
        get() = ldoceVariants.any { it.isAcademic }

    /** 是否存在多词目异音（如 record 名词 /ˈrekɔːd/ 与动词 /rɪˈkɔːd/），用于在首屏提醒学习者。 */
    val hasDistinctVariantPronunciations: Boolean
        get() {
            if (ldoceVariants.size < 2) return false
            val firstUk = ldoceVariants[0].ukIpa ?: ukIpa
            val firstUs = ldoceVariants[0].usIpa ?: usIpa
            for (i in 1 until ldoceVariants.size) {
                val v = ldoceVariants[i]
                if ((v.ukIpa != null && v.ukIpa != firstUk) || (v.usIpa != null && v.usIpa != firstUs)) {
                    return true
                }
            }
            return false
        }

    val brief: String
        get() {
            val primary = definitions.firstOrNull { !it.isQuote && !it.isWeb }
                ?: definitions.firstOrNull { !it.isQuote }
                ?: definitions.firstOrNull()
            if (primary != null) {
                val raw = if (primary.pos.isNullOrBlank()) primary.text else "${primary.pos} ${primary.text}"
                return if (raw.length > 56) raw.take(55) + "…" else raw
            }
            for (variant in ldoceVariants) {
                val sense = variant.senses.firstOrNull { !it.chinese.isNullOrBlank() || it.english.isNotBlank() }
                    ?: continue
                val text = sense.chinese?.takeIf { it.isNotBlank() } ?: sense.english
                val abbr = compactPosAbbr(variant.partOfSpeech)
                val raw = if (abbr.isBlank()) text else "$abbr $text"
                return if (raw.length > 56) raw.take(55) + "…" else raw
            }
            if (lemma != null) return lemma.description.take(56)
            if (senseRatios.isNotEmpty()) {
                return senseRatios.take(3).joinToString("，") { "${it.meaning}(${it.percent}%)" }.take(56)
            }
            return ""
        }

    companion object {
        fun compactPosAbbr(pos: String): String = when (pos.trim().lowercase()) {
            "noun" -> "n."
            "verb" -> "v."
            "adjective" -> "adj."
            "adverb" -> "adv."
            "preposition" -> "prep."
            "conjunction" -> "conj."
            "pronoun" -> "pron."
            "determiner" -> "det."
            "interjection" -> "int."
            "phrasal verb" -> "phr.v."
            "modal verb", "auxiliary verb" -> "aux.v."
            "definite article", "indefinite article" -> "art."
            "number" -> "num."
            "other", "" -> ""
            else -> pos.trim()
        }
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
    val schemaVersion: Int = 1,
    val lexicalSource: String = "",
    val corpusSource: String = "",
)
