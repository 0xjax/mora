/**
 * The Little Dict (TLD.mdx) 结构化离线解析器。
 *
 * 将 TLD 原始 HTML + fy.js 逻辑在编译期彻底静态化：
 *   - 剥离 9 个 CSS 与 96KB jQuery/fy.js；
 *   - 提前完成 COCA 词性映射与按排名升序重排；
 *   - 提取词头、音标、词形变化、原型指向、考纲、柯林斯星级、释义占比、短语词频与简明释义；
 *   - 输出紧凑 JSON（供 Kotlin :core 零反射解码，Android 端 0ms 首帧原生渲染）。
 */

export interface LemmaInfo {
  target: string;
  desc: string;
}

export interface CocaEntry {
  pos: string;
  rk: number;
  tot: number;
  /** [spoken, fiction, magazine, newspaper, academic] */
  g: [number, number, number, number, number];
}

export interface DefLine {
  p?: string;
  t: string;
  /** 1 表示网络释义（dnt/dne） */
  w?: 1;
  /** 1 表示引语/补充说明行（deq） */
  q?: 1;
}

export interface EpfdInfo {
  rank?: number;
  freq?: number;
  dict?: number;
  cmpt?: number;
  spoken?: number;
}

export interface CompiledTldEntry {
  w: string;
  ipa?: string;
  frm?: string[];
  lem?: LemmaInfo;
  grd?: string[];
  ex?: string[];
  st?: number;
  coca?: CocaEntry[];
  rat?: [string, number][];
  epfd?: EpfdInfo;
  defs?: DefLine[];
  /** 位掩码：1 = 有美音标记，2 = 有英音标记 */
  au?: number;
}

export interface ParsedTldRecord {
  entry: CompiledTldEntry;
  brief: string;
  rank: number;
}

const POS_MAP: Record<string, string> = {
  n: "noun",
  v: "verb",
  j: "adj",
  r: "adv",
  c: "conj",
  i: "prep",
  d: "det",
  a: "art",
  m: "num",
  p: "pron",
  t: "inf",
  u: "intj",
  x: "neg",
  e: "exist",
  g: "gen",
};

const NAMED_ENTITIES: Record<string, string> = {
  amp: "&",
  lt: "<",
  gt: ">",
  quot: '"',
  apos: "'",
  nbsp: " ",
  mdash: "—",
  ndash: "–",
  hellip: "…",
  lsquo: "‘",
  rsquo: "’",
  ldquo: "“",
  rdquo: "”",
};

export function decodeHtml(input: string): string {
  if (!input.includes("&")) return input;
  return input.replace(/&(#x?[0-9a-fA-F]+|[a-zA-Z]+);/g, (full, body: string) => {
    if (body.startsWith("#x") || body.startsWith("#X")) {
      const code = Number.parseInt(body.slice(2), 16);
      return Number.isFinite(code) ? String.fromCodePoint(code) : full;
    }
    if (body.startsWith("#")) {
      const code = Number.parseInt(body.slice(1), 10);
      return Number.isFinite(code) ? String.fromCodePoint(code) : full;
    }
    return NAMED_ENTITIES[body] ?? full;
  });
}

function stripTags(html: string): string {
  return decodeHtml(html.replace(/<[^>]+>/g, "")).replace(/\s+/g, " ").trim();
}

