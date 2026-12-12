# 时间小票 · iOS 构建与验收 runbook（**形态 2**）

> **⚠️ 本文件描述的全部步骤只能在 macOS 上执行。**
> Kotlin/Native 的 Apple target 只支持 macOS host（`composeApp/build.gradle.kts` 里用
> `hostIsMac` 守卫），Xcode 工具链也只存在于 macOS。
> **本文件是在 Windows 上写的 —— 一行都没在 Mac 上跑过**（见 §7 记录表）。
>
> ★ **形态 2（2026-12-10，W-D）**：iOS 侧已改成「软拦截 + 计划记录」，
> 验收清单见 **§5.1**（F1..F16）；bundle id / App Group 已全部改名，**entitlement 要按新 id 重新申请**（见 §2.1）。

---

## 0. 硬约束（先读，否则会白折腾）

| # | 约束 | 后果 |
|---|---|---|
| 1 | **Windows / Linux 上做不了**（编译、签名、装真机都不行） | 一切 iOS 结论都只能标「未验证」 |
| 2 | `ComposeApp.framework` 是**静态** framework（`composeApp/build.gradle.kts` 里 `isStatic = true`） | `project.yml` 里必须 `embed: false`；塞进 App 的 Frameworks 目录是错的 |
| 3 | `xcodegen generate` **每次都会重写** `TimeReceipt/Info.plist` 与 4 份 `*.entitlements` | 改这两个文件的内容要改 `project.yml` 的 `properties`，否则下次 generate 就被抹掉 |
| 4 | 主 App **必须依赖** 3 个扩展（`project.yml` 的 `dependencies`） | 不依赖 → 扩展不会被 embed → 装上去的 App 里没有 DeviceActivity 监控扩展 → **Screen Time 监控完全不会工作** |
| 5 | 4 个 target **都要**签名 | 扩展签不下来 → 主 App 也装不上（`.appex` 必须已签名才能嵌入并安装） |
| 6 | 4 个 App ID 都要开 **Family Controls** + **App Groups** | 少一个 → 那个 target 配不出描述文件 → 签名失败 |

---

## 1. 前置条件

| 项 | 要求 | 备注 |
|---|---|---|
| 系统 | macOS（Sonoma 及以上更稳） | Windows/Linux 不行 |
| Xcode | 15 或更高（**建议 16+**） | Xcode 16 起 Capabilities 里有 `Family Controls (Development)` 选项 |
| Apple 账号 | **付费** Apple Developer Program（个人或公司，US$99/年） | 免费账号**不能**用 Screen Time API，也配不出描述文件 |
| XcodeGen | `brew install xcodegen` | `xcodegen --version` 能跑通即可 |
| JDK | 21 | 与仓库根 `build.gradle.kts` 里钉的 Kotlin 版本配套 |
| 仓库路径 | 建议放**纯 ASCII 路径** | 中文路径在 Windows 上会让 Gradle 的 `@argfile` 乱码（见根 `AGENTS.md` 规则 6）；Mac 上一般没事，但保持一致省心 |

---

## 2. 注册 4 个 App ID（**前置**，约 10 分钟）

入口：<https://developer.apple.com/account/resources/identifiers/list> → `Identifiers` → `+` → `App IDs`。

要注册 4 个（**bundle id 一个字都不能改**，申请与描述文件都按它走）：

| # | Bundle ID | 类型 |
|---|---|---|
| 1 | `com.timereceipt.soft.ios` | App |
| 2 | `com.timereceipt.soft.ios.ActivityMonitorExtension` | App Extension |
| 3 | `com.timereceipt.soft.ios.ShieldConfiguration` | App Extension |
| 4 | `com.timereceipt.soft.ios.ShieldAction` | App Extension |

每个 App ID 都要开两个能力（`App IDs` → 点进去 → `Capabilities` 标签页）：

- ✅ **Family Controls**
- ✅ **App Groups** → 加入 `group.com.timereceipt.soft.ios`（4 个 App ID **都要加同一个**组）

> ★ 4 个 App ID 都要 App Group：主 App 与 3 个扩展靠它共享选择集合、监控计划、票面、事件队列
> （`Shared/AppGroupState.swift`）。漏一个 → 那个扩展读不到数据 → 监控/拦截静默失效。

