import { Database } from "bun:sqlite";
import { existsSync, mkdirSync, rmSync, statSync, writeFileSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { deflateSync } from "node:zlib";
import {
  CORE_TRIM_PROFILE,
  type LdoceParseWarning,
  type ParsedLdoceRecord,
  hasUnexpandedDash,
  parseLdoceHtml,
} from "./ldoce-parser";
import { MdictReader } from "./mdict-reader";
import {
  type MergedRecord,
  buildLdoceIndex,
  buildLdoceOnlyRecord,
  buildTldOnlyRecord,
  matchLdoceForTld,
  mergeMatchedEntry,
  normalizeStripKey,
} from "./merge-dictionary";
import { type ParsedTldRecord, parseTldHtml } from "./tld-parser";

/**
 * Mora 双源离线词典编译器：将 TLD.mdx 与 LDOCE6++ En-Cn V2.19.mdx 融合编译为单一内置块压缩 SQLite（schema v2）：
 *   - app/src/main/assets/tld-core.db   内置一体库（100% 完整 LDOCE6++ 词条 + TLD 高频核心 + 常用 EPFD 短语 + 全部动词短语目标）
 *   - .local/dict/build-audit.json      编译统计与解析警告审计报告（不入 Git）
 *
 * 表结构采用 WITHOUT ROWID 聚集索引（PRIMARY KEY (norm, rank, key)），零冗余二级索引且查询免回表：
 *   meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)
 *   blocks(id INTEGER PRIMARY KEY, data BLOB NOT NULL)
 *   keys(norm TEXT, rank INTEGER, key TEXT, brief TEXT, block INTEGER, start INTEGER, "end" INTEGER) WITHOUT ROWID
 *
 * 用法：
 *   bun run dict:build
 *   bun scripts/dict/build-dictionary.ts --source=<TLD.mdx> --ldoce-source=<LDOCE.mdx> [--limit=N]
 */

const BLOCK_TARGET_BYTES = 32 * 1024;
const SCHEMA_VERSION = "2";
const LEXICAL_SOURCE = "LDOCE6++ En-Cn V2.19";
const CORPUS_SOURCE = "The Little Dict 2018.09.15";
const DICT_TITLE = "LDOCE6 + TLD";

const argv = process.argv.slice(2);
const sourceArg = argv.find((a) => a.startsWith("--source="))?.slice("--source=".length);
const ldoceArg = argv.find((a) => a.startsWith("--ldoce-source="))?.slice("--ldoce-source=".length);
const limitArg = argv.find((a) => a.startsWith("--limit="))?.slice("--limit=".length);
const entryLimit = limitArg ? Number.parseInt(limitArg, 10) : Number.POSITIVE_INFINITY;

const root = resolve(import.meta.dir, "../..");
const defaultTldMdx = "D:\\mdx-playground\\dict-data\\The Little Dict\\TLD.mdx";
const defaultLdoceMdx = resolve(root, ".local/ldoce6-encn-research.mdx");

const tldPath = resolve(sourceArg ?? process.env.TLD_MDX_PATH ?? defaultTldMdx);
const ldocePath = resolve(ldoceArg ?? process.env.LDOCE_MDX_PATH ?? defaultLdoceMdx);

if (!existsSync(tldPath)) {
  console.error(`找不到 TLD 源词典文件: ${tldPath}`);
  console.error("请通过 TLD_MDX_PATH 或 --source=<路径> 指定 TLD.mdx（双源构建不允许静默退化）");
  process.exit(1);
}
if (!existsSync(ldocePath)) {
  console.error(`找不到 LDOCE6++ 源词典文件: ${ldocePath}`);
  console.error("请通过 LDOCE_MDX_PATH 或 --ldoce-source=<路径> 指定 LDOCE6++ En-Cn V2-19.mdx");
  process.exit(1);
}

const outPath = resolve(root, "app/src/main/assets/tld-core.db");
const auditOutPath = resolve(root, ".local/dict/build-audit.json");

interface WriterCounters {
  matched: number;
  tldOnly: number;
  ldoceOnly: number;
  dualIpa: number;
}

class DictSqlWriter {
  readonly path: string;
  private db: Database;
  private insertKey;
  private insertBlock;
  private blockId = 0;
  private parts: string[] = [];
  private blockBytes = 0;
  private pending: { key: string; norm: string; brief: string; start: number; end: number; rank: number }[] = [];
  total = 0;
  rawBytes = 0;
  packedBytes = 0;
  counters: WriterCounters = { matched: 0, tldOnly: 0, ldoceOnly: 0, dualIpa: 0 };

  constructor(outPath: string) {
    this.path = outPath;
    mkdirSync(dirname(outPath), { recursive: true });
    if (existsSync(outPath)) rmSync(outPath);

    this.db = new Database(outPath);
    this.db.exec("PRAGMA journal_mode = OFF; PRAGMA synchronous = OFF; PRAGMA page_size = 4096;");
    this.db.exec(`
      CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
      CREATE TABLE blocks (id INTEGER PRIMARY KEY, data BLOB NOT NULL);
      CREATE TABLE keys (
        norm TEXT NOT NULL,
        rank INTEGER NOT NULL,
        key TEXT NOT NULL,
        brief TEXT NOT NULL,
        block INTEGER NOT NULL,
        start INTEGER NOT NULL,
        "end" INTEGER NOT NULL,
        PRIMARY KEY (norm, rank, key)
      ) WITHOUT ROWID;
    `);

    const insertMeta = this.db.prepare("INSERT INTO meta (key, value) VALUES (?, ?)");
    insertMeta.run("schemaVersion", SCHEMA_VERSION);
    insertMeta.run("edition", "core");
    insertMeta.run("title", DICT_TITLE);
    insertMeta.run("lexicalSource", LEXICAL_SOURCE);
    insertMeta.run("corpusSource", CORPUS_SOURCE);
    insertMeta.run("builtAt", new Date().toISOString());

    this.insertBlock = this.db.prepare("INSERT INTO blocks (id, data) VALUES (?, ?)");
    this.insertKey = this.db.prepare(
      'INSERT OR IGNORE INTO keys (norm, rank, key, brief, block, start, "end") VALUES (?, ?, ?, ?, ?, ?, ?)',
    );
  }

  addRecord(record: MergedRecord): void {
    const json = JSON.stringify(record.entry);
    const bytes = Buffer.byteLength(json, "utf8");
    if (this.blockBytes > 0 && this.blockBytes + bytes > BLOCK_TARGET_BYTES) {
      this.sealBlock();
    }
    this.pending.push({
      key: record.key,
      norm: record.norm,
      brief: record.brief,
      start: this.blockBytes,
      end: this.blockBytes + bytes,
      rank: record.rank,
    });
    this.parts.push(json);
    this.blockBytes += bytes;
    this.rawBytes += bytes;
    this.total++;

    if (record.source === "matched") this.counters.matched++;
    else if (record.source === "tld_only") this.counters.tldOnly++;
    else this.counters.ldoceOnly++;
    if (record.entry.uk && record.entry.us) this.counters.dualIpa++;
  }

  private sealBlock(): void {
    if (this.pending.length === 0) return;
    const packed = deflateSync(Buffer.from(this.parts.join(""), "utf8"), { level: 6 });
    this.insertBlock.run(this.blockId, packed);
    this.packedBytes += packed.length;
    this.db.transaction(() => {
      for (const row of this.pending) {
        this.insertKey.run(row.norm, row.rank, row.key, row.brief, this.blockId, row.start, row.end);
      }
    })();
    this.blockId++;
    this.parts = [];
    this.blockBytes = 0;
    this.pending = [];
  }

  finish(parseWarningCount: number): { sizeBytes: number; blocks: number; total: number } {
    this.sealBlock();
    const insertMeta = this.db.prepare("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)");
    insertMeta.run("entryCount", String(this.total));
    insertMeta.run("blockCount", String(this.blockId));
    insertMeta.run("matchedEntryCount", String(this.counters.matched));
    insertMeta.run("ldoceOnlyEntryCount", String(this.counters.ldoceOnly));
    insertMeta.run("tldOnlyEntryCount", String(this.counters.tldOnly));
    insertMeta.run("dualIpaEntryCount", String(this.counters.dualIpa));
    insertMeta.run("parseWarningCount", String(parseWarningCount));

    // NOTE: keys 采用 WITHOUT ROWID 聚集主键 (norm, rank, key)，无需额外 idx_keys_norm 二级索引。
    this.db.exec("ANALYZE;");
    this.db.close();
    return { sizeBytes: statSync(this.path).size, blocks: this.blockId, total: this.total };
  }
}

const t0 = performance.now();

// ==================== 1. 解析并索引 LDOCE6++ En-Cn ====================
const ldoceReader = new MdictReader(ldocePath);
console.log(
  `[1/3] 正在解析 LDOCE6++: ${ldocePath} (${ldoceReader.entryCount.toLocaleString("en-US")} 条原始记录)…`,
);
const parsedLdoceList: ParsedLdoceRecord[] = [];
const allWarnings: LdoceParseWarning[] = [];

for (const raw of ldoceReader.iterEntries()) {
  const parsed = parseLdoceHtml(raw.keyText, raw.html, CORE_TRIM_PROFILE);
  if (!parsed) continue;
  parsedLdoceList.push(parsed);
  if (parsed.warnings.length > 0) {
    for (const w of parsed.warnings) allWarnings.push(w);
  }
}
ldoceReader.close();

const ldoceIndex = buildLdoceIndex(parsedLdoceList);
console.log(
  `LDOCE6++ 索引就绪: ${ldoceIndex.allRealRecords.length.toLocaleString("en-US")} 条正文词条, ` +
    `${ldoceIndex.byAltSpelling.size.toLocaleString("en-US")} 条拼写同义映射, ` +
    `${allWarnings.length} 条解析警告 (${((performance.now() - t0) / 1000).toFixed(1)}s)`,
);

// ==================== 2. 流式扫描 TLD 并双源融合 ====================
const tldReader = new MdictReader(tldPath);
console.log(
  `[2/3] 正在融合 TLD: ${tldPath} (${tldReader.entryCount.toLocaleString("en-US")} 条原始记录)…`,
);

const writer = new DictSqlWriter(outPath);

const matchedLdoceSet = new Set<ParsedLdoceRecord>();
const emittedKeys = new Set<string>();

let scanned = 0;
let skipped = 0;

// 审计统计：核对 TLD 各核心模块零丢失 & 高频词匹配率
const audit = {
  tldRank12kTotal: 0,
  tldRank12kMatched: 0,
  tldRank12kDualIpa: 0,
  tldRank12kBilingual: 0,
  tldModulesBefore: { defs: 0, coca: 0, rat: 0, epfd: 0, ex: 0, st: 0, lem: 0 },
  tldModulesAfter: { defs: 0, coca: 0, rat: 0, epfd: 0, ex: 0, st: 0, lem: 0 },
  dirtyIpaCount: 0,
  dirtyTextCount: 0,
};

function auditMergedRecord(rec: MergedRecord): void {
  const e = rec.entry;
  // 仅校验 LDOCE 来源音标（TLD 独有旧单音标带方括号 `[...]` 按原样保留）
  const isLdoceIpa = (val?: string) => Boolean(val && !val.startsWith("["));
  if (isLdoceIpa(e.uk) && (e.uk!.includes("$") || e.uk!.includes("<") || hasUnexpandedDash(e.uk!))) {
    audit.dirtyIpaCount++;
  }
  if (isLdoceIpa(e.us) && (e.us!.includes("$") || e.us!.includes("<") || hasUnexpandedDash(e.us!))) {
    audit.dirtyIpaCount++;
  }
  if (e.ld) {
    for (const v of e.ld.v) {
      if (v.uk && (v.uk.includes("$") || v.uk.includes("<") || hasUnexpandedDash(v.uk))) audit.dirtyIpaCount++;
      if (v.us && (v.us.includes("$") || v.us.includes("<") || hasUnexpandedDash(v.us))) audit.dirtyIpaCount++;
      for (const s of v.s) {
        if (/<[a-z/]/i.test(s.en) || s.en.includes("sound://") || s.en.includes("entry://")) {
          audit.dirtyTextCount++;
        }
      }
    }
  }
}

interface BufferedTld {
  parsed: ParsedTldRecord;
  norm: string;
}

let currentNorm = "";
let normGroup: BufferedTld[] = [];

function flushNormGroup(): void {
  if (normGroup.length === 0) return;
  const distinctWords = new Set(normGroup.map((g) => g.parsed.entry.w));
  const tldNormHasMultiple = distinctWords.size > 1;

  for (const item of normGroup) {
    const tld = item.parsed;
    const norm = item.norm;

    if (tld.entry.defs?.length) audit.tldModulesBefore.defs++;
    if (tld.entry.coca?.length) audit.tldModulesBefore.coca++;
    if (tld.entry.rat?.length) audit.tldModulesBefore.rat++;
    if (tld.entry.epfd) audit.tldModulesBefore.epfd++;
    if (tld.entry.ex?.length) audit.tldModulesBefore.ex++;
    if (tld.entry.st) audit.tldModulesBefore.st++;
    if (tld.entry.lem) audit.tldModulesBefore.lem++;

    const ldoce = matchLdoceForTld(tld.entry.w, norm, ldoceIndex, tldNormHasMultiple);
    if (ldoce) matchedLdoceSet.add(ldoce);

    const isPhrasalTarget = ldoceIndex.phrasalJumpNorms.has(norm);
    const mergedRec = ldoce
      ? mergeMatchedEntry(tld, norm, ldoce, CORE_TRIM_PROFILE)
      : buildTldOnlyRecord(
          tld,
          norm,
          ldoceIndex.linkTargets.get(tld.entry.w.toLowerCase()),
          isPhrasalTarget,
        );

    const e = mergedRec.entry;
    if (e.defs?.length) audit.tldModulesAfter.defs++;
    if (e.coca?.length) audit.tldModulesAfter.coca++;
    if (e.rat?.length) audit.tldModulesAfter.rat++;
    if (e.epfd) audit.tldModulesAfter.epfd++;
    if (e.ex?.length) audit.tldModulesAfter.ex++;
    if (e.st) audit.tldModulesAfter.st++;
    if (e.lem) audit.tldModulesAfter.lem++;

    if (tld.rank <= 12_000) {
      audit.tldRank12kTotal++;
      if (ldoce) {
        audit.tldRank12kMatched++;
        if (e.uk && e.us) audit.tldRank12kDualIpa++;
        if (e.ld?.v.some((v) => v.s.some((s) => Boolean(s.en && s.cn)))) {
          audit.tldRank12kBilingual++;
        }
      }
    }

    const dedupeKey = `${norm}\u0000${mergedRec.key}`;
    if (mergedRec.isCore && !emittedKeys.has(dedupeKey)) {
      emittedKeys.add(dedupeKey);
      auditMergedRecord(mergedRec);
      writer.addRecord(mergedRec);
    }
  }
  normGroup = [];
}

for (const raw of tldReader.iterEntries()) {
  if (scanned >= entryLimit) break;
  scanned++;

  const parsed = parseTldHtml(raw.keyText, raw.html);
  if (!parsed) {
    skipped++;
    continue;
  }

  const norm = normalizeStripKey(raw.keyText);
  if (!norm) {
    skipped++;
    continue;
  }

  if (norm !== currentNorm) {
    flushNormGroup();
    currentNorm = norm;
  }
  normGroup.push({ parsed, norm });

  if (scanned % 250_000 === 0) {
    process.stdout.write(
      `\r已扫描 TLD ${scanned.toLocaleString("en-US")} 条（已收录 ${writer.total.toLocaleString("en-US")} 条）…`,
    );
  }
}
flushNormGroup();
tldReader.close();

// ==================== 3. 写入未匹配的 LDOCE 独有词条 ====================
console.log("\n[3/3] 正在合入 LDOCE 独有词条并构建索引…");
let ldoceOnlyEmitted = 0;
for (const rec of ldoceIndex.allRealRecords) {
  if (matchedLdoceSet.has(rec)) continue;
  const onlyRec = buildLdoceOnlyRecord(rec, CORE_TRIM_PROFILE);
  if (!onlyRec) continue;

  const dedupeKey = `${onlyRec.norm}\u0000${onlyRec.key}`;
  if (onlyRec.isCore && !emittedKeys.has(dedupeKey)) {
    emittedKeys.add(dedupeKey);
    auditMergedRecord(onlyRec);
    writer.addRecord(onlyRec);
    ldoceOnlyEmitted++;
  }
}

const mb = (n: number) => `${(n / 1024 / 1024).toFixed(2)} MB`;
const stat = writer.finish(allWarnings.length);
console.log(
  `内置词库完成: ${stat.total.toLocaleString("en-US")} 条 (匹配 ${writer.counters.matched.toLocaleString("en-US")} / TLD独有 ${writer.counters.tldOnly.toLocaleString("en-US")} / LDOCE独有 ${writer.counters.ldoceOnly.toLocaleString("en-US")} / 双音标 ${writer.counters.dualIpa.toLocaleString("en-US")}), ${stat.blocks} 块, 文件 ${mb(stat.sizeBytes)} -> ${outPath}`,
);

const matchRatePct =
  audit.tldRank12kTotal > 0
    ? Number(((audit.tldRank12kMatched / audit.tldRank12kTotal) * 100).toFixed(2))
    : 0;

console.log(
  `高频词审计 (rank <= 12000): ${audit.tldRank12kMatched}/${audit.tldRank12kTotal} (${matchRatePct}%), ` +
    `双音标 ${audit.tldRank12kDualIpa}, 中英双解 ${audit.tldRank12kBilingual}, ` +
    `脏音标 ${audit.dirtyIpaCount}, 脏文本 ${audit.dirtyTextCount}`,
);
console.log(
  `跳过无效 TLD: ${skipped.toLocaleString("en-US")} 条, LDOCE 独有写入: ${ldoceOnlyEmitted.toLocaleString("en-US")}, 总耗时 ${((performance.now() - t0) / 1000).toFixed(1)} 秒`,
);

// 审计报告与编译警告落盘到 .local（不进入 Git）
mkdirSync(dirname(auditOutPath), { recursive: true });
writeFileSync(
  auditOutPath,
  JSON.stringify(
    {
      builtAt: new Date().toISOString(),
      lexicalSource: LEXICAL_SOURCE,
      corpusSource: CORPUS_SOURCE,
      database: { ...stat, sizeMB: mb(stat.sizeBytes), ...writer.counters },
      highFreqRank12k: {
        total: audit.tldRank12kTotal,
        matched: audit.tldRank12kMatched,
        matchRatePct,
        dualIpa: audit.tldRank12kDualIpa,
        bilingual: audit.tldRank12kBilingual,
      },
      tldModulesBefore: audit.tldModulesBefore,
      tldModulesAfter: audit.tldModulesAfter,
      dirtyIpaCount: audit.dirtyIpaCount,
      dirtyTextCount: audit.dirtyTextCount,
      parseWarningCount: allWarnings.length,
      parseWarningSamples: allWarnings.slice(0, 100),
    },
    null,
    2,
  ),
  "utf8",
);
