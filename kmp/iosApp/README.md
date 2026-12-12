# 时间小票 · iOS 工程（**形态 2 · 软拦截 + 计划记录**）

> **形态 2 状态（2026-12-10，W-D 改）**：iOS 侧已从「形态 1 的记账式 Shield」改造为
> **形态 2 的软拦截**：Screen Time Shield 只显示 **title / subtitle 两行 + 两枚按钮**
> （「继续」/「先记一下」），**不统计时长、不记账、不写欠条**。
> 内容由 commonMain 的 `InterceptionContentPolicy.decide()` 算好，iOS 只负责渲染。
> **形态 1 的 Swift 代码保留未删**（AGENTS 规则 2），只是不再被新链路引用。
>
> **⚠️ Windows 上无法编译 iOS。** Kotlin/Native 的 Apple target 只支持 macOS host，
> Xcode 工具链同样只存在于 macOS。本目录的一切在 Windows 上**未验证**，须在 Mac 上按下方 runbook 实测。

## 目录

| 路径 | 说明 |
| --- | --- |
| `project.yml` | XcodeGen 工程定义（4 个 target） |
| `BRIDGE.md` | Swift ↔ Kotlin 桥接契约（**唯一真源**，K6 定义 / K7 实现 / K8 补全） |
| **`RUNBOOK.md`** | **Mac 构建 + 签名 + entitlement 申请 + 验收 runbook（K8 写）** |
| `TimeReceipt/` | 主 App（bundle id `com.timereceipt.soft.ios`） |
| `ActivityMonitorExtension/` | 设备活动监控扩展（`com.apple.deviceactivity-monitor`） |
| `ShieldConfiguration/` | 屏蔽配置扩展（`com.apple.shield-configuration`） |
| `ShieldAction/` | 屏蔽动作扩展（`com.apple.shield-action`） |

4 个 target 全部使用同一个 App Group：`group.com.timereceipt.soft.ios`，
且全部启用 `com.apple.developer.family-controls` entitlement。

## Mac 构建 runbook

> **完整 runbook 见 [`RUNBOOK.md`](RUNBOOK.md)（K8 写）**：
> 前置条件、注册 4 个 App ID、Family Controls entitlement 申请指南（4 个 bundle id 逐个申请）、
> Gradle 出 framework → `xcodegen generate` → 配签名 → 构建 → 真机验收清单 → 已知坑。
>
> **⚠️ Windows 上做不了**：Kotlin/Native 的 Apple target 只在 macOS host 上编译。

### 0. 前置条件

- macOS + Xcode 15 或更高（Screen Time API 需 iOS 16+）
- XcodeGen：`brew install xcodegen`
- 付费 Apple Developer 账号，且**已为 4 个 bundle id 分别申请到**
  `com.apple.developer.family-controls` entitlement（门禁 B，见 `docs/iOS移植-统筹方案.md`）
  - `com.timereceipt.soft.ios`
  - `com.timereceipt.soft.ios.ActivityMonitorExtension`
  - `com.timereceipt.soft.ios.ShieldConfiguration`
  - `com.timereceipt.soft.ios.ShieldAction`
- 在 `kmp/` 目录下用本地 Gradle 生成 Compose framework：

  ```bash
  cd kmp
  ./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64
  # 产物：composeApp/build/bin/iosSimulatorArm64/debugFramework/ComposeApp.framework
  ```

  > device（arm64 真机）用 `linkDebugFrameworkIosArm64`，
  > 产物路径 `composeApp/build/bin/iosArm64/debugFramework/ComposeApp.framework`。
  >
  > ★ **不用手改 `project.yml`**：真机构建请用 `./scripts/build-ios.sh --device`
  > （或 `./scripts/prepare-device-project.sh iosArm64/debugFramework`），
  > 它会自动生成一份真机工程副本 `.devicebuild/`（framework 路径已换成 arm64 切片）。
  > 拿模拟器切片去做真机构建会在链接期报
  > `building for iOS but linking in object file built for iOS Simulator`。

### 1. 生成 Xcode 工程

