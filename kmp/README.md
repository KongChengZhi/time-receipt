# 时间小票 · iOS 移植 KMP 工程（K1 脚手架）

> **K1 状态：脚手架打通。** 只含工程骨架与占位，**不含任何业务逻辑**。
> 领域 / 数据 / UI 由 K2 / K3 / K4 搬入 `commonMain`；iOS Screen Time 层由 K6 实现。

## 目录结构

```
kmp/
├── settings.gradle.kts          独立工程（rootProject.name = time-receipt-kmp）
├── build.gradle.kts             版本钉死处（AGP / Kotlin / CMP）
├── gradle.properties            含 android.overridePathCheck=true（中文路径必需）
├── gradlew / gradlew.bat        wrapper（8.14.6）
├── composeApp/
│   ├── build.gradle.kts
│   └── src/
│       ├── commonMain/kotlin/com/timereceipt/app/Placeholder.kt   ← 包名与正式版一致
│       ├── commonMain/composeResources/font/yozai_regular.ttf    ← 从 app/ 复制
│       ├── commonTest/kotlin/com/timereceipt/app/PlaceholderTest.kt
│       └── androidMain/          最小 Android 宿主（applicationId com.timereceipt.kmp）
└── iosApp/                      XcodeGen 工程骨架（4 target）+ README runbook stub
```

## ★ 版本钉死（Windows 实测，2026-12-09）

| 组件 | 版本 | 依据 |
| --- | --- | --- |
| Compose Multiplatform | **1.11.1** | 1.13.0 / 1.12.x 的 Android 运行时依赖 androidx compose 1.13.0 / 1.12.1，其 aar-metadata 要求 `minCompileSdk=37` + `minAndroidGradlePluginVersion=9.1.0`；本机只有 SDK 36 + AGP 8.13.2，且 services.gradle.org 不可达 → 1.13.0 与 1.12.x 在本机不可用。1.11.1 依赖 androidx compose 1.11.2（minCompileSdk=35 / minAGP=8.6.0），匹配。 |
| Kotlin | **2.4.21** | CMP 1.11.1 插件内实测的最低 Kotlin Gradle Plugin 版本为 2.2.0，2.4.21 满足；与正式版 `app/` 同版本，本机 Gradle 缓存已齐全（实测 Maven 镜像下载仅 ~2KB/s，重下 60MB 的 kotlin-compiler-embeddable 不可行）。 |
| Compose compiler 插件 | **2.4.21** | 必须 == Kotlin 版本，故 `kotlin("plugin.compose")` 同钉。 |
| AGP | **8.13.2** | 与正式版一致；本机 Gradle 8.14.6 + SDK 36。 |
| Gradle | **8.14.6** | 本地 `D:\gradle-8.14.6\bin\gradle.bat`；wrapper 亦指向同版本。 |

## Windows 上构建

> ⚠️ 工程路径含中文 → Gradle 测试 worker 的 `@argfile` 会被 GBK 解码导致单测 `ClassNotFoundException`。
> 必须先映射 ASCII 盘符：

```bash
subst X: "D:\Minimax工作区\time-receipt"
cd X:/kmp
D:/gradle-8.14.6/bin/gradle.bat :composeApp:assembleDebug
D:/gradle-8.14.6/bin/gradle.bat :composeApp:testDebugUnitTest
```

## iOS targets 的守卫

`composeApp/build.gradle.kts` 里 iOS targets 由
`if (org.jetbrains.kotlin.konan.target.HostManager.hostIsMac) { ... }` 包裹：
Kotlin/Native **不能**在 Windows 上交叉编译 Apple target（只支持 macOS host），
不加守卫则**配置阶段**就失败。Windows 上 `:composeApp:tasks --all` 中不存在任何 ios 任务（已实测）。

## 与正式版工程的关系

- `kmp/` 是**独立 Gradle 工程**，与仓库根的 `app/` 无依赖关系。
- Android 宿主 `applicationId = com.timereceipt.kmp`，**不覆盖**正式版 `com.timereceipt.app`。
- 字体 `yozai_regular.ttf` 从 `app/src/main/res/font/` 复制而来（只读源，未改原件）。
  放 `composeResources/font/` 后，APK 内落位于
  `assets/composeResources/<pkg>.generated.resources/font/yozai_regular.ttf`（已实测）。
