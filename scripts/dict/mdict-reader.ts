import { closeSync, openSync, readSync } from "node:fs";
import { inflateSync } from "node:zlib";
import { ripemd128 } from "./ripemd128";

/** MDict 头部属性（XML 属性表，值一律是字符串）。 */
export type MdictHeader = Record<string, string>;

export interface KeyBlockInfo {
  index: number;
  firstKey: string;
  lastKey: string;
  entryCount: number;
  packSize: number;
  unpackSize: number;
  /** 该块相对「关键词块区」起始位置的偏移。 */
  packOffset: number;
}

export interface RecordBlockInfo {
  index: number;
  packSize: number;
  unpackSize: number;
  packOffset: number;
  /** 该块在「解压后的记录流」中的起始偏移。 */
  unpackOffset: number;
}

export interface LookupHit {
  keyText: string;
  html: string;
  /** 词条在解压记录流中的偏移，便于调试/去重。 */
  recordOffset: number;
}

// 块头的压缩类型（大端读取的 32 位数）
const COMP_NONE = 0x00000000;
const COMP_ZLIB = 0x02000000;

function u16(buf: Buffer, off: number): number {
  return buf.readUInt16BE(off);
}

function u64(buf: Buffer, off: number): number {
  return Number(buf.readBigUInt64BE(off));
}

/**
 * MDict v2.0 的块解密：用块头第 4-8 字节（adler32）派生 RIPEMD128 密钥，
 * 再对内容做「高低半字节交换 + 链式 XOR」。
 */
function mdxDecrypt(block: Buffer): Buffer {
  const keyin = Buffer.alloc(8);
  block.copy(keyin, 0, 4, 8);
  keyin[4] = keyin[4]! ^ 0x95;
  keyin[5] = keyin[5]! ^ 0x36;
  keyin[6] = keyin[6]! ^ 0x00;
  keyin[7] = keyin[7]! ^ 0x00;
  const key = ripemd128(new Uint8Array(keyin));

  const out = Buffer.from(block);
  let previous = 0x36;
  for (let i = 8; i < out.length; i++) {
    const j = i - 8;
    const byte = out[i]!;
    let t = ((byte >> 4) | (byte << 4)) & 0xff;
    t = t ^ previous ^ (j & 0xff) ^ key[j % key.length]!;
    previous = byte;
    out[i] = t;
  }
  return out;
}

function parseHeaderXml(text: string): MdictHeader {
  const header: MdictHeader = {};
  for (const m of text.matchAll(/([\w-]+)\s*=\s*"([^"]*)"/g)) {
    const name = m[1];
    if (!name) continue;
    header[name] = m[2] ?? "";
  }
  return header;
}

/**
 * MDict 的 StripKey：库里不少词条是去掉标点和空格后存的（`don't` → `dont`、
 * `well-known` → `wellknown`），查词时要按同样的规则归一化才查得到。
 * 只保留字母和数字，Unicode 感知，中文词条不受影响。
 */
function stripPunctuation(input: string): string {
  return input.replace(/[^\p{L}\p{N}]/gu, "");
}

/** 编辑距离，超过 cutoff 提前返回，避免大词表里白算。 */
function editDistance(a: string, b: string, cutoff: number): number {
  if (Math.abs(a.length - b.length) > cutoff) return cutoff + 1;
  const prev = new Int32Array(b.length + 1);
  const cur = new Int32Array(b.length + 1);
  for (let j = 0; j <= b.length; j++) prev[j] = j;
  for (let i = 1; i <= a.length; i++) {
    cur[0] = i;
    let rowMin = i;
    for (let j = 1; j <= b.length; j++) {
      const cost = a[i - 1] === b[j - 1] ? 0 : 1;
      const value = Math.min(
        prev[j]! + 1,
        cur[j - 1]! + 1,
        prev[j - 1]! + cost,
      );
      cur[j] = value;
      if (value < rowMin) rowMin = value;
    }
    if (rowMin > cutoff) return cutoff + 1;
    prev.set(cur);
  }
  return prev[b.length]!;
}

/**
 * MDict (v2.0) 惰性读取器。
 *
 * 和 js-mdict 的全量解析不同：初始化只读文件头、关键词块索引和记录块索引
 * （几百 KB），查询时只解压命中的那一个关键词块和一个记录块。
 */
