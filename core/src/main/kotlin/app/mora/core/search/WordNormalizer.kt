package app.mora.core.search

import kotlin.math.abs
import kotlin.math.min

/**
 * 文本片段：用于原生 Compose 释义中识别可点击连查的英文单词。
 */
data class TextToken(
    val text: String,
    val lookupWord: String? = null,
)

/**
 * 词头归一化（StripKey）、英语词形还原候选、有界编辑距离与英文分词。
 */
object WordNormalizer {
    private val nonWordRegex = Regex("[^\\p{L}\\p{N}]")
    private val englishTokenRegex = Regex("[A-Za-z]+(?:['’][A-Za-z]+)?")
    private const val EDGE_PUNCTUATION = "\"'“”‘’()[]{}<>《》【】「」『』.,!?;:，。！？；：、·—–-"

    /**
     * 清洗来自系统划词菜单（`ACTION_PROCESS_TEXT`）或分享的选中文本：
     * 取首条非空行、折叠多余空白并剥离边缘标点，保留词内连字符与撇号，避免词形还原漏匹配。
     */
    fun sanitizeSelectedText(raw: String?): String {
        val firstLine = raw
            ?.lineSequence()
            ?.map { it.trim() }
            ?.firstOrNull { it.isNotEmpty() }
            ?: return ""
        return firstLine
            .replace(Regex("\\s+"), " ")
            .trim { it.isWhitespace() || it in EDGE_PUNCTUATION }
            .take(80)
    }

    /**
     * 与编译期 `MdictReader.normalizeKey` 保持严格一致：去除标点空格并转小写，中文保持原样。
     */
    fun normalizeKey(input: String): String =
        nonWordRegex.replace(input.trim().lowercase(), "")

