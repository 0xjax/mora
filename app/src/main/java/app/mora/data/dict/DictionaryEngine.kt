package app.mora.data.dict

import android.content.Context
import android.util.Log
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.mora.BuildConfig
import app.mora.core.model.DictEntry
import app.mora.core.model.DictEntryCodec
import app.mora.core.model.DictMeta
import app.mora.core.model.DictSuggestion
import app.mora.core.model.LookupResult
import app.mora.core.search.WordNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.util.zip.Inflater

/**
 * 亚毫秒级离线词典检索与块解压引擎。
 *
 * 读取由 `scripts/dict/build-tld.ts` 生成的块压缩结构化 SQLite：
 *   1. 若存在用户导入或 `build.ps1 push-dict` 推入的全量库（`tld-full.db`），零拷贝直连；
 *   2. 否则自动将 APK 内置高频核心库（`assets/tld-core.db`）按版本解压一份到本地文件后直连；
 *   3. 查词路径：norm 索引定位 → LRU 解压 16KB 块 → 切片并零反射解码 → 纯 Compose 首帧绘制。
 */
class DictionaryEngine(private val context: Context) {

    private val driver = BundledSQLiteDriver()
    private val dbLock = Any()

    @Volatile
    private var connection: SQLiteConnection? = null

    @Volatile
    private var activeFile: File? = null

