import type { CocaEntry, DefLine, EpfdInfo, LemmaInfo, ParsedTldRecord } from "./tld-parser";
import {
  type CompiledLdoceData,
  type LdoceTrimProfile,
  type ParsedLdoceRecord,
  trimLdoceData,
} from "./ldoce-parser";

/**
 * TLD + LDOCE6++ En-Cn V2.19 双源融合器。
 *
 * 合并原则：
 *   1. 字段权责固定：TLD 提供简明释义、释义占比、COCA、EPFD、考纲、柯林斯星级；LDOCE 提供英美双音标、
 *      双解释义、例句、搭配、动词短语与 S/W/AWL 词频标签；
 *   2. 严格防护误合并：原始词头精确匹配 -> 朗文显式拼写变体（behavior/color/aluminum/cafe）->
 *      防大小写缩写冲突的大小写不敏感匹配 -> 防连字符异义词冲突的 StripKey 唯一匹配；
 *   3. 永不使用编辑距离做跨词典合并；
 *   4. LDOCE 独有词条使用独立排序分档，不污染 COCA Top-5000 前缀联想与随机词档位。
 */

export interface CompiledMergedEntry {
  w: string;
  uk?: string;
  us?: string;
  frm?: string[];
  lem?: LemmaInfo;
  grd?: string[];
  ex?: string[];
  st?: number;
  coca?: CocaEntry[];
  rat?: [string, number][];
  epfd?: EpfdInfo;
  defs?: DefLine[];
  au?: number;
  ld?: CompiledLdoceData;
}

export interface MergedRecord {
  key: string;
  norm: string;
  brief: string;
  rank: number;
  isCore: boolean;
  source: "matched" | "tld_only" | "ldoce_only";
  entry: CompiledMergedEntry;
}

export interface LdoceIndex {
  byExact: Map<string, ParsedLdoceRecord>;
  byLower: Map<string, ParsedLdoceRecord[]>;
  byNorm: Map<string, ParsedLdoceRecord[]>;
  /** 显式拼写同义映射（小写 key -> 目标词条，如 behavior -> behaviour, cafe -> café） */
  byAltSpelling: Map<string, ParsedLdoceRecord>;
  /** 仅用于补齐缺失原型指向的 @@@LINK= 映射（不拷贝音标与释义） */
  linkTargets: Map<string, string>;
  /** 朗文动词短语跳转目标的 norm 集合（保证点跳 water down / run out / put off 100% 命中内置库） */
  phrasalJumpNorms: Set<string>;
  allRealRecords: ParsedLdoceRecord[];
}

export const CORE_RANK_LIMIT = 75_000;
export const CORE_EPFD_RANK_LIMIT = 20_000;

/** 连字符改变词义的高危词对前缀（StripKey 下禁止自动跨连字符合并）。 */
const HYPHEN_MEANING_SENSITIVE_PREFIXES = ["re-", "co-", "de-", "pre-", "un-", "ex-"];

export function normalizeStripKey(input: string): string {
  return input.trim().toLowerCase().replace(/[^\p{L}\p{N}]/gu, "");
}

function stripDiacritics(input: string): string {
  return input.normalize("NFD").replace(/[\u0300-\u036f]/g, "");
}

function isAllCapsAcronym(word: string): boolean {
  const letters = word.replace(/[^A-Za-z]/g, "");
  return letters.length >= 2 && letters === letters.toUpperCase();
}

function hasCaseConflict(a: string, b: string): boolean {
  const aCaps = isAllCapsAcronym(a);
  const bCaps = isAllCapsAcronym(b);
  return aCaps !== bCaps;
}

function hasHyphenSemanticRisk(a: string, b: string): boolean {
  const al = a.trim().toLowerCase();
  const bl = b.trim().toLowerCase();
  if (al === bl) return false;
  const aHasHyphen = al.includes("-");
  const bHasHyphen = bl.includes("-");
  if (aHasHyphen !== bHasHyphen) {
    const hyphenated = aHasHyphen ? al : bl;
    if (HYPHEN_MEANING_SENSITIVE_PREFIXES.some((p) => hyphenated.startsWith(p))) {
      return true;
    }
  }
  return false;
}