export class MdictReader {
  readonly path: string;
  readonly header: MdictHeader;
  readonly version: number;
  readonly encoding: "utf8" | "utf16le";
  readonly encryptType: number;
  readonly caseSensitive: boolean;
  readonly stripKey: boolean;
  readonly entryCount: number;
  readonly keyBlocks: KeyBlockInfo[] = [];
  readonly recordBlocks: RecordBlockInfo[] = [];
  readonly initMs: number;

  private fd: number;
  private keyBlockStart = 0;
  private keyBlockCache = new Map<number, { key: string; offset: number }[]>();
  private recordBlockCache = new Map<number, Buffer>();

  constructor(path: string) {
    const t0 = performance.now();
    this.path = path;
    this.fd = openSync(path, "r");

    // ---- 1. 文件头 ----
    const headerLen = this.read(0, 4).readUInt32BE(0);
    const headerText = this.read(4, headerLen)
      .toString("utf16le")
      .replace(/\0+$/, "");
    this.header = parseHeaderXml(headerText);
    this.version = Number.parseFloat(
      this.header.GeneratedByEngineVersion ?? "1.2",
    );
    if (this.version < 2) {
      throw new Error(`暂不支持 MDict v${this.version}（本读取器只处理 2.0）`);
    }

    const encoding = (this.header.Encoding ?? "").toLowerCase();
    this.encoding =
      encoding.includes("utf-16") || encoding.includes("utf16")
        ? "utf16le"
        : "utf8";

    const encrypted = (this.header.Encrypted ?? "0").toLowerCase();
    this.encryptType =
      encrypted === "yes" ? 1 : Number.parseInt(encrypted, 10) || 0;

    this.caseSensitive =
      (this.header.KeyCaseSensitive ?? "No").toLowerCase() === "yes";
    this.stripKey = (this.header.StripKey ?? "Yes").toLowerCase() === "yes";

    // ---- 2. 关键词块头（v2：5 × 8 字节） ----
    const keyHeaderStart = 4 + headerLen + 4;
    const kh = this.read(keyHeaderStart, 40);
    const keyBlockCount = u64(kh, 0);
    this.entryCount = u64(kh, 8);
    const keyInfoUnpackSize = u64(kh, 16);
    const keyInfoPackSize = u64(kh, 24);
    const keyBlocksPackSize = u64(kh, 32);
    // v2 在块头之后多 4 字节 adler32
    const keyInfoStart = keyHeaderStart + 40 + 4;

    // ---- 3. 关键词块索引 ----
    let keyInfo = this.read(keyInfoStart, keyInfoPackSize);
    if (this.encryptType === 2) keyInfo = mdxDecrypt(keyInfo);
    const keyInfoCompType = keyInfo.readUInt32BE(0);
    if (keyInfoCompType === COMP_ZLIB) {
      keyInfo = inflateSync(keyInfo.subarray(8));
    } else if (keyInfoCompType !== COMP_NONE) {
      throw new Error(
        `关键词块索引压缩类型不支持: 0x${keyInfoCompType.toString(16)}`,
      );
    }
    if (keyInfo.length !== keyInfoUnpackSize) {
      throw new Error(
        `关键词块索引长度不符：解出 ${keyInfo.length}，头里写 ${keyInfoUnpackSize}`,
      );
    }
    this.parseKeyInfo(keyInfo, keyBlockCount);
    this.keyBlockStart = keyInfoStart + keyInfoPackSize;

    // ---- 4. 记录块头 + 索引 ----
    const recordHeaderStart = this.keyBlockStart + keyBlocksPackSize;
    const rh = this.read(recordHeaderStart, 32);
    const recordBlockCount = u64(rh, 0);
    const recordInfoPackSize = u64(rh, 16);
    const recordInfoStart = recordHeaderStart + 32;
    const recordInfo = this.read(recordInfoStart, recordInfoPackSize);
    let packAcc = recordInfoStart + recordInfoPackSize;
    let unpackAcc = 0;
    for (let i = 0; i < recordBlockCount; i++) {
      const packSize = u64(recordInfo, i * 16);
      const unpackSize = u64(recordInfo, i * 16 + 8);
      this.recordBlocks.push({
        index: i,
        packSize,
        unpackSize,
        packOffset: packAcc,
        unpackOffset: unpackAcc,
      });
      packAcc += packSize;
      unpackAcc += unpackSize;
    }

    this.initMs = performance.now() - t0;
  }

