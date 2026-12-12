# Swift ↔ Kotlin 桥接契约（**形态 2 · 软拦截**）

> **本文件是 Swift 与 Kotlin 之间的唯一接口约定。**
> 两侧只要有一边改了签名，**必须回来改本文件**。
>
> ★ **形态 2 改名（2026-12-10，W-D）**：
> - App Group：`group.com.timereceipt.ios` → **`group.com.timereceipt.soft.ios`**
> - bundle id：`com.timereceipt.ios*` → **`com.timereceipt.soft.ios*`**（4 个 target）
> - 深链 scheme：`timereceipt` → **`timereceiptsoft`**
> - 形态 1 的契约（撕票 / 退货 / 阈值提醒）**原文保留**，标注为「形态 1（遗留）」，
>   代码也保留（AGENTS 规则 2 禁止删除），只是**形态 2 的新链路不再引用**。

---

## 0. 一页速查

| 方向 | 载体 | 位置 |
|---|---|---|
| Kotlin → Swift（能力请求） | ObjC 协议 `ComposeAppHost`（Kotlin 定义 / **Swift 实现**） | `TimeReceipt/KotlinBridge.swift` |
| Swift → Kotlin（事件上报） | Kotlin `object ComposeAppBridge`（**Kotlin 实现** / Swift 调用） | `TimeReceipt/KotlinBridge.swift` |
| 扩展 → 主 App | App Group（`group.com.timereceipt.soft.ios`）+ Darwin 通知 | `Shared/*.swift` |
| 主 App → 扩展 | 无（扩展只读 App Group） | — |

**两条方向的所有方法都只有一个 `String` 参数（JSON）**，原因见 §2.2。

---

## 1. 进程边界（先读，否则会写错架构）

```
┌───────────────────────────┐        ┌───────────────────────────┐
│ TimeReceipt（主 App）      │        │ ActivityMonitorExtension   │
│  · ComposeApp.framework    │        │  · DeviceActivityMonitor   │
│  · Swift（K6）             │        │  · 无 Kotlin 运行时        │
│  · Kotlin（K7 / W-D）      │        └───────────────────────────┘
└───────────┬───────────────┘                    │
            │  App Group（跨进程唯一通道）           │
            ▼                                    ▼
┌────────────────────────────────────────────────────────────┐
│ group.com.timereceipt.soft.ios（NSUserDefaults suite）      │
│  · 选择集合 / 监控计划 / **软拦截内容 / 判定快照** /          │
│    每 App 计数 / 事件队列 / 决策                              │
└───────────┬────────────────────────────────────────────────┘
            ▼                                    ▼
┌───────────────────────────┐   ┌───────────────────────────┐
│ ShieldConfiguration        │   │ ShieldAction               │
│  · 形态 2：title/subtitle  │   │  · 形态 2：继续 / 先记一下   │
│    + 两枚按钮               │   │                            │
└───────────────────────────┘   └───────────────────────────┘
```

★ **三个扩展都不链接 `ComposeApp.framework`**（只有主 App target 链接，见 `project.yml`）。
→ 扩展**不能**直接调 Kotlin；扩展 → Kotlin 的任何事件都必须**先落 App Group**，
主 App 起来后再转交。这条是硬约束。

★ **形态 2 的直接后果**：扩展里**跑不了 Kotlin 的判定函数**
（`InterceptionContentPolicy.shouldShow`），
所以「该不该弹」的判定数据由 **Kotlin 预先算好写进 App Group**（`ios.soft.decision`），
扩展只读不算（详见 §4.3）。

---

## 2. 方向一 · Swift → Kotlin（事件上报）

### 2.1 K7 要导出的 Kotlin 声明

放在 `kmp/composeApp/src/iosMain/kotlin/com/timereceipt/app/platform/IosBridge.kt`：

