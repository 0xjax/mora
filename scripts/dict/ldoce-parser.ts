import { decodeHtml } from "./tld-parser";

/**
 * LDOCE6++ En-Cn V2.19 结构化离线解析器。
 *
 * 将单条 LDOCE6++ HTML 彻底清洗并结构化：
 *   - 剥离全部弹窗（`div.at-link`：Entry menu / Word Origin / Corpus Examples / Thesaurus / Word Sets / Verb Table）
 *     与脚本/样式/音频链接，仅单独抽取 Collocations 搭配区；
 *   - 严格隔离主词目 `sense` 与尾部 `tail`（`thesbox`/`grambox`/`collobox`）及 `phrvbentry`（动词短语）；
 *   - 按词目（variant）完整展开英式/美式 IPA 省略写法（含重音替换、前后缀与中缀、强弱读与美式拼写专属音标），
 *     零 `$`/HTML/未展开省略符残留；
 *   - 提取双语释义、Signpost 路标词、语法 `[C]/[U]/[T]/[I]`、语域/地域标签、搭配句型 `propform`、
 *     双语例句、搭配列表、动词短语及拼写变体表（`orthvar`/`lexvar`）。
 */

export interface CompiledLdoceExample {
  en: string;
  cn?: string;
}

export interface CompiledLdoceSense {
  /** 英文释义 */
  en: string;
  /** 中文翻译 */
  cn?: string;
  /** Signpost 英文路标词 */
  le?: string;
  /** Signpost 中文路标词 */
  lc?: string;
  /** 习语/固定表达头（lexunit） */
  lu?: string;
  /** 语法标签（如 [U], [C], [T], [I], [pl.]） */
  gr?: string;
  /** 语域/地域标签（如 formal, informal, spoken, BrE, AmE） */
  rg?: string;
  /** 常用搭配句型（gramexa / propform） */
  pt?: string[];
  /** 双语例句 */
  ex?: CompiledLdoceExample[];
}

export interface CompiledLdoceCollocation {
  /** 英文搭配短语 */
  en: string;
  /** 中文释义或简注 */
  cn?: string;
  /** 搭配分组（如 verbs / adjectives） */
  cat?: string;
  /** 代表双语例句 */
  ex?: CompiledLdoceExample;
}

export interface CompiledLdocePhrasalVerb {
  /** 完整动词短语（如 run across somebody/something） */
  h: string;
  /** 便于点查跳转的干净短语（如 run across） */
  j: string;
  /** 首条中文释义 */
  cn?: string;
  /** 首条英文释义 */
  en?: string;
}

export interface CompiledLdoceVariant {
  pos: string;
  hom?: string;
  uk?: string;
  us?: string;
  gr?: string;
  fq?: string[];
  awl?: 1;
  s: CompiledLdoceSense[];
  col?: CompiledLdoceCollocation[];
  pv?: CompiledLdocePhrasalVerb[];
}

export interface CompiledLdoceData {
  v: CompiledLdoceVariant[];
}

export interface LdoceParseWarning {
  word: string;
  hom?: string;
  kind: "ipa_expand" | "empty_variant";
  detail: string;
}

export interface ParsedLdoceRecord {
  key: string;
  word: string;
  uk?: string;
  us?: string;
  forms: string[];
  freq: string[];
  awl: boolean;
  /** 词目头部声明的同义拼写变体（如 behaviour -> behavior, aluminium -> aluminum） */
  altSpellings: string[];
  /** 若该词条仅是拼写跳转壳（如 color -> colour 的美式拼法），记录目标词头 */
  spellingTarget?: string;
  /** 若原始 MDX 为 @@@LINK=xxx 跳转条目，记录目标 */
  linkTarget?: string;
  variants: CompiledLdoceVariant[];
  brief: string;
  warnings: LdoceParseWarning[];
}

export interface LdoceTrimProfile {
  maxExamplesPerSense: number;
  maxCollocationsPerVariant: number;
  includeCollocationExample: boolean;
  maxPhrasalVerbsPerVariant: number;
}

export const FULL_TRIM_PROFILE: LdoceTrimProfile = {
  maxExamplesPerSense: 3,
  maxCollocationsPerVariant: 18,
  includeCollocationExample: true,
  maxPhrasalVerbsPerVariant: 20,
};

export const CORE_TRIM_PROFILE: LdoceTrimProfile = {
  maxExamplesPerSense: 2,
  maxCollocationsPerVariant: 10,
  includeCollocationExample: false,
  maxPhrasalVerbsPerVariant: 12,
};

const GRAM_SHORT_MAP: Record<string, string> = {
  "[uncountable]": "[U]",
  "[countable]": "[C]",
  "[uncountable and countable]": "[U, C]",
  "[countable and uncountable]": "[C, U]",
  "[uncountable, countable]": "[U, C]",
  "[countable, uncountable]": "[C, U]",
  "[transitive]": "[T]",
  "[intransitive]": "[I]",
  "[intransitive and transitive]": "[I, T]",
  "[transitive and intransitive]": "[T, I]",
  "[intransitive, transitive]": "[I, T]",
  "[transitive, intransitive]": "[T, I]",
  "[plural]": "[pl.]",
  "[singular]": "[sing.]",
  "[only before noun]": "[仅前置]",
  "[not before noun]": "[不前置]",
  "[always + adverb/preposition]": "[常+副/介]",
};

const GEO_SHORT_MAP: Record<string, string> = {
  "british english": "BrE",
  "american english": "AmE",
  "australian english": "AusE",
  "scottish english": "ScotE",
  "irish english": "IrE",
  "canadian english": "CanE",
  "new zealand english": "NZE",
  "south african english": "SAfrE",
};

const POS_BRIEF_ABBR: Record<string, string> = {
  noun: "n.",
  verb: "v.",
  adjective: "adj.",
  adverb: "adv.",
  preposition: "prep.",
  conjunction: "conj.",
  pronoun: "pron.",
  determiner: "det.",
  interjection: "int.",
  "phrasal verb": "phr.v.",
  "modal verb": "aux.v.",
  "auxiliary verb": "aux.v.",
  "definite article": "art.",
  "indefinite article": "art.",
  number: "num.",
  prefix: "pref.",
  suffix: "suf.",
};

function cleanText(html: string): string {
  return decodeHtml(html.replace(/<[^>]+>/g, ""))
    .replace(/\u00a0/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function normalizeCnPunctuation(text: string): string {
  return text
    .replace(/﹐/g, "，")
    .replace(/﹔/g, "；")
    .replace(/﹕/g, "：")
    .replace(/\s+/g, " ")
    .trim();
}

function shortenGram(raw: string): string {
  const cleaned = cleanText(raw);
  if (!cleaned) return "";
  const lower = cleaned.toLowerCase();
  return GRAM_SHORT_MAP[lower] ?? cleaned;
}

function shortenGeoOrReg(raw: string): string {
  const cleaned = cleanText(raw);
  if (!cleaned) return "";
  const lower = cleaned.toLowerCase();
  return GEO_SHORT_MAP[lower] ?? cleaned;
}

/** 提取从 startIdx 开始的成对平衡标签内容（支持嵌套同名标签）。 */
function extractBalancedTag(
  html: string,
  startIdx: number,
  tagName: string,
): { content: string; end: number } | null {
  const tagRe = new RegExp(`<(\\/)?${tagName}\\b[^>]*>`, "gi");
  tagRe.lastIndex = startIdx;
  const first = tagRe.exec(html);
  if (!first || first.index !== startIdx || first[1]) return null;
  let depth = 1;
  let end = tagRe.lastIndex;
  let m: RegExpExecArray | null;
  while (depth > 0 && (m = tagRe.exec(html)) !== null) {
    if (m[1]) depth--;
    else if (!m[0].endsWith("/>")) depth++;
    end = tagRe.lastIndex;
  }
  return { content: html.slice(startIdx, end), end };
}

/** 剥离所有平衡匹配的指定元素，同时可选择收集被剥离片段。 */
function stripBalanced(
  html: string,
  openRegex: RegExp,
  tagName: string,
  collector?: string[],
): string {
  let out = "";
  let pos = 0;
  openRegex.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = openRegex.exec(html)) !== null) {
    if (m.index < pos) continue;
    out += html.slice(pos, m.index);
    const extracted = extractBalancedTag(html, m.index, tagName);
    if (!extracted) {
      out += m[0];
      pos = m.index + m[0].length;
    } else {
      if (collector) collector.push(extracted.content);
      pos = extracted.end;
    }
    openRegex.lastIndex = pos;
  }
  out += html.slice(pos);
  return out;
}