  close(): void {
    closeSync(this.fd);
  }

  /** 把输入和词条都归一到「库里可比较的形式」：大小写 + StripKey。 */
  normalizeKey(input: string): string {
    const trimmed = input.trim();
    const cased = this.caseSensitive ? trimmed : trimmed.toLowerCase();
    return this.stripKey ? stripPunctuation(cased) : cased;
  }

  /** 精确查词；大小写不敏感，且兼容 StripKey 词典（don't → dont）。 */
  lookup(word: string): LookupHit | null {
    return this.lookupAll(word)[0] ?? null;
  }

  /** 同一词条可能有多个记录（主词条、图片、@@@LINK），全部返回。 */
  lookupAll(word: string): LookupHit[] {
    const raw = word.trim();
    if (!raw) return [];

    const target = this.normalizeKey(raw);
    if (!target) return [];

    const blockIdx = this.findKeyBlock(target);
    if (blockIdx < 0) return [];

    const entries = this.decodeKeyBlock(blockIdx);
    const hits: LookupHit[] = [];
    for (let i = 0; i < entries.length; i++) {
      const entry = entries[i]!;
      if (this.normalizeKey(entry.key) !== target) continue;
      const end = this.entryEnd(blockIdx, entries, i);
      hits.push({
        keyText: entry.key,
        html: this.readRecord(entry.offset, end),
        recordOffset: entry.offset,
      });
    }
    if (hits.length === 0) return [];

    // 输入和词条字面完全一致时优先（ice cream vs icecream 这种同库双份）
    const exact = hits.filter(
      (hit) =>
        hit.keyText.toLowerCase() ===
        (this.caseSensitive ? raw : raw.toLowerCase()),
    );
    return exact.length > 0 ? exact : hits;
  }

  /** 前缀联想：返回以 q 开头的词条（同样走 StripKey 归一化）。 */
  prefix(q: string, limit = 20): string[] {
    const needle = this.normalizeKey(q);
    if (!needle) return [];
    const out: string[] = [];
    let idx = this.firstBlockAtOrAfter(needle);
    while (idx < this.keyBlocks.length && out.length < limit) {
      const entries = this.decodeKeyBlock(idx);
      let stop = false;
      for (const entry of entries) {
        const key = this.normalizeKey(entry.key);
        if (key.startsWith(needle)) {
          if (out.length < limit) out.push(entry.key);
        } else if (key > needle) {
          stop = true;
          break;
        }
        if (out.length >= limit) break;
      }
      if (stop) break;
      idx++;
    }
    return out;
  }

  /**
   * 顺序遍历全部词条，供导出/转换使用。
   * 按块顺序读取，记录块只会解压一次，比逐词调用 lookup 快得多。
   */
  *iterEntries(): Generator<{ keyText: string; html: string }> {
    for (let b = 0; b < this.keyBlocks.length; b++) {
      const entries = this.decodeKeyBlock(b);
      for (let i = 0; i < entries.length; i++) {
        const entry = entries[i]!;
        const end = this.entryEnd(b, entries, i);
        yield { keyText: entry.key, html: this.readRecord(entry.offset, end) };
      }
    }
  }

  /** 随便挑一个「有释义」的词条，用于「随机词」入口。 */
  randomWord(attempts = 24): string | null {
    if (this.keyBlocks.length === 0) return null;
    for (let i = 0; i < attempts; i++) {
      const block =
        this.keyBlocks[Math.floor(Math.random() * this.keyBlocks.length)]!;
      const entries = this.decodeKeyBlock(block.index);
      if (entries.length === 0) continue;
      const entry = entries[Math.floor(Math.random() * entries.length)]!;
      const hit = this.lookup(entry.key);
      if (hit && hit.html.trim().length > 200) return entry.key;
    }
    return null;
  }

