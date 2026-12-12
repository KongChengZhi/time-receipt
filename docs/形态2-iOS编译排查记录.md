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

## 七 · 第 4 层的 14 条源码错误（run #10 暴露，run #12 修复验证）

### 根因一：Kotlin 块注释**可嵌套**

`AppGroupStore.kt` 的 KDoc 里写了：

    /** App Group id（与 kmp/iosApp/*.entitlements 一致）。 */

★ 其中的 `/*` **又开了一层块注释** → KDoc 末尾的 `*/` 只闭合了内层，
外层一路开到文件末尾 → 整文件解析失败 → `AppGroupStore` 类对整个 iosMain 不可见
→ **6 条 `Unresolved reference 'AppGroupStore'` 全是连锁反应**。

修法：把路径写成「`kmp/iosApp` 下四个 target 的 `.entitlements`」（不出现斜杠+星号序列）。

### 根因二：ObjC **分类成员**在 Kotlin/Native 里要显式 import

★ **规律（14 条错误全部命中，无例外）**：

- 能解析的 → ObjC **主接口**成员（`NSTimeZone.secondsFromGMTForDate`、
  `UIApplication.sharedApplication`、`NSUserDefaults.*`）
- 不能解析的 → **分类（category）成员**（`NSDateCreation`、`NSExtendedDate`、
  `NSExtendedTimeZone`）

分类成员在 Kotlin/Native 里被导入成 **Kotlin 扩展**，扩展必须显式 import 才在作用域内。

    // 改前：import platform.Foundation.NSDate
    // 改后：import platform.Foundation.*

依据：Kotlin 官方文档「Extensions and category members」
→ https://kotlinlang.org/docs/native-objc-interop.html#extensions-and-category-members

### 根因三：两个成员在 ObjC 头文件里**根本不存在**

| 写法 | 真相 | 改法 |
| --- | --- | --- |
| `UIApplication.openSettingsURLString` | 是 Swift 给全局常量 `UIApplicationOpenSettingsURLString` 套的壳 | 用同值字面量 `"app-settings:"` |
| `UIAccessibility` | ObjC **没有这个类**；头文件给的是 C 函数 `UIAccessibilityIsReduceMotionEnabled(void)` | `import platform.UIKit.UIAccessibilityIsReduceMotionEnabled` |

### 根因四：`@Volatile` 在 Kotlin/Native 上不存在

commonMain 里 `@Volatile` 靠 JVM 默认导入解析到 `kotlin.jvm.Volatile` → Native 上没有。
修法：显式 `import kotlin.concurrent.Volatile`（Kotlin 1.9 起的 common expect 注解，
JVM 侧是 `kotlin.jvm.Volatile` 的 typealias，Native 侧是原生 volatile）。**不删注解、不改逻辑。**

### 顺带修

`IosClockPort.utcOffsetMinutes()` 原来把**分类属性** `secondsFromGMT` 当函数调用
→ 改用主接口方法 `secondsFromGMTForDate(NSDate())`。

## 八 · ★ run #12 全绿：iOS 端第一次编译通过（2026-12-12 17:38）

> **这是 iOS 端从「代码写完但一行没编过」到「编译通过」的转折点。**

### job 步骤全表（13 步全 success）

| 步骤 | 结果 |
| --- | --- |
| 1–2 Set up job / checkout | success |
| 3 缓存 Gradle | success |
| 4 确认 Xcode 版本 | success |
| 5 装 JDK 21 | success |
| 6 装 XcodeGen | success |
| **7 构建 iOS framework（Gradle）** | **success** |
| **8 生成 Xcode 工程（XcodeGen）** | **success** |
| **9 编译 iOS App（xcodebuild）** | **success** |
| 10 判定结果 | success |
| 11 上传构建日志 | success |
| 12 上传产物 | success |

### 产物

| artifact | 大小 |
| --- | --- |
| `TimeReceipt-ios-simulator` | 5,199 B |
| `ios-build-logs` | 52,397 B |

### 现在能说 / 不能说

**能说**：

- iOS 侧的 **Kotlin 代码（iosMain 全部）编译通过**
- iOS 侧的 **Swift 代码（4 个 target）编译通过**
- XcodeGen 工程能正常生成 → `project.yml` 有效
- 公共层（commonMain）与 Android 侧不受影响（406 例单测仍全绿）

**还不能说**：