/** 抽取所有顶层匹配某开标签的平衡片段（跳过嵌套内部同类标签）。 */
function extractAllTopLevel(html: string, openRegex: RegExp, tagName: string): string[] {
  const results: string[] = [];
  let pos = 0;
  openRegex.lastIndex = 0;
  let m: RegExpExecArray | null;
  while ((m = openRegex.exec(html)) !== null) {
    if (m.index < pos) continue;
    const extracted = extractBalancedTag(html, m.index, tagName);
    if (!extracted) {
      pos = m.index + m[0].length;
    } else {
      results.push(extracted.content);
      pos = extracted.end;
    }
    openRegex.lastIndex = pos;
  }
  return results;
}

// ============================= IPA 展开引擎 =============================

const IPA_VOWELS = new Set(["a", "e", "i", "o", "u", "ɑ", "ɒ", "ɔ", "ə", "ɜ", "ɛ", "ɪ", "ʊ", "ʌ", "æ"]);

function isIpaVowelChar(ch: string): boolean {
  return IPA_VOWELS.has(ch);
}

function escapeRegExp(s: string): string {
  return s.replace(/[.*+?^${}()|[\]\\]/g, "\\$&");
}

/**
 * 将美式（或英式变体）IPA 片段转为可匹配基础英式 IPA 对应子串的正则。
 * 用于无歧义定位 `-...-`（中缀）、`-...`（后缀）与 `...-`（前缀）在基准音标中的精确替换区间。
 */
function buildEquivPattern(piece: string): string {
  // 常见 US -> UK 音素对应表（按最长优先顺序扫描）
  const rules: [string, string][] = [
    ["ɒːl", "(?:ɒːl|ɔːl|ɒl|əl|æl)"],
    ["ɔːl", "(?:ɔːl|ɒːl|ɒl|əl|æl)"],
    ["aʊər", "(?:aʊər|aʊə|aʊr)"],
    ["aɪər", "(?:aɪər|aɪə|aɪr)"],
    ["aɪz", "(?:aɪz|aɪs|əs|ɪz|əz)"],
    ["oʊ", "(?:oʊ|əʊ)"],
    ["ɔːr", "(?:ɔːr|ɔː|ɒr|ɔr|ər|ə)"],
    ["ɑːr", "(?:ɑːr|ɑː|ɒr|ər|ə)"],
    ["ɜːr", "(?:ɜːr|ɜː|ər|ə)"],
    ["ər", "(?:ər|ə|ɔː|ɑː|ɜː|ɪə|eə|ʊə)"],
    ["ɪr", "(?:ɪr|ɪə|ɪər|iə)"],
    ["er", "(?:er|eə|eər|ɛə)"],
    ["ʊr", "(?:ʊr|ʊə|ʊər)"],
    ["ɑː", "(?:ɑː|ɒː|ɔː|ɒ|æ|ʌ)"],
    ["ɒː", "(?:ɒː|ɔː|ɑː|ɒ)"],
    ["ɔː", "(?:ɔː|ɒː|ɒ|ɑː|ɔ|ə)"],
    ["æ", "(?:æ|ɑː|a|e|ə)"],
    ["eɪ", "(?:eɪ|ɑː|æ|iː|ə)"],
    ["iː", "(?:iː|i|e|ɪ)"],
    ["uː", "(?:uː|juː|u|ʊ)"],
    ["juː", "(?:juː|uː|jʊ)"],
    ["dʒ", "(?:dʒ|dj|ʒ|ɡ|g)"],
    ["tʃ", "(?:tʃ|tj|t|ʃ)"],
    ["ə", "(?:ə|-?aɪ|ɪ|ɒ|ɔː|æ|ʌ|ʊ|e|i)"],
    ["ɪ", "(?:ɪ|ə|i|e|aɪ)"],
    ["ʊ", "(?:ʊ|uː|ə|u)"],
    ["ʌ", "(?:ʌ|ɒ|ə|ʊ)"],
    ["ɡ", "(?:ɡ|g|dʒ)"],
    ["ʒ", "(?:ʒ|ʃ|zi|z)"],
    ["ʃ", "(?:ʃ|ʒ|s)"],
    ["e", "(?:e|ə|iː|ɪə|ɪ)"],
    ["j", "j?"],
    ["t", "(?:t|d)"],
    ["z", "(?:z|s)"],
    ["s", "(?:s|z)"],
  ];

  let out = "";
  let i = 0;
  while (i < piece.length) {
    let matched = false;
    for (const [token, pattern] of rules) {
      if (piece.startsWith(token, i)) {
        out += pattern;
        i += token.length;
        matched = true;
        break;
      }
    }
    if (!matched) {
      const ch = piece[i]!;
      if (ch === "ˈ" || ch === "ˌ") {
        // 允许基础词重音位置略异或同位匹配
        out += escapeRegExp(ch);
      } else {
        out += escapeRegExp(ch);
      }
      i++;
    }
  }
  return out;
}

