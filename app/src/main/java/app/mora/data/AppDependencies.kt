package app.mora.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import app.mora.core.eudic.EudicClient
import app.mora.data.audio.PronunciationPlayer
import app.mora.data.dict.DictionaryEngine
import app.mora.data.store.SettingsStore
import app.mora.data.store.TokenStore
import app.mora.data.store.UserDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 进程级共享依赖：MainActivity 与跨应用悬浮瞬查 LookupOverlayActivity 共用同一套已预热的
 * 词典引擎、本地用户库、发音缓存与 OkHttp 连接池，确保划词弹窗零冷启延迟。
 */
class AppDependencies private constructor(context: Context) {
    private val appContext = context.applicationContext
    private val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val warmUpStarted = AtomicBoolean(false)

    val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .build()

    val settingsStore: SettingsStore = SettingsStore(appContext)
    val tokenStore: TokenStore = TokenStore(appContext)
    val dictionaryEngine: DictionaryEngine = DictionaryEngine(appContext)
    val userDatabase: UserDatabase = UserDatabase(appContext)
    val eudicClient: EudicClient = EudicClient(httpClient)
    val pronunciationPlayer: PronunciationPlayer = PronunciationPlayer(appContext, httpClient)

    /** 并发预热用户库与离线词库，互不串行阻塞。 */
    fun startBackgroundWarmUp() {
        if (!warmUpStarted.compareAndSet(false, true)) return
        backgroundScope.launch { userDatabase.warmUpIfNeeded() }
        backgroundScope.launch { dictionaryEngine.warmUp() }
    }

    companion object {
        @Volatile
        private var instance: AppDependencies? = null

        fun get(context: Context): AppDependencies =
            instance ?: synchronized(this) {
                instance ?: AppDependencies(context).also { instance = it }
            }
    }
}

val LocalAppDependencies = staticCompositionLocalOf<AppDependencies> {
    error("LocalAppDependencies not provided")
}