```kotlin
package com.timereceipt.app.platform

/**
 * Kotlin → Swift 的能力宿主（导出为 ObjC 协议 ComposeAppHost，**Swift 侧实现**）。
 * ★ 返回 false = **宿主不可用**，调用方必须降级。
 */
interface ComposeAppHost {
    fun showShield(json: String): Boolean          // 形态 1（遗留）
    fun postNotification(json: String): Boolean     // 形态 1（遗留）
    fun presentPicker()
    fun requestAuthorization()
    fun removeShield()
    fun openCreditPage(json: String)                // 形态 1（遗留）
    fun cancelNotification(json: String): Boolean   // 形态 1（遗留）
    fun requestNotificationAuthorization()
    fun openSettings(json: String): Boolean

    // ★ 形态 2 新增（第 10 个方法）
    fun showSoftShield(json: String): Boolean
}

/**
 * Swift → Kotlin 的事件入口（Swift 调用）。
 */
object ComposeAppBridge {
    var host: ComposeAppHost? = null

    fun onUsageThreshold(json: String)      // 形态 1（遗留）
    fun onSelectionChanged(json: String)    // 形态 2 仍用（选择集合的占位 id）
    fun onCreditDecision(json: String)      // 形态 1（遗留）
    fun onRefundDecision(json: String)      // 形态 1（遗留）
    fun openCreditPage(json: String)        // 形态 1（遗留）
    fun onNotificationAction(json: String)  // 形态 1（遗留）

    // ★ 形态 2 新增（第 7 个方法）
    fun onSoftEvent(json: String)
}
```

★ **方法数必须两端一致**：

| 协议 / 对象 | 方法数 | 对端 |
|---|---|---|
| Kotlin `ComposeAppHost`（接口） | **10** | Swift `TimeReceiptHost`（`TimeReceipt/KotlinBridge.swift`）实现 **10** 个 |
| Kotlin `ComposeAppBridge`（object） | **7** | Swift 侧实际调用 **6** 个（`onUsageThreshold` / `onSelectionChanged` / `onCreditDecision` / `onRefundDecision` / `openCreditPage` / `onSoftEvent`）；第 7 个 `onNotificationAction` 是形态 1 留下的**同义预留入口**（Swift 侧无调用方，与形态 1 一致，未改动） |

★ **不要给这些方法加 `@ObjCName`**：Kotlin 默认导出已保留方法名与参数标签。
★ `object` 在 Swift 侧是 `ComposeAppBridge.shared`。

### 2.2 为什么全部用「一个 JSON 字符串」

Kotlin 导出到 ObjC 后，选择器由方法名 + 参数名拼成；参数一多，
Swift 侧的调用写法极易与 ObjC 选择器对不上，**而 Windows 上无法编译验证**。
统一成「一个 String 参数」后：ObjC 选择器恒为 `name:`，Swift 侧恒为 `name(json: String)`。

### 2.3 线程规则

| 场景 | 线程 |
|---|---|
| Kotlin 调 Swift（`ComposeAppHost`） | **任意线程**。碰 UI 的实现必须切主线程 |
| Swift 调 Kotlin（`ComposeAppBridge`） | Swift 侧统一在**主线程**调用；Kotlin 实现需自行切到合适线程 |
| 扩展写 App Group | 扩展自身线程即可（`NSUserDefaults` 线程安全） |
| 主 App 消费事件 | 主线程（`scenePhase == .active` 时 drain） |

---

## 3. 方向二 · Kotlin → Swift（能力请求）

| Kotlin 接口方法 | Swift 实现 | 行为 |
|---|---|---|
| `showShield(json)` | `ScreenTimeCoordinator.applyShieldFromTicketJson` | **形态 1（遗留）**：票面写 App Group + `ManagedSettingsStore().shield.applications` |
| `postNotification(json)` | `NotificationBridge.post` | 形态 1（遗留） |
| `presentPicker()` | `ScreenTimeCoordinator.presentPicker` | 切主线程 → `showPicker = true` → SwiftUI `familyActivityPicker` 修饰符 |
| `requestAuthorization()` | `ScreenTimeCoordinator.requestScreenTimeAuthorization` | `AuthorizationCenter.shared.requestAuthorization(for: .individual)` |
| `removeShield()` | `ScreenTimeCoordinator.removeShield` | 清空 `ManagedSettingsStore().shield.applications` → 放行 |
| `openCreditPage(json)` | `ScreenTimeCoordinator.openCreditPage` | 形态 1（遗留） |
| `cancelNotification(json)` | `NotificationBridge.cancel(notificationId:)` | 形态 1（遗留） |
| `requestNotificationAuthorization()` | `NotificationBridge.requestAuthorization()` | 弹 UN 授权框 → 结果写回 App Group |
| `openSettings(json)` | `AppSettingsOpener.open(target:)` | 跳系统设置页 |
| **`showSoftShield(json)`** ★形态 2 | `ScreenTimeCoordinator.applySoftShield` | **先写内容进 App Group，再上盾**（见 §4.2） |