function cleanSingleIpa(raw: string): string {
  return decodeHtml(raw.replace(/<[^>]+>/g, ""))
    .replace(/◂/g, "")
    .replace(/ː{2,}/g, "ː")
    .replace(/\$/g, "")
    .replace(/\u00a0/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

/** 判断一个已清洗的音标是否存在未展开的省略连字符（区别于合法的合成词内连字符如 `ˈklɑːk-wɜːrk`）。 */
export function hasUnexpandedDash(ipa: string): boolean {
  const parts = ipa.split(/[;,]/).map((s) => s.trim());
  for (const p of parts) {
    if (!p) continue;
    if (p.startsWith("-") || p.endsWith("-")) return true;
    if (/^[ˈˌ]-/.test(p) || /-[ˈˌ]$/.test(p)) return true;
    if (/\s-/.test(p) || /-\s/.test(p)) return true;
  }
  return false;
}

/**
 * 将单条省略写法（`-ər` / `-ˈmeɪtoʊ` / `ˈwɑː-` / `-ˈnɑː-` / `-dʒəl` 等）基于 base 展开为完整音标。
 */
export function expandIpaAbbrev(base: string, rawAbbrev: string): string | null {
  let abbrev = cleanSingleIpa(rawAbbrev);
  if (!abbrev) return null;

  // 归一化 `ˌ-wɔːrmər` -> `-ˌwɔːrmər`
  if (/^[ˈˌ]-/.test(abbrev)) {
    abbrev = `-${abbrev[0]}${abbrev.slice(2)}`;
  }

  const startsDash = abbrev.startsWith("-");
  const endsDash = abbrev.endsWith("-");
  if (!startsDash && !endsDash) {
    return abbrev;
  }

  // 1. 中缀省略 `-X-`
  if (startsDash && endsDash) {
    const mid = abbrev.slice(1, -1).trim();
    if (!mid) return null;

    // 1a. 精确音素等价匹配（优先保留重音标记）
    const pat = new RegExp(buildEquivPattern(mid), "g");
    const matches = [...base.matchAll(pat)];
    if (matches.length >= 1) {
      // 若唯一匹配直接替换；若多处匹配且 mid 带重音则唯一，否则取首个最贴近匹配
      const m = matches[0]!;
      return base.slice(0, m.index!) + mid + base.slice(m.index! + m[0].length);
    }

    // 1b. 若 mid 开头带重音（如 `-ˈdoʊ-` 对 `ˈæbdəmən` 失败但对其第二个变体已处理；或次重音差异），尝试弱化重音匹配
    if (mid.startsWith("ˈ") || mid.startsWith("ˌ")) {
      const noStress = mid.slice(1);
      const loosePat = new RegExp(`[ˈˌ]?${buildEquivPattern(noStress)}`, "g");
      const looseMatches = [...base.matchAll(loosePat)];
      if (looseMatches.length >= 1) {
        const m = looseMatches[0]!;
        return base.slice(0, m.index!) + mid + base.slice(m.index! + m[0].length);
      }
    }

    // 1c. 若 mid 去掉末尾 r 后能在 base 中唯一命中（美式卷舌插入，如 `-fɔːr-` 匹配 `fɔː`）
    if (mid.endsWith("r")) {
      const noR = mid.slice(0, -1);
      const rPat = new RegExp(buildEquivPattern(noR), "g");
      const rMatches = [...base.matchAll(rPat)];
      if (rMatches.length >= 1) {
        const m = rMatches[0]!;
        return base.slice(0, m.index!) + mid + base.slice(m.index! + m[0].length);
      }
    }
    return null;
  }

  // 2. 后缀省略 `-X`
  if (startsDash && !endsDash) {
    const suffix = abbrev.slice(1).trim();
    if (!suffix) return null;

    // 2a. 带重音后缀（如 `-ˈmeɪtoʊ`, `-ˌwer`, `-ˈfɔːr`）
    const stressChar = suffix[0];
    if (stressChar === "ˈ" || stressChar === "ˌ") {
      const idx = base.lastIndexOf(stressChar);
      if (idx >= 0) {
        // 如果 base 只有一个该重音，直接从该重音切分替换
        const firstIdx = base.indexOf(stressChar);
        if (firstIdx === idx) {
          return base.slice(0, idx) + suffix;
        }
        // 多处重音时按等价正则找最靠右的匹配位置
        const pat = new RegExp(buildEquivPattern(suffix) + "$");
        const m = pat.exec(base);
        if (m) return base.slice(0, m.index) + suffix;
        return base.slice(0, idx) + suffix;
      }
      // base 不含该重音符号时，尝试按辅音/元音首锚点从右替换
      const stripped = suffix.slice(1);
      const pat = new RegExp(`[ˈˌ]?${buildEquivPattern(stripped)}$`);
      const m = pat.exec(base);
      if (m) return base.slice(0, m.index) + suffix;
    }

    // 2b. 整段后缀音素等价匹配（如 `-ər` 匹配 `ə`, `-ɔːrt` 匹配 `ɔːt`, `-ɑːlv` 匹配 `ɒlv`, `-oʊ ˈfɔːr` 匹配 `əʊ ˈfɔː`）
    const endPat = new RegExp(buildEquivPattern(suffix) + "$");
    const endMatch = endPat.exec(base);
    if (endMatch) {
      return base.slice(0, endMatch.index) + suffix;
    }

    // 2c. 锚点辅音对齐（如 `-dʒəl` 对 `ˈskedʒʊl`、`-ɡɔːri` 对 `ˈæləɡəri`、`-tʃʊə` 对 `ˈæmətə`）
    const leadConsonant = suffix.match(/^(?:dʒ|tʃ|ʃ|ʒ|θ|ð|ŋ|ɡ|[bcdfghjklmnpqrstvwxyz])/)?.[0];
    if (leadConsonant) {
      const equivLead =
        leadConsonant === "ɡ"
          ? ["ɡ", "g", "dʒ"]
          : leadConsonant === "tʃ"
            ? ["tʃ", "t"]
            : [leadConsonant];
      const candidates: number[] = [];
      for (const anchor of equivLead) {
        let searchFrom = 0;
        while (searchFrom < base.length) {
          const pos = base.indexOf(anchor, searchFrom);
          if (pos < 0) break;
          const tailLen = base.length - pos;
          if (pos > 0 && tailLen <= suffix.length + 4 && tailLen >= Math.max(1, suffix.length - 4)) {
            candidates.push(pos);
          }
          searchFrom = pos + 1;
        }
      }
      if (candidates.length > 0) {
        // 选尾长最接近 suffix 长度的锚点（偏右侧优先）
        candidates.sort((a, b) => {
          const da = Math.abs(base.length - a - suffix.length);
          const db = Math.abs(base.length - b - suffix.length);
          return da - db || b - a;
        });
        const best = candidates[0]!;
        return base.slice(0, best) + suffix;
      }
    }

    // 2d. 仅元音起头的短后缀（如 `-ər`, `-ərd`, `-ɑːr`, `-ɪr`, `-er`, `-ʊr`）：对齐 base 最后一个元音核
    if (isIpaVowelChar(suffix[0]!)) {
      let lastVowelEnd = -1;
      for (let i = base.length - 1; i >= 0; i--) {
        if (isIpaVowelChar(base[i]!)) {
          lastVowelEnd = i;
          break;
        }
      }
      if (lastVowelEnd >= 0) {
        let vowelStart = lastVowelEnd;
        while (vowelStart > 0 && (isIpaVowelChar(base[vowelStart - 1]!) || base[vowelStart - 1] === "ː")) {
          vowelStart--;
        }
        return base.slice(0, vowelStart) + suffix;
      }
    }

    return null;
  }

  // 3. 前缀省略 `X-`
  if (!startsDash && endsDash) {
    const prefix = abbrev.slice(0, -1).trim();
    if (!prefix) return null;

    // 3a. 音素等价从头锚定匹配（如 `ˌfɔːr-` 匹配 `ˌfɔː`、`əˈbɑː-` 匹配 `əˈbɒ`、`ˈwɑː-` 匹配 `ˈwɒː`、`æb-` 匹配 `əb`）
    const startPat = new RegExp("^" + buildEquivPattern(prefix));
    const startMatch = startPat.exec(base);
    if (startMatch) {
      return prefix + base.slice(startMatch[0].length);
    }

    // 3b. 忽略内部与首部重音位置差异再试一次（如 `advertisement`: `ədˈvɜːtəsmənt` + `ˌædvərˈtaɪz-` -> `ˌædvərˈtaɪzmənt`）
    const prefixNoStress = prefix.replace(/[ˈˌ]/g, "");
    const looseStartPat = new RegExp(
      "^[ˈˌ]?" +
        buildEquivPattern(prefixNoStress).replace(/(?<!\\)\(\?:/g, "[ˈˌ]?(?:"),
    );
    const looseStartMatch = looseStartPat.exec(base);
    if (looseStartMatch) {
      return prefix + base.slice(looseStartMatch[0].length);
    }

    // 3c. 首音节置换（如 `ˈske-` 对 `ˈʃedjuːl`、`æbˈdəʊ-` 对 `ˈæbdəmən`）：
    // 按 prefix 的元音核数量切出 base 的对应前段（或对齐末尾辅音/元音）
    const lastCh = prefix[prefix.length - 1]!;
    if (!isIpaVowelChar(lastCh) && lastCh !== "ː") {
      // prefix 以辅音结尾（如 `æb-`, `æk-`）：在 base 前段找同辅音结尾点
      const pos = base.indexOf(lastCh, Math.max(1, prefix.length - 3));
      if (pos > 0 && pos <= prefix.length + 3) {
        return prefix + base.slice(pos + 1);
      }
    } else {
      // prefix 以元音结尾（如 `ˈske-` 匹配 `ˈʃe` + `djuːl`）：数出 prefix 中的元音核数 N，切到 base 第 N 个元音核结束
      let nuclei = 0;
      let inVowel = false;
      for (const ch of prefix) {
        const v = isIpaVowelChar(ch) || ch === "ː";
        if (v && !inVowel) nuclei++;
        inVowel = v;
      }
      if (nuclei > 0) {
        let seen = 0;
        let inBaseVowel = false;
        let cutIdx = -1;
        for (let i = 0; i < base.length; i++) {
          const ch = base[i]!;
          const v = isIpaVowelChar(ch) || ch === "ː";
          if (v && !inBaseVowel) seen++;
          if (seen === nuclei && v) cutIdx = i + 1;
          else if (seen > nuclei) break;
          inBaseVowel = v;
        }
        if (cutIdx > 0 && cutIdx < base.length) {
          return prefix + base.slice(cutIdx);
        }
      }
    }

    return null;
  }

  return null;
}

/**
 * 展开一段逗号分隔的同口音音标列表（如 UK `ˈʃedjuːl, ˈske-` 或 US `ˈwɒːtər, ˈwɑː-`）。
 * 规则：
 *   - 第一个片段相对于 `referenceBases` 展开（若本身完整则直接采用）；
 *   - 后续省略片段优先相对于同一口音列表的首条已展开音标展开（如 `water` US 的 `ˈwɑː-` 相对 `ˈwɒːtər` -> `ˈwɑːtər`！），
 *     若失败再回退尝试 `referenceBases`（如 `abdomen` US `-ˈdoʊ-` 匹配 UK 第二变体 `æbˈdəʊmən` -> `æbˈdoʊmən`）。
 */
function expandVariantList(
  rawList: string,
  referenceBases: string[],
  warnings: LdoceParseWarning[],
  word: string,
  hom?: string,
): string[] {
  const isAffixWord = word.startsWith("-") || word.endsWith("-");
  // 拆分逗号分隔，以及极少数漏逗号的空格分隔变体（如 `ˈædɪleɪd -dəl-`、`-zɑːn -zən`）
  const tokens: string[] = [];
  for (const commaSeg of rawList.split(",")) {
    const cleaned = cleanSingleIpa(commaSeg);
    if (!cleaned) continue;
    if (!isAffixWord && /\s-/.test(cleaned) && !cleaned.includes(";")) {
      const subParts = cleaned.split(/\s+(?=-)/).map((s) => s.trim()).filter(Boolean);
      for (const sp of subParts) {
        // 若还存在 `ˈædənaʊə ˈɑː-` 这类末尾独立前缀变体，再切一刀
        if (/[^\s]\s+[ˈˌ]?[^\s-]+-$/.test(sp)) {
          const m = sp.match(/^(.+?)\s+([ˈˌ]?[^\s-]+-)$/);
          if (m) {
            tokens.push(m[1]!, m[2]!);
            continue;
          }
        }
        tokens.push(sp);
      }
    } else if (!isAffixWord && /[^\s]\s+[ˈˌ]?[^\s-]+-$/.test(cleaned) && !cleaned.includes(";")) {
      const m = cleaned.match(/^(.+?)\s+([ˈˌ]?[^\s-]+-)$/);
      if (m) tokens.push(m[1]!, m[2]!);
      else tokens.push(cleaned);
    } else {
      tokens.push(cleaned);
    }
  }
  if (tokens.length === 0) return [];

  // 词缀词条（如 `-age`, `re-`）自身音标允许前后缀连字符，直接去重返回（去除连字符以免误判未展开）
  if (isAffixWord) {
    const out: string[] = [];
    for (const tok of tokens) {
      const stripped = tok.replace(/^-+|-+$/g, "").trim();
      if (stripped && !out.includes(stripped)) out.push(stripped);
    }
    return out;
  }

  // 特殊模式：多词短语里连续多个互不重叠的中缀补丁（如 `$64,000 question`: `-fɔːr-, -ˌdɑːlər-`），
  // 应依次叠加到同一基准上而非拆成两个局部变体。
  if (
    tokens.length >= 2 &&
    referenceBases.length > 0 &&
    referenceBases[0]!.includes(" ") &&
    tokens.every((t) => t.startsWith("-") && t.endsWith("-"))
  ) {
    let combined = referenceBases[0]!;
    let allApplied = true;
    for (const tok of tokens) {
      const next = expandIpaAbbrev(combined, tok);
      if (next && !hasUnexpandedDash(next) && next !== combined) {
        combined = next.replace(/ː{2,}/g, "ː");
      } else {
        allApplied = false;
        break;
      }
    }
    if (allApplied) return [combined];
  }

  const out: string[] = [];
  for (let i = 0; i < tokens.length; i++) {
    const tok = tokens[i]!;
    if (!hasUnexpandedDash(tok)) {
      const normTok = tok.replace(/ː{2,}/g, "ː");
      if (!out.includes(normTok)) out.push(normTok);
      continue;
    }

    // 优先在同口音已有完整变体上展开，再在基准变体列表中展开
    const bases = i > 0 ? [...out, ...referenceBases] : [...referenceBases, ...out];
    let expanded: string | null = null;
    for (const base of bases) {
      const cand = expandIpaAbbrev(base, tok);
      if (cand && !hasUnexpandedDash(cand)) {
        expanded = cand.replace(/ː{2,}/g, "ː");
        break;
      }
    }

    if (expanded) {
      if (!out.includes(expanded)) out.push(expanded);
    } else {
      warnings.push({
        word,
        hom,
        kind: "ipa_expand",
        detail: `无法可靠展开音标片段 "${tok}"（基准: ${bases.join(" / ")}）`,
      });
    }
  }
  return out;
}

/**
 * 解析单段 `<span class="proncodes">...</span>`（含普通英/美音标及 `pronstrong` 强弱读形式）。
 */
export function parsePronCodesHtml(
  pronCodesHtml: string,
  word: string,
  hom: string | undefined,
  warnings: LdoceParseWarning[],
  ameVariantPronHtml?: string,
): { uk?: string; us?: string } {
  const hasStrong = pronCodesHtml.includes('class="pronstrong"');

  if (hasStrong) {
    // 强弱读模式（如 the: /ðə; before vowels ði; strong ðiː/, for: /fə; strong fɔː $ fər; strong fɔːr/）
    // 按纯文本中的 `$` 切分英美两段，避免 `strong fɔːr` 落在 amevarpron 外部导致串到英音侧
    const fullPlain = decodeHtml(pronCodesHtml.replace(/<[^>]+>/g, ""))
      .replace(/◂/g, "")
      .replace(/\u00a0/g, " ")
      .replace(/\s+/g, " ")
      .trim()
      .replace(/^\/|\/$/g, "")
      .trim();
    const dollarIdx = fullPlain.indexOf("$");
    const rawUk = (dollarIdx >= 0 ? fullPlain.slice(0, dollarIdx) : fullPlain)
      .replace(/\s*;\s*/g, "; ")
      .replace(/;\s*$/, "")
      .trim();
    const uk = rawUk && !hasUnexpandedDash(rawUk) ? rawUk : undefined;

    if (dollarIdx < 0) {
      return uk ? { uk, us: uk } : {};
    }
    const rawAme = fullPlain
      .slice(dollarIdx + 1)
      .replace(/\$/g, "")
      .replace(/(?<=[^\s;])\s+(?=(?:strong|weak|before vowels)\b)/gi, "; ")
      .replace(/\s*;\s*/g, "; ")
      .replace(/^;\s*|;\s*$/g, "")
      .trim();
    const ukSegs = (uk ?? "").split(";").map((s) => s.trim());
    const ameSegs = rawAme.split(";").map((s) => s.trim()).filter(Boolean);
    const expandedSegs: string[] = [];
    for (const seg of ameSegs) {
      const labelMatch = seg.match(/^((?:strong|weak|before vowels|spelling pronunciation)\s+)(.+)$/i);
      if (labelMatch) {
        const label = labelMatch[1]!;
        const ipaPart = labelMatch[2]!;
        const refUk = ukSegs
          .map((u) => u.replace(/^(?:strong|weak|before vowels|spelling pronunciation)\s+/i, "").trim())
          .filter(Boolean);
        const expanded = expandVariantList(ipaPart, [...refUk].reverse(), warnings, word, hom);
        if (expanded.length > 0) expandedSegs.push(`${label}${expanded.join(", ")}`);
      } else {
        const refUk = ukSegs.map((u) => u.replace(/^(?:strong|weak)\s+/i, "").trim()).filter(Boolean);
        const expanded = expandVariantList(seg, refUk, warnings, word, hom);
        if (expanded.length > 0) expandedSegs.push(expanded.join(", "));
      }
    }
    const us = expandedSegs.length > 0 ? expandedSegs.join("; ") : uk;
    return { uk, us };
  }

  // 标准英/美音标模式
  const ameBlocks = extractAllTopLevel(pronCodesHtml, /<span class="amevarpron">/gi, "span");
  const ukOnlyHtml = stripBalanced(pronCodesHtml, /<span class="amevarpron">/gi, "span");
  const pronSpans = extractAllTopLevel(ukOnlyHtml, /<span class="pron">/gi, "span");

  const ukList: string[] = [];
  for (const span of pronSpans) {
    const expanded = expandVariantList(span, ukList, warnings, word, hom);
    for (const item of expanded) {
      if (!ukList.includes(item)) ukList.push(item);
    }
  }
  const uk = ukList.length > 0 ? ukList.join(", ") : undefined;

  // 若 <span class="amevariant"> 里有独立的美式 proncodes（如 aluminium -> aluminum /əˈluːmənəm/）
  if (ameBlocks.length === 0 && ameVariantPronHtml) {
    const amePronSpans = extractAllTopLevel(ameVariantPronHtml, /<span class="pron">/gi, "span");
    const usList: string[] = [];
    for (const span of amePronSpans) {
      const expanded = expandVariantList(span, usList.length > 0 ? usList : ukList, warnings, word, hom);
      for (const item of expanded) {
        if (!usList.includes(item)) usList.push(item);
      }
    }
    const us = usList.length > 0 ? usList.join(", ") : uk;
    return { uk, us };
  }

  if (ameBlocks.length === 0) {
    // 朗文仅标一个音标表示英美同音
    return uk ? { uk, us: uk } : {};
  }

  const usList: string[] = [];
  for (const block of ameBlocks) {
    const expanded = expandVariantList(block, ukList, warnings, word, hom);
    for (const item of expanded) {
      if (!usList.includes(item)) usList.push(item);
    }
  }
  const us = usList.length > 0 ? usList.join(", ") : undefined;
  return { uk, us };
}

// ============================= 主 HTML 结构解析 =============================

/** 剥离所有弹窗 div.at-link，并分离出 Collocations 弹窗内容供搭配提取。 */
function stripAtLinksAndCollectCollo(html: string): { clean: string; popColloBlocks: string[] } {
  const allAtLinks: string[] = [];
  let clean = stripBalanced(html, /<div class="at-link">/gi, "div", allAtLinks);
  clean = clean.replace(/<span class="popup-button"[^>]*>[\s\S]*?<\/span>/gi, "");
  // 仅保留人工编纂的词条搭配（COLLOCATIONS FROM THE ENTRY / COLLOCATIONS），排除语料库单词共现表（FROM THE CORPUS）
  const popColloBlocks = allAtLinks.filter(
    (b) => b.includes("popcollo") && !b.includes("FROM THE CORPUS"),
  );
  return { clean, popColloBlocks };
}

function extractExamples(html: string, limit: number): CompiledLdoceExample[] {
  const rawExamples = extractAllTopLevel(html, /<span class="example">/gi, "span");
  const out: CompiledLdoceExample[] = [];
  const seen = new Set<string>();

  for (const block of rawExamples) {
    if (out.length >= limit) break;
    const exaEnMatch = block.match(/<EXAEN>([\s\S]*?)<\/EXAEN>/i);
    const exaCnMatch = block.match(/<EXAMPLE>([\s\S]*?)<\/EXAMPLE>/i);

    let en = exaEnMatch ? cleanText(exaEnMatch[1]!) : cleanText(block);
    en = en.replace(/^[·•]\s*/, "").trim();
    if (!en) continue;
    const key = en.toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);

    const cn = exaCnMatch ? normalizeCnPunctuation(cleanText(exaCnMatch[1]!)) : "";
    out.push(cn ? { en, cn } : { en });
  }
  return out;
}

function parseSenseCore(
  blockHtml: string,
  inheritedSignpost?: { le?: string; lc?: string },
  maxExamples = 3,
): CompiledLdoceSense | null {
  // 提取 signpost（若存在）
  const spBlocks = extractAllTopLevel(blockHtml, /<span class="signpost">/gi, "span");
  let le = inheritedSignpost?.le;
  let lc = inheritedSignpost?.lc;
  if (spBlocks.length > 0) {
    const sp = spBlocks[0]!;
    const enM = sp.match(/<SIGNEN>([\s\S]*?)<\/SIGNEN>/i);
    const cnM = sp.match(/<SIGN>([\s\S]*?)<\/SIGN>/i);
    const spEn = enM ? cleanText(enM[1]!) : cleanText(sp);
    const spCn = cnM ? normalizeCnPunctuation(cleanText(cnM[1]!)) : "";
    if (spEn) le = spEn;
    if (spCn) lc = spCn;
  }

  // 提取 lexunit（如 waters / if you insist / high/low water）
  const luBlocks = extractAllTopLevel(blockHtml, /<span class="lexunit">/gi, "span");
  const lu = luBlocks.length > 0 ? cleanText(luBlocks[0]!) : "";

  // 提取 gram / registerlab / geo（仅限 def 之前的头部区，避免抓到例句或子块里的标签）
  const defIdx = blockHtml.indexOf('<span class="def">');
  const preDef = defIdx >= 0 ? blockHtml.slice(0, defIdx) : blockHtml;

  const gramList = extractAllTopLevel(preDef, /<span class="gram">/gi, "span")
    .map(shortenGram)
    .filter(Boolean);
  const gr = gramList.length > 0 ? [...new Set(gramList)].join(" ") : undefined;

  const regList = [
    ...extractAllTopLevel(preDef, /<span class="registerlab">/gi, "span"),
    ...extractAllTopLevel(preDef, /<span class="geo">/gi, "span"),
  ]
    .map(shortenGeoOrReg)
    .filter(Boolean);
  const rg = regList.length > 0 ? [...new Set(regList)].join(" · ") : undefined;

  // 提取主释义 <span class="def">
  const defBlocks = extractAllTopLevel(blockHtml, /<span class="def">/gi, "span");
  if (defBlocks.length === 0) return null;
  const defHtml = defBlocks[0]!;
  const enM = defHtml.match(/<EN>([\s\S]*?)<\/EN>/i);
  const cnM = defHtml.match(/<TRAN>([\s\S]*?)<\/TRAN>/i);
  const en = enM ? cleanText(enM[1]!) : cleanText(defHtml);
  const cn = cnM ? normalizeCnPunctuation(cleanText(cnM[1]!)) : "";
  if (!en && !cn) return null;

  // 提取高频搭配句型（gramexa 下的 propform / propformprep）
  const gramExas = extractAllTopLevel(blockHtml, /<span class="gramexa">/gi, "span");
  const patterns: string[] = [];
  for (const gx of gramExas) {
    const pf = extractAllTopLevel(gx, /<span class="propform(?:prep)?">/gi, "span");
    for (const p of pf) {
      const txt = cleanText(p);
      if (txt && !patterns.includes(txt) && patterns.length < 4) {
        patterns.push(txt);
      }
    }
  }

  // 提取例句：先取直属例句，再补 gramexa/colloexa 里的例句，合并去重
  const directHtml = stripBalanced(
    stripBalanced(blockHtml, /<span class="gramexa">/gi, "span"),
    /<span class="colloexa">/gi,
    "span",
  );
  const examples = extractExamples(directHtml, maxExamples);
  if (examples.length < maxExamples) {
    const extra = extractExamples(blockHtml, maxExamples * 2);
    const seen = new Set(examples.map((e) => e.en.toLowerCase()));
    for (const ex of extra) {
      if (examples.length >= maxExamples) break;
      const lower = ex.en.toLowerCase();
      if (!seen.has(lower)) {
        seen.add(lower);
        examples.push(ex);
      }
    }
  }

  const sense: CompiledLdoceSense = { en };
  if (cn) sense.cn = cn;
  if (le) sense.le = le;
  if (lc) sense.lc = lc;
  if (lu) sense.lu = lu;
  if (gr) sense.gr = gr;
  if (rg) sense.rg = rg;
  if (patterns.length > 0) sense.pt = patterns;
  if (examples.length > 0) sense.ex = examples;
  return sense;
}

function parseSensesFromBody(bodyHtml: string, maxExamples: number): CompiledLdoceSense[] {
  const senseBlocks = extractAllTopLevel(bodyHtml, /<span class="sense(?:\s+[^"]*)?">/gi, "span");
  const out: CompiledLdoceSense[] = [];

  for (const sb of senseBlocks) {
    // 若包含 subsense（a), b)...），共享父级 signpost，分别展开为清晰义项
    const subsenses = extractAllTopLevel(sb, /<span class="subsense(?:\s+[^"]*)?">/gi, "span");
    if (subsenses.length > 0) {
      const beforeSub = sb.slice(0, sb.indexOf('<span class="subsense'));
      const spBlocks = extractAllTopLevel(beforeSub, /<span class="signpost">/gi, "span");
      let le: string | undefined;
      let lc: string | undefined;
      if (spBlocks.length > 0) {
        const sp = spBlocks[0]!;
        const enM = sp.match(/<SIGNEN>([\s\S]*?)<\/SIGNEN>/i);
        const cnM = sp.match(/<SIGN>([\s\S]*?)<\/SIGN>/i);
        le = (enM ? cleanText(enM[1]!) : cleanText(sp)) || undefined;
        lc = (cnM ? normalizeCnPunctuation(cleanText(cnM[1]!)) : "") || undefined;
      }
      for (let i = 0; i < subsenses.length; i++) {
        // 仅首条子义项带 signpost，避免重复路标噪声
        const parsed = parseSenseCore(subsenses[i]!, i === 0 ? { le, lc } : undefined, maxExamples);
        if (parsed) out.push(parsed);
      }
    } else {
      const parsed = parseSenseCore(sb, undefined, maxExamples);
      if (parsed) out.push(parsed);
    }
  }
  return out;
}

