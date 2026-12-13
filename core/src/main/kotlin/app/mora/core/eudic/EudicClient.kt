package app.mora.core.eudic

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody

data class EudicCategory(
    val id: String,
    val name: String,
    val language: String = "en",
)

data class EudicWordItem(
    val word: String,
    val phonetic: String? = null,
    val exp: String? = null,
    val addTime: String? = null,
)

/**
 * 欧路词典官方 OpenAPI v1 客户端（https://api.frdic.com/api/open/v1）。
 *
 * NOTE: 使用用户在 my.eudic.net 开放平台签发的官方 Authorization Token，
 * 不触碰私人账号登录逆向协议，稳定且适合开源项目长期维护。
 */
class EudicClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = DEFAULT_BASE_URL,
) {
    suspend fun listCategories(
        token: String,
        language: String = "en",
    ): Result<List<EudicCategory>> = requestJson(
        token = token,
        request = Request.Builder()
            .url(
                "$baseUrl/studylist/category".toHttpUrl().newBuilder()
                    .addQueryParameter("language", language)
                    .build(),
            )
            .get()
            .build(),
    ).mapCatching(::parseCategories)

    suspend fun listWords(
        token: String,
        categoryId: String,
        language: String = "en",
        page: Int = 0,
        pageSize: Int = 100,
    ): Result<List<EudicWordItem>> = requestJson(
        token = token,
        request = Request.Builder()
            .url(
                "$baseUrl/studylist/words/$categoryId".toHttpUrl().newBuilder()
                    .addQueryParameter("language", language)
                    .addQueryParameter("page", page.toString())
                    .addQueryParameter("page_size", pageSize.toString())
                    .build(),
            )
            .get()
            .build(),
    ).mapCatching(::parseWords)

    suspend fun addWords(
        token: String,
        categoryId: String,
        words: List<String>,
        language: String = "en",
    ): Result<Unit> {
        if (words.isEmpty()) return Result.success(Unit)
        val payload = buildJsonObject {
            put("id", categoryId)
            put("language", language)
            put("words", buildJsonArray { words.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }.toString()
        return requestJson(
            token = token,
            request = Request.Builder()
                .url("$baseUrl/studylist/words")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
        ).map { }
    }

    suspend fun removeWords(
        token: String,
        categoryId: String,
        words: List<String>,
        language: String = "en",
    ): Result<Unit> {
        if (words.isEmpty()) return Result.success(Unit)
        val payload = buildJsonObject {
            put("id", categoryId)
            put("language", language)
            put("words", buildJsonArray { words.forEach { add(kotlinx.serialization.json.JsonPrimitive(it)) } })
        }.toString()
        return requestJson(
            token = token,
            request = Request.Builder()
                .url("$baseUrl/studylist/words")
                .delete(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
        ).map { }
    }

    suspend fun getNote(
        token: String,
        word: String,
        language: String = "en",
    ): Result<String?> = requestJson(
        token = token,
        request = Request.Builder()
            .url(
                "$baseUrl/studylist/note".toHttpUrl().newBuilder()
                    .addQueryParameter("language", language)
                    .addQueryParameter("word", word)
                    .build(),
            )
            .get()
            .build(),
    ).mapCatching(::parseNote)

    suspend fun saveNote(
        token: String,
        word: String,
        note: String,
        language: String = "en",
    ): Result<Unit> {
        val payload = buildJsonObject {
            put("language", language)
            put("word", word)
            put("note", note)
        }.toString()
        return requestJson(
            token = token,
            request = Request.Builder()
                .url("$baseUrl/studylist/note")
                .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                .build(),
        ).map { }
    }

    private suspend fun requestJson(token: String, request: Request): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val cleanToken = token.trim()
            require(cleanToken.isNotEmpty()) { "未配置欧路 OpenAPI Token" }
            val authed = request.newBuilder()
                .header("Authorization", cleanToken)
                .header("Accept", "application/json")
                .build()
            httpClient.newCall(authed).execute().use { response ->
                val body = response.body.string()
                if (!response.isSuccessful) {
                    val detail = extractErrorMessage(body) ?: "HTTP ${response.code}"
                    throw IllegalStateException("欧路接口失败：$detail")
                }
                body
            }
        }
    }

    companion object {
        const val DEFAULT_BASE_URL = "https://api.frdic.com/api/open/v1"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
        private val json = Json { ignoreUnknownKeys = true }

        fun parseCategories(raw: String): List<EudicCategory> {
            val root = json.parseToJsonElement(raw).jsonObject
            val data = root["data"] as? JsonArray ?: return emptyList()
            return data.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val id = obj["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val name = obj["name"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val lang = obj["language"]?.jsonPrimitive?.contentOrNull ?: "en"
                EudicCategory(id = id, name = name, language = lang)
            }
        }

        fun parseWords(raw: String): List<EudicWordItem> {
            val root = json.parseToJsonElement(raw).jsonObject
            val data = root["data"] as? JsonArray ?: return emptyList()
            return data.mapNotNull { el ->
                val obj = el as? JsonObject ?: return@mapNotNull null
                val word = obj["word"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                EudicWordItem(
                    word = word,
                    phonetic = obj["phon"]?.jsonPrimitive?.contentOrNull,
                    exp = obj["exp"]?.jsonPrimitive?.contentOrNull,
                    addTime = obj["add_time"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }

        fun parseNote(raw: String): String? {
            if (raw.isBlank()) return null
            val root = json.parseToJsonElement(raw).jsonObject
            val data = root["data"] as? JsonObject ?: return null
            return data["note"]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
        }

        private fun extractErrorMessage(raw: String): String? = runCatching {
            val obj = json.parseToJsonElement(raw).jsonObject
            obj["message"]?.jsonPrimitive?.contentOrNull
                ?: obj["error"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()
    }
}
