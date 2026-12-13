plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
}

// NOTE: 1.13.0-rc01 的 ui-test Android 构件未发布，测试构件固定到最近稳定 BOM。
configurations.configureEach {
    resolutionStrategy.force(
        "androidx.compose.ui:ui-test:${libs.versions.composeTestVersion.get()}",
        "androidx.compose.ui:ui-test-android:${libs.versions.composeTestVersion.get()}",
        "androidx.compose.ui:ui-test-junit4:${libs.versions.composeTestVersion.get()}",
        "androidx.compose.ui:ui-test-junit4-android:${libs.versions.composeTestVersion.get()}",
        "androidx.compose.ui:ui-test-manifest:${libs.versions.composeTestVersion.get()}",
        "androidx.compose.ui:ui-test-manifest-android:${libs.versions.composeTestVersion.get()}",
    )
}

android {
    namespace = "app.mora"
    compileSdk = 37
    compileSdkMinor = 1

    defaultConfig {
        applicationId = "app.mora"
        minSdk = 26
        //noinspection OldTargetApi — 行为按 36 验收，compileSdk 37.1 仅用于新编译 API。
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    buildTypes {
        debug {
            ndk { abiFilters.addAll(listOf("arm64-v8a", "x86_64")) }
        }
        release {
            ndk { abiFilters.add("arm64-v8a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // NOTE: 沿用 debug 签名，方便自用侧载；发正式版换 keystore 前需卸载旧包。
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
        }
    }
}

dependencies {
    implementation(project(":core"))

    implementation(platform(libs.compose.bom))
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.runtime.tracing)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.backdrop)
    implementation(libs.activity.compose)
    implementation(libs.lifecycle.viewmodel.compose)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.navigation.compose)
    implementation(libs.profileinstaller)
    implementation(libs.coroutines.android)
    // NOTE: Bundled SQLite 驱动同时服务于只读编译词库（零拷贝直连）与本地历史/生词本，
    // 不依赖系统 SQLite 版本，也省掉 Room/KSP 编译开销。
    implementation(libs.sqlite.bundled)

    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.compose.ui.test.manifest)
    testImplementation(libs.robolectric)

    debugImplementation(libs.compose.ui.tooling)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.test.ext.junit)
    androidTestImplementation(libs.test.runner)
    debugImplementation(libs.compose.ui.test.manifest)
}
