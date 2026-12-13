plugins {
    alias(libs.plugins.kotlin.jvm)
}

// NOTE: 纯 JVM 模块——禁止引入 android.* / androidx.* 依赖。
// 承载词条结构化模型、词形归并/模糊检索算法与欧路 OpenAPI 客户端。
kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

dependencies {
    api(libs.okhttp)
    api(libs.coroutines.core)
    // NOTE: 只用 kotlinx-serialization-json 的运行时 Json.parseToJsonElement API，
    // 无需编译器插件，构建更快且零反射。
    api(libs.serialization.json)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}