function parseCollocations(
  bodyColloBoxHtml: string,
  popColloBlocks: string[],
  maxItems: number,
  includeExample: boolean,
): CompiledLdoceCollocation[] {
  const sources: string[] = [];
  if (bodyColloBoxHtml) sources.push(bodyColloBoxHtml);
  for (const p of popColloBlocks) sources.push(p);

  const out: CompiledLdoceCollocation[] = [];
  const seen = new Set<string>();

  for (const src of sources) {
    if (out.length >= maxItems) break;
    const sections = extractAllTopLevel(src, /<span class="section(?:\s+[^"]*)?">/gi, "span");
    const containers = sections.length > 0 ? sections : [src];

    for (const sec of containers) {
      if (out.length >= maxItems) break;
      // 跳过语料库纯单词词性共现段（仅由大写词性标题且不含短语构成）
      const headingMatch = sec.match(/<span class="secheading[^"]*">([\s\S]*?)<\/span>/i);
      const cat = headingMatch ? cleanText(headingMatch[1]!) : undefined;

      const collocateBlocks = extractAllTopLevel(sec, /<span class="collocate">/gi, "span");
      for (const cb of collocateBlocks) {
        if (out.length >= maxItems) break;
        const colloSpan = extractAllTopLevel(cb, /<span class="colloc(?:\s+[^"]*)?">/gi, "span")[0];
        if (!colloSpan) continue;

        const enM = colloSpan.match(/<(?:COLLOCEN|COLLOTEN)>([\s\S]*?)<\/(?:COLLOCEN|COLLOTEN)>/i);
        const cnM = colloSpan.match(/<(?:COLLOC|COLLOT)>([\s\S]*?)<\/(?:COLLOC|COLLOT)>/i);
        const en = enM ? cleanText(enM[1]!) : cleanText(colloSpan);
        if (!en) continue;
        // 过滤无中文且仅为单个普通词的语料库残余项（真正的搭配至少含空格/斜杠或带释义）
        let cn = cnM ? normalizeCnPunctuation(cleanText(cnM[1]!)) : "";
        if (!cn) {
          const glossSpan = extractAllTopLevel(cb, /<span class="collgloss">/gi, "span")[0];
          if (glossSpan) {
            cn = cleanText(glossSpan).replace(/^\(=|\)$/g, "").trim();
          }
        }
        if (!cn && !en.includes(" ") && !en.includes("/")) continue;

        const normKey = en.toLowerCase();
        if (seen.has(normKey)) continue;
        seen.add(normKey);

        const item: CompiledLdoceCollocation = { en };
        if (cn) item.cn = cn;
        if (cat) item.cat = cat;
        if (includeExample) {
          const ex = extractExamples(cb, 1)[0];
          if (ex) item.ex = ex;
        }
        out.push(item);
      }
    }
  }
  return out;
}