### ⚠️ 2.1 形态 2 换 bundle id 的后果（**第一天就要处理**）

形态 2 是**新 App**，bundle id 与 App Group 全部改名：

| 项 | 形态 1（已作废） | 形态 2（当前） |
|---|---|---|
| 主 App | `com.timereceipt.ios` | **`com.timereceipt.soft.ios`** |
| 3 个扩展 | `com.timereceipt.ios.*` | **`com.timereceipt.soft.ios.*`** |
| App Group | `group.com.timereceipt.ios` | **`group.com.timereceipt.soft.ios`** |
| 深链 scheme | `timereceipt` | **`timereceiptsoft`** |

→ **entitlement 按新 bundle id 走一遍配置**（主 App + 3 个扩展）
（**开发期**用 Xcode 自动签名 → 它会**自动**给这 4 个 App ID 启用 Family Controls
并自动请求描述文件，**不需要手动提交申请**；
只有**上架分发（Distribution）**才需要逐个提交、等 Apple 审批）。

★ **2026-12-10 修正**：本文件早先写的是「必须逐个申请 4 份、第一天全交上去」——
那是**上架阶段**的要求，**本项目不上架**，所以那句不适用。
Apple 官方《Configuring Family Controls》原文：
"If you use automatic signing, Xcode automatically enables Family Controls for your
App ID in Certificates, Identifiers & Profiles and requests a new provisioning
profile for your app."

→ 本项目真正的硬门槛只有一个：**付费 Apple Developer Program 账号**
（免费 Personal Team 拿不到 Family Controls entitlement，Apple 明确标注无例外）。
## 3. Family Controls entitlement 申请指南

### 3.1 开发期（本地跑真机）：**不需要**单独申请审批

Apple 官方文档（*Configuring Family Controls*）原文：

> "Xcode automatically updates your app target's entitlements file to include the
> `com.apple.developer.family-controls` entitlement key set to **true**, and you can access
> the entitlement through the Apple Developer Program **during development**."
>
> "If you use automatic signing, Xcode automatically enables Family Controls for your app's
> App ID in Certificates, Identifiers & Profiles and requests a new provisioning profile."

也就是说：

- 本仓库 4 份 entitlements 里写的 `com.apple.developer.family-controls = true` **就是开发期正确取值**；
- 用 Xcode 的**自动签名**时，Xcode 会自动给对应 App ID 开能力并重签描述文件 →
  **本地跑真机不用等 Apple 审批**；
- 前提是 §2 的 4 个 App ID **都已注册**，且 App Group 与 Family Controls 能力都已勾上。

### 3.2 上架期（TestFlight / App Store）：必须申请「distribution」版本

Apple 官方文档同一页：

> "To distribute your app, you need an entitlement that enables distribution. When you submit
> your app to TestFlight and the App Store, **request permission** to use the
> `com.apple.developer.family-controls` entitlement. ... If your app includes a Screen Time
> API app extension, **submit the same request for the extension**."

#### 3.2.1 提交入口

- 主入口：<https://developer.apple.com/contact/request/family-controls-distribution>
- 备用：开发者后台右上角 `Contact us` → 选 `Family Controls` 相关主题

#### 3.2.2 **4 个 bundle id 逐个申请**

官方明确要求「扩展也要单独提交同样的申请」，所以是 **4 份申请**，不是 1 份：

| 序号 | 申请时填的 Bundle ID | 备注 |
|---|---|---|
| 1 | `com.timereceipt.soft.ios` | 主 App |
| 2 | `com.timereceipt.soft.ios.ActivityMonitorExtension` | DeviceActivity 监控扩展 |
| 3 | `com.timereceipt.soft.ios.ShieldConfiguration` | Shield 票面扩展 |
| 4 | `com.timereceipt.soft.ios.ShieldAction` | Shield 动作扩展 |

#### 3.2.3 表单怎么填（避免被退回来）

| 字段 | 建议填法 |
|---|---|
| App 名称 | `时间小票`（与 App 的 `CFBundleDisplayName` 一致） |
| Bundle ID | 上表逐个填 |
| 用途说明 | 见下方模板 |
| 联系人 / 电话 / 邮箱 | 真实可联系的（审核会打电话核实） |
| 公司 | 个人账号留空 / 按注册信息填 |
| 网站 | 没有就留空（不影响） |