```bash
cd kmp/iosApp
xcodegen generate
open TimeReceipt.xcodeproj
```

### 2. 配签名与 entitlements

在 Xcode 里对 **4 个 target 逐个**：

- Signing & Capabilities → Team 选你的付费账号
- Bundle Identifier 与 `project.yml` 中的保持一致（不要改，否则 entitlement 申请对不上）
- 确认已带上 `Family Controls`（App Groups + Screen Time）
- App Groups 里加入 `group.com.timereceipt.soft.ios`

### 3. 构建与运行

- Scheme 选 `TimeReceipt` → Run（先选模拟器，再上真机）
- 3 个扩展会随主 App 一起安装（Xcode 会自动嵌入 extension target）

### 4. K6 已填的部分（2026-12-09）

- **主 App**（`TimeReceipt/`）：`ComposeRootView` 改为包 `ComposeUIViewController`；
  `ScreenTimeCoordinator`（授权 / 选择 / 排监控 / 拦截 / 深链 / 事件 drain）；
  `NotificationBridge`（UNNotification + 撕票/退货两枚 action）；
  `KotlinBridge`（Swift ↔ Kotlin 桥接收口）。
- **3 个扩展**：`ActivityMonitorExtension`（阈值回调 → 记锚点 + 拼票面 + 直接下 Shield）、
  `ShieldConfiguration`（文字票面）、`ShieldAction`（撕票 deep link / 退货解拦截）。
- **Shared/`**：App Group 状态模型、监控计划、票面载荷、深链、Darwin 通知（4 个 target 各编一份）。
- **桥接契约**：`BRIDGE.md`（K7 照此写 actuals）。

### 5. K8 补的部分（2026-12-09）

- **桥接契约补全**（`BRIDGE.md` §2.1 / §3.1 / §5.2 / §5.3 同步更新）：
  - `ComposeAppHost` 由 6 个方法扩到 **9 个**（新增 `cancelNotification(json)` /
    `requestNotificationAuthorization()` / `openSettings(json)`），
    Swift `TimeReceiptHost` **逐个同步实现**（少一个 → 协议不满足 → 编译失败）；
  - `UsageThreshold` 载荷补 `trigger`（到线源权威信息）+ `appLabel`；
    Kotlin 侧在 `iosMain` 内据此判触发源（**没动 commonMain 的 Policy**）；
  - `ComposeRootView.swift` 的 `import ComposeUIViewController` 改成 `import ComposeApp`。
- **`project.yml`**：补齐 `info` / `entitlements` 的 `properties`（XcodeGen 每次 generate 都会
  重写这两个文件，不写 properties → entitlements 被写成空字典）；主 App 补上 3 个扩展的依赖
  （否则扩展不会被 embed → Screen Time 监控不工作）；静态 framework 改 `embed: false`。
- **4 份 entitlements**：内容一致且正确（family-controls + App Groups），**未改**。
- **`RUNBOOK.md`**：Mac 构建 + 签名 + entitlement 申请 + 验收清单。

### 6. 仍未验证 / 仍待补（**不要当成已跑通**）

- ⚠️ **iOS 编译 / 签名 / 真机 / Screen Time 行为全部未验证**（K6 与 K8 都在 Windows 上完成，
  Xcode 不可用；K8 只做了静态核对：YAML / plist / entitlements 一致性、两端协议方法数）。
- Live Activity（今日消费常驻）**未做**：需要第 5 个 WidgetKit target —— **明确 deferred**。
- 账单统计来源（DeviceActivityReport 快照）**未做** —— **明确 deferred**。

## 与 K 任务的衔接

- **K6**：✅ 已交付（Swift 源码 + `BRIDGE.md` 契约）——见上面 §4 / §5。
- **K7**：✅ 已交付（`composeApp/src/iosMain` 的 actuals，照 `BRIDGE.md` 的契约接回 Kotlin）。
- **K8**：✅ 静态侧闭合（契约补全 + `project.yml` + entitlements + `RUNBOOK.md`）；
  **Mac 实跑仍未做** —— 见 `RUNBOOK.md` §7 的记录表（空）。
