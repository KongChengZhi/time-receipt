# 形态 2 · iOS 端编译排查记录（2026-12-12）

> 从「Windows 上完全编不了」到「第一次真编译」，这一轮定位了 4 层问题。
> 每一层都是靠 GitHub Actions 的 macOS runner 实跑出来的 —— **这是 iOS 端唯一的编译现场**。

## 一 · 十次 run 的逐层推进

| run | 时长 | 挂在哪 | 那一层的问题 |
| --- | --- | --- | --- |
| #1 | 26s | 第 3 步 | `/Applications/Xcode_16.app` 在 macos-15 上不存在（装的是 `Xcode_16.x.app`） |
| #2–#3 | 2–3min | 第 7 步 | 被并发取消 |
| #4–#6 | 2min+ | 第 7 步 | **日志重定向路径错**，Gradle 的真实错误被吃掉 |
| #7–#8 | 2min+ | 第 10 步 | 判定条件写错；**但第 7/8/9 步（Gradle/XcodeGen/xcodebuild）全 success** |
| #9 | 2min | 第 7 步 | **CMP 1.11.1 不发布 `iosX64` 变体** → 依赖解析失败 |
| #10 | 2min+ | 第 7 步 | **真正的源码编译错误**（Kotlin/Native 编译器已下载并跑起来了） |

★ **run #8 是转折点**：那一次第 7/8/9 步全部 success ——
说明 **iOS 侧的 Kotlin 与 Swift 都能编译**，只是「判定结果」那一步的检查条件写错了。
（判定写成检查 `kmp/composeApp/build/.../ComposeApp.framework`，
而构建产物在 `kmp/composeApp/build/bin/iosSimulatorArm64/debugFramework/`，路径没对上。）

## 二 · 每一层的真实修法

### 第 1 层：Xcode 路径

```bash
# 错：macos-15 上没有 Xcode_16.app
sudo xcode-select -switch /Applications/Xcode_16.app
# 对：直接用 runner 默认版本
xcodebuild -version
```

### 第 2 层：日志重定向路径

workflow 的 cwd 是**仓库根**，脚本里 `cd kmp` 后 `../ci-logs` 指向仓库根的上一级
→ 重定向目标不存在 → shell 直接报错 → **Gradle 的真实错误被一起吃掉**。

```bash
# 改：目录建在仓库根，日志用 tee（重定向失败会吞掉真正的错误）
mkdir -p ci-logs
cd kmp
./gradlew ... 2>&1 | tee ../ci-logs/gradle.log
```

★ 顺带收获：**构建日志存成 artifact**（公开仓任何人都能下），
不用管理员权限就能看到失败原因 —— 之前 `/actions/jobs/<id>/logs` 对公开仓也要求管理员。

### 第 3 层：`iosX64`（关键）

```
e: Could not resolve org.jetbrains.compose.runtime:runtime:1.11.1
   The dependency should target platforms: [iosArm64, iosSimulatorArm64, iosX64]
   Unresolved platforms: [iosX64]
   Resolved platforms: iosArm64 / iosSimulatorArm64   <- 只有 iosX64 挂
```

★ **只有 `iosX64`（32 位 Intel 模拟器）解析失败**，Apple Silicon 与真机都正常。
Compose Multiplatform 1.11.1 已不发布 `iosX64` 变体；
现代 macOS（Apple Silicon）也不支持 32 位 x86 模拟器。

修法：`listOf(iosArm64(), iosSimulatorArm64())`（去掉 `iosX64()`）。

### 第 4 层：真实源码编译错误

Kotlin/Native 编译器下载成功（151 MB LLVM）、进入源码编译后暴露了一批错误，
其中**根因只有一条**：

```
e: iosMain/.../data/AppGroupStore.kt:113:1 Syntax error: Unclosed comment.
```

★ 这个文件解析失败 → 它声明的 `AppGroupStore` 类对整个 iosMain 不可见 →
**6 条 `Unresolved reference 'AppGroupStore'` 全是它的连锁反应**。

其余是独立问题：

| 错误 | 性质 |
| --- | --- |
| `MainViewModel.kt:131 Unresolved reference 'Volatile'` | `@Volatile` 是 JVM 注解（`kotlin.jvm.Volatile`），Kotlin/Native 上不存在 |
| `NSDate.dateWithTimeIntervalSince1970` / `timeIntervalSince1970` 未解析 | Foundation 的 ObjC 桥接成员在 Kotlin/Native 里写法不同 |
| `NSTimeZone.localTimeZone` 未解析 | 同上（伴生对象 / 属性映射差异） |
| `UIApplication.openSettingsURLString` 未解析 | 同上 |
| `UIAccessibility` 未解析 | UIKit 常量/类型的映射差异 |

## 五 · 下一次 CI 之后怎么看结果

```bash
# 取最新 run 的 artifact（构建日志）
cd <仓库路径>
TOKEN=$(printf 'protocol=https\nhost=github.com\nusername=<你的用户名>\n\n' | git credential fill 2>/dev/null | grep '^password=' | cut -d= -f2-)
RUNID=$(curl -s -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/<你>/<仓库>/actions/runs?per_page=1" | python -c "import json,sys;print(json.load(sys.stdin)['workflow_runs'][0]['id'])")
ARTID=$(curl -s -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/<你>/<仓库>/actions/runs/$RUNID/artifacts" | \
  python -c "import json,sys;print(json.load(sys.stdin)['artifacts'][0]['id'])")
curl -sL -H "Authorization: Bearer $TOKEN" \
  "https://api.github.com/repos/<你>/<仓库>/actions/artifacts/$ARTID/zip" -o logs.zip
unzip -q logs.zip && grep -nE '^e: |Could not resolve' *.log | head -30
```

## 六 · 环境限制（记住，别浪费时间）

| 限制 | 影响 |
| --- | --- |
| 本机到 `github.com` 主站**不通**（`api.github.com` 通） | `git push` 会失败 → **稍后重试**，本地提交不丢 |
| 本机 Windows **编译不了 iOS** | iOS 改动**只能靠 CI 验证** → 改完必须 push 让 runner 跑 |
| Actions 的 `/actions/jobs/<id>/logs` 对公开仓也**要管理员权限** | → 必须走 artifact 通道（已配好） |
| 本机到 `services.gradle.org` 通 | Gradle 发行包能下，但 **Kotlin/Native 的 LLVM（151 MB）只在 macOS runner 上现下** |
