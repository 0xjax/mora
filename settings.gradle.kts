import org.gradle.api.artifacts.repositories.MavenArtifactRepository

pluginManagement {
    repositories {
        // NOTE: 阿里云镜像放前面——dl.google.com / repo1 在国内容易超时或中断。
        maven { url = uri("https://maven.aliyun.com/repository/gradle-plugin") }
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        google()
        mavenCentral()
        gradlePluginPortal()
        all {
            if (this is MavenArtifactRepository && url.host == "maven.aliyun.com") {
                content { excludeModule("com.google.devtools.ksp", "com.google.devtools.ksp.gradle.plugin") }
            }
        }
    }
}

dependencyResolutionManagement {
    // NOTE: 不设 FAIL_ON_PROJECT_REPOS——本机 GRADLE_USER_HOME 里的 init.d/mirrors.gradle 会在
    // project 级注入阿里云镜像，禁止它会让国内构建失败。
    repositories {
        maven { url = uri("https://maven.aliyun.com/repository/google") }
        maven { url = uri("https://maven.aliyun.com/repository/central") }
        maven { url = uri("https://maven.aliyun.com/repository/public") }
        google()
        mavenCentral()
        all {
            if (this is MavenArtifactRepository && url.host == "maven.aliyun.com") {
                content { excludeModule("com.google.devtools.ksp", "com.google.devtools.ksp.gradle.plugin") }
            }
        }
    }
}

gradle.allprojects {
    buildscript.repositories.all {
        if (this is MavenArtifactRepository && url.host == "maven.aliyun.com") {
            content { excludeModule("com.google.devtools.ksp", "com.google.devtools.ksp.gradle.plugin") }
        }
    }
    repositories.all {
        if (this is MavenArtifactRepository && url.host == "maven.aliyun.com") {
            content { excludeModule("com.google.devtools.ksp", "com.google.devtools.ksp.gradle.plugin") }
        }
    }
}

rootProject.name = "mora"
include(":app")
include(":core")
include(":baselineprofile")