### 3.3 「拦截失败必须降级」的红线

`showSoftShield` 返回 `false` 的情形（无选择 / token 不可用 / store 不可用）时，
**Kotlin 必须降级**（否则用户静默失联）。

### 3.4 返回值语义

| 返回 | 含义 |
|---|---|
| `true` | 已提交 / 已生效（**不代表用户已看到**） |
| `false` | **没成功** → 调用方必须降级 |

---

## 4. 形态 2 · 软拦截的完整链路（**本轮的核心**）

### 4.1 内容决策层（唯一真源 · 纯 Kotlin）

文件：`kmp/composeApp/src/commonMain/kotlin/com/timereceipt/app/domain/InterceptionContent.kt`
（唯一真源：`docs/形态2-设计规格.md` §4）。

- `InterceptionContentPolicy.shouldShow(enabled, inputs)`：**该不该弹**；
- `InterceptionContentPolicy.decide(inputs)`：**弹什么**（title / body / tone / goalText）。

★ **Android 与 iOS 共用同一套决策**，只渲染分叉：
Android 是自绘悬浮窗，iOS 是系统卡片（**只能 title / subtitle 两行 + 两枚按钮**）。

### 4.2 ★ 软拦截的 Shield 生命周期（**本轮返工的核心**）

```
【安装】用户在主 App 勾选被管控应用
        → Kotlin 写决定（ios.soft.decision）→ Swift 按决定装盾
        → ManagedSettingsStore().shield.applications = {被管控的 token 集合}
        ★ 盾**常驻**：只要没被「不该再打扰」撤掉，它就一直装着

【弹出】用户每次进入被 shield 的 App
        → 系统回调 ShieldConfiguration.configuration(shielding:)
        → 扩展读 ios.soft.content 渲染 title / subtitle（内容来自 Kotlin）
        → （顺便把该 App 的「进入次数」+1）

【放行这一次】用户点「继续」或「先记一下」
        → ShieldAction: completionHandler(.close)  ← 系统关闭被管控 App = 这一次放行
        → ★★ **盾保留**（不摘 token！）→ 下次进入**还会弹**
        → 写事件到 App Group 队列 + Darwin 通知

【撤盾】只有「不该再打扰」时
        → Kotlin 的 InterceptionContentPolicy.shouldShow 判定为 false
        → 写进 ios.soft.decision 的 blocked 映射 → Swift 把该 token 摘掉
        ★ 撤盾 = 该 App 从此不再弹卡（用户也就不再被打扰）
```

★★ **红线（形态 1 的旧实现踩过，本轮已修）**：
划走时**绝不能**把 token 从 `store.shield.applications` 里摘掉 ——
摘掉之后系统**根本不会再弹卡片**，用户就变成「每小时第一次进入时停一下，之后随便进」，
「弹了多少次 / 划走率」这两个主指标被系统性稀释（形态 2 的研究假设就废了）。

★ **iOS 的「软」= 弹卡 + 放行这一次**，不是「穿透到下面的 App」
（系统没有穿透这个选项；iOS 唯一能做到的放行是 `.close` = 关闭被管控 App）。

★★ **ShieldAction 扩展拉不起主 App（平台限制，已绕开）**：
`ShieldActionDelegate` 继承 `NSObject`，**不是** `NSExtensionContextProvider`
→ 扩展里**没有 `extensionContext`**，真机 SDK 直接报 `cannot find 'extensionContext' in scope`。
**绕法**：扩展把要打开的深链写进 App Group 的 `ios.pending_deeplink` +
Darwin 通知 → **主 App 回到前台时**取走并打开（见 §7）。
★ 代价：点「先记一下」后不会**立刻**跳到写计划页，要等用户下次进主 App；
事件本身（`ios.soft.events` → Kotlin 记干预事件）**不受影响**，核心语义保留。

### 4.3 谁来「上盾」/「撤盾」

