// T1 脚手架：后续任务不得改动本文件（AGENTS.md 规则 3）。
// 依赖白名单见派活约束：Compose BOM + core-ktx + activity-compose + lifecycle + junit，
// 不引入 Room / kotlinx.serialization / Hilt / KSP / Robolectric。
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.timereceipt.app"
    compileSdk = 36
    buildToolsVersion = "36.1.0"

    defaultConfig {
        applicationId = "com.timereceipt.app"
        minSdk = 26
        targetSdk = 36
        // ★ 1.0.0 正式版（2026-12-07）
        versionCode = 1
        versionName = "1.0.0"
    }

    buildTypes {
        release {
            // ★ 1.0.0：先用 debug 签名，保证「正式版」能直接装到手机上。
            //   上架应用商店前请换成自己的签名（AGENTS 规则 3：构建文件由 root 统一维护）。
            signingConfig = signingConfigs.getByName("debug")
            // 第一版正式版**暂不开启混淆**：R8 对 Compose + AndroidView(EditText) +
            // 反射调用隐藏 IME API 的组合需要实机回归验证，先保稳定（体积影响约 1–2 MB）。
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

// 版本实测记录（2026-12-04，T1）：
// - BOM 2026.12.00 / 2026.11.01 / 2026.09.00 / 2026.08.00 的 ui/material3 要求 compileSdk 37，
//   与本机锁定的 compileSdk=36 冲突；2026.06.01（ui 1.11.4 / material3 1.4.0）要求 sdk35，可用。
// - core-ktx 1.19.1 要求 sdk37 → 降到 1.18.0（sdk36）。
// - lifecycle 2.11.x 的 viewmodel-compose-android 要求 sdk37 → 降到 2.10.0（sdk35）。
// - activity-compose 1.13.0 要求 sdk36，且传递依赖 core-ktx 1.18.0，与上面一致。
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2026.06.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    // ★ 1.0.0：原 implementation("androidx.compose.ui:ui-tooling-preview") 全工程零引用，
    //   却把调试探针（DebugProbesKt.bin）带进了 release 包 → 移除。
    //   Compose 实时预览（@Preview）本工程未使用；日后要加，务必用 debugImplementation。
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("androidx.core:core-ktx:1.18.0")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.10.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.10.0")

    testImplementation("junit:junit:4.13.2")
}