用途说明模板（可直接改用）：

> 本 App 是一个**个人自我管理**工具（self-use / individual authorization，非家长管控）。
> 用户为自己设置「每日额度」与「单笔限额」；当某个 App 的使用时长到达上限时，
> App 会通过 Screen Time API（DeviceActivity / ManagedSettings / Shield）提醒用户，
> 用户可以写「赊账备注」延长一段时间，或选择「退货」放弃本次使用。
> 全部数据只保存在本机（App Group），不上传服务器、不用于广告与画像。

#### 3.2.4 审批周期与排期

- **周期不可控**：人工审核，短则几天，长则数周；
  → **第一天就把 4 份申请全交上去**，别等到要上架才提；
- 4 份可以**分别提交**，互不阻塞；
- 被拒会收到邮件说明原因，改完可以重提（重新排期）。

#### 3.2.5 **漏报一个 target 会怎样**（重点）

不是「只坏一个扩展」，而是**整条链断**：

1. 没申请的 bundle id → 后台拿不到带 distribution 的 Family Controls 的描述文件；
2. → 该 target **签名失败**（`Provisioning profile doesn't support the Family Controls capability`）；
3. → 扩展没签好就**没法嵌入**主 App → **主 App 也装不上**（`.appex` 必须已签名）；
4. → 即使强行装上，Screen Time 监控 / Shield 也会因为缺 entitlement 而**不工作**。

> ✅ 检查办法（§5 之前先做一遍）：

> ```bash
> # 在 developer.apple.com → Profiles 里，确认这 4 个 App ID 都有含 Family Controls 的描述文件
> # 或在 Xcode 里：每个 target → Signing & Capabilities → 勾上 Family Controls 后看 Profile 是否变绿
> ```

---

## 4. 构建流程（Mac 上按顺序做）

### 4.1 Gradle 出 `ComposeApp.framework`

```bash
cd <repo>/kmp

# 模拟器（Apple Silicon Mac）
./gradlew :composeApp:linkDebugFrameworkIosSimulatorArm64

# 真机
./gradlew :composeApp:linkDebugFrameworkIosArm64
```

产物位置：

| 目标 | 路径 |
|---|---|
| 模拟器 | `kmp/composeApp/build/bin/iosSimulatorArm64/debugFramework/ComposeApp.framework` |
| 真机 | `kmp/composeApp/build/bin/iosArm64/debugFramework/ComposeApp.framework` |

> ★ `project.yml` 里默认写的是**模拟器**路径。**不要手改**，改用脚本：
> `./scripts/build-ios.sh --device` 会调 `prepare-device-project.sh`
> 生成真机工程副本（`.devicebuild/`，framework 路径自动换成 arm64 切片）。
> 手改 / 不换切片 → 链接期报
> `building for iOS but linking in object file built for iOS Simulator`。
>
> ★ 静态 framework → `embed: false`（**不要**改成 true）。
>
> ★ Gradle 首次跑要下 Kotlin/Native 依赖（几百 MB），网速慢时耐心等，别中途 Ctrl-C。

### 4.2 生成 Xcode 工程

```bash
cd <repo>/kmp/iosApp

# 模拟器工程
xcodegen generate
open TimeReceipt.xcodeproj

# ★ 真机工程（framework 换成 arm64 切片；副本在 .devicebuild/）
./scripts/prepare-device-project.sh iosArm64/debugFramework
cd .devicebuild && xcodegen generate && open TimeReceipt.xcodeproj
```

> ★ `xcodegen generate` 会**重写** `TimeReceipt/Info.plist` 与 4 份 `*.entitlements`，
> 内容取自 `project.yml` 的 `properties` → 改这两个文件请改 `project.yml`。
> （K8 已把 `properties` 补全：generate 前后两个文件**逐字节等价**。）

### 4.3 配签名（**4 个 target 逐个**）

在 Xcode 里依次选中 `TimeReceipt` / `ActivityMonitorExtension` / `ShieldConfiguration` /
`ShieldAction` 这 4 个 target，各自：