★ **平台事实**：`DeviceActivityEvent` 只有 threshold 语义，
**没有公开的「应用进入前台」事件**（Apple 文档：
`DeviceActivityEvent` 只有 `init(applications:categories:webDomains:threshold:)` 与 `includesPastActivity`，
`DeviceActivityEvent.Name` 只有 `init(rawValue:)`）。
但**「用户进入被 shield 的 App」本身就有回调** ——
`ShieldConfigurationDataSource.configuration(shielding:)` 就是那个回调。

⇒ 形态 2 的 iOS 时序：**盾常驻 → 每次进入都弹卡**（不是「整点节拍」）：

| 环节 | 谁做 | 说明 |
|---|---|---|
| 装盾 | 主 App：`ScreenTimeCoordinator.start()` / `selectionDidChange()` / `becameActive()` → `SoftArming.apply()` | 按 Kotlin 写的 `ios.soft.decision` 装（该拦的装上，该撤的撤掉） |
| 兜底重装盾 | `ActivityMonitorExtension.intervalDidStart`（整点槽位）→ `SoftArming.apply()` | 系统可能清掉 shield 设置 → 整点补装一次（**不是弹卡节拍**） |
| 弹卡片 | 系统回调 `ShieldConfiguration.configuration(shielding:)` | 读 `ios.soft.content` 渲染 title / subtitle；并把进入次数 +1 |
| 放行这一次 | `ShieldAction.handle(...)` → `.close` | **盾保留**；记事件；命中规则才撤盾 |
| 事件回流 | 主 App drain → Kotlin | `onSoftEvent` → 记 `InterventionEvent` |

★ **判定全部由 Kotlin 写**（`ios.soft.decision`），Swift 只执行。

### 4.4 ★「该撤盾」的判定链路（**Kotlin 判定 → Swift 执行**）

| 环节 | 位置 | 内容 |
|---|---|---|
| ① Kotlin 判定 | `IosSoftRuntime.blockedApps()` | 对每个被管控 App 调 `InterceptionContentPolicy.shouldShow(enabled, inputs)` → 反值 = 「该撤盾」 |
| ② Kotlin 写入 | `IosAppGroup.KEY_SOFT_DECISION` = `ios.soft.decision` | `{ enabled, hasActivePlan, limit, entryIndexThreshold, blocked: { "<下标>": true }, preparedAtMs }` |
| ③ Swift 读取 | `Shared/SoftPayload.swift` 的 `SoftDecision` | `blocked["<下标>"] == true` → 该 App 不该再弹 |
| ④ Swift 执行 | `SoftArming.apply()` → `store.shield.applications` | 该拦的装上盾；被 blocked 的**从集合里摘掉**（= 撤盾） |
| ⑤ 即时复查 | `SoftArming.isBlockedNow(index:)` | 用户正在被管控 App 里点按钮时（主 App 不在前台），用 **Kotlin 写下的时长参数**（`limit` / `dismissalSilenceMs`）+ **本地真值时间戳**（`ios.soft.dismissed_at.<i>`）做**时间比较** → 命中就立刻撤盾（`SoftArming.unshield(token:)`）。★ **不读 `cooldownMs`**（决策 2，见下） |

★ ⑤ 存在的理由：Kotlin 的 `blocked` 快照只在主 App 运行时更新，
而「连续划走达上限」这条规则恰好发生在用户点按钮的那一刻（主 App 挂起）→
不即时复查就要等最长一整个槽位。**规则参数仍然全部来自 Kotlin**，扩展只提供它才知道的真值计数。

★★ **两端判定的对齐（2026-12-12 修订）**：

| 规则 | Android | iOS |
|---|---|---|
| 冷却期 10 分钟（`COOLDOWN_MS`） | ✅ 抑制弹票 | ❌ **只作数据，不参与屏蔽判定**（决策 2） |
| 划走静默期 30 分钟（`DISMISSAL_SILENCE_MS`，到期自动恢复 = 惩罚为零） | ✅ | ✅ |
| 进入次数（`entryIndexThreshold`） | ❌ 已废除 | ❌ **已删除该分支**（字段仅保留以便解旧快照） |

- **为什么 iOS 上冷却期不抑制弹卡**（决策 2）：iOS 上「不弹卡」只有**撤盾**一条路，
  而盾**只能整点槽位重装** → 实现 10 分钟冷却的实际效果是「每小时最多一张卡」，
  既削弱「每次进入都停一下」的研究假设，又拿不到 10 分钟的粒度。
  → iOS 的弹卡节拍 = **每次进入都弹**（决策 3）。
