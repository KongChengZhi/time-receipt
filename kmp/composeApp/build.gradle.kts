import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("multiplatform")
    kotlin("plugin.compose")
    id("org.jetbrains.compose")
    id("com.android.application")
}

kotlin {
    // Compose compiler 插件版本随 Kotlin 版本（见根 build.gradle.kts，已钉死）。

    androidTarget {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    // iOS targets：Windows 上必须守卫，否则配置阶段即失败（Kotlin/Native 交叉编译 Apple target 仅支持 macOS host）。
    if (org.jetbrains.kotlin.konan.target.HostManager.hostIsMac) {
        // ★ 2026-12-12：去掉 iosX64。
        //   Compose Multiplatform 1.11.1 **不再发布 iosX64（32 位 Intel 模拟器）变体**，
        //   只在 macOS runner 上导致依赖解析失败：
        //     Could not resolve org.jetbrains.compose.runtime:runtime:1.11.1
        //     The dependency should target platforms: [iosArm64, iosSimulatorArm64, iosX64]
        //     Unresolved platforms: [iosX64]
        //     Resolved platforms: iosArm64 / iosSimulatorArm64   <- 只有 iosX64 挂
        //   iosX64 对应的 Intel 模拟器在现代 macOS 上已不可用（Apple Silicon 不支持 32 位 x86），
        //   去掉它对真机（iosArm64）与 Apple Silicon 模拟器（iosSimulatorArm64）都无影响。
        listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
            target.binaries.framework {
                baseName = "ComposeApp"
                isStatic = true
            }
        }
    }

    sourceSets {
        val commonMain by getting {
            dependencies {
                implementation(compose.runtime)
                implementation(compose.foundation)
                implementation(compose.material3)
                implementation(compose.ui)
                // Compose Resources（commonMain/composeResources/**，含字体）
                implementation(compose.components.resources)
                // 显式声明 coroutines（复核 P2-4：原经 compose.runtime 传递，防断供；版本与解析结果一致）
                implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:1.9.0")
            }
        }
        val commonTest by getting {
            dependencies {
                implementation(kotlin("test"))
            }
        }
        val androidMain by getting {
            dependencies {
                implementation("androidx.activity:activity-compose:1.10.1")
            }
        }
    }
}

// ★ 并行 Worker 构建隔离（AGENTS 规则 3：仅 root 改构建文件）。
//   多个 Worker 同时跑 Gradle 会抢同一个 build 目录的文件锁 → 900 秒锁等待超时。
//   用法：gradle -PaltBuildDir=C:/tmp/tr-wx/build --project-cache-dir=C:/tmp/tr-wx/pcache ...
//   不传该属性时行为完全不变（产物仍在 composeApp/build）。
val altBuildDir: String? = providers.gradleProperty("altBuildDir").orNull
if (!altBuildDir.isNullOrBlank()) {
    layout.buildDirectory.set(file(altBuildDir))
}
android {
    // ★ 形态 2（软拦截）：与已发布的形态 1（com.timereceipt.app）并存，包名不冲突。
    namespace = "com.timereceipt.soft"
    compileSdk = 36

    defaultConfig {
        // ★ 形态 2：新包名，避免覆盖已发布的形态 1 正式版（com.timereceipt.app）。
        applicationId = "com.timereceipt.soft"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("debug")
            isMinifyEnabled = false
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}