1. `Signing & Capabilities` → `Team` 选你的付费账号；
2. 勾 `Automatically manage signing`；
3. `Bundle Identifier` 与 §2 的表**逐字一致**（不要改，改了 App ID 对不上）；
4. 确认 `Family Controls` 与 `App Groups`（`group.com.timereceipt.soft.ios`）都在；
5. `Provisioning Profile` 变绿（有 `Profile` 且包含上面两个能力）→ 通过；
   报 `Provisioning profile doesn't support the Family Controls capability`
   → 回后台给**这个** App ID 勾上 Family Controls，然后重新 `Manage Profiles`。

### 4.4 构建与运行

```bash
# 命令行构建（可选，先确认 4 个 target 都能过）
# ★ 真机：工程在 .devicebuild/（framework 已是 arm64 切片）
xcodebuild -project .devicebuild/TimeReceipt.xcodeproj -scheme TimeReceipt -destination 'generic/platform=iOS' build
```

- Scheme 选 `TimeReceipt` → Run；
- 第一次先跑**模拟器**（Screen Time API 在模拟器上支持有限，见 §6）；
- 装**真机**：Xcode 直接 Run → 会一并装主 App + 3 个扩展；
- 装完先自检：`设置 → 通用 → VPN 与设备管理` 里应能看到本 App 的描述文件。

---

## 5. 功能验收清单（真机；状态列留给 K9 / K12 填）

| # | 功能 | 操作 | 期望 | 状态 |
|---|---|---|---|---|
| 1 | Screen Time 授权 | 首次启动 → 授权 | 系统弹「允许使用屏幕使用时间？」→ 允许后 App 内显示已授权 | |
| 2 | 应用选择 | 商品 Tab → 去选择 | 弹出系统 `FamilyActivityPicker` | |
| 3 | 选择落盘 | 选完退出再进 | 选择仍在（App Group 生效） | |
| 4 | 阈值回调 | 把额度调到 1 分钟，用满 | 扩展回调 → Shield 拦下 → 主 App 收到事件 | |
| 5 | 到线源正确 | 分别测「今日额度」与「单笔限额」 | 通知/票面里的额度类型与实际到线的那个一致（**K8 补的 trigger 链路**） | |
| 6 | Shield 票面 | 被拦时看屏幕 | 显示票面（标题 + 副标题） | |
| 7 | 撕票 | Shield 上点「撕票」 | 深链 `timereceiptsoft://credit` → 回主 App 进撕票页 | |
| 8 | 退货 | Shield 上点「退货」 | 解除拦截 + 写退货单 | |
| 9 | 小票通知 | 到线且拦截不可用 | 收到通知（两枚按钮：撕票 / 退货） | |
| 10 | **撤通知** | 撕票或退货后 | 通知中心里那条小票**消失**（K8 补的 `cancelNotification`） | |
| 11 | **通知授权** | 界面「去授权」 | 弹系统通知授权框；同意后界面显示已授权（K8 补的 `requestNotificationAuthorization`） | |
| 12 | **跳设置页** | 永久拒绝后点「去设置」 | 跳到本 App 的设置页（iOS 16+ 直达通知栏）（K8 补的 `openSettings`） | |
| 13 | 额度快照 | 界面「今日」 | 数字随时间涨（iOS 上是锚点相对量近似，见 `BRIDGE.md` §6） | |

> ★ 12/13 之外，第 5 条是 **K8 专门补的**（Swift 上报 `trigger` → Kotlin 据此判触发源）；
> 第 10/11/12 条也是 K8 补的三个宿主方法（`cancelNotification` /
> `requestNotificationAuthorization` / `openSettings`）。

### 5.1 ★ 形态 2 验收清单（**软拦截 + 计划记录**；状态列留给 Mac 上执行的人填）