- Swift 侧**不重写规则语义**：判定快照里带的是**时长**（`dismissalSilenceMs`），
  Swift 只做「时间戳 vs 截止时刻」的比较；语义真源仍在 commonMain 的 `SoftDecisionRules`。
- `ios.soft.shown_at.<i>`（最近一次弹出的时刻）在 iOS 上**只作数据留存**，任何判定都不读它。

★ **「撤销屏蔽 ≠ 不记录」**：撤盾之后用户仍然可以进那个 App（只是不再弹卡）；
弹卡次数与划走次数由 `ShieldConfiguration`（进入时）与 `ShieldAction`（点按钮时）分别计数，
Kotlin 侧据 `onSoftEvent` 记 `InterventionEvent`（规格 §6）。
**iOS 上撤盾之后没法再知道用户进了几次**（系统不再回调扩展）→ 这一段计数在 iOS 上是断的，
已写进 §6 的限制表。

---

## 5. 落盘约定（App Group `group.com.timereceipt.soft.ios`）

### 5.1 Kotlin 侧自有键（Kotlin 独占，Swift 只读不改）

| 键 | 含义 |
|---|---|
| `enabled` | 总开关 |
| `managed_packages` | 被管控应用（iOS 是占位 id `ios.app.<下标>`） |
| `soft_plans_v1` | 计划列表（`PlanStore`） |
| `soft_interventions_v1` | 干预事件（`InterventionLog`） |
| `soft_interception_state.*` | 每 App 的进入次数 / 连续划走次数（`InterceptionState`） |

### 5.2 iOS 平台层自有键（一律 `ios.` 前缀）

| 键 | 类型 | 写方 | 读方 |
|---|---|---|---|
| `ios.selection` | `FamilyActivitySelection` 的 JSON | 主 App | 主 App / 扩展 |
| `ios.selection_updated_at` | Int（ms） | 主 App | 主 App |
| `ios.monitor_plan` | `MonitorPlan` 的 JSON（token 列表 + 事件名→下标） | 主 App | 扩展 |
| `ios.ticket` | `TicketPayload` 的 JSON | 主 App / 扩展 | **形态 1（遗留）** Shield 票面 |
| `ios.shielded_apps` | `[String]` 的 JSON | 主 App / 扩展 | 主 App |
| `ios.grace_until` | Int（ms） | 主 App | 主 App / 扩展 |
| `ios.anchor_t0` | Int（ms） | 扩展 | 主 App |
| `ios.last_threshold_at` | Int（ms） | 扩展 | 主 App |
| `ios.pending_decision` | `PendingDecision` 的 JSON | 扩展 / 通知回调 | 主 App |
| `ios.event_queue` | `[PendingEvent]` 的 JSON（上限 64） | 扩展 | 主 App |
| `ios.authorization` | String | 主 App | 主 App |
| `ios.notification_permission` | String | 主 App | 主 App + Kotlin |
| `ios.pending_deeplink` | String（深链 URL） | ShieldAction 扩展 | 主 App |

### 5.3 ★ 形态 2 的键（**本轮新增**）

| 键 | 类型 | 写方 | 读方 | 含义 |
|---|---|---|---|---|
| `ios.soft.content` | `SoftShieldRequest` 的 JSON | **Kotlin** | ShieldConfiguration 扩展 | **内容真源**：title / body / tone / goalText / appIndex / preparedAtMs |
| `ios.soft.decision` | `SoftDecision` 的 JSON | **Kotlin** | 主 App + 3 个扩展 | 判定快照：enabled / hasActivePlan / limit / **cooldownMs** / **dismissalSilenceMs** / entryIndexThreshold（**已废弃**：进入次数不再参与判定，只保留字段以便解旧快照） / **blocked（每 App 该不该再弹）** / preparedAtMs |
| `ios.soft.events` | `[SoftEvent]` 的 JSON（上限 64） | ShieldAction 扩展 | 主 App drain → Kotlin | 软拦截事件 |
| `ios.soft.entries.<i>` | Int | ShieldConfiguration 扩展 | 扩展 + 主 App | 该 App 已弹卡次数 |
| `ios.soft.dismissals.<i>` | Int | ShieldAction 扩展 | 扩展 + 主 App | 该 App 连续划走次数 |
| `ios.soft.dismissed_at.<i>` | Int（ms） | ShieldAction 扩展 | 扩展 + Kotlin | 最近一次划走时刻（**静默期起点**，30 分钟） |
| `ios.soft.shown_at.<i>` | Int（ms） | ShieldConfiguration 扩展 | 扩展 + Kotlin | 最近一次**弹出**小票的时刻（★ **只作数据留存**，不参与屏蔽判定 —— 决策 2） |

