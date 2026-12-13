import { describe, expect, test } from "bun:test";
import { CORE_TRIM_PROFILE, type ParsedLdoceRecord } from "./ldoce-parser";
import {
  buildLdoceIndex,
  buildLdoceOnlyRecord,
  buildTldOnlyRecord,
  computeLdoceOnlyRank,
  matchLdoceForTld,
  mergeMatchedEntry,
  normalizeStripKey,
} from "./merge-dictionary";
import type { ParsedTldRecord } from "./tld-parser";

function makeLdoce(partial: Partial<ParsedLdoceRecord> & { key: string }): ParsedLdoceRecord {
  return {
    word: partial.key,
    forms: [],
    freq: [],
    awl: false,
    altSpellings: [],
    variants: [
      {
        pos: "noun",
        uk: partial.uk,
        us: partial.us,
        s: [{ en: "meaning", cn: "释义" }],
      },
    ],
    brief: "n. 释义",
    warnings: [],
    ...partial,
  };
}

function makeTld(word: string, rank = 500): ParsedTldRecord {
  return {
    entry: {
      w: word,
      ipa: "[old]",
      ex: ["CET4"],
      st: 4,
      defs: [{ p: "n.", t: "简明释义" }],
    },
    brief: "n. 简明释义",
    rank,
  };
}

describe("Dual-source dictionary merger", () => {
  test("protects case-sensitive acronyms/proper nouns and hyphen semantic pairs from false merges", () => {
    const index = buildLdoceIndex([
      makeLdoce({ key: "US", uk: "ˌjuː ˈes", us: "ˌjuː ˈes" }),
      makeLdoce({ key: "us", uk: "əs; strong ʌs", us: "əs; strong ʌs", freq: ["S1", "W1"] }),
      makeLdoce({ key: "Polish", uk: "ˈpəʊlɪʃ", us: "ˈpoʊlɪʃ" }),
      makeLdoce({ key: "polish", uk: "ˈpɒlɪʃ", us: "ˈpɑːlɪʃ" }),
      makeLdoce({ key: "resign", uk: "rɪˈzaɪn", us: "rɪˈzaɪn" }),
    ]);

    expect(matchLdoceForTld("US", "us", index, true)?.key).toBe("US");
    expect(matchLdoceForTld("us", "us", index, true)?.key).toBe("us");
    expect(matchLdoceForTld("Polish", "polish", index, true)?.key).toBe("Polish");
    expect(matchLdoceForTld("polish", "polish", index, true)?.key).toBe("polish");
    // re-sign 与 resign 虽 StripKey 相同，但属于高危连字符异义词，禁止合并
    expect(matchLdoceForTld("re-sign", normalizeStripKey("re-sign"), index, false)).toBeNull();
  });

  test("resolves spelling aliases (behavior -> behaviour, color -> colour, cafe -> café)", () => {
    const behaviour = makeLdoce({
      key: "behaviour",
      uk: "bɪˈheɪvjə",
      us: "bɪˈheɪvjər",
      freq: ["S2", "W1"],
      altSpellings: ["behavior"],
    });
    const colour = makeLdoce({
      key: "colour",
      uk: "ˈkʌlə",
      us: "ˈkʌlər",
      freq: ["S1", "W1"],
      altSpellings: ["color"],
      variants: [{ pos: "noun", uk: "ˈkʌlə", us: "ˈkʌlər", s: [{ en: "red, blue", cn: "颜色" }] }],
      brief: "n. 颜色",
    });
    const colorStub = makeLdoce({
      key: "color",
      uk: "ˈkʌlə",
      us: "ˈkʌlər",
      spellingTarget: "colour",
      variants: [
        { pos: "noun, verb", s: [{ en: "the American spelling of colour", cn: "colour的美式拼法" }] },
        { pos: "verb", s: [{ en: "Color me amazed", cn: "我感到意外" }] },
      ],
      brief: "n. colour的美式拼法",
    });
    const cafeAccented = makeLdoce({ key: "café", uk: "ˈkæfeɪ", us: "kæˈfeɪ", freq: ["S2"] });
    const cafeLink: ParsedLdoceRecord = {
      key: "cafe",
      word: "cafe",
      forms: [],
      freq: [],
      awl: false,
      altSpellings: [],
      linkTarget: "café",
      variants: [],
      brief: "",
      warnings: [],
    };

    const index = buildLdoceIndex([behaviour, colour, colorStub, cafeAccented, cafeLink]);

    expect(matchLdoceForTld("behavior", "behavior", index)?.key).toBe("behaviour");
    expect(matchLdoceForTld("cafe", "cafe", index)?.key).toBe("café");
    const colorMatched = matchLdoceForTld("color", "color", index)!;
    expect(colorMatched.variants).toHaveLength(2);
    expect(colorMatched.variants[0]!.s[0]!.cn).toBe("颜色");
    expect(colorMatched.variants[1]!.s[0]!.en).toBe("Color me amazed");
  });

  test("preserves TLD modules, migrates TLD-only ipa -> uk, and assigns safe non-polluting LDOCE-only ranks", () => {
    const tld = makeTld("water", 220);
    const ldoce = makeLdoce({
      key: "water",
      uk: "ˈwɔːtə",
      us: "ˈwɒːtər, ˈwɑːtər",
      freq: ["S1", "W1"],
      forms: ["watered", "watering"],
    });

    const merged = mergeMatchedEntry(tld, "water", ldoce, CORE_TRIM_PROFILE);
    expect(merged.entry.uk).toBe("ˈwɔːtə");
    expect(merged.entry.us).toBe("ˈwɒːtər, ˈwɑːtər");
    expect(merged.entry.ex).toEqual(["CET4"]);
    expect(merged.entry.st).toBe(4);
    expect(merged.entry.defs).toEqual([{ p: "n.", t: "简明释义" }]);
    expect(merged.entry.frm).toEqual(["watered", "watering"]);
    expect(merged.rank).toBe(220);
    expect(merged.isCore).toBe(true);

    const tldOnly = buildTldOnlyRecord(makeTld("obscureword", 500_000), "obscureword", "obscure");
    expect(tldOnly.entry.uk).toBe("[old]");
    expect(tldOnly.entry.us).toBeUndefined();
    expect(tldOnly.entry.lem?.target).toBe("obscure");
    expect(tldOnly.isCore).toBe(false);

    const phrasalTld = buildTldOnlyRecord(makeTld("water down", 500_000), "waterdown", undefined, true);
    expect(phrasalTld.isCore).toBe(true);

    const ldoceS1 = makeLdoce({ key: "onlys1", freq: ["S1"] });
    expect(computeLdoceOnlyRank(ldoceS1)).toBeGreaterThan(5000);
    const onlyRec = buildLdoceOnlyRecord(ldoceS1, CORE_TRIM_PROFILE)!;
    expect(onlyRec.isCore).toBe(true);
    expect(onlyRec.brief).toBe("n. 释义");
  });
});