| # | 功能 | 操作 | 期望 | 状态 |
|---|---|---|---|---|
| F1 | bundle id 一致 | Xcode 里看 4 个 target 的 Bundle Identifier | 分别是 `com.timereceipt.soft.ios` + 三个 `.ActivityMonitorExtension` / `.ShieldConfiguration` / `.ShieldAction` | |
| F2 | App Group 一致 | 4 个 target 的 Signing & Capabilities | 都加了 `group.com.timereceipt.soft.ios` | |
| F3 | 授权 | 首次启动 | 弹出屏幕使用时间授权框；允许后 App Group 的 `ios.authorization` = `approved` | |
| F4 | 选择 | 选几个 App | 系统 `FamilyActivityPicker` 正常；`ios.monitor_plan` 里有 token | |
| F5 | **内容真源** | 主 App 里写一条计划（写满 40 字），进入被管控 App | 卡片 **title = 计划文本**、**subtitle = 时段短语 + 引导语**（= Kotlin 的 `InterceptionContentPolicy.decide()` 的输出，不是 Swift 自己拼的） | |
| F6 | **时段短语** | 改设备时间到早上 / 中午 / 下午 / 晚上各试一次 | title / subtitle 的时段词随小时变（早上好 / 中午了 / 下午了 / 晚上好） | |
| F7 | 语气档位 | 连续划走 1 次后再触发 | 语气切到 FIRM（内容更硬） | |
| F8 | **划走（只放行这一次）** | 卡片上点「继续」 | ① 被管控 App **被系统关闭**（= 这一次放行，不困住用户）；② **盾保留**（`ios.shielded_apps` 仍含该 App）；③ 记一次划走（`ios.soft.dismissals.<i>` +1）；④ 主 App 回前台后 `soft_interventions_v1` 多一条 `dismissed=true` | |
| F9 | **先记一下** | 卡片上点「先记一下」 | ① 同样只放行这一次（**盾保留**）；② 回到主 App（深链 `timereceiptsoft://plan`）；③ 事件记 `dismissed=false` | |
| F10 | **不再打扰** | 连续划走 3 次 | Kotlin 的 `shouldShow` 判定为 false → `ios.soft.decision.blocked["<i>"]=true` → Swift **撤盾** → 第 4 次进入不再弹卡 | |
| F11 | 无计划时不打扰 | 没有进行中的计划 + 已进入 2 次 | 同 F10：判定为 false → 撤盾 → 不再弹卡 | |
| F12 | 总开关 | 关掉总开关 | 全部撤盾（`ios.soft.decision.enabled` = false → `blocked` 全 true） | |
| F13 | 跨端一致 | 同一小时、同一计划，Android 与 iOS 各触发一次 | **两端的 title / body 完全一致**（同一套 Kotlin 决策） | |
| F14 | 事件回流 | 划走后回主 App | Kotlin 侧 `InterventionLog` 多一条记录，界面「今天」页的划走率随之变化 | |
| F15 | **每次进入都弹** | 连续进入被管控 App 3 次（同一小时内） | **弹 3 次卡片**（盾常驻 → 系统的 shield 机制每次进入都弹）；没有「每小时只弹一次」的限制 | |
| F16 | 形态 1 残留 | 检查 App Group | 没有 `ios.ticket` 的旧票面被渲染（形态 2 只读 `ios.soft.content`） | |
| F17 | ★ **本轮返工的核心验收点** | 同一小时内连续进入被管控 App 3 次，每次点「继续」 | **弹 3 次卡片**（第 1/2/3 次都弹）；第 4 次进入**不再弹**（连续划走达上限 → 撤盾） | |
| F18 | 撤盾通道 | 连续划走 3 次后 dump App Group | `ios.soft.decision` 的 `blocked` 里该下标为 `true`；`ios.shielded_apps` 里**不再**有该 App | |

> ★ **F5 / F6 / F7 / F13 是内容侧的核心**：它们验证「Shield 的文字**来自 Kotlin**」，
> 而不是 Swift 自己拼的。核对方法：把 `ios.soft.content` 的内容 dump 出来
> （`UserDefaults(suiteName: "group.com.timereceipt.soft.ios")`）与卡片上的文字逐字比对。
>
> ★ **F15 / F17 / F18 是 Shield 生命周期的核心**（2026-12-10 返工）：
> **盾常驻 → 每次进入都弹卡 → 按钮只放行这一次 → 只有「不该再打扰」才撤盾**。
> 形态 1 的旧实现犯过「划走就撤盾」的错（用户之后再进就再也不弹），
> 会把「弹了多少次 / 划走率」两个主指标稀释掉 —— **F17 就是防这个回归的**。
> 生命周期与判定链路的完整说明见 [`BRIDGE.md`](BRIDGE.md) §4.2 / §4.4。

