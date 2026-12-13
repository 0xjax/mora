plugins {
    // NOTE: AGP 9.x 要求 Gradle >= 9.6.0，且内置 Kotlin 支持（:app 无需再声明 kotlin 插件）；
    //       :core 是纯 JVM 模块，显式应用 kotlin-jvm。
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.compose.compiler) apply false
}
