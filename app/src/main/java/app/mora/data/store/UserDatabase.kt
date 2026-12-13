package app.mora.data.store

import android.content.Context
import androidx.core.content.edit
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import app.mora.core.search.WordNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class HistoryItem(
    val word: String,
    val norm: String,
    val brief: String,
    val count: Int,
    val updatedAt: Long,
)

data class SavedWord(
    val word: String,
    val norm: String,
    val brief: String,
    val note: String,
    val eudicSynced: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
)

data class SavedWordUpsert(
    val word: String,
    val brief: String,
    val note: String? = null,
)

/**
 * 本地用户数据库（查词历史、收藏生词本、个人笔记）。
 *
 * 使用 BundledSQLiteDriver，与词典库共用同一套 SQLite 3 运行时，离线即时响应。
 */
class UserDatabase(context: Context) {

    private val dbFile = File(context.filesDir, "mora-user.db")
    private val fastCache = context.getSharedPreferences(FAST_CACHE_PREFS, Context.MODE_PRIVATE)
    private val driver = BundledSQLiteDriver()
    private val lock = Any()
    private var connection: SQLiteConnection? = null

    @Volatile
    private var warmedUp = false

    private val initialSnapshot = readHistorySnapshot()

    private val _history = MutableStateFlow<List<HistoryItem>>(initialSnapshot.orEmpty())
    val history: StateFlow<List<HistoryItem>> = _history.asStateFlow()

    /** 标识历史数据是否已就绪（有首帧快照或数据库已读完），避免冷启首帧误闪空态。 */
    private val _historyLoaded = MutableStateFlow(initialSnapshot != null)
    val historyLoaded: StateFlow<Boolean> = _historyLoaded.asStateFlow()

    private val _savedWords = MutableStateFlow<List<SavedWord>>(emptyList())
    val savedWords: StateFlow<List<SavedWord>> = _savedWords.asStateFlow()

    /** 幂等预热：已打开并加载过时直接返回，避免悬浮窗连查反复全表扫描。 */
    suspend fun warmUpIfNeeded() {
        if (warmedUp) return
        warmUp()
    }

