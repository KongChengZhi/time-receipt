// K1 脚手架（iOS 移植 · KMP + Compose Multiplatform）
//
// ★ 版本钉死与实测依据（2026-12-09，Windows 实测）：
//   CMP 1.13.0 / 1.12.x  → 其 Android 运行时依赖 androidx compose 1.13.0 / 1.12.1，
//     这两个 AAR 的 aar-metadata 要求 minCompileSdk=37 且 minAndroidGradlePluginVersion=9.1.0。
//     本机只有 Android SDK 36（platform 34/36）+ AGP 8.13.2，且 services.gradle.org 不可达
//     → 无法取得 AGP 9.1.0 所需 Gradle 9，故 CMP 1.13.0 与 1.12.x 在本机**不可用**（已实测 metadata）。
//   CMP 1.11.1            → 依赖 androidx compose 1.11.2（minCompileSdk=35、minAGP=8.6.0），
//     与本机 SDK 36 + AGP 8.13.2 匹配 → **最终钉死**。
//   Kotlin 2.4.21         → CMP 1.11.1 的最低 Kotlin Gradle Plugin 要求为 2.2.0（实测插件内常量），
//     2.4.21 满足；且 2.4.21 与正式版 app/ 工程同版本，本机 Gradle 缓存已齐全（网络下载极慢）。
//   compose compiler 插件版本必须 == Kotlin 版本，故 kotlin("plugin.compose") 同样钉 2.4.21。
plugins {
    id("com.android.application") version "8.13.2" apply false
    kotlin("multiplatform") version "2.4.21" apply false
    kotlin("plugin.compose") version "2.4.21" apply false
    id("org.jetbrains.compose") version "1.11.1" apply false
}
