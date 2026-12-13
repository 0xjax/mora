package app.mora.core.model

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 紧凑结构化词条 JSON 的零反射解码器（与 `scripts/dict/tld-parser.ts` 严格对应）。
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

        val auMask = obj.int("au") ?: 3

        DictEntry(
            word = word,
            ipa = obj.str("ipa"),
            forms = obj.strList("frm"),
            lemma = lemma,
            grades = obj.strList("grd"),
            exams = obj.strList("ex"),
            collinsStars = obj.int("st") ?: 0,
            coca = coca,
            senseRatios = ratios,
            phraseFreq = epfd,
            definitions = defs,
            hasUsAudio = (auMask and 1) != 0,
            hasUkAudio = (auMask and 2) != 0,
        )
    }.getOrNull()

    private fun JsonElement.asObjOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement.asArrayOrNull(): JsonArray? = this as? JsonArray

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(key: String): Int? =
        this[key]?.jsonPrimitive?.intOrNull

    private fun JsonObject.strList(key: String): List<String> =
        this[key]?.asArrayOrNull()?.mapNotNull { it.jsonPrimitive.contentOrNull } ?: emptyList()
}
