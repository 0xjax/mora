package app.mora.core

import app.mora.core.eudic.EudicClient
import app.mora.core.model.DictEntryCodec
import app.mora.core.search.WordNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreSuiteTest {

    @Test
    fun decodesCompiledTldJson() {
        val raw = """
            {
              "w": "run",
              "ipa": "[rʌn]",
              "frm": ["ran", "run", "running", "runs"],
              "ex": ["CET4", "考研"],
              "st": 5,
              "coca": [{"pos": "verb", "rk": 202, "tot": 203041, "g": [42236, 56221, 43306, 48491, 12787]}],
              "rat": [["跑", 65], ["奔跑", 8]],
              "defs": [{"p": "n.", "t": "奔跑；赛跑"}, {"p": "[网络]", "t": "运行", "w": 1}],
              "au": 3
            }
        """.trimIndent()

        val entry = DictEntryCodec.decode(raw)
        assertNotNull(entry)
        entry!!
        assertEquals("run", entry.word)
        assertEquals("[rʌn]", entry.ipa)
        assertEquals("[rʌn]", entry.ukIpa)
        assertEquals(null, entry.usIpa)
        assertEquals(4, entry.forms.size)
        assertEquals(5, entry.collinsStars)
        assertEquals(202, entry.coca.first().rank)
        assertEquals(65, entry.senseRatios.first().percent)
        assertEquals("n. 奔跑；赛跑", entry.brief)
        assertTrue(entry.hasUsAudio && entry.hasUkAudio)
    }

    @Test
    fun decodesSchemaV2DualSourceEntryAndLdoceOnlyBrief() {
        val mergedRaw = """
            {
              "w": "record",
              "uk": "ˈrekɔːd",
              "us": "ˈrekərd",
              "ex": ["CET4"],
              "st": 5,
              "defs": [{"p": "n.", "t": "记录；唱片"}],
              "ld": {
                "v": [
                  {
                    "pos": "noun",
                    "hom": "1",
                    "uk": "ˈrekɔːd",
                    "us": "ˈrekərd",
                    "fq": ["S1", "W1"],
                    "awl": 1,
                    "s": [{
                      "en": "written information",
                      "cn": "记录，档案",
                      "le": "information",
                      "lc": "信息",
                      "gr": "[C]",
                      "rg": "formal",
                      "pt": ["record of"],
                      "ex": [{"en": "Keep a record.", "cn": "做个记录。"}]
                    }],
                    "col": [{"en": "keep a record", "cn": "保存记录", "cat": "verbs"}]
                  },
                  {
                    "pos": "verb",
                    "hom": "2",
                    "uk": "rɪˈkɔːd",
                    "us": "rɪˈkɔːrd",
                    "fq": ["S3", "W2"],
                    "s": [{"en": "to write down", "cn": "记录"}],
                    "pv": [{"h": "record something down", "j": "record down", "cn": "记下"}]
                  }
                ]
              }
            }
        """.trimIndent()

        val entry = DictEntryCodec.decode(mergedRaw)!!
        assertEquals("ˈrekɔːd", entry.ukIpa)
        assertEquals("ˈrekərd", entry.usIpa)
        assertEquals(2, entry.ldoceVariants.size)
        assertTrue(entry.isAcademicWord)
        assertTrue(entry.hasDistinctVariantPronunciations)
        assertEquals(listOf("S1", "W1", "S3", "W2"), entry.longmanFrequencyLabels)
        assertEquals("information", entry.ldoceVariants[0].senses[0].labelEnglish)
        assertEquals("keep a record", entry.ldoceVariants[0].collocations[0].english)
        assertEquals("record down", entry.ldoceVariants[1].phrasalVerbs[0].jumpTarget)

        val ldoceOnlyRaw = """
            {
              "w": "café",
              "uk": "ˈkæfeɪ",
              "us": "kæˈfeɪ",
              "ld": {
                "v": [{
                  "pos": "noun",
                  "s": [{"en": "a small restaurant", "cn": "咖啡馆"}]
                }]
              }
            }
        """.trimIndent()
        val onlyEntry = DictEntryCodec.decode(ldoceOnlyRaw)!!
        assertEquals("n. 咖啡馆", onlyEntry.brief)
        assertTrue(!onlyEntry.hasDistinctVariantPronunciations)
    }

    @Test
    fun normalizesKeysAndGeneratesLemmas() {
        assertEquals("dont", WordNormalizer.normalizeKey("Don't"))
        assertEquals("takeoff", WordNormalizer.normalizeKey("take off"))
        assertEquals("wellknown", WordNormalizer.normalizeKey("well-known"))

        assertTrue("go" in WordNormalizer.lemmaCandidates("went"))
        assertTrue("study" in WordNormalizer.lemmaCandidates("studies"))
        assertTrue("run" in WordNormalizer.lemmaCandidates("running"))
        assertTrue("stop" in WordNormalizer.lemmaCandidates("stopped"))
        assertTrue("good" in WordNormalizer.lemmaCandidates("better"))

        assertEquals(1, WordNormalizer.editDistance("serendipiti", "serendipity", 2))
        assertTrue(WordNormalizer.editDistance("hello", "world", 2) > 2)

        // 发音缓存键必须保留词边界，避免短语与合成词碰撞
        val keyTakeOff = WordNormalizer.audioCacheKey("take off")
        val keyTakeoff = WordNormalizer.audioCacheKey("takeoff")
        assertTrue(keyTakeOff.isNotEmpty() && keyTakeoff.isNotEmpty() && keyTakeOff != keyTakeoff)
        assertEquals(keyTakeOff, WordNormalizer.audioCacheKey("  Take   Off "))

        // 柱状图紧凑词频格式化与中文识别
        assertEquals("999", WordNormalizer.formatCompactCount(999))
        assertEquals("56.2k", WordNormalizer.formatCompactCount(56_221))
        assertEquals("1.3M", WordNormalizer.formatCompactCount(1_250_000))
        assertTrue(WordNormalizer.containsHan("妥协"))
        assertTrue(!WordNormalizer.containsHan("serendipity"))

        // 剪贴板候选词克制提取：放行短词/短语/短中文，拦截 URL、邮箱、纯数字与长段落
        assertEquals("serendipity", WordNormalizer.extractClipboardCandidate("  “serendipity.” "))
        assertEquals("take off", WordNormalizer.extractClipboardCandidate("take   off"))
        assertEquals("well-known", WordNormalizer.extractClipboardCandidate("well-known"))
        assertEquals("妥协", WordNormalizer.extractClipboardCandidate("「妥协」"))
        assertEquals(null, WordNormalizer.extractClipboardCandidate("https://example.com/word"))
        assertEquals(null, WordNormalizer.extractClipboardCandidate("user@example.com"))
        assertEquals(null, WordNormalizer.extractClipboardCandidate("123456"))
        assertEquals(null, WordNormalizer.extractClipboardCandidate("this sentence has way too many words to lookup"))
        assertEquals(null, WordNormalizer.extractClipboardCandidate("line1\nline2"))

        // 划词菜单文本清洗：剥离首尾标点并取首条非空行，保留词内连字符与撇号
        assertEquals("running", WordNormalizer.sanitizeSelectedText("  “running,” "))
        assertEquals("ephemeral", WordNormalizer.sanitizeSelectedText("\n (ephemeral).\nsecond line"))
        assertEquals("well-known", WordNormalizer.sanitizeSelectedText("well-known!"))
        assertEquals("don't", WordNormalizer.sanitizeSelectedText("  don't? "))
        assertEquals("妥协", WordNormalizer.sanitizeSelectedText("「妥协」，"))
        assertEquals("", WordNormalizer.sanitizeSelectedText("  ...  "))
    }

    @Test
    fun tokenizesMixedDefinitionText() {
        val tokens = WordNormalizer.tokenizeEnglishWords("Short beard (stubble) 参见 can't stop!")
        val words = tokens.mapNotNull { it.lookupWord }
        assertEquals(listOf("Short", "beard", "stubble", "can't", "stop"), words)
    }

    @Test
    fun parsesEudicOpenApiResponses() {
        val cats = EudicClient.parseCategories(
            """{"data":[{"id":"0","name":"默认生词本","language":"en"},{"id":"123","name":"精读","language":"en"}]}""",
        )
        assertEquals(2, cats.size)
        assertEquals("123", cats[1].id)

        val words = EudicClient.parseWords(
            """{"data":[{"word":"serendipity","phon":"/ˌserənˈdɪpəti/","exp":"意外发现","add_time":"2026-12-12T10:00:00Z"}]}""",
        )
        assertEquals(1, words.size)
        assertEquals("serendipity", words[0].word)

        val note = EudicClient.parseNote("""{"data":{"word":"serendipity","note":"机缘巧合"}}""")
        assertEquals("机缘巧合", note)
    }
}
