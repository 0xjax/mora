package app.mora.data.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import app.mora.core.search.WordNormalizer
import app.mora.data.store.PronAccent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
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
import java.util.concurrent.atomic.AtomicLong

/** 当前发音状态：精确区分词头、例句、口音、在线拉取中与慢速朗读，避免多词条或例句串亮。 */
data class PronunciationState(
    val word: String,
    val accent: PronAccent,
    val loading: Boolean = false,
    val slow: Boolean = false,
    val isSentence: Boolean = false,
)

/**
 * 三级发音引擎：
 *   1. 本地磁盘缓存（`cacheDir/pron/{us|uk}/{cacheKey}.mp3`），播过一次永久 0ms 离线；
 *   2. 成熟在线词典真人口音源（有道 dictvoice，type=2 美音 / type=1 英音），拉取后立即落盘；
 *   3. 断网或未收录时无缝降级到系统离线 TTS，并经由 `UtteranceProgressListener` 精确同步播放态。
 */
class PronunciationPlayer(
    private val context: Context,
    private val httpClient: OkHttpClient,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val cacheRoot = File(context.cacheDir, "pron")
    private val audioManager = context.getSystemService(AudioManager::class.java)
    private val speechAudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_MEDIA)
        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
        .build()

    private val sessionSeq = AtomicLong(0L)
    private var playJob: Job? = null
    private var mediaPlayer: MediaPlayer? = null
    private var focusRequest: AudioFocusRequest? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var pendingTts: PendingTtsRequest? = null
    private var activeUtteranceId: String? = null

    private val _state = MutableStateFlow<PronunciationState?>(null)
    val state: StateFlow<PronunciationState?> = _state.asStateFlow()

    fun speak(word: String, accent: PronAccent, slow: Boolean = false) {
        val clean = word.trim()
        if (clean.isEmpty()) return

        val sessionId = sessionSeq.incrementAndGet()
        playJob?.cancel()
        stopMediaPlayer()
        runCatching { tts?.stop() }
        activeUtteranceId = null

        val cached = hasCachedAudio(clean, accent)
        _state.value = PronunciationState(word = clean, accent = accent, loading = !cached, slow = slow)

        playJob = scope.launch {
            try {
                val audioFile = resolveAudioFile(clean, accent)
                if (sessionSeq.get() != sessionId) return@launch
                if (audioFile != null && playLocalFile(audioFile, clean, accent, slow, sessionId)) {
                    return@launch
                }
                if (sessionSeq.get() != sessionId) return@launch
                speakWithTts(clean, accent, slow, sessionId)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                Log.w(TAG, "Pronunciation failed for '$clean'", err)
                if (sessionSeq.get() == sessionId) {
                    _state.value = null
                    abandonAudioFocus()
                }
            }
        }
    }

    /**
     * 例句离线朗读：直走系统离线 TTS（零网络依赖、不污染单词音频缓存）；再次点击同一例句即停止播放。
     */
    fun speakSentence(sentence: String, accent: PronAccent) {
        val clean = sentence.trim()
        if (clean.isEmpty()) return
        val current = _state.value
        if (current != null && current.isSentence && current.word == clean) {
            stop()
            return
        }

        val sessionId = sessionSeq.incrementAndGet()
        playJob?.cancel()
        stopMediaPlayer()
        runCatching { tts?.stop() }
        activeUtteranceId = null

        _state.value = PronunciationState(
            word = clean,
            accent = accent,
            loading = false,
            slow = false,
            isSentence = true,
        )
        playJob = scope.launch {
            try {
                speakWithTts(clean, accent, slow = false, sessionId = sessionId, isSentence = true)
            } catch (ce: CancellationException) {
                throw ce
            } catch (err: Throwable) {
                Log.w(TAG, "Sentence TTS failed", err)
                if (sessionSeq.get() == sessionId) {
                    _state.value = null
                    abandonAudioFocus()
                }
            }
        }
    }

    fun stop() {
        sessionSeq.incrementAndGet()
        playJob?.cancel()
        stopMediaPlayer()
        runCatching { tts?.stop() }
        activeUtteranceId = null
        pendingTts = null
        abandonAudioFocus()
        _state.value = null
    }

    /** 返回已缓存的音频条数与总字节数。 */
    suspend fun cacheStats(): Pair<Int, Long> = withContext(Dispatchers.IO) {
        if (!cacheRoot.exists()) return@withContext 0 to 0L
        var count = 0
        var bytes = 0L
        cacheRoot.walkTopDown().forEach { file ->
            if (file.isFile && file.name.endsWith(".mp3")) {
                count++
                bytes += file.length()
            }
        }
        count to bytes
    }

    /** 清理全部离线发音缓存。 */
    suspend fun clearCache() = withContext(Dispatchers.IO) {
        if (!cacheRoot.exists()) return@withContext
        cacheRoot.walkBottomUp().forEach { file ->
            if (file != cacheRoot) runCatching { file.delete() }
        }
    }

    private fun hasCachedAudio(word: String, accent: PronAccent): Boolean {
        val key = WordNormalizer.audioCacheKey(word)
        if (key.isEmpty()) return false
        val cached = File(File(cacheRoot, accent.code), "$key.mp3")
        return cached.isFile && cached.length() > MIN_AUDIO_BYTES
    }

    private suspend fun resolveAudioFile(word: String, accent: PronAccent): File? = withContext(Dispatchers.IO) {
        val key = WordNormalizer.audioCacheKey(word).ifEmpty { return@withContext null }
        val accentDir = File(cacheRoot, accent.code).apply { mkdirs() }
        val cached = File(accentDir, "$key.mp3")
        if (cached.isFile && cached.length() > MIN_AUDIO_BYTES) {
            cached.setLastModified(System.currentTimeMillis())
            return@withContext cached
        }

        // 在线拉取主流词典发音并落盘缓存（已实测验证：type=2 美音，type=1 英音）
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

                val tmp = File(accentDir, "$key.mp3.tmp")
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

    private suspend fun playLocalFile(
        file: File,
        word: String,
        accent: PronAccent,
        slow: Boolean,
        sessionId: Long,
    ): Boolean {
        // 在 IO 线程完成 MediaPlayer.prepare()，避免主线程解码阻塞掉帧
        val prepared = withContext(Dispatchers.IO) {
            runCatching {
                MediaPlayer().apply {
                    setAudioAttributes(speechAudioAttributes)
                    setDataSource(file.absolutePath)
                    prepare()
                    if (slow) {
                        runCatching { playbackParams = playbackParams.setSpeed(SLOW_MEDIA_SPEED) }
                    }
                }
            }.getOrNull()
        } ?: return false

        if (sessionSeq.get() != sessionId) {
            runCatching { prepared.release() }
            return true
        }

        return runCatching {
            stopMediaPlayer()
            requestAudioFocus()
            prepared.setOnCompletionListener {
                if (sessionSeq.get() == sessionId) {
                    _state.value = null
                    abandonAudioFocus()
                }
                if (mediaPlayer === prepared) {
                    mediaPlayer = null
                }
                runCatching { prepared.release() }
            }
            prepared.setOnErrorListener { _, _, _ ->
                if (sessionSeq.get() == sessionId) {
                    _state.value = null
                    abandonAudioFocus()
                }
                if (mediaPlayer === prepared) {
                    mediaPlayer = null
                }
                runCatching { prepared.release() }
                true
            }
            mediaPlayer = prepared
            _state.value = PronunciationState(word = word, accent = accent, loading = false, slow = slow)
            prepared.start()
            true
        }.getOrElse {
            runCatching { prepared.release() }
            stopMediaPlayer()
            abandonAudioFocus()
            false
        }
    }

    private fun stopMediaPlayer() {
        val current = mediaPlayer ?: return
        mediaPlayer = null
        runCatching {
            if (current.isPlaying) current.stop()
            current.release()
        }
    }

    private suspend fun speakWithTts(
        word: String,
        accent: PronAccent,
        slow: Boolean,
        sessionId: Long,
        isSentence: Boolean = false,
    ) {
        val req = PendingTtsRequest(
            word = word,
            accent = accent,
            slow = slow,
            sessionId = sessionId,
            isSentence = isSentence,
        )
        val engine = tts
        if (engine == null) {
            pendingTts = req
            tts = TextToSpeech(context.applicationContext) { status ->
                ttsReady = status == TextToSpeech.SUCCESS
                val pending = pendingTts
                pendingTts = null
                if (ttsReady && pending != null && sessionSeq.get() == pending.sessionId) {
                    scope.launch { runTtsSpeak(pending) }
                } else if (pending != null && sessionSeq.get() == pending.sessionId) {
                    _state.value = null
                    abandonAudioFocus()
                }
            }.apply {
                setAudioAttributes(speechAudioAttributes)
                setOnUtteranceProgressListener(
                    object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) = Unit
                        override fun onDone(utteranceId: String?) {
                            scope.launch { clearTtsStateIfMatching(utteranceId) }
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            scope.launch { clearTtsStateIfMatching(utteranceId) }
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            scope.launch { clearTtsStateIfMatching(utteranceId) }
                        }
                    },
                )
            }
            return
        }

        if (ttsReady) {
            runTtsSpeak(req)
        } else {
            pendingTts = req
        }
    }

    private suspend fun runTtsSpeak(req: PendingTtsRequest) {
        val engine = tts ?: return
        if (sessionSeq.get() != req.sessionId) return

        val preferredLocale = if (req.accent == PronAccent.US) Locale.US else Locale.UK
        val langRes = engine.setLanguage(preferredLocale)
        if (langRes == TextToSpeech.LANG_MISSING_DATA || langRes == TextToSpeech.LANG_NOT_SUPPORTED) {
            // 部分国产 ROM 缺少 en-GB 离线语音包，安全回退通用英语避免静音失败
            engine.setLanguage(Locale.ENGLISH)
        }
        engine.setSpeechRate(if (req.slow) SLOW_TTS_RATE else NORMAL_TTS_RATE)
        requestAudioFocus()

        val utteranceId = "mora-${req.sessionId}"
        activeUtteranceId = utteranceId
        _state.value = PronunciationState(
            word = req.word,
            accent = req.accent,
            loading = false,
            slow = req.slow,
            isSentence = req.isSentence,
        )
        val speakRes = engine.speak(req.word, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (speakRes != TextToSpeech.SUCCESS) {
            clearTtsStateIfMatching(utteranceId)
            return
        }

        // 安全兜底：防止极少数 TTS 引擎未回调 onDone 导致高亮卡死，且随 playJob 自动取消
        delay(if (req.isSentence) SENTENCE_TTS_TIMEOUT_MS else TTS_SAFETY_TIMEOUT_MS)
        clearTtsStateIfMatching(utteranceId)
    }

    private fun clearTtsStateIfMatching(utteranceId: String?) {
        if (utteranceId == null || activeUtteranceId != utteranceId) return
        activeUtteranceId = null
        _state.value = null
        abandonAudioFocus()
    }

    private fun requestAudioFocus() {
        val manager = audioManager ?: return
        val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
            .setAudioAttributes(speechAudioAttributes)
            .setAcceptsDelayedFocusGain(false)
            .build()
            .also { focusRequest = it }
        runCatching { manager.requestAudioFocus(req) }
    }

    private fun abandonAudioFocus() {
        val manager = audioManager ?: return
        val req = focusRequest ?: return
        runCatching { manager.abandonAudioFocusRequest(req) }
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

    private data class PendingTtsRequest(
        val word: String,
        val accent: PronAccent,
        val slow: Boolean,
        val sessionId: Long,
        val isSentence: Boolean = false,
    )

    private companion object {
        const val TAG = "PronunciationPlayer"
        const val MIN_AUDIO_BYTES = 512
        const val MAX_CACHE_BYTES = 40L * 1024L * 1024L
        const val SLOW_MEDIA_SPEED = 0.72f
        const val NORMAL_TTS_RATE = 0.95f
        const val SLOW_TTS_RATE = 0.68f
        const val TTS_SAFETY_TIMEOUT_MS = 6_000L
        const val SENTENCE_TTS_TIMEOUT_MS = 18_000L
    }
}
