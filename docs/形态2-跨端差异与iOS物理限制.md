# 形态 2 · 跨端行为差异与 iOS 物理限制（root 拍板记录）

> 2026-12-10 root。W-D 返工时上报了两个「物理上做不到」的要求，root 逐条拍板。
> 这份文档是**实现口径的唯一真源**，两端的 Worker 都按它写。

## 一 · 核心行为：两端的「软拦截」不是同一件事

导师的假设是「**进入时给一个稍作停顿**，能否阻止停不下来」。
Android 与 iOS 达成这个效果的方式**在平台层面就不同**，不是实现取舍：

| | Android | iOS |
| --- | --- | --- |
| 能不能让 App 先不启动 | **不能**（无障碍只能看到 App 已经起来了） | **能**（Shield 拦在 App 启动前） |
| 拦截载体 | 自绘小票浮窗（盖在上面） | 系统 Shield 卡片（App 根本没起来） |
| 用户点「划走」后 | **穿透**回下面的 App，继续用 | **关闭**被管控 App（`ShieldActionResponse.close`） |
| 下次进入 | **还会弹**（浮窗常驻逻辑，每次进入都判一次） | **还会弹**（盾常驻，每次进入系统都回调配置） |

★ **iOS 端的干预强度天然强于 Android**：
Android 是「App 已经开了，盖一张卡」，iOS 是「App 根本起不来」。
这一点在写报告时必须讲清楚，否则两端的「划走率」不可直接比较。

## 二 · 决策 1：iOS 的「划走」= 关闭被管控 App（无法只盖卡）

### 约束
`ShieldActionResponse` 只有三个值：

- `.close`：系统**关闭**当前被管控 App
- `.defer`：推迟响应，**屏蔽重新绘制 UI**（盾仍在，App 仍然被拦）
- `.none`：不执行任何动作

iOS **没有** Android 那种「浮窗不挡触摸、点击穿透到下面的 App」的形态。
用 `.defer` 的话用户会**继续被拦在门外** → 违反「软拦截不困住用户」的红线。

### 拍板
**iOS 端用 `.close`**：
- 用户点「继续」/「先记一下」→ 系统关闭被管控 App → 用户回到桌面
- 这在 iOS 上是**唯一**既不放行又不困住用户的语义
- **代价**：用户被「踢出」App，体验上比 Android 的「穿透继续用」更硬
- **必须在弹窗文案里说清楚**：副标题要写「退出这个 App」而不是含糊的话

### 记录口径
「划走」= 用户主动点了按钮（`dismissed=true`，`userInitiated=true`）。
被系统关闭 App **不等于**用户被劝退 —— 用户是自己点的按钮。

## 二 · ★ iOS 端被钉在 iOS 26+（2026-12-12 新增，物理限制）

Compose Multiplatform 1.11.1 的 iOS 产物（`compose.ui` / uikit）里
`CMPLayoutRegion.o` 引用了 **iOS 26 才有的** UIKit 类
（`UIViewLayoutRegion` = `UIView.LayoutRegion`，Apple 文档：iOS 26.0+）：

- 用 iOS 18.5 SDK（Xcode 16.4）链接 → `Undefined symbols for architecture arm64:
  "_OBJC_CLASS_$_UIViewLayoutRegion"`
- `.tbd` 里的符号带 `min-os: 26.0` → 部署目标低于 26 也一样找不到
  → **部署目标必须 ≥ 26.0**

⇒ **iOS 端需要 Xcode 26+ + iOS 26+ 的设备。**

★ **代价（必须写进报告）**：iOS 端的数据**只能采自 iOS 26**，
而 iOS 26 恰好是「Screen Time API 有已知回归」的版本（见 §八），
原定的「用 iOS 18/19 交叉验证」**无法执行**
→ **iOS 端数据可靠性本身是一个研究风险点**；Android 端不受影响。

★ 若将来要让 iOS 端跑在 iOS 18/19 上，只能**降 Compose Multiplatform 版本**
（及其配套的 Kotlin/AGP），那是另一个规模的工作，且会动到 commonMain 代码。

---

## 三 · 决策 2：「不再打扰」的唯一实现点是撤盾，不是空文案卡

### 约束
「弹卡」⟺「该 App 被 shield」。`ShieldConfiguration` **没有**「返回一张不显示内容的卡」
这种接口 —— 只能返回空文案/空按钮，但那**仍然是一张卡**，用户照样被打断。

### 拍板
**「不再打扰」= Kotlin 判定该 App 不该再弹 → Swift 撤掉这个 App 的盾。**

- 判定真源仍在 Kotlin（commonMain 的 `InterceptionContentPolicy.shouldShow`）
- 判定结果写进 App Group（`ios.soft.decision` → `blocked` 映射）
- Swift 侧只有一条删除路径：`SoftArming.unshield(token:)`，
  且**只被「规则命中」的两处调用**（ShieldAction / ShieldConfiguration）