/**
 * 构建 LDOCE6++ 内存索引，并解析：
 *   1. 美/英拼写跳转壳（如 `color` 合并 `colour` 完整词目，同时保留 `color` 独有美式习语词目）；
 *   2. 词目头部声明的 `altSpellings`（如 `behaviour -> behavior`, `aluminium -> aluminum`）；
 *   3. 仅差变音符的 `@@@LINK=`（如 `cafe -> café`）。
 */
export function buildLdoceIndex(records: ParsedLdoceRecord[]): LdoceIndex {
  const byExact = new Map<string, ParsedLdoceRecord>();
  const byLower = new Map<string, ParsedLdoceRecord[]>();
  const byNorm = new Map<string, ParsedLdoceRecord[]>();
  const byAltSpelling = new Map<string, ParsedLdoceRecord>();
  const linkTargets = new Map<string, string>();
  const phrasalJumpNorms = new Set<string>();
  const rawLinks: { key: string; target: string }[] = [];
  const allRealRecords: ParsedLdoceRecord[] = [];

  for (const rec of records) {
    if (rec.linkTarget) {
      rawLinks.push({ key: rec.key, target: rec.linkTarget });
      continue;
    }
    if (rec.variants.length === 0 && !rec.uk && !rec.us) continue;

    // 若同精确 key 出现多条记录，保留义项更丰富的一条
    const prev = byExact.get(rec.key);
    if (!prev || rec.variants.reduce((n, v) => n + v.s.length, 0) > prev.variants.reduce((n, v) => n + v.s.length, 0)) {
      byExact.set(rec.key, rec);
    }
  }

  // 解析拼写跳转壳（如 color -> colour）：补全目标词条的完整词目，同时保留本词独有义项
  for (const rec of byExact.values()) {
    if (!rec.spellingTarget) continue;
    const target =
      byExact.get(rec.spellingTarget) ??
      byExact.get(rec.spellingTarget.toLowerCase());
    if (!target || target === rec || target.variants.length === 0) continue;

    const nonStubOwn = rec.variants.filter(
      (v) => !v.s.every((s) => /^the (?:American|British) spelling of /i.test(s.en)),
    );
    rec.variants = [...target.variants, ...nonStubOwn];
    if (!rec.uk) rec.uk = target.uk;
    if (!rec.us) rec.us = target.us;
    if (rec.freq.length === 0 && target.freq.length > 0) rec.freq = [...target.freq];
    if (!rec.awl && target.awl) rec.awl = true;
    if (rec.forms.length === 0 && target.forms.length > 0) rec.forms = [...target.forms];
    if (!rec.brief || /的(?:美|英)式拼法/.test(rec.brief)) rec.brief = target.brief;
  }

  for (const rec of byExact.values()) {
    allRealRecords.push(rec);

    const lower = rec.key.toLowerCase();
    const lowerArr = byLower.get(lower) ?? [];
    lowerArr.push(rec);
    byLower.set(lower, lowerArr);

    const norm = normalizeStripKey(rec.key);
    if (norm) {
      const normArr = byNorm.get(norm) ?? [];
      normArr.push(rec);
      byNorm.set(norm, normArr);
    }

    // 注册词目头部显式声明的拼写变体（仅在目标变体本身没有独立正文词条时注册）
    for (const alt of rec.altSpellings) {
      const altLower = alt.toLowerCase();
      if (!byExact.has(alt) && !byAltSpelling.has(altLower)) {
        byAltSpelling.set(altLower, rec);
      }
    }

    // 收集所有朗文动词短语的可点击跳转目标，确保内置单库 100% 覆盖无断链
    for (const v of rec.variants) {
      if (!v.pv) continue;
      for (const pv of v.pv) {
        const pvNorm = normalizeStripKey(pv.j);
        if (pvNorm) phrasalJumpNorms.add(pvNorm);
      }
    }
  }

  // 处理 @@@LINK=：区分「仅差变音符/已声明拼写变体」与「普通词形跳转」
  for (const { key, target } of rawLinks) {
    const targetRec = byExact.get(target) ?? byExact.get(target.toLowerCase());
    if (!targetRec) continue;

    const keyLower = key.toLowerCase();
    const targetLower = targetRec.key.toLowerCase();
    const sameWithoutDiacritics =
      stripDiacritics(keyLower) === stripDiacritics(targetLower) && keyLower !== targetLower;
    const isDeclaredAlt = targetRec.altSpellings.some((a) => a.toLowerCase() === keyLower);
    const sameStripPunct =
      !keyLower.includes("'") &&
      !keyLower.includes("’") &&
      keyLower.replace(/[-\s]+/g, "") === targetLower.replace(/[-\s]+/g, "") &&
      keyLower !== targetLower &&
      !hasCaseConflict(key, targetRec.key) &&
      !hasHyphenSemanticRisk(key, targetRec.key);

    if ((sameWithoutDiacritics || isDeclaredAlt || sameStripPunct) && !byExact.has(key) && !byAltSpelling.has(keyLower)) {
      byAltSpelling.set(keyLower, targetRec);
    } else if (!linkTargets.has(keyLower) && keyLower !== targetLower) {
      linkTargets.set(keyLower, targetRec.word);
    }
  }

  return { byExact, byLower, byNorm, byAltSpelling, linkTargets, phrasalJumpNorms, allRealRecords };
}