function extractLemmaTarget(desc: string): string {
  // 典型格式："went 是 go 的过去式" / "10000s 是 10000 的复数" / "running 是 run 的现在分词"
  const m = desc.match(/是\s+(.+?)\s+的/);
  if (m && m[1]) return m[1].trim();
  const fallback = desc.match(/of\s+([A-Za-z][A-Za-z' -]*)/i);
  return fallback && fallback[1] ? fallback[1].trim() : "";
}

function parseCocaBlock(html: string): CocaEntry[] | undefined {
  const cocaStart = html.indexOf('<div class="coca">');
  if (cocaStart < 0) return undefined;
  // 定位到下一个兄弟区或结尾
  const slice = html.slice(cocaStart, html.indexOf('<div class="coca2">', cocaStart) > 0
    ? html.indexOf('<div class="coca2">', cocaStart)
    : html.indexOf('<div class="gdc">', cocaStart) > 0
      ? html.indexOf('<div class="gdc">', cocaStart)
      : html.length);

  const items: CocaEntry[] = [];
  const regex =
    /<span class="pos">([^<]+)<\/span>\s*<span class="rank">(\d+)<\/span>\s*<div class="total">(\d+)<\/div>\s*<div class="table">([\s\S]*?)<\/div>\s*<\/div>(?=<span class="pos">|<\/div>)/g;
  // 更稳健：按 <span class="pos"> 切分每个词性块
  const parts = slice.split('<span class="pos">');
  for (let i = 1; i < parts.length; i++) {
    const part = parts[i]!;
    const posRaw = part.slice(0, part.indexOf("</span>")).trim();
    const rkMatch = part.match(/<span class="rank">(\d+)<\/span>/);
    const totMatch = part.match(/<div class="total">(\d+)<\/div>/);
    if (!posRaw || !rkMatch || !totMatch) continue;

    const genre = (name: string): number => {
      const m = part.match(new RegExp(`<div class="${name}"><div class="freq">(\\d+)<\\/div><\\/div>`));
      return m ? Number.parseInt(m[1]!, 10) : 0;
    };

    items.push({
      pos: POS_MAP[posRaw] ?? posRaw,
      rk: Number.parseInt(rkMatch[1]!, 10),
      tot: Number.parseInt(totMatch[1]!, 10),
      g: [
        genre("spoken"),
        genre("fiction"),
        genre("magazine"),
        genre("newspaper"),
        genre("academic"),
      ],
    });
  }
  void regex;
  if (items.length === 0) return undefined;
  items.sort((a, b) => a.rk - b.rk);
  return items;
}

function parseSenseRatios(html: string): [string, number][] | undefined {
  const m = html.match(/<div class="coca2">([\s\S]*?)<\/div>/);
  if (!m || !m[1]) return undefined;
  const items: [string, number][] = [];
  const body = m[1];
  for (const seg of body.split(/[，,]/)) {
    const clean = stripTags(seg);
    const pm = clean.match(/^(.+?)\((\d+(?:\.\d+)?)%\)$/);
    if (pm && pm[1] && pm[2]) {
      items.push([pm[1].trim(), Math.round(Number.parseFloat(pm[2]))]);
    }
  }
  return items.length > 0 ? items : undefined;
}

function parseEpfd(html: string): EpfdInfo | undefined {
  if (!html.includes('class="epfd"')) return undefined;
  const info: EpfdInfo = {};
  const sup = html.match(/<\/div><sup>(\d+)<\/sup><div class="epfd">/);
  if (sup && sup[1]) info.rank = Number.parseInt(sup[1], 10);

  for (const m of html.matchAll(/<div class="epfd"><span class="(\w+)">[\s\S]*?<\/span>\s*(\d+)<\/div>/g)) {
    const key = m[1];
    const val = Number.parseInt(m[2]!, 10);
    if (key === "freq") info.freq = val;
    else if (key === "dict") info.dict = val;
    else if (key === "cmpt") info.cmpt = val;
    else if (key === "spoken") info.spoken = val;
  }
  return Object.keys(info).length > 0 ? info : undefined;
}

function parseDefs(html: string): DefLine[] | undefined {
  const gdcIdx = html.indexOf('<div class="gdc">');
  if (gdcIdx < 0) return undefined;
  const gdcSlice = html.slice(gdcIdx);
  const defs: DefLine[] = [];

  for (const m of gdcSlice.matchAll(/<div class="dcb">([\s\S]*?)<\/div>/g)) {
    const block = m[1]!;
    const dnt = block.match(/<span class="dnt">([\s\S]*?)<\/span>/);
    const dne = block.match(/<span class="dne">([\s\S]*?)<\/span>/);
    if (dnt || dne) {
      const t = stripTags(dne?.[1] ?? "");
      if (t) {
        const p = stripTags(dnt?.[1] ?? "");
        defs.push(p ? { p, t, w: 1 } : { t, w: 1 });
      }
      continue;
    }

    const deq = block.match(/<span class="deq">([\s\S]*?)<\/span>/);
    if (deq) {
      const t = stripTags(deq[1]!).replace(/^>\s*/, "");
      if (t) defs.push({ q: 1, t });
      continue;
    }

    const pos = block.match(/<span class="pos">([\s\S]*?)<\/span>/);
    const dcn = block.match(/<span class="dcn">([\s\S]*?)<\/span>/);
    const text = stripTags(dcn?.[1] ?? block.replace(/<span class="pos">[\s\S]*?<\/span>/, ""));
    if (!text) continue;
    const p = pos ? stripTags(pos[1]!) : "";
    defs.push(p ? { p, t: text } : { t: text });
  }

  return defs.length > 0 ? defs : undefined;
}

function buildBrief(entry: CompiledTldEntry): string {
  if (entry.defs && entry.defs.length > 0) {
    const preferred = entry.defs.find((d) => !d.q && !d.w) ?? entry.defs.find((d) => !d.q) ?? entry.defs[0]!;
    const raw = preferred.p ? `${preferred.p} ${preferred.t}` : preferred.t;
    return raw.length > 56 ? `${raw.slice(0, 55)}…` : raw;
  }
  if (entry.lem) return entry.lem.desc.slice(0, 56);
  if (entry.rat && entry.rat.length > 0) {
    return entry.rat.slice(0, 3).map(([k, v]) => `${k}(${v}%)`).join("，").slice(0, 56);
  }
  return "";
}

function computeRank(entry: CompiledTldEntry): number {
  if (entry.coca && entry.coca.length > 0) {
    return entry.coca[0]!.rk;
  }
  if (entry.st && entry.st > 0) {
    return 65_000 - entry.st * 1_000;
  }
  if (entry.ex && entry.ex.length > 0) {
    return 70_000;
  }
  if (entry.epfd?.rank && entry.epfd.rank > 0) {
    return 80_000 + Math.min(entry.epfd.rank, 200_000);
  }
  if (entry.ipa || (entry.defs && entry.defs.some((d) => !d.w))) {
    return 500_000;
  }
  return 900_000;
}

/**
 * 解析单条 TLD.mdx 记录；空条目或无实质信息的条目返回 null。
 */
export function parseTldHtml(keyText: string, rawHtml: string): ParsedTldRecord | null {
  const html = rawHtml.replace(/\0+$/g, "").trim();
  if (!html || html.startsWith("@@@LINK=")) return null;

  const h2 = html.match(/<h2>([\s\S]*?)<\/h2>/);
  const word = (h2 ? stripTags(h2[1]!) : keyText).trim();
  if (!word) return null;

  const entry: CompiledTldEntry = { w: word };

  const ipaMatch = html.match(/<span class="ipa">([\s\S]*?)<\/span>/);
  if (ipaMatch) {
    const ipa = stripTags(ipaMatch[1]!);
    if (ipa) entry.ipa = ipa;
  }

  const frmMatch = html.match(/<span class="frm">([\s\S]*?)<\/span>/);
  if (frmMatch) {
    const forms = stripTags(frmMatch[1]!)
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
    if (forms.length > 0) entry.frm = forms;
  }

  const ormMatch = html.match(/<span class="orm">([\s\S]*?)<\/span>/);
  if (ormMatch) {
    const desc = stripTags(ormMatch[1]!);
    if (desc) {
      entry.lem = { target: extractLemmaTarget(desc), desc };
    }
  }

  const qrmMatch = html.match(/<span class="qrm">([\s\S]*?)<\/span>/);
  if (qrmMatch) {
    const grades = stripTags(qrmMatch[1]!)
      .split(",")
      .map((s) => s.trim())
      .filter(Boolean);
    if (grades.length > 0) entry.grd = grades;
  }

  const wfMatch = html.match(/<div class="word-frequency">([\s\S]*?)<\/div>(?=<div class="coca|<div class="gdc|<script|$)/);
  if (wfMatch) {
    const wf = wfMatch[1]!;
    const exams: string[] = [];
    for (const m of wf.matchAll(/<span class="label[^"]*">([^<]+)<\/span>/g)) {
      const tag = stripTags(m[1]!);
      if (tag) exams.push(tag);
    }
    if (exams.length > 0) entry.ex = exams;

    const redRounds = wf.match(/roundRed/g);
    if (redRounds && redRounds.length > 0) entry.st = Math.min(redRounds.length, 5);
  }

  const coca = parseCocaBlock(html);
  if (coca) entry.coca = coca;

  const rat = parseSenseRatios(html);
  if (rat) entry.rat = rat;

  const epfd = parseEpfd(html);
  if (epfd) entry.epfd = epfd;

  const defs = parseDefs(html);
  if (defs) entry.defs = defs;

  const pfMatch = html.match(/<div class="pf">([\s\S]*?)<\/div>/);
  if (pfMatch) {
    const pf = pfMatch[1]!;
    let mask = 0;
    if (/Sizecus|Sizeous|Sizeclus|Sizelus|amefile|Sizev|Sized|class="mw"/.test(pf)) mask |= 1;
    if (/Sizecuk|Sizeouk|Sizecluk|brefile/.test(pf)) mask |= 2;
    if (mask > 0) entry.au = mask;
  }

  // 过滤无任何释义/数据/原型信息的空壳条目
  if (!entry.defs && !entry.lem && !entry.coca && !entry.rat && !entry.epfd && !entry.ipa) {
    return null;
  }

  return {
    entry,
    brief: buildBrief(entry),
    rank: computeRank(entry),
  };
}