---

## 6. 已知坑 / 预期行为

| 现象 | 原因 | 怎么办 |
|---|---|---|
| 模拟器上 Screen Time 授权弹不出来 / 监控不回调 | 模拟器对 Screen Time API 支持有限 | **以真机为准**；模拟器只验 UI 与桥接 |
| 主 App 不在前台时收不到提醒 | iOS 平台限制：事件先落在 App Group，下次启动才 drain | 属预期（`BRIDGE.md` §4） |
| 额度数字「跳」着涨 | iOS 没有 tick，只有阈值回调的锚点相对量 | 属预期（`BRIDGE.md` §6） |
| 通知点了没反应 | iOS 后台通知 action **不能**拉前台 UI | 点通知**正文**回主 App（`BRIDGE.md` §7） |
| 退不掉的 App Group 数据 | 扩展读不到 `ios.monitor_plan` | 检查 4 个 App ID 的 App Groups 是否都加了同一个组 |
| actool 报找不到 `AppIcon` | 仓库里没有 `Assets.xcassets` | 只是**警告**，不挡构建；要真图标就自建资产目录 |
| 嵌入 framework 后启动崩 | 静态 framework 被 `embed: true` 塞进 Frameworks 目录 | 改回 `embed: false`（见 §0 第 2 条） |
| 改完 Info.plist / entitlements 又变回去 | `xcodegen generate` 重写它们 | 改 `project.yml` 的 `properties`（§0 第 3 条） |
| 扩展没被装上 | 主 App 没依赖扩展 | `project.yml` 的 `dependencies` 补 3 个 target（§0 第 4 条） |

---

## 7. 构建 / 验收记录（**未填：全程在 Windows 上，Mac 上一次没跑过**）

| 日期 | 环境（macOS / Xcode / iOS 版本） | 步骤 | 结果 | 备注 |
|---|---|---|---|---|
| — | — | — | **未验证** | 在 Windows 上只做了静态核对（YAML / plist / entitlements 一致性、契约方法数、bundle id / App Group 一致性） |
| — | — | 形态 2 的 §5.1 清单（F1..F16） | **未验证** | 形态 2 的 iOS 侧全部未在 Mac 上编译过、未在真机跑过 |

---

## 8. 明确 deferred（本轮**不做**，不影响上面任何一步）

| 项 | 要做什么 | 为什么现在不做 |
|---|---|---|
| **Live Activity（今日消费常驻）** | 新增**第 5 个 target**：`WidgetKit` 扩展（bundle id `com.timereceipt.soft.ios.LiveActivity`）+ 第 5 份 entitlements + Info.plist + `project.yml` 条目 | 要多一个 App ID 与一份 entitlement 申请；且 Live Activity 的数据源（今日累计）在 iOS 上还是「锚点相对量」近似 |
| **DeviceActivityReport 账单快照** | 用 `DeviceActivityReport` 拿真实用量，做账单真源 | 需要 `DeviceActivityReport` 扩展 target；比锚点相对量准，但要重做用量口径 |

两者都不阻塞 Screen Time 拦截主链路，可作为独立任务排期。

---

## 9. 相关文件

| 文件 | 说明 |
|---|---|
| `project.yml` | XcodeGen 工程定义（4 个 target） |
| `BRIDGE.md` | Swift ↔ Kotlin 桥接契约（**唯一真源**） |
| `TimeReceipt/` | 主 App Swift 源码 |
| `ActivityMonitorExtension/` `ShieldConfiguration/` `ShieldAction/` | 3 个扩展 Swift 源码 |
| `Shared/` | App Group 状态模型 / 监控计划 / 票面载荷（4 个 target 各编一份） |
| `../composeApp/src/iosMain/` | Kotlin 侧的 iOS actual（含 `ComposeAppHost` **10** 个方法、`ComposeAppBridge` **7** 个方法） |
| `Shared/SoftPayload.swift` `Shared/SoftSlots.swift` | **形态 2**：软拦截内容 / 判定快照 / 每 App 计数 / 上盾逻辑 / 整点槽位 |