    suspend fun warmUp() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            refreshLocked(conn)
            warmedUp = true
            _historyLoaded.value = true
        }
    }

    suspend fun recordLookup(word: String, brief: String) = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(word)
        if (norm.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare(
                """
                INSERT INTO lookup_history (norm, word, brief, count, updated_at)
                VALUES (?, ?, ?, 1, ?)
                ON CONFLICT(norm) DO UPDATE SET
                    word = excluded.word,
                    brief = CASE WHEN excluded.brief != '' THEN excluded.brief ELSE lookup_history.brief END,
                    count = lookup_history.count + 1,
                    updated_at = excluded.updated_at
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindText(1, norm)
                stmt.bindText(2, word)
                stmt.bindText(3, brief)
                stmt.bindLong(4, now)
                stmt.step()
            }
            // 保留最近 300 条查词历史
            conn.execSQL(
                """
                DELETE FROM lookup_history WHERE norm NOT IN (
                    SELECT norm FROM lookup_history ORDER BY updated_at DESC LIMIT 300
                )
                """.trimIndent(),
            )
            refreshHistoryLocked(conn)
        }
    }

    suspend fun removeHistory(norm: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare("DELETE FROM lookup_history WHERE norm = ?").use { stmt ->
                stmt.bindText(1, norm)
                stmt.step()
            }
            refreshHistoryLocked(conn)
        }
    }

    suspend fun clearHistory() = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.execSQL("DELETE FROM lookup_history")
            refreshHistoryLocked(conn)
        }
    }

    fun isSaved(word: String): Boolean {
        val norm = WordNormalizer.normalizeKey(word)
        return _savedWords.value.any { it.norm == norm }
    }

    fun findSaved(word: String): SavedWord? {
        val norm = WordNormalizer.normalizeKey(word)
        return _savedWords.value.firstOrNull { it.norm == norm }
    }

    suspend fun toggleSaved(word: String, brief: String): Boolean = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(word)
        if (norm.isEmpty()) return@withContext false
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val conn = ensureOpenLocked()
            val exists = conn.prepare("SELECT 1 FROM saved_words WHERE norm = ?").use { stmt ->
                stmt.bindText(1, norm)
                stmt.step()
            }
            if (exists) {
                conn.prepare("DELETE FROM saved_words WHERE norm = ?").use { stmt ->
                    stmt.bindText(1, norm)
                    stmt.step()
                }
            } else {
                conn.prepare(
                    """
                    INSERT INTO saved_words (norm, word, brief, note, eudic_synced, created_at, updated_at)
                    VALUES (?, ?, ?, '', 0, ?, ?)
                    """.trimIndent(),
                ).use { stmt ->
                    stmt.bindText(1, norm)
                    stmt.bindText(2, word)
                    stmt.bindText(3, brief)
                    stmt.bindLong(4, now)
                    stmt.bindLong(5, now)
                    stmt.step()
                }
            }
            refreshSavedLocked(conn)
            !exists
        }
    }

    suspend fun upsertSaved(
        word: String,
        brief: String,
        note: String? = null,
        eudicSynced: Boolean = false,
    ) = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(word)
        if (norm.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val conn = ensureOpenLocked()
            val existingNote = conn.prepare("SELECT note FROM saved_words WHERE norm = ?").use { stmt ->
                stmt.bindText(1, norm)
                if (stmt.step()) stmt.getText(0) else null
            }
            val finalNote = note ?: existingNote.orEmpty()
            conn.prepare(
                """
                INSERT INTO saved_words (norm, word, brief, note, eudic_synced, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT(norm) DO UPDATE SET
                    word = excluded.word,
                    brief = CASE WHEN excluded.brief != '' THEN excluded.brief ELSE saved_words.brief END,
                    note = excluded.note,
                    eudic_synced = excluded.eudic_synced,
                    updated_at = excluded.updated_at
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindText(1, norm)
                stmt.bindText(2, word)
                stmt.bindText(3, brief)
                stmt.bindText(4, finalNote)
                stmt.bindInt(5, if (eudicSynced) 1 else 0)
                stmt.bindLong(6, now)
                stmt.bindLong(7, now)
                stmt.step()
            }
            refreshSavedLocked(conn)
        }
    }

    suspend fun markEudicSynced(word: String, synced: Boolean) = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(word)
        if (norm.isEmpty()) return@withContext
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare("UPDATE saved_words SET eudic_synced = ? WHERE norm = ?").use { stmt ->
                stmt.bindInt(1, if (synced) 1 else 0)
                stmt.bindText(2, norm)
                stmt.step()
            }
            refreshSavedLocked(conn)
        }
    }

    suspend fun removeSaved(norm: String) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare("DELETE FROM saved_words WHERE norm = ?").use { stmt ->
                stmt.bindText(1, norm)
                stmt.step()
            }
            refreshSavedLocked(conn)
        }
    }

    /** 单事务批量合并生词（供欧路分页同步使用，避免逐条写库引发百次整页重组）。 */
    suspend fun upsertSavedBatch(
        items: List<SavedWordUpsert>,
        eudicSynced: Boolean = true,
    ) = withContext(Dispatchers.IO) {
        if (items.isEmpty()) return@withContext
        val now = System.currentTimeMillis()
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.execSQL("BEGIN IMMEDIATE")
            try {
                for (item in items) {
                    val norm = WordNormalizer.normalizeKey(item.word)
                    if (norm.isEmpty()) continue
                    val existingNote = conn.prepare("SELECT note FROM saved_words WHERE norm = ?").use { stmt ->
                        stmt.bindText(1, norm)
                        if (stmt.step()) stmt.getText(0) else null
                    }
                    val finalNote = item.note ?: existingNote.orEmpty()
                    conn.prepare(
                        """
                        INSERT INTO saved_words (norm, word, brief, note, eudic_synced, created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?)
                        ON CONFLICT(norm) DO UPDATE SET
                            word = excluded.word,
                            brief = CASE WHEN excluded.brief != '' THEN excluded.brief ELSE saved_words.brief END,
                            note = excluded.note,
                            eudic_synced = excluded.eudic_synced,
                            updated_at = excluded.updated_at
                        """.trimIndent(),
                    ).use { stmt ->
                        stmt.bindText(1, norm)
                        stmt.bindText(2, item.word)
                        stmt.bindText(3, item.brief)
                        stmt.bindText(4, finalNote)
                        stmt.bindInt(5, if (eudicSynced) 1 else 0)
                        stmt.bindLong(6, now)
                        stmt.bindLong(7, now)
                        stmt.step()
                    }
                }
                conn.execSQL("COMMIT")
            } catch (err: Throwable) {
                runCatching { conn.execSQL("ROLLBACK") }
                throw err
            }
            refreshSavedLocked(conn)
        }
    }

    /** 单事务批量标记欧路同步状态。 */
    suspend fun markEudicSyncedBatch(words: List<String>, synced: Boolean) = withContext(Dispatchers.IO) {
        if (words.isEmpty()) return@withContext
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.execSQL("BEGIN IMMEDIATE")
            try {
                for (word in words) {
                    val norm = WordNormalizer.normalizeKey(word)
                    if (norm.isEmpty()) continue
                    conn.prepare("UPDATE saved_words SET eudic_synced = ? WHERE norm = ?").use { stmt ->
                        stmt.bindInt(1, if (synced) 1 else 0)
                        stmt.bindText(2, norm)
                        stmt.step()
                    }
                }
                conn.execSQL("COMMIT")
            } catch (err: Throwable) {
                runCatching { conn.execSQL("ROLLBACK") }
                throw err
            }
            refreshSavedLocked(conn)
        }
    }

    /** 无损恢复已删生词（支撑 Snackbar 撤销）。 */
    suspend fun restoreSaved(item: SavedWord) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare(
                """
                INSERT OR REPLACE INTO saved_words (norm, word, brief, note, eudic_synced, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindText(1, item.norm)
                stmt.bindText(2, item.word)
                stmt.bindText(3, item.brief)
                stmt.bindText(4, item.note)
                stmt.bindInt(5, if (item.eudicSynced) 1 else 0)
                stmt.bindLong(6, item.createdAt)
                stmt.bindLong(7, item.updatedAt)
                stmt.step()
            }
            refreshSavedLocked(conn)
        }
    }

    /** 无损恢复已删查词历史（支撑 Snackbar 撤销）。 */
    suspend fun restoreHistory(item: HistoryItem) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            val conn = ensureOpenLocked()
            conn.prepare(
                """
                INSERT OR REPLACE INTO lookup_history (norm, word, brief, count, updated_at)
                VALUES (?, ?, ?, ?, ?)
                """.trimIndent(),
            ).use { stmt ->
                stmt.bindText(1, item.norm)
                stmt.bindText(2, item.word)
                stmt.bindText(3, item.brief)
                stmt.bindInt(4, item.count)
                stmt.bindLong(5, item.updatedAt)
                stmt.step()
            }
            refreshHistoryLocked(conn)
        }
    }

    private fun ensureOpenLocked(): SQLiteConnection {
        connection?.let { return it }
        val conn = driver.open(dbFile.absolutePath)
        conn.execSQL("PRAGMA journal_mode = WAL;")
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS lookup_history (
                norm TEXT PRIMARY KEY,
                word TEXT NOT NULL,
                brief TEXT NOT NULL,
                count INTEGER NOT NULL DEFAULT 1,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
        )
        conn.execSQL(
            """
            CREATE TABLE IF NOT EXISTS saved_words (
                norm TEXT PRIMARY KEY,
                word TEXT NOT NULL,
                brief TEXT NOT NULL,
                note TEXT NOT NULL DEFAULT '',
                eudic_synced INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            );
            """.trimIndent(),
        )
        connection = conn
        return conn
    }

    private fun refreshLocked(conn: SQLiteConnection) {
        refreshHistoryLocked(conn)
        refreshSavedLocked(conn)
    }

    private fun refreshHistoryLocked(conn: SQLiteConnection) {
        val list = ArrayList<HistoryItem>()
        conn.prepare("SELECT word, norm, brief, count, updated_at FROM lookup_history ORDER BY updated_at DESC LIMIT 200")
            .use { stmt ->
                while (stmt.step()) {
                    list.add(
                        HistoryItem(
                            word = stmt.getText(0),
                            norm = stmt.getText(1),
                            brief = stmt.getText(2),
                            count = stmt.getInt(3),
                            updatedAt = stmt.getLong(4),
                        ),
                    )
                }
            }
        _history.value = list
        _historyLoaded.value = true
        writeHistorySnapshot(list)
    }

    private fun refreshSavedLocked(conn: SQLiteConnection) {
        val list = ArrayList<SavedWord>()
        conn.prepare(
            "SELECT word, norm, brief, note, eudic_synced, created_at, updated_at FROM saved_words ORDER BY updated_at DESC",
        ).use { stmt ->
            while (stmt.step()) {
                list.add(
                    SavedWord(
                        word = stmt.getText(0),
                        norm = stmt.getText(1),
                        brief = stmt.getText(2),
                        note = stmt.getText(3),
                        eudicSynced = stmt.getInt(4) == 1,
                        createdAt = stmt.getLong(5),
                        updatedAt = stmt.getLong(6),
                    ),
                )
            }
        }
        _savedWords.value = list
    }

    private fun readHistorySnapshot(): List<HistoryItem>? {
        val raw = fastCache.getString(KEY_RECENT_HISTORY, null) ?: return null
        return runCatching {
            val arr = JSONArray(raw)
            val list = ArrayList<HistoryItem>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    HistoryItem(
                        word = obj.getString("w"),
                        norm = obj.getString("n"),
                        brief = obj.optString("b", ""),
                        count = obj.optInt("c", 1),
                        updatedAt = obj.optLong("t", 0L),
                    ),
                )
            }
            list
        }.getOrNull()
    }

    private fun writeHistorySnapshot(list: List<HistoryItem>) {
        val arr = JSONArray()
        list.take(SNAPSHOT_HISTORY_LIMIT).forEach { item ->
            arr.put(
                JSONObject().apply {
                    put("w", item.word)
                    put("n", item.norm)
                    put("b", item.brief)
                    put("c", item.count)
                    put("t", item.updatedAt)
                },
            )
        }
        fastCache.edit { putString(KEY_RECENT_HISTORY, arr.toString()) }
    }

    private companion object {
        const val FAST_CACHE_PREFS = "mora:fast_cache"
        const val KEY_RECENT_HISTORY = "recent_history_v1"
        const val SNAPSHOT_HISTORY_LIMIT = 15
    }
}
