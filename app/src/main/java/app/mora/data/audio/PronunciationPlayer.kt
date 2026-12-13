package app.mora.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.util.Log
import app.mora.core.search.WordNormalizer
import app.mora.data.store.PronAccent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.Locale

/**
 * 三级发音引擎：
 *   1. 本地磁盘缓存（`cacheDir/pron/{us|uk}/{norm}.mp3`），播过一次永久 0ms 离线；
 *   2. 成熟在线词典真人口音源（有道 dictvoice，type=2 美音 / type=1 英音），拉取后立即落盘；
 *   3. 断网或未收录时无缝降级到系统离线 TTS。
 */
class PronunciationPlayer(
    private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cacheRoot = File(context.cacheDir, "pron")

    private var playJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingTts: Pair<String, PronAccent>? = null

    private val _playingAccent = MutableStateFlow<PronAccent?>(null)
    val playingAccent: StateFlow<PronAccent?> = _playingAccent.asStateFlow()

    fun speak(word: String, accent: PronAccent) {
        val clean = word.trim()
        if (clean.isEmpty()) return

        playJob?.cancel()
        stopMediaPlayer()
        _playingAccent.value = accent

        playJob = scope.launch {
            val audioFile = resolveAudioFile(clean, accent)
            if (audioFile != null && playLocalFile(audioFile, accent)) {
                return@launch
            }
            speakWithTts(clean, accent)
        }
    }

    fun stop() {
        playJob?.cancel()
        stopMediaPlayer()
        runCatching { tts?.stop() }
        _playingAccent.value = null
    }

    private suspend fun resolveAudioFile(word: String, accent: PronAccent): File? = withContext(Dispatchers.IO) {
        val norm = WordNormalizer.normalizeKey(word).ifEmpty { return@withContext null }
        val accentDir = File(cacheRoot, accent.code).apply { mkdirs() }
        val cached = File(accentDir, "$norm.mp3")
        if (cached.isFile && cached.length() > MIN_AUDIO_BYTES) {
            cached.setLastModified(System.currentTimeMillis())
            return@withContext cached
        }

        // 在线拉取主流词典发音并落盘缓存
        val type = if (accent == PronAccent.US) 2 else 1
        val encoded = URLEncoder.encode(word, "UTF-8")
        val url = "https://dict.youdao.com/dictvoice?audio=$encoded&type=$type"
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "Mozilla/5.0 (Linux; Android 15)")
            .get()
            .build()

        runCatching {
            httpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val contentType = resp.header("Content-Type").orEmpty().lowercase()
                val bytes = resp.body.bytes()
                if (bytes.size <= MIN_AUDIO_BYTES) return@runCatching null
                if (contentType.contains("text/html")) return@runCatching null

                val tmp = File(accentDir, "$norm.mp3.tmp")
                tmp.writeBytes(bytes)
                if (cached.exists()) cached.delete()
                tmp.renameTo(cached)
                trimCacheIfNeeded()
                cached
            }
        }.onFailure {
            Log.d(TAG, "Online audio unavailable for '$word', falling back to TTS")
        }.getOrNull()
    }

    private fun playLocalFile(file: File, accent: PronAccent): Boolean = runCatching {
        stopMediaPlayer()
        val player = MediaPlayer().apply {
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            setDataSource(file.absolutePath)
            setOnCompletionListener {
                if (_playingAccent.value == accent) _playingAccent.value = null
                stopMediaPlayer()
            }
            setOnErrorListener { _, _, _ ->
                if (_playingAccent.value == accent) _playingAccent.value = null
                stopMediaPlayer()
                true
            }
            prepare()
            start()
        }
        mediaPlayer = player
        true
    }.getOrElse {
        stopMediaPlayer()
        false
    }

    private fun stopMediaPlayer() {
        val current = mediaPlayer ?: return
        mediaPlayer = null
        runCatching {
            if (current.isPlaying) current.stop()
            current.release()
        }
    }

    private fun speakWithTts(word: String, accent: PronAccent) {
        val engine = tts
        if (engine == null) {
            pendingTts = word to accent
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                val pending = pendingTts
                pendingTts = null
                if (ttsReady && pending != null) {
                    runTtsSpeak(pending.first, pending.second)
                } else {
                    _playingAccent.value = null
                }
            }
            return
        }
        if (ttsReady) {
            runTtsSpeak(word, accent)
        } else {
            pendingTts = word to accent
        }
    }

    private fun runTtsSpeak(word: String, accent: PronAccent) {
        val engine = tts ?: return
        engine.language = if (accent == PronAccent.US) Locale.US else Locale.UK
        engine.setSpeechRate(0.95f)
        engine.speak(word, TextToSpeech.QUEUE_FLUSH, null, "mora-${System.currentTimeMillis()}")
        scope.launch {
            kotlinx.coroutines.delay(900L)
            if (_playingAccent.value == accent) _playingAccent.value = null
        }
    }

    private fun trimCacheIfNeeded() {
        val files = cacheRoot.walkTopDown().filter { it.isFile && it.name.endsWith(".mp3") }.toList()
        var totalBytes = files.sumOf { it.length() }
        if (totalBytes <= MAX_CACHE_BYTES) return
        for (file in files.sortedBy { it.lastModified() }) {
            if (totalBytes <= MAX_CACHE_BYTES * 3 / 4) break
            totalBytes -= file.length()
            file.delete()
        }
    }

    private companion object {
        const val TAG = "PronunciationPlayer"
        const val MIN_AUDIO_BYTES = 512
        const val MAX_CACHE_BYTES = 40L * 1024L * 1024L
    }
}