/**
 * 为单条 TLD 词条安全查找唯一对应的 LDOCE 词条。
 * `tldNormHasMultiple` 表示 TLD 内部同一 norm 下是否存在多个不同词头（存在时禁止退化到 StripKey 合并）。
 */
export function matchLdoceForTld(
  tldWord: string,
  norm: string,
  index: LdoceIndex,
  tldNormHasMultiple = false,
): ParsedLdoceRecord | null {
  // 1. 原始词头精确匹配（区分大小写，天然隔离 Polish/polish, US/us, Bath/bath）
  const exact = index.byExact.get(tldWord);
  if (exact) return exact;

  // 2. 显式朗文拼写变体匹配（如 behavior -> behaviour, aluminum -> aluminium, cafe -> café）
  const alt = index.byAltSpelling.get(tldWord.toLowerCase());
  if (alt && !hasCaseConflict(tldWord, alt.key)) {
    return alt;
  }

  // 3. 大小写不敏感字面精确匹配（仅当 LDOCE 侧唯一且不存在缩写/专有名词大小写冲突）
  const lowerHits = index.byLower.get(tldWord.toLowerCase());
  if (lowerHits && lowerHits.length === 1) {
    const cand = lowerHits[0]!;
    if (!hasCaseConflict(tldWord, cand.key)) {
      return cand;
    }
  }

  // 4. StripKey 归一化匹配（双方候选均唯一 + 防大小写与连字符异义词冲突）
  if (!tldNormHasMultiple) {
    const normHits = index.byNorm.get(norm);
    if (normHits && normHits.length === 1) {
      const cand = normHits[0]!;
      if (!hasCaseConflict(tldWord, cand.key) && !hasHyphenSemanticRisk(tldWord, cand.key)) {
        return cand;
      }
    }
  }

  return null;
}

function mergeForms(word: string, tldForms?: string[], ldoceForms?: string[]): string[] | undefined {
  const out: string[] = [];
  const seen = new Set<string>([word.toLowerCase()]);
  for (const list of [tldForms, ldoceForms]) {
    if (!list) continue;
    for (const f of list) {
      const clean = f.trim();
      if (!clean) continue;
      const lower = clean.toLowerCase();
      if (!seen.has(lower)) {
        seen.add(lower);
        out.push(clean);
      }
    }
  }
  return out.length > 0 ? out : undefined;
}

function isTldCore(tld: ParsedTldRecord): boolean {
  return (
    tld.rank <= CORE_RANK_LIMIT ||
    (tld.entry.epfd?.rank !== undefined && tld.entry.epfd.rank <= CORE_EPFD_RANK_LIMIT)
  );
}

/**
 * 计算 LDOCE 独有词条的排序分档。
 * 故意落在 COCA Top-5000 之外，防止任何未合入的朗文词条挤占 COCA 核心高频联想与随机词前两档。
 */
export function computeLdoceOnlyRank(rec: ParsedLdoceRecord): number {
  if (rec.freq.includes("S1") || rec.freq.includes("W1")) return 5_500;
  if (rec.freq.includes("S2") || rec.freq.includes("W2")) return 12_500;
  if (rec.freq.includes("S3") || rec.freq.includes("W3")) return 20_000;
  if (rec.awl) return 35_000;
  return 480_000;
}