    private val blockCache = object : LinkedHashMap<Int, ByteArray>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ByteArray>): Boolean =
            size > MAX_CACHED_BLOCKS
    }

    private val _meta = MutableStateFlow<DictMeta?>(null)
    val meta: StateFlow<DictMeta?> = _meta.asStateFlow()

    private val _isFullEdition = MutableStateFlow(false)
    val isFullEdition: StateFlow<Boolean> = _isFullEdition.asStateFlow()

    suspend fun warmUp(): DictMeta? = withContext(Dispatchers.IO) {
        ensureOpen()
        _meta.value
    }

    suspend fun lookup(rawQuery: String): LookupResult = withContext(Dispatchers.IO) {
        val t0 = System.nanoTime()
        val query = rawQuery.trim()
        if (query.isEmpty()) return@withContext LookupResult(query = "", entries = emptyList())

        val conn = ensureOpen() ?: return@withContext LookupResult(query = query, entries = emptyList())
        val norm = WordNormalizer.normalizeKey(query)
        if (norm.isEmpty()) return@withContext LookupResult(query = query, entries = emptyList())

        synchronized(dbLock) {
            val direct = queryByNorm(conn, norm, query)
            if (direct.isNotEmpty()) {
                return@withContext LookupResult(
                    query = query,
                    entries = direct,
                    elapsedMicros = (System.nanoTime() - t0) / 1_000L,
                )
            }

            // 未直接命中时走英语词形还原候选（如 went -> go, running -> run）
            for (candidate in WordNormalizer.lemmaCandidates(query)) {
                val candNorm = WordNormalizer.normalizeKey(candidate)
                if (candNorm.isEmpty()) continue
                val lemmaHits = queryByNorm(conn, candNorm, candidate)
                if (lemmaHits.isNotEmpty()) {
                    return@withContext LookupResult(
                        query = query,
                        entries = lemmaHits,
                        resolvedViaLemma = candidate,
                        elapsedMicros = (System.nanoTime() - t0) / 1_000L,
                    )
                }
            }

            // 仍未命中则给拼写建议
            val fuzzy = queryFuzzy(conn, norm, limit = 6)
            return@withContext LookupResult(
                query = query,
                entries = emptyList(),
                suggestions = fuzzy,
                elapsedMicros = (System.nanoTime() - t0) / 1_000L,
            )
        }
    }

    /**
     * 前缀即时联想：走 `idx_keys_norm` 范围扫描并按词频 rank 排序，直接带出 brief 简明释义，
     * 无需解压任何正文块，耗时 < 1ms。
     */
    suspend fun suggestPrefix(rawPrefix: String, limit: Int = 14): List<DictSuggestion> = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(rawPrefix)
        if (norm.isEmpty()) return@withContext emptyList()
        val conn = ensureOpen() ?: return@withContext emptyList()
        val upper = nextPrefixBound(norm) ?: return@withContext emptyList()

        synchronized(dbLock) {
            val sql = """
                SELECT key, brief, rank FROM keys
                WHERE norm >= ? AND norm < ?
                ORDER BY (CASE WHEN norm = ? THEN 0 ELSE 1 END), rank ASC, LENGTH(key) ASC
                LIMIT ?
            """.trimIndent()
            val out = ArrayList<DictSuggestion>(limit)
            val seen = HashSet<String>(limit * 2)
            conn.prepare(sql).use { stmt ->
                stmt.bindText(1, norm)
                stmt.bindText(2, upper)
                stmt.bindText(3, norm)
                stmt.bindLong(4, (limit * 2).toLong())
                while (stmt.step() && out.size < limit) {
                    val word = stmt.getText(0)
                    if (seen.add(word.lowercase())) {
                        out.add(DictSuggestion(word = word, brief = stmt.getText(1), rank = stmt.getInt(2)))
                    }
                }
            }
            out
        }
    }

    /** 随机抽一个常见高频词，用于空态探索。 */
    suspend fun randomWord(): String? = withContext(Dispatchers.IO) {
        val conn = ensureOpen() ?: return@withContext null
        synchronized(dbLock) {
            val sql = "SELECT key FROM keys WHERE rank <= 12000 ORDER BY RANDOM() LIMIT 1"
            conn.prepare(sql).use { stmt ->
                if (stmt.step()) stmt.getText(0) else null
            }
        }
    }

    /** 从用户选定的外部文件导入全量 `tld-full.db` 并热切换。 */
    suspend fun importFullDatabase(inputStream: InputStream): Result<DictMeta> = withContext(Dispatchers.IO) {
        runCatching {
            val dir = internalDictDir().apply { mkdirs() }
            val tempFile = File(dir, "tld-full.db.tmp")
            tempFile.outputStream().use { out ->
                inputStream.copyTo(out, bufferSize = 64 * 1024)
            }

            // 校验是否为合法 Mora 结构化词库
            val validatedMeta = validateDatabaseFile(tempFile)
            val target = internalFullFile()
            synchronized(dbLock) {
                closeLocked()
                if (target.exists()) target.delete()
                check(tempFile.renameTo(target)) { "无法替换词库文件" }
                openFileLocked(target, isFull = true)
            }
            validatedMeta
        }
    }

    /** 删除导入的全量库并立即回退到内置核心库。 */
    suspend fun removeFullDatabase(): Result<DictMeta?> = withContext(Dispatchers.IO) {
        runCatching {
            synchronized(dbLock) {
                closeLocked()
                internalFullFile().delete()
                externalFullFile()?.delete()
            }
            ensureOpen()
            _meta.value
        }
    }

    private fun ensureOpen(): SQLiteConnection? {
        connection?.let { return it }
        synchronized(dbLock) {
            connection?.let { return it }
            // 优先使用外部推入或应用内导入的完整词库
            val candidates = listOfNotNull(
                internalFullFile().takeIf { it.isFile && it.length() > 4096 },
                externalFullFile()?.takeIf { it.isFile && it.length() > 4096 },
            )
            for (full in candidates) {
                runCatching {
                    openFileLocked(full, isFull = true)
                    return connection
                }.onFailure { err ->
                    Log.w(TAG, "无法打开全量词库 ${full.absolutePath}，回退核心库", err)
                }
            }

            val core = extractCoreAssetIfNeeded() ?: return null
            openFileLocked(core, isFull = false)
            return connection
        }
    }

    private fun openFileLocked(file: File, isFull: Boolean) {
        closeLocked()
        val conn = driver.open(file.absolutePath)
        conn.execSQL("PRAGMA query_only = ON;")
        conn.execSQL("PRAGMA cache_size = -8000;")
        conn.execSQL("PRAGMA mmap_size = 67108864;")
        connection = conn
        activeFile = file
        _isFullEdition.value = isFull
        _meta.value = readMetaLocked(conn, file.length())
    }

    private fun closeLocked() {
        runCatching { connection?.close() }
        connection = null
        activeFile = null
        blockCache.clear()
    }

    private fun extractCoreAssetIfNeeded(): File? {
        val assetExists = runCatching {
            context.assets.open(CORE_ASSET_NAME).use { true }
        }.getOrDefault(false)
        if (!assetExists) return null

        val dir = internalDictDir().apply { mkdirs() }
        val target = File(dir, CORE_ASSET_NAME)
        val stampFile = File(dir, "tld-core.stamp")
        val assetLength = runCatching {
            context.assets.openFd(CORE_ASSET_NAME).use { it.length }
        }.getOrElse { -1L }
        val expectedStamp = "${BuildConfig.VERSION_CODE}:$assetLength"

        if (target.isFile && stampFile.isFile && stampFile.readText().trim() == expectedStamp) {
            return target
        }

        val tmp = File(dir, "$CORE_ASSET_NAME.tmp")
        context.assets.open(CORE_ASSET_NAME).use { input ->
            tmp.outputStream().use { out -> input.copyTo(out, bufferSize = 64 * 1024) }
        }
        if (target.exists()) target.delete()
        check(tmp.renameTo(target)) { "内置核心词库释放失败" }
        stampFile.writeText(expectedStamp)
        return target
    }

    private fun validateDatabaseFile(file: File): DictMeta {
        val conn = driver.open(file.absolutePath)
        return try {
            val meta = readMetaLocked(conn, file.length())
            // 抽查 blocks / keys 两张核心表可正常查询
            conn.prepare("SELECT COUNT(*) FROM blocks LIMIT 1").use { it.step() }
            conn.prepare("SELECT key FROM keys LIMIT 1").use { it.step() }
            require(meta.entryCount > 0) { "词库为空或格式不匹配" }
            meta
        } finally {
            conn.close()
        }
    }

    private fun readMetaLocked(conn: SQLiteConnection, fileSize: Long): DictMeta {
        val map = HashMap<String, String>()
        conn.prepare("SELECT key, value FROM meta").use { stmt ->
            while (stmt.step()) {
                map[stmt.getText(0)] = stmt.getText(1)
            }
        }
        return DictMeta(
            title = map["title"] ?: "The Little Dict",
            edition = map["edition"] ?: "core",
            entryCount = map["entryCount"]?.toIntOrNull() ?: 0,
            blockCount = map["blockCount"]?.toIntOrNull() ?: 0,
            builtAt = map["builtAt"].orEmpty(),
            fileSizeBytes = fileSize,
        )
    }

    private fun queryByNorm(conn: SQLiteConnection, norm: String, rawQuery: String): List<DictEntry> {
        data class Row(val key: String, val block: Int, val start: Int, val end: Int)
        val rows = ArrayList<Row>()
        // NOTE: 标准双引号仅作用于 SQL 保留字 end。
        conn.prepare("""SELECT key, block, start, "end" FROM keys WHERE norm = ? ORDER BY rank ASC LIMIT 8""").use { stmt ->
            stmt.bindText(1, norm)
            while (stmt.step()) {
                rows.add(
                    Row(
                        key = stmt.getText(0),
                        block = stmt.getInt(1),
                        start = stmt.getInt(2),
                        end = stmt.getInt(3),
                    ),
                )
            }
        }
        if (rows.isEmpty()) return emptyList()

        // 存在同 norm 多词条（如 ice cream 与 icecream）时，字面精确匹配优先
        val exactRows = rows.filter { it.key.equals(rawQuery, ignoreCase = true) }
        val chosen = if (exactRows.isNotEmpty()) exactRows else rows

        val entries = ArrayList<DictEntry>(chosen.size)
        val seenWords = HashSet<String>()
        for (row in chosen) {
            val blockBytes = loadBlockLocked(conn, row.block) ?: continue
            if (row.start < 0 || row.end > blockBytes.size || row.start >= row.end) continue
            val json = String(blockBytes, row.start, row.end - row.start, Charsets.UTF_8)
            val entry = DictEntryCodec.decode(json) ?: continue
            if (seenWords.add("${entry.word}|${entry.ipa.orEmpty()}|${entry.definitions.size}")) {
                entries.add(entry)
            }
        }
        return entries
    }

    private fun queryFuzzy(conn: SQLiteConnection, norm: String, limit: Int): List<DictSuggestion> {
        if (norm.length < 3) return emptyList()
        val prefix = norm.take(if (norm.length >= 5) 3 else 2)
        val upper = nextPrefixBound(prefix) ?: return emptyList()
        val maxDist = if (norm.length <= 5) 1 else 2

        val scored = ArrayList<Triple<Int, Int, DictSuggestion>>()
        val sql = """
            SELECT key, norm, brief, rank FROM keys
            WHERE norm >= ? AND norm < ?
            ORDER BY rank ASC
            LIMIT 400
        """.trimIndent()
        conn.prepare(sql).use { stmt ->
            stmt.bindText(1, prefix)
            stmt.bindText(2, upper)
            while (stmt.step()) {
                val candNorm = stmt.getText(1)
                val dist = WordNormalizer.editDistance(norm, candNorm, maxDist)
                if (dist in 1..maxDist) {
                    val rank = stmt.getInt(3)
                    scored.add(
                        Triple(
                            dist,
                            rank,
                            DictSuggestion(word = stmt.getText(0), brief = stmt.getText(2), rank = rank),
                        ),
                    )
                }
            }
        }
        return scored
            .sortedWith(compareBy<Triple<Int, Int, DictSuggestion>> { it.first }.thenBy { it.second })
            .distinctBy { it.third.word.lowercase() }
            .take(limit)
            .map { it.third }
    }

    private fun loadBlockLocked(conn: SQLiteConnection, blockId: Int): ByteArray? {
        blockCache[blockId]?.let { return it }
        val compressed = conn.prepare("SELECT data FROM blocks WHERE id = ?").use { stmt ->
            stmt.bindLong(1, blockId.toLong())
            if (stmt.step()) stmt.getBlob(0) else null
        } ?: return null
        val inflated = inflateZlib(compressed)
        blockCache[blockId] = inflated
        return inflated
    }

    private fun inflateZlib(data: ByteArray): ByteArray {
        val inflater = Inflater()
        return try {
            inflater.setInput(data)
            val out = ByteArrayOutputStream(data.size * 3)
            val buf = ByteArray(8192)
            while (!inflater.finished()) {
                val count = inflater.inflate(buf)
                if (count == 0) {
                    if (inflater.needsInput() || inflater.needsDictionary()) break
                } else {
                    out.write(buf, 0, count)
                }
            }
            out.toByteArray()
        } finally {
            inflater.end()
        }
    }

    private fun nextPrefixBound(prefix: String): String? {
        if (prefix.isEmpty()) return null
        val chars = prefix.toCharArray()
        for (i in chars.lastIndex downTo 0) {
            if (chars[i] < Char.MAX_VALUE) {
                chars[i] = chars[i] + 1
                return String(chars, 0, i + 1)
            }
        }
        return null
    }

    private fun internalDictDir(): File = File(context.filesDir, "dict")
    private fun internalFullFile(): File = File(internalDictDir(), FULL_DB_NAME)
    private fun externalFullFile(): File? = context.getExternalFilesDir("dict")?.let { File(it, FULL_DB_NAME) }

    private companion object {
        const val TAG = "DictionaryEngine"
        const val CORE_ASSET_NAME = "tld-core.db"
        const val FULL_DB_NAME = "tld-full.db"
        const val MAX_CACHED_BLOCKS = 48
    }
}
