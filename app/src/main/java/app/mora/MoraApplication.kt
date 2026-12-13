package app.mora

import android.app.Application
import app.mora.data.AppDependencies

/**
 * 进程入口：在首帧绘制前并发预热本地用户库与离线词库，消除冷启阶段的数据空白与闪烁。
 */
class MoraApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        AppDependencies.get(this).startBackgroundWarmUp()
    }
}
