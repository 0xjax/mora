import { Database } from "bun:sqlite";
import { existsSync, mkdirSync, rmSync, statSync } from "node:fs";
import { dirname, resolve } from "node:path";
import { deflateSync } from "node:zlib";
import { MdictReader } from "./mdict-reader";
import { parseTldHtml } from "./tld-parser";

/**
 * 将 TLD.mdx 离线编译为 Mora 端侧直连的结构化块压缩 SQLite：
 *   - app/src/main/assets/tld-core.db   高频核心词库（考纲 + 柯林斯星级 + COCA 前 25,000 + 关键原型/变形，体积约 3~5 MB）
 *   - .local/dict/tld-full.db           完整 437 万词库（可通过应用内导入或 build.ps1 push-dict 部署到手机）
 *
 * 表结构（与 Android 端 DictionaryEngine.kt 严格对齐）：
 *   meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)
 *   blocks(id INTEGER PRIMARY KEY, data BLOB NOT NULL)  -- 多条 JSON 以 \n 分隔后整体 zlib deflate
 *   keys(key TEXT, norm TEXT, brief TEXT, block INTEGER, start INTEGER, end INTEGER, rank INTEGER)
 *
 * 用法：
 *   bun run dict:core                     # 只生成核心词库（约 15 秒）
 *   bun run dict:build                    # 同时生成核心库与全量库
 *   bun scripts/dict/build-tld.ts --source=D:/path/TLD.mdx --core-only
 */

const BLOCK_TARGET_BYTES = 16 * 1024;
const CORE_RANK_LIMIT = 75_000;
const SCHEMA_VERSION = "1";

const argv = process.argv.slice(2);
const coreOnly = argv.includes("--core-only");
const sourceArg = argv.find((a) => a.startsWith("--source="))?.slice("--source=".length);
const limitArg = argv.find((a) => a.startsWith("--limit="))?.slice("--limit=".length);
const entryLimit = limitArg ? Number.parseInt(limitArg, 10) : Number.POSITIVE_INFINITY;

const root = resolve(import.meta.dir, "../..");
const defaultMdx = "D:\\mdx-playground\\dict-data\\The Little Dict\\TLD.mdx";
const sourcePath = resolve(sourceArg ?? process.env.TLD_MDX_PATH ?? defaultMdx);

if (!existsSync(sourcePath)) {
  console.error(`找不到源词典文件: ${sourcePath}`);
  console.error("请通过 TLD_MDX_PATH 或 --source=<路径> 指定 TLD.mdx");
  process.exit(1);
}

const coreOutPath = resolve(root, "app/src/main/assets/tld-core.db");
const fullOutPath = resolve(root, ".local/dict/tld-full.db");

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

  constructor(outPath: string, edition: "core" | "full") {
    this.path = outPath;
    mkdirSync(dirname(outPath), { recursive: true });
    if (existsSync(outPath)) rmSync(outPath);

    this.db = new Database(outPath);
    this.db.exec("PRAGMA journal_mode = OFF; PRAGMA synchronous = OFF; PRAGMA page_size = 4096;");
    this.db.exec(`
      CREATE TABLE meta (key TEXT PRIMARY KEY, value TEXT NOT NULL);
      CREATE TABLE blocks (id INTEGER PRIMARY KEY, data BLOB NOT NULL);
      CREATE TABLE keys (
        key TEXT NOT NULL,
        norm TEXT NOT NULL,
        brief TEXT NOT NULL,
        block INTEGER NOT NULL,
        start INTEGER NOT NULL,
        "end" INTEGER NOT NULL,
        rank INTEGER NOT NULL
      );
    `);

    const insertMeta = this.db.prepare("INSERT INTO meta (key, value) VALUES (?, ?)");
    insertMeta.run("schemaVersion", SCHEMA_VERSION);
    insertMeta.run("edition", edition);
    insertMeta.run("title", "The Little Dict");
    insertMeta.run("builtAt", new Date().toISOString());

    this.insertBlock = this.db.prepare("INSERT INTO blocks (id, data) VALUES (?, ?)");
    this.insertKey = this.db.prepare(
      'INSERT INTO keys (key, norm, brief, block, start, "end", rank) VALUES (?, ?, ?, ?, ?, ?, ?)',
    );
  }

  add(key: string, norm: string, brief: string, rank: number, json: string): void {
    const bytes = Buffer.byteLength(json, "utf8");
    if (this.blockBytes > 0 && this.blockBytes + bytes > BLOCK_TARGET_BYTES) {
      this.sealBlock();
    }
    this.pending.push({
      key,
      norm,
      brief,
      start: this.blockBytes,
      end: this.blockBytes + bytes,
      rank,
    });
    this.parts.push(json);
    this.blockBytes += bytes;
    this.rawBytes += bytes;
    this.total++;
  }

  private sealBlock(): void {
    if (this.pending.length === 0) return;
    const packed = deflateSync(Buffer.from(this.parts.join(""), "utf8"), { level: 6 });
    this.insertBlock.run(this.blockId, packed);
    this.packedBytes += packed.length;
    this.db.transaction(() => {
      for (const row of this.pending) {
        this.insertKey.run(row.key, row.norm, row.brief, this.blockId, row.start, row.end, row.rank);
      }
    })();
    this.blockId++;
    this.parts = [];
    this.blockBytes = 0;
    this.pending = [];
  }

  finish(): { sizeBytes: number; blocks: number; total: number } {
    this.sealBlock();
    const insertMeta = this.db.prepare("INSERT OR REPLACE INTO meta (key, value) VALUES (?, ?)");
    insertMeta.run("entryCount", String(this.total));
    insertMeta.run("blockCount", String(this.blockId));

    // NOTE: 端侧全部按 norm + rank 检索，省略冗余的 key 单列索引可为全量库瘦身约 160 MB。
    this.db.exec("CREATE INDEX idx_keys_norm ON keys (norm, rank);");
    this.db.exec("ANALYZE;");
    this.db.close();
    return { sizeBytes: statSync(this.path).size, blocks: this.blockId, total: this.total };
  }
}