  /** 拼写纠错：在命中块附近按编辑距离挑最接近的几个。 */
  suggest(word: string, limit = 5): string[] {
    const q = this.normalizeKey(word);
    if (q.length < 2) return [];

    // 候选池：命中块 + 相邻块（覆盖同段落里的形近词），再补几条前缀缩短后的结果
    const pool = new Set<string>();
    const found = this.findKeyBlock(q);
    const start =
      found >= 0 ? found : Math.max(0, this.firstBlockAtOrAfter(q) - 1);
    const end = Math.min(this.keyBlocks.length, start + 2);
    for (let i = start; i < end; i++) {
      for (const entry of this.decodeKeyBlock(i)) pool.add(entry.key);
    }
    for (const drop of [1, 2]) {
      const len = q.length - drop;
      if (len < 2) continue;
      for (const key of this.prefix(q.slice(0, len), 40)) pool.add(key);
    }

    const cutoff = Math.max(2, Math.floor(q.length / 3));
    const scored: { key: string; distance: number }[] = [];
    for (const key of pool) {
      const normalized = this.normalizeKey(key);
      if (!normalized || normalized === q) continue;
      const distance = editDistance(q, normalized, cutoff);
      if (distance <= cutoff) scored.push({ key, distance });
    }
    scored.sort(
      (a, b) => a.distance - b.distance || a.key.length - b.key.length,
    );
    return scored.slice(0, limit).map((item) => item.key);
  }

  /** 词条总览，用于确认索引解得对。 */
  describe(): string {
    const last = this.keyBlocks[this.keyBlocks.length - 1];
    return [
      `标题: ${this.header.Title ?? "?"}`,
      `引擎版本: v${this.header.GeneratedByEngineVersion} / 加密: ${this.encryptType}`,
      `编码: ${this.encoding} / 词条数: ${this.entryCount.toLocaleString("en-US")}`,
      `关键词块: ${this.keyBlocks.length} / 记录块: ${this.recordBlocks.length}`,
      `首个关键词块: ${this.keyBlocks[0]?.firstKey} → ${this.keyBlocks[0]?.lastKey}`,
      `末个关键词块: ${last?.firstKey} → ${last?.lastKey}`,
      `初始化耗时: ${this.initMs.toFixed(1)} ms`,
    ].join("\n");
  }

  private read(offset: number, length: number): Buffer {
    const buf = Buffer.alloc(length);
    let read = 0;
    while (read < length) {
      const n = readSync(this.fd, buf, read, length - read, offset + read);
      if (n <= 0) {
        throw new Error(
          `读取越界：@${offset + read} 需要 ${length - read} 字节`,
        );
      }
      read += n;
    }
    return buf;
  }

  private parseKeyInfo(info: Buffer, count: number): void {
    const decode = (buf: Buffer) => buf.toString(this.encoding);
    const term = this.encoding === "utf16le" ? 2 : 1;
    // v2 的 key 长度字段固定 2 字节
    const sizeBytes = 2;
    let off = 0;

    for (let i = 0; i < count; i++) {
      const entryCount = u64(info, off);
      off += 8;

      let firstSize = u16(info, off) + 1;
      off += sizeBytes;
      if (this.encoding === "utf16le") firstSize *= 2;
      const firstKey = decode(info.subarray(off, off + firstSize - term));
      off += firstSize;

      let lastSize = u16(info, off) + 1;
      off += sizeBytes;
      if (this.encoding === "utf16le") lastSize *= 2;
      const lastKey = decode(info.subarray(off, off + lastSize - term));
      off += lastSize;

      const packSize = u64(info, off);
      off += 8;
      const unpackSize = u64(info, off);
      off += 8;

      this.keyBlocks.push({
        index: i,
        firstKey,
        lastKey,
        entryCount,
        packSize,
        unpackSize,
        packOffset: 0,
      });
    }

    let acc = 0;
    for (const kb of this.keyBlocks) {
      kb.packOffset = acc;
      acc += kb.packSize;
    }
  }

  /** 二分定位「可能包含该词」的关键词块。 */
  private findKeyBlock(q: string): number {
    let lo = 0;
    let hi = this.keyBlocks.length - 1;
    let cand = -1;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (this.normalizeKey(this.keyBlocks[mid]!.firstKey) <= q) {
        cand = mid;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    if (cand < 0) return -1;
    if (this.normalizeKey(this.keyBlocks[cand]!.lastKey) < q) return -1;
    return cand;
  }

  /** 第一个「可能含有 >= q 的词」的关键词块。 */
  private firstBlockAtOrAfter(q: string): number {
    let lo = 0;
    let hi = this.keyBlocks.length - 1;
    let ans = this.keyBlocks.length;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      if (this.normalizeKey(this.keyBlocks[mid]!.lastKey) >= q) {
        ans = mid;
        hi = mid - 1;
      } else {
        lo = mid + 1;
      }
    }
    return ans;
  }