★ `ios.soft.content` 与 `ios.soft.decision` 的**写方都是 Kotlin**：
扩展里没有 Kotlin 运行时，跑不了 `InterceptionContentPolicy`。

★ **两套划走计数并存（有意为之）**：
| 计数 | 键 | 写方 | 用途 |
|---|---|---|---|
| 扩展侧 | `ios.soft.dismissals.<i>` | ShieldAction 扩展 | **上盾判定**（扩展里没有 Kotlin，只能自己数） |
| Kotlin 侧 | `soft_interception_state.<appId>.dismiss` | Kotlin（收到事件时） | 跨端一致的计数与 UI 展示 |

主 App 把事件 drain 走之后两边会对齐；**主 App 不在前台时**扩展侧会领先（它才是设备上的真值）。

### 5.4 JSON 载荷格式（两端必须一致）

```jsonc
// SoftShieldRequest（Kotlin → Swift 的 showSoftShield；同时写进 ios.soft.content）
{ "title": "背完单词", "body": "晚上好\n先照自己写的计划做一步，再决定要不要继续",
  "tone": "GENTLE", "goalText": "背完单词", "appIndex": 3, "preparedAtMs": 1767225600000 }

// SoftDecision（Kotlin → 扩展；写进 ios.soft.decision）
// ★ blocked = 「该由 Kotlin 判定、Swift 只执行」的那条通道：下标 → 该不该再弹（true = 撤盾）
{ "enabled": true, "hasActivePlan": true, "limit": 3, "entryIndexThreshold": 2,
  "blocked": { "0": true, "3": false }, "preparedAtMs": 1767225600000 }

// SoftEvent（Swift → Kotlin 的 onSoftEvent）
{ "kind": "dismissed" | "recordPlan", "appId": "ios.app.3",
  "appLabel": "背单词", "atMs": 1767225600000, "tone": "GENTLE" }
```

★ `tone` 取值与 Kotlin 的 `Tone` 枚举名逐字一致：`GENTLE` / `FIRM`。
★ `kind` 取值：`dismissed`（点「继续」）/ `recordPlan`（点「先记一下」）。

---

## 6. 与 Android 的语义差异（形态 2 版）

| 能力 | Android | iOS | 影响 |
|---|---|---|---|
| 载体 | 无障碍悬浮窗（自绘小票，可换行、可手写体） | **Screen Time Shield**（系统卡片） | iOS 只有 title / subtitle 两行 + 两枚按钮 |
| 触发 | 进入被管控 App 的窗口事件 | **盾常驻 → 每次进入都弹卡片** | 频次与 Android 一致；差别在 iOS 的卡片由系统托管、只能两行字 |
| 「应用进入前台」事件 | 有 | **没有公开 API**（但「进入被 shield 的 App」有回调 = ShieldConfiguration） | iOS 靠**盾常驻**实现「每次进入都拦」 |
| 划走 | 点卡外（穿透）/ 点「知道了」 | 点 Shield 的主按钮「继续」→ 系统关闭被管控 App | iOS 没有「穿透」，只有「这一次放行」；**盾保留 → 下次进入还会弹** |
| 写计划 | 浮窗内输入 | **Shield 无输入框** → deep link 回主 App | iOS 的一键写计划要回主 App |
| 时长统计 | 有（5 秒 tick） | **无** | iOS 取不到实时前台时长 → 干预事件里 `reenteredWithin30s` 恒为 false |
| 跨端可比的指标 | 弹了多少次 / 划走了多少次 | 同左 | 规格 §1 的主指标「划走率」两端可比 |
| 商品名 | 包名 → `PackageManager` | token 不透明；只有 Shield 上下文能拿到 `Application.localizedDisplayName` | 显示名只能兜底「被管控 App」 |
| 商品选择 | 自绘可搜索勾选 | `FamilyActivityPicker` | iOS 只能走系统选择器 |