    /**
     * 生成发音本地缓存文件名（保留词边界并附加稳定短哈希，避免 `take off` 与 `takeoff` 碰撞）。
     */
    fun audioCacheKey(input: String): String {
        val clean = input.trim().lowercase().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return ""
        val slug = clean.replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40).ifEmpty { "w" }
        var hash = 0x811c9dc5.toInt()
        for (ch in clean) {
            hash = (hash xor ch.code) * 0x01000193
        }
        val hex = hash.toUInt().toString(16).padStart(8, '0')
        return "${slug}_$hex"
    }

    /**
     * 紧凑格式化语料词频数字，避免柱状图窄列大数截断（如 56,221 -> 56.2k，1,250,000 -> 1.3M）。
     */
    fun formatCompactCount(count: Int): String = when {
        count >= 1_000_000 -> String.format(java.util.Locale.US, "%.1fM", count / 1_000_000.0)
        count >= 10_000 -> String.format(java.util.Locale.US, "%.1fk", count / 1_000.0)
        count >= 1_000 -> String.format(java.util.Locale.US, "%.1fk", count / 1_000.0)
        else -> count.toString()
    }

    /** 判断文本是否包含中文字符（用于触发极速中文反查）。 */
    fun containsHan(input: String): Boolean =
        input.any { Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN }

    /**
     * 从剪贴板原始文本中克制提取适合一键查词的短词/短语；
     * 自动过滤链接、邮箱、路径、纯数字及长段落，避免误打扰。
     */
    fun extractClipboardCandidate(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty() || trimmed.contains('\n') || trimmed.contains('\r')) return null
        val lower = trimmed.lowercase()
        if (
            lower.contains("://") ||
            lower.startsWith("www.") ||
            lower.contains('@') ||
            lower.contains('/') ||
            lower.contains('\\')
        ) {
            return null
        }

        val cleaned = trimmed
            .trim { it in "\"'“”‘’()[]{}《》【】「」『』.,!?;:，。！？；：" }
            .replace(Regex("\\s+"), " ")
            .trim()
        if (cleaned.isEmpty()) return null

        if (containsHan(cleaned)) {
            if (cleaned.length !in 1..8) return null
            return if (cleaned.all {
                    Character.UnicodeScript.of(it.code) == Character.UnicodeScript.HAN ||
                        it in 'A'..'Z' || it in 'a'..'z'
                }
            ) {
                cleaned
            } else {
                null
            }
        }

        if (cleaned.length !in 2..48) return null
        val words = cleaned.split(' ')
        if (words.size > 4) return null
        val validToken = Regex("[A-Za-z]+(?:['’-][A-Za-z]+)*")
        return if (words.all { validToken.matches(it) }) cleaned else null
    }

    /**
     * 生成给定英文词的原型候选列表（按命中优先级排序，不含原词本身）。
     * 用于核心库未收录变形词或输入屈折形式时自动归并到原型。
     */
    fun lemmaCandidates(input: String): List<String> {
        val w = input.trim().lowercase()
        if (w.length < 3 || !w.all { it in 'a'..'z' || it == '\'' }) return emptyList()

        val out = LinkedHashSet<String>()
        IRREGULAR_LEMMAS[w]?.let(out::add)

        // 复数与三单
        if (w.endsWith("ies") && w.length > 4) out.add(w.dropLast(3) + "y")
        if (w.endsWith("ves") && w.length > 4) {
            out.add(w.dropLast(3) + "f")
            out.add(w.dropLast(3) + "fe")
        }
        if (w.endsWith("ches") || w.endsWith("shes") || w.endsWith("xes") || w.endsWith("zes") || w.endsWith("ses")) {
            out.add(w.dropLast(2))
        }
        if (w.endsWith("s") && !w.endsWith("ss") && w.length > 3) {
            out.add(w.dropLast(1))
        }

        // 过去式 / 过去分词
        if (w.endsWith("ied") && w.length > 4) out.add(w.dropLast(3) + "y")
        if (w.endsWith("ed") && w.length > 4) {
            val stem = w.dropLast(2)
            out.add(stem)
            out.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) {
                out.add(stem.dropLast(1))
            }
        }

        // 现在分词 / 动名词
        if (w.endsWith("ing") && w.length > 5) {
            val stem = w.dropLast(3)
            out.add(stem)
            out.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) {
                out.add(stem.dropLast(1))
            }
            if (stem.endsWith("y")) {
                out.add(stem.dropLast(1) + "ie")
            }
        }

        // 比较级 / 最高级
        if (w.endsWith("ier") && w.length > 4) out.add(w.dropLast(3) + "y")
        if (w.endsWith("iest") && w.length > 5) out.add(w.dropLast(4) + "y")
        if (w.endsWith("er") && w.length > 4) {
            val stem = w.dropLast(2)
            out.add(stem)
            out.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) out.add(stem.dropLast(1))
        }
        if (w.endsWith("est") && w.length > 5) {
            val stem = w.dropLast(3)
            out.add(stem)
            out.add(stem + "e")
            if (stem.length >= 2 && stem.last() == stem[stem.length - 2]) out.add(stem.dropLast(1))
        }

        out.remove(w)
        return out.toList()
    }

    /**
     * 有界编辑距离，超过 cutoff 提前终止，避免在大候选中做无用计算。
     */
    fun editDistance(a: String, b: String, cutoff: Int): Int {
        if (abs(a.length - b.length) > cutoff) return cutoff + 1
        var prev = IntArray(b.length + 1) { it }
        var cur = IntArray(b.length + 1)
        for (i in 1..a.length) {
            cur[0] = i
            var rowMin = i
            val ca = a[i - 1]
            for (j in 1..b.length) {
                val cost = if (ca == b[j - 1]) 0 else 1
                val value = min(min(prev[j] + 1, cur[j - 1] + 1), prev[j - 1] + cost)
                cur[j] = value
                if (value < rowMin) rowMin = value
            }
            if (rowMin > cutoff) return cutoff + 1
            val tmp = prev
            prev = cur
            cur = tmp
        }
        return prev[b.length]
    }

    /**
     * 将一段含中英文混排的释义/引语切分为普通文本与可点查的英文单词。
     */
    fun tokenizeEnglishWords(text: String): List<TextToken> {
        if (text.isEmpty()) return emptyList()
        val result = ArrayList<TextToken>()
        var cursor = 0
        for (match in englishTokenRegex.findAll(text)) {
            if (match.range.first > cursor) {
                result.add(TextToken(text.substring(cursor, match.range.first)))
            }
            val token = match.value
            val lookup = if (token.length >= 2) token.replace('’', '\'') else null
            result.add(TextToken(token, lookup))
            cursor = match.range.last + 1
        }
        if (cursor < text.length) {
            result.add(TextToken(text.substring(cursor)))
        }
        return result
    }

    private val IRREGULAR_LEMMAS: Map<String, String> = mapOf(
        "am" to "be", "is" to "be", "are" to "be", "was" to "be", "were" to "be", "been" to "be",
        "has" to "have", "had" to "have",
        "does" to "do", "did" to "do", "done" to "do",
        "went" to "go", "gone" to "go",
        "ran" to "run",
        "came" to "come",
        "saw" to "see", "seen" to "see",
        "took" to "take", "taken" to "take",
        "gave" to "give", "given" to "give",
        "made" to "make",
        "said" to "say",
        "got" to "get", "gotten" to "get",
        "knew" to "know", "known" to "know",
        "thought" to "think",
        "found" to "find",
        "told" to "tell",
        "became" to "become",
        "left" to "leave",
        "felt" to "feel",
        "brought" to "bring",
        "began" to "begin", "begun" to "begin",
        "kept" to "keep",
        "held" to "hold",
        "wrote" to "write", "written" to "write",
        "stood" to "stand",
        "heard" to "hear",
        "meant" to "mean",
        "met" to "meet",
        "paid" to "pay",
        "sat" to "sit",
        "spoke" to "speak", "spoken" to "speak",
        "lay" to "lie", "lain" to "lie",
        "led" to "lead",
        "grew" to "grow", "grown" to "grow",
        "lost" to "lose",
        "fell" to "fall", "fallen" to "fall",
        "sent" to "send",
        "built" to "build",
        "understood" to "understand",
        "drew" to "draw", "drawn" to "draw",
        "broke" to "break", "broken" to "break",
        "spent" to "spend",
        "rose" to "rise", "risen" to "rise",
        "drove" to "drive", "driven" to "drive",
        "bought" to "buy",
        "wore" to "wear", "worn" to "wear",
        "chose" to "choose", "chosen" to "choose",
        "ate" to "eat", "eaten" to "eat",
        "flew" to "fly", "flown" to "fly",
        "forgot" to "forget", "forgotten" to "forget",
        "hid" to "hide", "hidden" to "hide",
        "rode" to "ride", "ridden" to "ride",
        "shook" to "shake", "shaken" to "shake",
        "stole" to "steal", "stolen" to "steal",
        "swam" to "swim", "swum" to "swim",
        "threw" to "throw", "thrown" to "throw",
        "won" to "win",
        "sold" to "sell",
        "slept" to "sleep",
        "caught" to "catch",
        "taught" to "teach",
        "fought" to "fight",
        "sought" to "seek",
        "drank" to "drink", "drunk" to "drink",
        "sang" to "sing", "sung" to "sing",
        "rang" to "ring", "rung" to "ring",
        "sank" to "sink", "sunk" to "sink",
        "shrunk" to "shrink", "shrank" to "shrink",
        "swore" to "swear", "sworn" to "swear",
        "tore" to "tear", "torn" to "tear",
        "woke" to "wake", "woken" to "wake",
        "froze" to "freeze", "frozen" to "freeze",
        "blew" to "blow", "blown" to "blow",
        "forgave" to "forgive", "forgiven" to "forgive",
        "better" to "good", "best" to "good",
        "worse" to "bad", "worst" to "bad",
        "further" to "far", "furthest" to "far", "farther" to "far", "farthest" to "far",
        "less" to "little", "least" to "little",
        "more" to "much", "most" to "much",
        "children" to "child",
        "men" to "man",
        "women" to "woman",
        "people" to "person",
        "feet" to "foot",
        "teeth" to "tooth",
        "geese" to "goose",
        "mice" to "mouse",
        "oxen" to "ox",
        "criteria" to "criterion",
        "phenomena" to "phenomenon",
        "analyses" to "analysis",
        "theses" to "thesis",
        "crises" to "crisis",
        "indices" to "index",
    )
}