  private decodeKeyBlock(idx: number): { key: string; offset: number }[] {
    const cached = this.keyBlockCache.get(idx);
    if (cached) return cached;

    const kb = this.keyBlocks[idx]!;
    const raw = this.read(this.keyBlockStart + kb.packOffset, kb.packSize);
    const compType = raw.readUInt32BE(0);
    let data: Buffer;
    if (compType === COMP_ZLIB) data = inflateSync(raw.subarray(8));
    else if (compType === COMP_NONE) data = raw.subarray(8);
    else throw new Error(`关键词块压缩类型不支持: 0x${compType.toString(16)}`);

    const wide = this.encoding === "utf16le";
    const entries: { key: string; offset: number }[] = [];
    let i = 0;
    while (i < data.length) {
      const offset = u64(data, i);
      i += 8;
      let end = i;
      if (wide) {
        while (
          end + 1 < data.length &&
          !(data[end] === 0 && data[end + 1] === 0)
        ) {
          end += 2;
        }
      } else {
        while (end < data.length && data[end] !== 0) end++;
      }
      entries.push({
        key: data.subarray(i, end).toString(wide ? "utf16le" : "utf8"),
        offset,
      });
      i = end + (wide ? 2 : 1);
    }

    if (this.keyBlockCache.size > 8) this.keyBlockCache.clear();
    this.keyBlockCache.set(idx, entries);
    return entries;
  }

  /** 词条记录在解压流中的结束偏移（下一条词条的开头，或记录块末尾）。 */
  private entryEnd(
    blockIdx: number,
    entries: { key: string; offset: number }[],
    i: number,
  ): number {
    if (i + 1 < entries.length) return entries[i + 1]!.offset;

    const nextBlock = blockIdx + 1;
    if (nextBlock < this.keyBlocks.length) {
      const nextEntries = this.decodeKeyBlock(nextBlock);
      if (nextEntries.length > 0) return nextEntries[0]!.offset;
    }
    const rb = this.findRecordBlock(entries[i]!.offset)!;
    return rb ? rb.unpackOffset + rb.unpackSize : Number.POSITIVE_INFINITY;
  }

  private findRecordBlock(recordOffset: number): RecordBlockInfo | undefined {
    let lo = 0;
    let hi = this.recordBlocks.length - 1;
    let cand: RecordBlockInfo | undefined;
    while (lo <= hi) {
      const mid = (lo + hi) >> 1;
      const rb = this.recordBlocks[mid]!;
      if (rb.unpackOffset <= recordOffset) {
        cand = rb;
        lo = mid + 1;
      } else {
        hi = mid - 1;
      }
    }
    return cand;
  }

  private readRecord(start: number, end: number): string {
    const rb = this.findRecordBlock(start)!;
    if (!rb) throw new Error(`找不到记录块：offset=${start}`);
    const data = this.decodeRecordBlock(rb.index);
    const localStart = start - rb.unpackOffset;
    const localEnd = Math.min(end - rb.unpackOffset, data.length);
    return data
      .subarray(localStart, localEnd)
      .toString(this.encoding === "utf16le" ? "utf16le" : "utf8");
  }

  private decodeRecordBlock(idx: number): Buffer {
    const cached = this.recordBlockCache.get(idx);
    if (cached) return cached;

    const rb = this.recordBlocks[idx]!;
    const raw = this.read(rb.packOffset, rb.packSize);
    const compType = raw.readUInt32BE(0);
    let body = raw.subarray(8);
    if (this.encryptType === 1) body = mdxDecrypt(raw).subarray(8);
    let data: Buffer;
    if (compType === COMP_ZLIB) data = inflateSync(body);
    else if (compType === COMP_NONE) data = body;
    else throw new Error(`记录块压缩类型不支持: 0x${compType.toString(16)}`);

    if (this.recordBlockCache.size > 32) {
      const oldest = this.recordBlockCache.keys().next().value;
      if (oldest !== undefined) this.recordBlockCache.delete(oldest);
    }
    this.recordBlockCache.set(idx, data);
    return data;
  }
}