- ❌ **iOS 真机运行过**（需要 Mac + 付费 Apple ID + iPhone）
- ❌ Shield 卡片实际弹出过、按钮点得动、事件回流过
- ❌ 「弹了几次 / 划走了几次」在 iOS 上有数据
- ❌ iOS 与 Android 的文案逐字一致（Kotlin 侧共用同一函数，但**没在真机核对过**）

### 顺带确认的一件事

run #8 那次「第 7/8/9 步全 success、只有判定步骤 failure」不是巧合 ——
**Kotlin 与 Swift 当时就能编译**，真正卡住的是依赖解析（`iosX64`）。
把 `iosX64` 去掉后，剩下的就只有源码错误这一层了。

---

## 六 · 2026-12-12 追加：真机归档（archive）失败的三层原因

### 6.1 先修一个「让我们连着两次都在盲猜」的 bug：归档日志从来没上传过

run #16 / run #18 都挂在**归档 iOS 真机构建**这一步（`xcodebuild archive`），
但两次都**拿不到归档日志** → 只能靠猜。

根因在 workflow 里的日志路径：

| 步骤 | 原来的写法 | 实际落点 | 结果 |
|---|---|---|---|
| 构建 framework | `mkdir -p ci-logs`（仓库根）→ `cd kmp` → `tee ../ci-logs/gradle.log` | 仓库根 `ci-logs/` | ✅ 正常 |
| 生成 Xcode 工程 | `mkdir -p ../ci-logs`（**仓库根的上一级**）→ `cd kmp/iosApp` → `tee ../ci-logs/xcodegen.log` | `kmp/ci-logs/`（**不存在**） | ❌ tee 静默失败 |
| 编译 App / 归档 | 同上 | 同上 | ❌ 同上 |

→ 只有 `gradle.log` 进了 artifact（run #18 的 `ios-build-logs` 只有 4,354 B = 一个文件）。

**修法**：日志目录改成工作区绝对路径 `LOG_DIR=${{ github.workspace }}/ci-logs`，
所有步骤统一用 `"$LOG_DIR/xxx.log"`，并在「判定结果」里把四个日志的 tail 全部打出来。

> **元教训**：CI 的失败证据必须先保证能拿到，否则后面所有判断都是猜。
> 这次连续两轮（#16 / #18）都在盲猜，就是因为「上传日志」这一步自己也坏了。

### 6.2 第二层：真机 SDK 兜不住隐式 framework 解析（run #16 的 14 条真实错误）

run #16 的归档失败其实是**源码编译错误**（不是链接错误）：
模拟器 SDK 能靠 umbrella header 兜住隐式 import，**真机 SDK 兜不住**：

| 错误 | 修法 |
|---|---|
| `cannot find type 'ApplicationToken' in scope` | `project.yml` 显式声明 4 个系统框架 sdk 依赖 + Swift 侧 `import ManagedSettings` |
| `'NSUserDefaults' has been renamed to 'UserDefaults'` | 全部改 `UserDefaults` |
| `cannot find 'extensionContext' in scope` | `ShieldActionDelegate` 继承 `NSObject`，**没有** `extensionContext` → 改写 App Group（`ios.pending_deeplink`）+ 主 App 回前台时消费 |
| `cannot convert value of type 'CFNotificationName' to expected argument type 'CFString'` | `CFNotificationCenterAddObserver` 的 name 走 C 原型 → 传 `name as CFString` |
| `a C function pointer may only be created from a closure with no captures` | Darwin 通知的 observer 改成「保活盒 + 无捕获 trampoline」 |

以上由 W-J 修（提交 `3b9e57f`）。本机无 Xcode，**编译结果未验证**，由 CI 判定。

### 6.3 第三层：真机归档必须链接 arm64 真机切片

`project.yml` 里 framework 路径写死的是**模拟器**切片：

    ../composeApp/build/bin/iosSimulatorArm64/debugFramework/ComposeApp.framework

直接拿它做 `xcodebuild archive -destination 'generic/platform=iOS'` 会在链接期报
「built for iOS Simulator which is not the architecture being linked」。

**修法**（提交 `cca8a29`）：

- Gradle 一次构建**两个**切片：`linkDebugFrameworkIosSimulatorArm64` + `linkReleaseFrameworkIosArm64`；
- 真机工程用**副本 + sed** 生成：把源码目录整体复制到 `kmp/iosApp/.devicebuild/`，
  用 sed **只改 framework 路径**（`../composeApp/...` → `../../composeApp/...`，且换成 iosArm64/releaseFramework），
  在副本里跑 `xcodegen generate` + `xcodebuild archive`；
  - 不用环境变量 / 不拆两份 spec → 不依赖 XcodeGen 的未验证特性；
  - 不用 `FRAMEWORK_SEARCH_PATHS` → 保留已验证过的 project.yml 结构（静态 framework + `embed: false`）。