const t0 = performance.now();
const reader = new MdictReader(sourcePath);
console.log(`已打开 ${sourcePath} (${reader.entryCount.toLocaleString("en-US")} 原始条目, init ${reader.initMs.toFixed(1)} ms)`);

const coreWriter = new DictSqlWriter(coreOutPath, "core");
const fullWriter = coreOnly ? null : new DictSqlWriter(fullOutPath, "full");

let scanned = 0;
let skipped = 0;

for (const raw of reader.iterEntries()) {
  if (scanned >= entryLimit) break;
  scanned++;

  const parsed = parseTldHtml(raw.keyText, raw.html);
  if (!parsed) {
    skipped++;
    continue;
  }

  const norm = reader.normalizeKey(raw.keyText);
  if (!norm) {
    skipped++;
    continue;
  }

  const isCore =
    parsed.rank <= CORE_RANK_LIMIT ||
    (parsed.entry.epfd?.rank !== undefined && parsed.entry.epfd.rank <= 5000);

  if (isCore || fullWriter) {
    const json = JSON.stringify(parsed.entry);
    if (isCore) {
      coreWriter.add(parsed.entry.w, norm, parsed.brief, parsed.rank, json);
    }
    if (fullWriter) {
      fullWriter.add(parsed.entry.w, norm, parsed.brief, parsed.rank, json);
    }
  }

  if (scanned % 250_000 === 0) {
    process.stdout.write(
      `\r已扫描 ${scanned.toLocaleString("en-US")} 条（核心 ${coreWriter.total.toLocaleString("en-US")}${fullWriter ? ` / 全量 ${fullWriter.total.toLocaleString("en-US")}` : ""}）…`,
    );
  }
}

reader.close();
process.stdout.write("\n正在建立索引…\n");

const mb = (n: number) => `${(n / 1024 / 1024).toFixed(2)} MB`;
const coreStat = coreWriter.finish();
console.log(
  `核心库完成: ${coreStat.total.toLocaleString("en-US")} 条, ${coreStat.blocks} 块, 文件 ${mb(coreStat.sizeBytes)} -> ${coreOutPath}`,
);

if (fullWriter) {
  const fullStat = fullWriter.finish();
  console.log(
    `全量库完成: ${fullStat.total.toLocaleString("en-US")} 条, ${fullStat.blocks} 块, 文件 ${mb(fullStat.sizeBytes)} -> ${fullOutPath}`,
  );
}

console.log(`跳过无效/空条目: ${skipped.toLocaleString("en-US")} 条，总耗时 ${((performance.now() - t0) / 1000).toFixed(1)} 秒`);
