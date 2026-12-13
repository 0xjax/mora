package app.mora.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 紧凑结构化词条 JSON 的零反射解码器（兼容 schema v1 单源 TLD 与 schema v2 双源融合格式）。
 */
object DictEntryCodec {
    private val json = Json { ignoreUnknownKeys = true }

    fun decode(raw: String): DictEntry? = runCatching {
        val obj = json.parseToJsonElement(raw).jsonObject
        val word = obj.str("w") ?: return null

        val lemma = obj["lem"]?.asObjOrNull()?.let { lemObj ->
            val desc = lemObj.str("desc") ?: return@let null
            LemmaInfo(target = lemObj.str("target").orEmpty(), description = desc)
        }

        val coca = obj["coca"]?.asArrayOrNull()?.mapNotNull { el ->
            val c = el.asObjOrNull() ?: return@mapNotNull null
            val pos = c.str("pos") ?: return@mapNotNull null
            val rk = c.int("rk") ?: return@mapNotNull null
            val tot = c.int("tot") ?: 0
            val g = c["g"]?.asArrayOrNull()?.map { it.jsonPrimitive.intOrNull ?: 0 } ?: emptyList()
            CocaFreq(
                pos = pos,
                rank = rk,
                total = tot,
                spoken = g.getOrElse(0) { 0 },
                fiction = g.getOrElse(1) { 0 },
                magazine = g.getOrElse(2) { 0 },
                newspaper = g.getOrElse(3) { 0 },
                academic = g.getOrElse(4) { 0 },
            )
        } ?: emptyList()

        val ratios = obj["rat"]?.asArrayOrNull()?.mapNotNull { el ->
            val arr = el.asArrayOrNull() ?: return@mapNotNull null
            if (arr.size < 2) return@mapNotNull null
            val meaning = arr[0].jsonPrimitive.contentOrNull ?: return@mapNotNull null
            val pct = arr[1].jsonPrimitive.intOrNull ?: return@mapNotNull null
            SenseRatio(meaning = meaning, percent = pct)
        } ?: emptyList()

        val epfd = obj["epfd"]?.asObjOrNull()?.let { e ->
            EpfdFreq(
                rank = e.int("rank"),
                freq = e.int("freq"),
                dict = e.int("dict"),
                cmpt = e.int("cmpt"),
                spoken = e.int("spoken"),
            )
        }

        val defs = obj["defs"]?.asArrayOrNull()?.mapNotNull { el ->
            val d = el.asObjOrNull() ?: return@mapNotNull null
            val text = d.str("t") ?: return@mapNotNull null
            DefinitionLine(
                pos = d.str("p"),
                text = text,
                isWeb = d.int("w") == 1,
                isQuote = d.int("q") == 1,
            )
        } ?: emptyList()

        val ldoceVariants = obj["ld"]?.asObjOrNull()?.let { ldObj ->
            decodeLdoceVariants(ldObj)
        } ?: emptyList()

        // v2 使用 uk / us；旧版 v1 仅含单音标 ipa 时平滑迁移为 ukIpa
        val ukIpa = obj.str("uk") ?: obj.str("ipa")
        val usIpa = obj.str("us")
        val auMask = obj.int("au") ?: 3

        DictEntry(
            word = word,
            ukIpa = ukIpa,
            usIpa = usIpa,
            forms = obj.strList("frm"),
            lemma = lemma,
            grades = obj.strList("grd"),
            exams = obj.strList("ex"),
            collinsStars = obj.int("st") ?: 0,
            coca = coca,
            senseRatios = ratios,
            phraseFreq = epfd,
            definitions = defs,
            ldoceVariants = ldoceVariants,
            hasUsAudio = (auMask and 1) != 0,
            hasUkAudio = (auMask and 2) != 0,
        )
    }.getOrNull()

    private fun decodeLdoceVariants(ldObj: JsonObject): List<LdoceVariant> {
        val list = ldObj["v"]?.asArrayOrNull() ?: return emptyList()
        return list.mapNotNull { el ->
            val v = el.asObjOrNull() ?: return@mapNotNull null
            val senses = (v["s"] ?: v["senses"])?.asArrayOrNull()?.mapNotNull { sEl ->
                val s = sEl.asObjOrNull() ?: return@mapNotNull null
                val en = s.str("en").orEmpty()
                val cn = s.str("cn")
                if (en.isEmpty() && cn.isNullOrEmpty()) return@mapNotNull null
                val examples = (s["ex"] ?: s["examples"])?.asArrayOrNull()?.mapNotNull { exEl ->
                    decodeExample(exEl)
                } ?: emptyList()
                LdoceSense(
                    english = en,
                    chinese = cn,
                    labelEnglish = s.str("le") ?: s.str("labelEn"),
                    labelChinese = s.str("lc") ?: s.str("labelCn"),
                    lexUnit = s.str("lu"),
                    grammar = s.str("gr"),
                    register = s.str("rg"),
                    patterns = s.strList("pt"),
                    examples = examples,
                )
            } ?: emptyList()

            val collocations = (v["col"] ?: v["collocations"])?.asArrayOrNull()?.mapNotNull { cEl ->
                val c = cEl.asObjOrNull() ?: return@mapNotNull null
                val en = c.str("en") ?: return@mapNotNull null
                LdoceCollocation(
                    english = en,
                    chinese = c.str("cn"),
                    category = c.str("cat"),
                    example = c["ex"]?.let(::decodeExample),
                )
            } ?: emptyList()

            val phrasalVerbs = v["pv"]?.asArrayOrNull()?.mapNotNull { pEl ->
                val p = pEl.asObjOrNull() ?: return@mapNotNull null
                val head = p.str("h") ?: return@mapNotNull null
                val jump = p.str("j") ?: head
                LdocePhrasalVerb(
                    headword = head,
                    jumpTarget = jump,
                    chinese = p.str("cn"),
                    english = p.str("en"),
                )
            } ?: emptyList()

            if (senses.isEmpty() && phrasalVerbs.isEmpty()) return@mapNotNull null

            LdoceVariant(
                partOfSpeech = v.str("pos") ?: "other",
                homonym = v.str("hom"),
                ukIpa = v.str("uk"),
                usIpa = v.str("us"),
                grammar = v.str("gr"),
                frequencyLabels = v.strList("fq").ifEmpty { v.strList("freq") },
                isAcademic = v.int("awl") == 1,
                senses = senses,
                collocations = collocations,
                phrasalVerbs = phrasalVerbs,
            )
        }
    }

    private fun decodeExample(el: JsonElement): LdoceExample? {
        val obj = el.asObjOrNull() ?: return null
        val en = obj.str("en") ?: return null
        return LdoceExample(english = en, chinese = obj.str("cn"))
    }

    private fun JsonElement.asObjOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.strList(key: String): List<String> =
        this[key]?.asArrayOrNull()?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
}