- ⚠️ 因此**冷却期不再抑制弹卡**（冷却期与「每次进入都弹」直接冲突）
  → 冷却信息降级为纯数据，不参与屏蔽判定
  （2026-12-12 复核：这条**仍然成立**，理由见下方「★ 冷却期在 iOS 上仍然只是纯数据」）

### 触发撤盾的四种情况（2026-12-12 修订）

| # | 情况 | 变化 |
|---|---|---|
| 1 | 用户在主 App 里取消勾选该应用 | 不变 |
| 2 | 用户关掉总开关 | 不变 |
| 3 | 连续划走达上限（`DISMISSAL_LIMIT = 3`）**且仍在静默期内**（距最近一次划走 < `DISMISSAL_SILENCE_MS` = 30 分钟） | ★ 原来是**永久**静默 → 改为 30 分钟**自动恢复**（惩罚为零，与 Android 同一套口径） |
| 4 | ~~无进行中的计划 且 进入次数达阈值（`entryIndexThreshold = 2`）~~ | ★ **删除**：进入次数不再参与「弹不弹」判定（Android 侧已废除；旧规则让形态 2 退化成一次性提示，与研究假设矛盾） |

### ★ 冷却期在 iOS 上仍然只是纯数据（决策 2 的约束没变，2026-12-12 复核）

iOS 上「不弹卡」只有**撤盾**一条路，而盾**只能整点槽位重装**（24 个整点槽位）。
所以在 iOS 上实现「10 分钟冷却」的实际效果是**每小时最多一张卡**：

- 既把「每次进入都停一下」这个研究假设在 iOS 上削弱成「每小时一次」；
- 又拿不到 10 分钟的粒度（拿到的只有 1 小时）→ **两头不讨好**。

→ **冷却信息在 iOS 上只留存、不参与屏蔽判定**（`ios.soft.shown_at.<i>` 只作数据）。
→ Android 侧照常抑制（10 分钟内不重复弹票）—— 端间强度差异是**已知且记录在案**的（见 §六）。

★ 如果将来 iOS 端的优先级变高、且把 DeviceActivity 调度从「整点」改成「15 分钟」
（Apple 的 `repeatsEvery` 最短 15 分钟），这条可以重新评估 —— 但要连带确认
Apple 对**并发监控数量**的限制，且必须真机验证。

## 四 · 决策 3：两端都「每次进入都弹」，弹卡节拍不再由 iOS 决定

### 约束
iOS 没有公开的「应用进入前台」事件（`DeviceActivityMonitor` 只有
`intervalDidStart/End` 与 `eventDidReachThreshold` —— 已查 Apple 官方 API 确认）。

### 拍板
- **弹卡的节拍由系统给**：只要 App 被 shield，用户每次进入都会触发
  `ShieldConfiguration.configuration(shielding:)` → 弹卡。
- **盾的安装时机由 Kotlin 决定**：用户勾选应用 / 改计划 / 开关总开关时，
  Kotlin 写决定 → 主 App 或扩展执行装盾。
- **整点槽位保留为「兜底重装盾」**：因为系统可能清掉 shield 设置。
  它**不是**弹卡节拍的上限。

## 五 · 两端仍然严格共用同一套决策

无论弹卡的载体差多远，**内容决策只有一份**（commonMain 的
`InterceptionContentPolicy.decide()`）：

    同一小时 + 同一计划 + 同一次数 → Android 小票与 iOS 卡片的文案逐字相同

- Android：Kotlin 侧算出 `InterceptionContent` → 渲染成小票
- iOS：Kotlin 侧算出 `InterceptionContent` → 写进 App Group → Swift **只渲染，不拼文案**
- Swift 侧有一份兜底文案（`SoftCopy.fallbackContent`），只在
  「App 装完还没跑过、Kotlin 还没写过内容」时用

★ 这条是跨端实验数据可对比的前提，任何一端自己拼文案都会破坏它。

## 六 · 数据口径（写报告时必须一起说）

| 指标 | Android | iOS |
| --- | --- | --- |
| 弹出次数 | 有 | 有（数 Shield 回调） |
| 划走次数 | 有 | 有 |
| 划走后 30 秒回访 | 有 | **只能靠「再次触发 Shield」间接推断** |
| 实时前台时长 | 有 | **无**（iOS 没有前台 App 检测） |

**结论：跨端只能比「弹了多少次 / 划走了多少次」。**
回访率与时长类指标**不可跨端合并**。

## 七 · 遗留（必须上 Mac 验）

1. `.close` 是否真的「关闭被管控 App 且保留 shield 设置」
2. 盾常驻下**同一小时连进 3 次 → 弹 3 次卡**（F17，这是返工的核心验收点）
3. Kotlin `blocked` → 扩展撤盾的跨进程通道是否可靠
4. 撤盾后用户再进入是否**确实不再弹**
5. 主 App 长期不打开时，扩展侧计数与 Kotlin 侧计数的不一致（已写进 BRIDGE.md §5.3）