★ **形态 2 的硬限制（写进规格 §8）**：iOS 上**干预效果数据取不到实时数据**，
跨端能比的只有「弹了多少次、划走了多少次」。

---

## 7. 深链约定（形态 2）

| 项 | 值 |
|---|---|
| 深链 scheme | `timereceiptsoft`（形态 2 改名，与形态 1 的 `timereceipt` 区分） |
| 深链 · 写计划 ★形态 2 | `timereceiptsoft://plan`（用户点「先记一下」→ 回主 App 写计划） |
| 深链 · 撕票（遗留） | `timereceiptsoft://credit?app=<id>&trigger=<trigger>&grace=<minutes>` |
| 深链 · 退货（遗留） | `timereceiptsoft://refund?app=<id>` |

★ **打开时机（形态 2 的降级）**：ShieldAction 扩展**拿不到 `extensionContext`**（见 §4.2）→
它不直接 `open(url)`，而是把 URL 写进 App Group 的 `ios.pending_deeplink`，
主 App 回到前台时（`ScreenTimeCoordinator.consumePendingDeepLink()`）取走并打开。

---

## 8. 本轮（W-D）改动清单

1. `iosMain/platform/IosSoftInterceptionPort.kt`：**新增** —— 形态 2 的 iOS actual
   （写内容 → 请求 Shield → 撤盾）。
2. `iosMain/platform/IosSoftRuntime.kt`：**新增** —— 算内容 + 写判定快照 + 记干预事件。
3. `iosMain/platform/IosBridge.kt`：`ComposeAppHost` 9 → **10** 个方法（加 `showSoftShield`），
   `ComposeAppBridge` 6 → **7** 个方法（加 `onSoftEvent`）。
4. `iosApp/Shared/SoftPayload.swift`、`SoftSlots.swift`：**新增** —— 形态 2 的共享模型与槽位。
5. `iosApp/ShieldConfiguration`：内容改读 `ios.soft.content`，按钮改「继续 / 先记一下」。
6. `iosApp/ShieldAction`：两枚按钮都撤盾 + 写事件队列。
7. `iosApp/ActivityMonitorExtension`：整点槽位 → `SoftArming.apply` 上盾。
8. bundle id / App Group / scheme 统一改名（4 个 target + 4 份 entitlements + 4 份 Info.plist）。
9. ★ **返工（2026-12-10，root 复核后）**：修掉「划走即撤盾」的缺陷 ——
   - `ShieldAction` 的两枚按钮改成 **只放行这一次**（`completionHandler(.close)`），**盾保留**；
   - 撤盾只发生在「不该再打扰」时：**Kotlin 判定 → `ios.soft.decision.blocked` → Swift 执行**；
   - `SoftArming` 重写：装盾按 Kotlin 的决定、撤盾按 `blocked`；去掉 30 分钟冷却（它与「每次进入都弹」冲突）；
   - `SoftDecision` 加 `entryIndexThreshold` 与 `blocked`；`ShieldConfiguration` 记「进入次数」并即时复查；
   - `ScreenTimeCoordinator.applySoftShield`：`appIndex == nil` → 按 Kotlin 的决定维护盾集合。

---

## 9. 未验证（**必须在 Mac 上实测**）

- ⛔ **iOS 编译 / 签名 / 真机行为全部未验证**（Windows 上 Kotlin/Native 的 Apple target 不编译）。
- ⛔ `DeviceActivity` 的**整点槽位回调**（`intervalDidStart` 每小时触发）未在真机验证。
- ⛔ `ShieldConfiguration` 扩展读 `ios.soft.content` 的**跨进程可见性**未验证
  （Kotlin 侧已 `synchronize()`，Swift 侧也在上盾前再写一次，但没在设备上确认过）。
- ⛔ Shield 的两枚按钮在 `ShieldAction` 里的**实际回调顺序**未验证。
- ⛔ **盾常驻 + 每次进入都弹**未在真机验证：同一小时内连续进入 3 次是否真的弹 3 次卡片（RUNBOOK F17）。
- ⛔ `.close` 的实际效果（关闭被管控 App 且**保留** shield 设置）未在真机验证。
- ⛔ 「Kotlin 写 blocked → 扩展撤盾」的跨进程通道未验证（Kotlin 侧已 `synchronize()`）。