### 6.4 产物名变了

| 旧 | 新 |
|---|---|
| `TimeReceipt-ios-simulator` | `TimeReceipt-ios-build`（模拟器产物 zip + 真机 xcarchive zip + 两个 framework 切片） |
| `ios-build-logs` | `ios-build-logs`（不变，但**现在真的有 5 个日志文件**） |

旧的 `ios-build-log`（`kmp/iosApp/build.log`）已删除 —— 那个文件路径早就不产出了。

### 6.5 run #19 的真实结果（终于拿到日志之后）

run #19（提交 `cca8a29`）：

| 步骤 | 表面结论 | 真实 |
|---|---|---|
| 构建 framework（模拟器 + 真机两个切片） | success | ✓ 真的成功 |
| 编译 iOS App（模拟器） | success | ❌ **BUILD FAILED**（2 个 Swift 错误） |
| 归档 iOS 真机构建 | success | ❌ **ARCHIVE FAILED**（同样 2 个错误） |
| 判定结果 | failure | ✓ 这次它抓到了（因为 .app 没产出） |

★ **又是一个假绿**：`xcodebuild ... | tee log` 的管道退出码是 **tee 的 0**，
xcodebuild 失败会被完全吃掉 → 步骤永远显示 success。
→ 已给所有 xcodebuild / xcodegen 步骤加 `set -o pipefail`（提交 `e83da0f`）。

**那 2 个错误**（模拟器与真机一模一样）：

    ShieldConfiguration.swift:27:71: error: value of optional type 'ApplicationToken?' must be unwrapped to a value of type 'ApplicationToken'
    ShieldConfiguration.swift:32:56: error: (同上)

**根因**：`ManagedSettings.Application.token` 是**可选**的
（`Application` 可以只按 bundle id 构造 → 那时根本没有 token），
而 `MonitorPlan.index(ofToken:)` 要的是**非可选**的 `ApplicationToken`。
`ShieldAction.swift` 早就写对了（先 `guard let token = token else { return }` 再用），
只有 `ShieldConfiguration.swift` 直接把 `application.token` 塞进去了。

★ **为什么会暴露出来**：W-J 为了修真机 SDK 的「cannot find type 'ApplicationToken' in scope」
给 `MonitorPlan.swift` 加了 `import ManagedSettings` → `ApplicationToken` 从
FamilyControls 那个换成了 ManagedSettings 那个 → 两边的可选性对不上，才炸出来。
**两个修复是同一件事的两半**。

### 6.6 两次「假绿」的共同教训

| # | 假绿来源 | 修法 |
|---|---|---|
| 1 | 日志目录写错 → **归档步骤的真实错误从来没上传过** | 日志目录改工作区绝对路径 `$LOG_DIR`；每个步骤都写自己的日志；判定步骤把 5 个日志的 tail 全打出来 |
| 2 | `xcodebuild \| tee` → **编译失败被管道吃掉** | 每个 xcodebuild / xcodegen 步骤加 `set -o pipefail` |

★ 通用做法：**CI 里凡是用 `\|` 接 `tee`，必须配 `set -o pipefail`**，
否则步骤的结论只反映 tee 的状态，不反映构建器的状态。

### 6.7 run #22：主 App target 的第一个错误（`no such module 'ComposeUIViewController'`）

run #22（提交 `4610fd2`）：模拟器构建如实报 failure（pipefail 生效 ✓），
错误只有一条：

    TimeReceiptApp.swift:2:8: error: no such module 'ComposeUIViewController'

**根因**：`ComposeUIViewController` 是 Compose Multiplatform 的 **Kotlin 侧 API 名**
（`androidx.compose.ui.window.ComposeUIViewController`），**不是 Swift 可 import 的模块**。
Swift 侧能 import 的是自己那个 framework（`composeApp/build.gradle.kts` 的 `baseName = "ComposeApp"`）。

★ **K8 当年修过同一个坑，但只改了 `ComposeRootView.swift`，漏了 `TimeReceiptApp.swift`**
（`kmp/iosApp/README.md` 的改动清单里写着「`ComposeRootView.swift` 的 import 改成 ComposeApp」）。
→ 教训：**同一个错误模式要在全仓 grep 一遍**，不能只修报错的那一处。
本轮修法：`TimeReceiptApp.swift` 直接删掉这行 import（该文件只用到本 target 内的
`ComposeRootView()`，根本不需要 Compose 的 Swift 模块）。