/** 合并已匹配的 TLD + LDOCE 词条。 */
export function mergeMatchedEntry(
  tld: ParsedTldRecord,
  norm: string,
  ldoce: ParsedLdoceRecord,
  profile: LdoceTrimProfile,
): MergedRecord {
  const uk = ldoce.uk ?? tld.entry.ipa;
  const us = ldoce.us;
  const frm = mergeForms(tld.entry.w, tld.entry.frm, ldoce.forms);
  const ld = ldoce.variants.length > 0 ? trimLdoceData(ldoce.variants, profile) : undefined;

  const entry: CompiledMergedEntry = { w: tld.entry.w };
  if (uk) entry.uk = uk;
  if (us) entry.us = us;
  if (frm) entry.frm = frm;
  if (tld.entry.lem) entry.lem = tld.entry.lem;
  if (tld.entry.grd) entry.grd = tld.entry.grd;
  if (tld.entry.ex) entry.ex = tld.entry.ex;
  if (tld.entry.st) entry.st = tld.entry.st;
  if (tld.entry.coca) entry.coca = tld.entry.coca;
  if (tld.entry.rat) entry.rat = tld.entry.rat;
  if (tld.entry.epfd) entry.epfd = tld.entry.epfd;
  if (tld.entry.defs) entry.defs = tld.entry.defs;
  if (tld.entry.au !== undefined) entry.au = tld.entry.au;
  if (ld && ld.v.length > 0) entry.ld = ld;

  return {
    key: entry.w,
    norm,
    brief: tld.brief || ldoce.brief,
    rank: tld.rank,
    // 所有命中 LDOCE6++ 的词条全部纳入内置一体库，完整收齐整本朗文 6 版
    isCore: true,
    source: "matched",
    entry,
  };
}

/** 构造 TLD 独有词条（原单音标 `ipa` 迁移为 `uk`；若缺原型则尝试用 LDOCE 交叉引用补充）。 */
export function buildTldOnlyRecord(
  tld: ParsedTldRecord,
  norm: string,
  linkTarget?: string,
  forceCore = false,
): MergedRecord {
  const entry: CompiledMergedEntry = { w: tld.entry.w };
  if (tld.entry.ipa) entry.uk = tld.entry.ipa;
  if (tld.entry.frm) entry.frm = tld.entry.frm;
  if (tld.entry.lem) {
    entry.lem = tld.entry.lem;
  } else if (linkTarget && linkTarget.toLowerCase() !== tld.entry.w.toLowerCase()) {
    entry.lem = { target: linkTarget, desc: `参见原型 ${linkTarget}` };
  }
  if (tld.entry.grd) entry.grd = tld.entry.grd;
  if (tld.entry.ex) entry.ex = tld.entry.ex;
  if (tld.entry.st) entry.st = tld.entry.st;
  if (tld.entry.coca) entry.coca = tld.entry.coca;
  if (tld.entry.rat) entry.rat = tld.entry.rat;
  if (tld.entry.epfd) entry.epfd = tld.entry.epfd;
  if (tld.entry.defs) entry.defs = tld.entry.defs;
  if (tld.entry.au !== undefined) entry.au = tld.entry.au;

  return {
    key: entry.w,
    norm,
    brief: tld.brief,
    rank: tld.rank,
    isCore: forceCore || isTldCore(tld),
    source: "tld_only",
    entry,
  };
}

/** 构造 LDOCE 独有词条（必须具有实质义项，空壳与交叉引用不生成正文记录；全部纳入内置一体库）。 */
export function buildLdoceOnlyRecord(
  ldoce: ParsedLdoceRecord,
  profile: LdoceTrimProfile,
): MergedRecord | null {
  if (ldoce.variants.length === 0) return null;
  const hasRealSense = ldoce.variants.some((v) => v.s.length > 0);
  if (!hasRealSense) return null;

  const norm = normalizeStripKey(ldoce.word);
  if (!norm) return null;

  const entry: CompiledMergedEntry = { w: ldoce.word };
  if (ldoce.uk) entry.uk = ldoce.uk;
  if (ldoce.us) entry.us = ldoce.us;
  const frm = mergeForms(ldoce.word, undefined, ldoce.forms);
  if (frm) entry.frm = frm;
  entry.ld = trimLdoceData(ldoce.variants, profile);

  return {
    key: entry.w,
    norm,
    brief: ldoce.brief,
    rank: computeLdoceOnlyRank(ldoce),
    isCore: true,
    source: "ldoce_only",
    entry,
  };
}
