package app.mora.data

import android.content.Context
import androidx.compose.runtime.staticCompositionLocalOf
import app.mora.core.eudic.EudicClient
import app.mora.data.audio.PronunciationPlayer
import app.mora.data.dict.DictionaryEngine
import app.mora.data.store.SettingsStore
import app.mora.data.store.TokenStore
import app.mora.data.store.UserDatabase
import okhttp3.OkHttpClient
import java.util.concurrent.TimeUnit

/**
 * 进程级共享依赖：MainActivity 与跨应用悬浮瞬查 LookupOverlayActivity 共用同一套已预热的
 * 词典引擎、本地用户库、发音缓存与 OkHttp 连接池，确保划词弹窗零冷启延迟。
 */
class AppDependencies private constructor(context: Context) {
    private val appContext = context.applicationContext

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