function cleanPhrasalJumpTarget(rawHead: string): string {
  return rawHead
    .replace(/↔/g, " ")
    .replace(/\b(?:somebody|something|someone|oneself)(?:\/(?:somebody|something|someone|oneself))*\b/gi, " ")
    .replace(/\([^)]*\)/g, " ")
    .replace(/\s+/g, " ")
    .trim();
}

function parsePhrasalVerbs(variantHtml: string, maxItems: number): CompiledLdocePhrasalVerb[] {
  const blocks = extractAllTopLevel(variantHtml, /<span class="phrvbentry">/gi, "span");
  const out: CompiledLdocePhrasalVerb[] = [];
  const seen = new Set<string>();

  for (const block of blocks) {
    if (out.length >= maxItems) break;
    const hwdSpan = extractAllTopLevel(block, /<span class="phrvbhwd">/gi, "span")[0];
    if (!hwdSpan) continue;
    const h = cleanText(hwdSpan).replace(/\s*↔\s*/g, " ↔ ").trim();
    if (!h) continue;
    const j = cleanPhrasalJumpTarget(h);
    const key = (j || h).toLowerCase();
    if (seen.has(key)) continue;
    seen.add(key);

    const firstDef = extractAllTopLevel(block, /<span class="def">/gi, "span")[0];
    let en = "";
    let cn = "";
    if (firstDef) {
      const enM = firstDef.match(/<EN>([\s\S]*?)<\/EN>/i);
      const cnM = firstDef.match(/<TRAN>([\s\S]*?)<\/TRAN>/i);
      en = enM ? cleanText(enM[1]!) : cleanText(firstDef);
      cn = cnM ? normalizeCnPunctuation(cleanText(cnM[1]!)) : "";
    }
    const item: CompiledLdocePhrasalVerb = { h, j: j || h };
    if (cn) item.cn = cn;
    if (en) item.en = en;
    out.push(item);
  }
  return out;
}