### 6.10 run #25：`_OBJC_CLASS_$_UIViewLayoutRegion` 未定义（**决定性的物理限制**）

run #25（ARCHS 修成 arm64 之后）：模拟器与真机归档**同时**报同一个链接错误：

    Undefined symbols for architecture arm64:
      "_OBJC_CLASS_$_UIViewLayoutRegion", referenced from:
           in ComposeApp[27](CMPLayoutRegion.o)

**查证过程**：

1. 先排除「部署目标太低」：日志里 `built for newer ... version (18.5) than being linked (16.0)`
   只有 **1 条**（Kotlin/Native 自带的 ICU 库）→ **CMP 产物本身兼容 16.0**，
   不是「产物要求更高导致被忽略」。
2. 再查符号：`UIViewLayoutRegion` = `UIView.LayoutRegion`，
   Apple 官方文档标注 **iOS 26.0+** → **iOS 18.5 SDK 里根本没有这个符号**。
3. 结论：**CMP 1.11.1 的 iOS 产物引用了 iOS 26 的 API** →
   - 需要 **iOS 26 SDK**（= Xcode 26）才能链接；
   - `.tbd` 里该符号带 `min-os: 26.0` → **部署目标也必须 ≥ 26.0**。

**修法**：

- `project.yml`：`options.deploymentTarget.iOS` 与 `IPHONEOS_DEPLOYMENT_TARGET`
  从 16.0 → **26.0**（4 个 target 全部）。
- CI：新增「选最新的 Xcode」步骤（macos-15 镜像装了 Xcode 26.0.1–26.3，默认是 16.4）
  → `sudo xcode-select -s /Applications/Xcode_<最新>.app`。

★ **代价**：iOS 端只能跑在 **iOS 26+** → 「用 iOS 18/19 交叉验证规避 iOS 26 回归」
这条**做不到** → 写进报告的研究风险点（见 `形态2-跨端差异与iOS物理限制.md` §二）。

★ 顺带核对了 Kotlin 侧导出名，确认对得上：
`fun MainViewController(): UIViewController` 放在 `MainViewController.kt` →
ObjC 类名 `MainViewControllerKt` → Swift 侧 `MainViewControllerKt.MainViewController()` ✓
（与 `ComposeRootView.swift` 里写的完全一致）。

### 6.8 run #23/#24：Set→Array（编译）与 x86_64 链接失败（链接）

**run #23（编译期）**：

    ScreenTimeCoordinator.swift:186:41: error: cannot convert value of type 'Set<DeviceActivityName>' to expected argument type '[DeviceActivityName]'

→ `DeviceActivityCenter.stopMonitoring(_:)` 要的是**数组**，而 `SoftSlots.allNames` 是 `Set`。
修法：调用处 `Array(SoftSlots.allNames)`。

**run #24（链接期）**：Swift 编译全过了，卡在链接：

    ld: warning: ignoring file '.../iosSimulatorArm64/debugFramework/ComposeApp.framework/ComposeApp(...)': found architecture 'arm64', required architecture 'x86_64'
    Undefined symbols for architecture x86_64:
      "_OBJC_CLASS_$_ComposeAppComposeAppBridge", referenced from: in KotlinBridge.o
      "_OBJC_CLASS_$_ComposeAppMainViewControllerKt", referenced from: in ComposeRootView.o

**根因**：Xcode 给「iOS Simulator」默认编 **arm64 + x86_64** 两个切片，
而 `ComposeApp.framework` **只有 arm64**（CMP 1.11.1 不再发布 `iosX64` 变体）
→ x86_64 那一份找不到 Kotlin 符号。

**修法**：`project.yml` 的 `settings.base` 加 `ARCHS: arm64`（真机本来就是 arm64）。
★ **代价**：模拟器包只能跑在 **Apple Silicon** 上；Intel Mac 请直接走真机
（`iosX64` 变体不存在，framework 根本编不出 x86_64）。

### 6.9 ★ CI 顺序调整：一轮同时暴露两边的错误

之前「模拟器构建」一失败，后面的真机归档就被**跳过** → 一轮 CI 只能暴露一边的错误，
白白多花了好几轮（#19→#20→#22→#23→#24）。

→ 已给「准备真机工程 / 生成 Xcode 工程（真机）/ 归档真机构建 / 判定结果」四个步骤
加 `if: always()`：**模拟器失败也照样跑真机归档**，一轮就把两边的错误都暴露出来。
判定步骤仍会同时检查两边的产物（缺一即判失败）。