function extractInflectionsFromHead(headHtml: string): string[] {
  const inflBlocks = extractAllTopLevel(headHtml, /<span class="inflections">/gi, "span");
  if (inflBlocks.length === 0) return [];
  const forms: string[] = [];
  const seen = new Set<string>();

  for (const block of inflBlocks) {
    // 剔除音标和标签说明，仅留实际变形词
    let cleaned = stripBalanced(block, /<span class="proncodes">/gi, "span");
    cleaned = stripBalanced(cleaned, /<span class="infllab">/gi, "span");
    cleaned = stripBalanced(cleaned, /<span class="italic">/gi, "span");
    cleaned = stripBalanced(cleaned, /<span class="geo">/gi, "span");
    const plain = cleanText(cleaned).replace(/^\(|\)$/g, "");
    for (const seg of plain.split(/[,;]/)) {
      const candidate = seg
        .replace(/\b(?:plural|past tense|past participle|present participle|comparative|superlative|third person singular|also|or|especially|BrE|AmE)\b/gi, "")
        .replace(/[()]/g, "")
        .trim();
      if (candidate && /^[A-Za-z][A-Za-z' -]{0,36}$/.test(candidate)) {
        const lower = candidate.toLowerCase();
        if (!seen.has(lower)) {
          seen.add(lower);
          forms.push(candidate);
        }
      }
    }
  }
  return forms;
}

function extractAltSpellingsFromHead(headHtml: string): { altSpellings: string[]; ameVariantPronHtml?: string } {
  const altSpellings: string[] = [];
  const seen = new Set<string>();
  let ameVariantPronHtml: string | undefined;

  const variantContainers = [
    ...extractAllTopLevel(headHtml, /<span class="amevariant">/gi, "span"),
    ...extractAllTopLevel(headHtml, /<span class="brevariant">/gi, "span"),
    ...extractAllTopLevel(headHtml, /<span class="variant">/gi, "span"),
  ];

  for (const vc of variantContainers) {
    if (vc.includes('class="amevariant"') && !ameVariantPronHtml) {
      const pc = extractAllTopLevel(vc, /<span class="proncodes">/gi, "span")[0];
      if (pc) ameVariantPronHtml = pc;
    }
    const orths = [
      ...extractAllTopLevel(vc, /<span class="orthvar">/gi, "span"),
      ...extractAllTopLevel(vc, /<span class="lexvar">/gi, "span"),
    ];
    for (const o of orths) {
      const spelling = cleanText(o).replace(/[·‧]/g, "").trim();
      if (spelling && /^[A-Za-z\u00C0-\u024F][A-Za-z\u00C0-\u024F' -]{0,40}$/.test(spelling)) {
        const lower = spelling.toLowerCase();
        if (!seen.has(lower)) {
          seen.add(lower);
          altSpellings.push(spelling);
        }
      }
    }
  }
  return { altSpellings, ameVariantPronHtml };
}

/** 将一条 LDOCE6++ 原始 HTML 拆分为顶层同形词目区块（每个区块对应一个主 entryhead）。 */
function splitTopLevelVariants(rawHtml: string): string[] {
  // LDOCE6++ 每个主词目由 `<a name="..._LDOCE6_..." id="..._LDOCE6_..."></a><div>...` 引导
  const anchorRe = /<a\s+name="[^"]*_LDOCE6_[^"]*"\s+id="[^"]*_LDOCE6_[^"]*"><\/a>/gi;
  const matches = [...rawHtml.matchAll(anchorRe)];
  if (matches.length > 0) {
    const chunks: string[] = [];
    for (let i = 0; i < matches.length; i++) {
      const start = matches[i]!.index!;
      const end = i + 1 < matches.length ? matches[i + 1]!.index! : rawHtml.length;
      chunks.push(rawHtml.slice(start, end));
    }
    return chunks;
  }
  return [rawHtml];
}

function buildLdoceBrief(variants: CompiledLdoceVariant[]): string {
  for (const v of variants) {
    const posAbbr = POS_BRIEF_ABBR[v.pos.toLowerCase()] ?? (v.pos ? `${v.pos}` : "");
    for (const s of v.s) {
      const text = s.cn || s.en;
      if (!text) continue;
      const raw = posAbbr ? `${posAbbr} ${text}` : text;
      return raw.length > 56 ? `${raw.slice(0, 55)}…` : raw;
    }
  }
  return "";
}

/**
 * 解析单条 LDOCE6++ En-Cn V2.19 MDX 记录。
 */
export function parseLdoceHtml(
  keyText: string,
  rawHtml: string,
  profile: LdoceTrimProfile = FULL_TRIM_PROFILE,
): ParsedLdoceRecord | null {
  const html = rawHtml.replace(/\0+$/g, "").trim();
  if (!html) return null;

  if (html.startsWith("@@@LINK=")) {
    const target = html.slice("@@@LINK=".length).trim();
    if (!target) return null;
    return {
      key: keyText.trim(),
      word: keyText.trim(),
      forms: [],
      freq: [],
      awl: false,
      altSpellings: [],
      linkTarget: target,
      variants: [],
      brief: "",
      warnings: [],
    };
  }

  const rawChunks = splitTopLevelVariants(html);
  const variants: CompiledLdoceVariant[] = [];
  const allForms: string[] = [];
  const formSeen = new Set<string>();
  const allFreq: string[] = [];
  const freqSeen = new Set<string>();
  const allAltSpellings: string[] = [];
  const altSeen = new Set<string>();
  const warnings: LdoceParseWarning[] = [];

  let entryWord = keyText.trim();
  let primaryUk: string | undefined;
  let primaryUs: string | undefined;
  let anyAwl = false;

  for (const rawChunk of rawChunks) {
    // 1. 先剥离全部弹窗 div.at-link，单独保留 popcollo 弹窗块
    const { clean, popColloBlocks } = stripAtLinksAndCollectCollo(rawChunk);

    const ehStart = clean.indexOf('<span class="entryhead">');
    if (ehStart < 0) continue;

    // 定位头部结束位置：`<span class="buttons">` 或首个 `<span class="sense` / `<span class="tail` / `<span class="phrvbentry`
    const candidates = [
      clean.indexOf('<span class="buttons">', ehStart),
      clean.indexOf('<span class="sense', ehStart),
      clean.indexOf('<span class="tail', ehStart),
      clean.indexOf('<span class="phrvbentry">', ehStart),
    ].filter((idx) => idx > ehStart);
    const headEnd = candidates.length > 0 ? Math.min(...candidates) : clean.length;
    const headHtml = clean.slice(ehStart, headEnd);
    const bodyHtml = clean.slice(headEnd);

    // 词头与同形编号
    const hwdSpan = extractAllTopLevel(headHtml, /<span class="hwd">/gi, "span")[0];
    const hwd = hwdSpan ? cleanText(hwdSpan) : "";
    if (hwd && variants.length === 0) entryWord = hwd;

    const homSpan = extractAllTopLevel(headHtml, /<span class="homnum[^"]*">/gi, "span")[0];
    const hom = homSpan ? cleanText(homSpan) : undefined;

    // 词性（可能多词性逗号拼接如 `noun, verb`）
    const posSpans = extractAllTopLevel(headHtml, /<span class="pos">/gi, "span");
    const pos = posSpans
      .map(cleanText)
      .join(" ")
      .replace(/\s*,\s*/g, ", ")
      .replace(/^,\s*/, "")
      .trim();

    // 词目级语法（如 `[uncountable]`）
    const headNoInfl = stripBalanced(headHtml, /<span class="inflections">/gi, "span");
    const headGramSpans = extractAllTopLevel(headNoInfl, /<span class="gram">/gi, "span")
      .map(shortenGram)
      .filter(Boolean);
    const headGram = headGramSpans.length > 0 ? [...new Set(headGramSpans)].join(" ") : undefined;

    // 词频 S1..S3 / W1..W3 与 AWL
    const variantFreq: string[] = [];
    for (const fm of headNoInfl.matchAll(/<span class="freq">([\s\S]*?)<\/span>/gi)) {
      const tag = cleanText(fm[1]!);
      if (tag && /^[SW][1-3]$/.test(tag)) {
        if (!variantFreq.includes(tag)) variantFreq.push(tag);
        if (!freqSeen.has(tag)) {
          freqSeen.add(tag);
          allFreq.push(tag);
        }
      }
    }
    const isAwl = /<span class="ac">\s*AWL\s*<\/span>/i.test(headNoInfl);
    if (isAwl) anyAwl = true;

    // 词形变化与同义拼写变体
    for (const form of extractInflectionsFromHead(headHtml)) {
      const lower = form.toLowerCase();
      if (!formSeen.has(lower)) {
        formSeen.add(lower);
        allForms.push(form);
      }
    }
    const { altSpellings, ameVariantPronHtml } = extractAltSpellingsFromHead(headNoInfl);
    for (const alt of altSpellings) {
      const lower = alt.toLowerCase();
      if (lower !== entryWord.toLowerCase() && !altSeen.has(lower)) {
        altSeen.add(lower);
        allAltSpellings.push(alt);
      }
    }

    // 音标：剥离 inflections 与 amevariant 后只取词目自身 proncodes
    const headForPron = stripBalanced(
      stripBalanced(headNoInfl, /<span class="amevariant">/gi, "span"),
      /<span class="variant">/gi,
      "span",
    );
    const pcSpan = extractAllTopLevel(headForPron, /<span class="proncodes">/gi, "span")[0];
    let uk: string | undefined;
    let us: string | undefined;
    if (pcSpan) {
      const parsedPron = parsePronCodesHtml(pcSpan, entryWord, hom, warnings, ameVariantPronHtml);
      uk = parsedPron.uk;
      us = parsedPron.us;
    } else if (variants.length > 0 && (primaryUk || primaryUs)) {
      // 同形词第 2 词目未重复标注音标时，继承首词目音标（如 water v. 继承 water n.）
      uk = primaryUk;
      us = primaryUs;
    }
    if (!primaryUk && uk) primaryUk = uk;
    if (!primaryUs && us) primaryUs = us;

    // 分离正文区块：phrvbentry（动词短语）+ tail（collobox / thesbox / grambox）+ 纯主释义区
    const phrvbList = parsePhrasalVerbs(bodyHtml, profile.maxPhrasalVerbsPerVariant);
    const bodyNoPhrvb = stripBalanced(bodyHtml, /<span class="phrvbentry">/gi, "span");
    const tailBlocks = extractAllTopLevel(bodyNoPhrvb, /<span class="tail">/gi, "span");
    const pureSenseHtml = stripBalanced(bodyNoPhrvb, /<span class="tail">/gi, "span");

    const senses = parseSensesFromBody(pureSenseHtml, profile.maxExamplesPerSense);

    // 仅从 tail.collobox + popColloBlocks 提取搭配（严格排除 thesbox / grambox）
    const bodyColloBoxes = tailBlocks.flatMap((t) =>
      extractAllTopLevel(t, /<span class="collobox">/gi, "span"),
    );
    const collocations = parseCollocations(
      bodyColloBoxes.join(""),
      popColloBlocks,
      profile.maxCollocationsPerVariant,
      profile.includeCollocationExample,
    );

    if (senses.length === 0 && phrvbList.length === 0) continue;

    const variant: CompiledLdoceVariant = {
      pos: pos || "other",
      s: senses,
    };
    if (hom) variant.hom = hom;
    if (uk) variant.uk = uk;
    if (us) variant.us = us;
    if (headGram) variant.gr = headGram;
    if (variantFreq.length > 0) variant.fq = variantFreq;
    if (isAwl) variant.awl = 1;
    if (collocations.length > 0) variant.col = collocations;
    if (phrvbList.length > 0) variant.pv = phrvbList;
    variants.push(variant);
  }

  if (variants.length === 0 && !primaryUk && !primaryUs) return null;

  // 检测美/英拼写跳转壳（如 color: "the American spelling of colour"）
  let spellingTarget: string | undefined;
  if (variants.length > 0 && variants.every((v) => v.s.length <= 1)) {
    const firstSenseEn = variants[0]?.s[0]?.en ?? "";
    const spellMatch = firstSenseEn.match(/^the (?:American|British) spelling of ([A-Za-z][A-Za-z' -]{1,36})$/i);
    if (spellMatch && spellMatch[1]) {
      spellingTarget = spellMatch[1].trim();
    }
  }

  return {
    key: keyText.trim(),
    word: entryWord,
    uk: primaryUk,
    us: primaryUs,
    forms: allForms,
    freq: allFreq,
    awl: anyAwl,
    altSpellings: allAltSpellings,
    spellingTarget,
    variants,
    brief: buildLdoceBrief(variants),
    warnings,
  };
}

/** 对已解析的 LDOCE 记录按指定档位做二次裁剪（例如从全量档裁成核心库紧凑档）。 */
export function trimLdoceData(
  variants: CompiledLdoceVariant[],
  profile: LdoceTrimProfile,
): CompiledLdoceData {
  return {
    v: variants.map((v) => {
      const next: CompiledLdoceVariant = {
        pos: v.pos,
        s: v.s.map((s) => {
          const ns: CompiledLdoceSense = { en: s.en };
          if (s.cn) ns.cn = s.cn;
          if (s.le) ns.le = s.le;
          if (s.lc) ns.lc = s.lc;
          if (s.lu) ns.lu = s.lu;
          if (s.gr) ns.gr = s.gr;
          if (s.rg) ns.rg = s.rg;
          if (s.pt && s.pt.length > 0) ns.pt = s.pt;
          if (s.ex && s.ex.length > 0 && profile.maxExamplesPerSense > 0) {
            ns.ex = s.ex.slice(0, profile.maxExamplesPerSense);
          }
          return ns;
        }),
      };
      if (v.hom) next.hom = v.hom;
      if (v.uk) next.uk = v.uk;
      if (v.us) next.us = v.us;
      if (v.gr) next.gr = v.gr;
      if (v.fq && v.fq.length > 0) next.fq = v.fq;
      if (v.awl) next.awl = 1;
      if (v.col && v.col.length > 0 && profile.maxCollocationsPerVariant > 0) {
        next.col = v.col.slice(0, profile.maxCollocationsPerVariant).map((c) => {
          const nc: CompiledLdoceCollocation = { en: c.en };
          if (c.cn) nc.cn = c.cn;
          if (c.cat) nc.cat = c.cat;
          if (profile.includeCollocationExample && c.ex) nc.ex = c.ex;
          return nc;
        });
      }
      if (v.pv && v.pv.length > 0 && profile.maxPhrasalVerbsPerVariant > 0) {
        next.pv = v.pv.slice(0, profile.maxPhrasalVerbsPerVariant);
      }
      return next;
    }),
  };
}
