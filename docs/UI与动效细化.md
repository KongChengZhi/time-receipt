# 时间小票 · UI 与动效细化规格

> 版本：v1（2026-12-04）· 状态：用户已授权「按 root 方案落地」
> 依据：root 逐张读过的真机截图 `shots/final-03-light.png`、`final-04-credit.png`、`final-05-strong.png`、`final-06-daily-limit.png`、`final-08-today.png`、`t6-today.png`、`t6-today-scroll.png`、`t6-goods.png`、`t6-goods-settings.png`、`t6-bills.png`、`t5-receipt.png`、`t5-charts.png`

## 0. 现状结论（实测）

1. **全项目零动效**：在 `app/src/main/java/com/timereceipt/app/**` 里搜 `animate*` / `Animatable` / `Transition` / `tween` / `spring` / `keyframes` / `AnimatedVisibility` / `Crossfade` / `rememberInfiniteTransition`，**一个都没有**。所有界面都是静态的。
2. **两套视觉语言在打架**：`ui/receipt/**` 是纸墨红的小票语言；而 `CreditActivity`（撕票备注页）与设置区仍是 Material 默认样式，其中撕票页的**紫色**是全应用唯一的紫。
3. 设计红线不变：**不出现任何角色、宠物、拟人化形象、emoji**；不做全屏覆盖、强制跳转、锁屏。

## 1. 批次一 · 视觉语言统一 + P0 缺陷

### 1.1 撕票页去紫（P0，最刺眼）

证据：`shots/final-04-credit.png` —— 单选框选中环、备注输入框聚焦边框、主按钮「撕票 · 赊账 5 分钟」、「取消」文字链接，全是 Material 默认紫。

要求：这四处全部改用小票配色（墨色 / 应付红）。先读 `ui/receipt/ReceiptTheme.kt` 的 `ReceiptPalette`，用它已有的纸色、墨色、强调色，**不要新造颜色**。

### 1.2 「30 分钟」折行（P0）

证据：`shots/final-04-credit.png` —— 赊账时长的第三个单选项被折成「30 分」/「钟」两行。

要求：三个时长选项改成横向等分（`Row` + 每项 `Modifier.weight(1f)`），或把文案缩短成 `5′ / 10′ / 30′`。**不许再出现折行**。

### 1.3 「已消费 0 分钟」的空提醒（P0）

证据：`shots/final-03-light.png` —— 刚打开商品时累计为 0，通知写「你在 知乎 已消费 0 分钟 / 应付 0 个单词」，读起来像坏了，且情绪上毫无分量。

要求：触发源为 `OPEN_APP` 且该商品今日累计为 0 时，换一套文案——
- 标题：`你在 {app} 刚开始消费`
- 正文：`继续刷 20 分钟，应付 {units} {unit}。撕票需写备注，可赊账 5 分钟；退货则回去{subject}。`（`{units}` 用 20 分钟按换算率折算）

已有累计（> 0）时保持现有模板不变。其余两个触发源（今日额度 / 单笔限额）文案不动。

### 1.4 折叠通知里看不到按钮（P0）

证据：`shots/final-03-light.png`、`final-05-strong.png` —— MIUI 把两个操作按钮收进折叠卡片，折叠态只显示标题与正文，正文点一下直接进撕票页，用户可能以为点通知是打开 App。

要求：折叠态也要能看懂。做法：在正文末尾补一句 `点开写备注赊账 · 展开可退货`（或用 `setSubText`）。**不要**改成全屏 Intent，**不要**加第三个按钮。

### 1.5 撕票页做成一张「正在打印的票」（P1）

证据：`shots/final-04-credit.png` —— 现在是白底 + Material 输入框 + 底部约 40% 空白，像个普通表单，不像小票。

要求：
- 整页用纸面背景，底部加锯齿撕口（复用 `ui/receipt/ZigzagTear.kt`）
- 备注输入框做成票面上的一条横线（虚线上的手写行），不用带边框的 Material 卡片输入框
- 底部空白补一句后果提示：`这次赊账会记进账单，期末可以回看`
- 备注框把 ≥4 字规则显性化：行内提示 `还差 N 个字` / `已达标`，不要只靠按钮变灰

### 1.6 引导卡占满首屏（P1）

证据：`shots/t6-today.png` —— 四项引导卡把「今日合计」整个挤到折叠线以下。

要求：无障碍 + 通知两项都完成时，引导卡自动收成一行紧凑提示（如 `小米自启动 / 省电白名单 待确认`），把首屏还给今日合计。未完成时保持现在的完整卡片。

### 1.7 「今日损失」文案（P1）

证据：`shots/t6-today-scroll.png`、`final-08-today.png` —— 现在是「这 12 分钟本来能换回 8 个单词」，科目名是名词（背单词），「换回」接不上。

要求：主句改成 `这 {duration} 本来够完成 {units} {unit}`（或 `≈ {units} {unit} 的复习量`），科目名与换算率留在副行不动。

### 1.8 设置区卡片语言统一（P1）

证据：`shots/t6-goods-settings.png` —— 换算设置是标准 Material 圆角卡片；三个预设占三整行。

要求：设置区改用「纸面 + 虚线分割」，与 `ui/receipt/**` 一致；三个预设改成一行三格。

### 1.9 额度进度条（P2）

证据：`shots/t6-today-scroll.png`、`final-08-today.png` —— 只有「额度 90 分钟 · 已用 13%」一行文字，没有视觉进度。

要求：在合计区加一条细进度条（今日消费 ÷ 今日额度）；到 100% 时变应付红。额度为 0（规则关闭）时不显示进度条。

### 1.10 退货入口兜底（P0，T7 实测新增）

证据：T7 端到端验证发现，本机 HyperOS 通知栏**不显示通知的 action 按钮**（单指下滑只是滚动、heads-up 被每应用悬浮开关抑制），所以「退货 · 回去学习」在真机上看不到；而「撕票」可以点通知正文进入撕票页（contentIntent 已验证）。也就是说**用户可能只有赊账入口、没有退货入口**。

要求：在撕票页（`CreditActivity`）里，把现有的「取消（不写单、不放行）」旁边增加一个明确的**「退货 · 回去学习」**按钮，走与 `RefundReceiver` 完全相同的链路（写退货单 → 取消通知 → 回桌面）。通知上的两个 action 按钮**保留不动**（其它机型/系统上仍可见）。这样无论通知按钮是否可见，退货都有可靠入口。

### 1.11 小米「后台弹出界面」权限引导（P1，T7 实测新增）

证据：T7 实测发现，退货时「回桌面」会被 MIUI 的「后台弹出界面」权限（MIUIOP 10021）静默拦截（logcat：`ActivityTaskManager: Abort background activity starts`），表现为退货单已写入、通知已取消，但设备仍停在被刷的 App 里。测试期用 `appops` 临时放行后恢复正常。

要求：引导卡增加第 5 项「后台弹出界面（小米）」，状态显示为「请手动确认」（应用无法查询该权限），点击跳转到应用详情页，并在卡片上写明手动路径（设置 → 应用设置 · 应用管理 → 时间小票 → 权限管理 → 后台弹出界面 → 允许）。同时把引导卡标题与文案里的「四项」改成「五项」。§1.6 的自动折叠条件同步改成「无障碍 + 通知都完成时收成一行，列出剩余待确认项」。

## 2. 批次二 · 动效系统

> **⚠️ 2026-12-06 起本节已被取代（用户授权放宽动效）**
> - **§2.1「明确禁止 spring 弹跳 / 粒子彩纸 / 页面切换转场」作废。**
> - **§2.2 动效规格表由 `docs/UI第三轮-方案.md` §3 全量取代**（M1–M16 可执行，M17–M19 明确不做）。
> - 仍然禁止：角色 / 宠物 / 拟人 / emoji、全屏覆盖 / 强制跳转 / 锁屏 / 通知到达时的自定义弹窗、任何新动画库。
> - §2.4（打印声与震动对齐）本轮不做。
> - 拍板与实施授权见 `docs/UI第三轮-实施工单.md`；下文仅作历史记录。

### 2.1 原则

这个应用的隐喻只有「热敏打印机 + 纸」。所有动效必须是**纸的运动**：走纸、逐行打印、撕纸、盖章。

**明确禁止**：spring 弹跳、粒子 / 彩纸、循环呼吸动画、Lottie 卡通、任何表情或角色动效、通知到达时的自定义弹窗（会破坏「不切屏」红线）、页面切换转场。

### 2.2 动效规格表

| 场景 | 动作 | 时长 / 曲线 | 备注 |
|---|---|---|---|
| 新单据入场（今日小票 / 账单全部单据） | 走纸滑入：`translateY(-24dp) → 0` + `alpha 0 → 1` | 320ms / `LinearOutSlowInEasing` | 不用 spring，像纸被推出来减速停下 |
| 单据内逐行打印 | 商品 / 应付 / 备注三行错峰出现 | 每行 60ms stagger | 模拟打印头逐行打出 |
| **撕票提交瞬间**（唯一的情绪重击） | 纸张上半被撕走：`translateY(-40dp)` + `alpha → 0`，锯齿处上下错开 8dp | 420ms / `FastOutLinearIn` | 动效播完再 `finish()` |
| 退货单出现 | 盖章：`scale 1.25 → 1` + `alpha 0 → 1` | 180ms / `FastOutLinearIn` | 配 20ms 短震动（`Vibrator`）；可加一道虚线划掉 |
| 合计数字变化 | 逐字符 count-up（等宽数字） | 500ms / `tween` | **只在数值真的变了时播**；5 秒刷新若数值未变不得重播 |
| 额度进度条到 100% | 变应付红 + 横向抖一下 `±2dp` | 120ms × 2 | 「到线」的视觉信号 |
| 柱状图进入 | 柱子从基线生长，`stagger` 12ms/根 | 280ms | **只在首次进入该 Tab 时播**，刷新不重播 |
| Tab / 页面切换 | 无动效 | — | 小票风格不要转场 |

### 2.3 实现要点

- 用 `animateFloatAsState` / `AnimatedVisibility` / `Animatable` + `tween` 即可，**不许引入任何动画库**
- 读 `Settings.Global.ANIMATOR_DURATION_SCALE`，为 0 时整体关闭动效（尊重系统的「减少动态效果」）
- 动效不得阻塞交互：撕票提交时先写单据与宽限，再播动效，最后 `finish()`
- 通知本身由系统绘制，不要求也不允许自定义动效

### 2.4 强提醒的震动与打印声对齐（P2）

现状：强提醒震动是 5 组短脉冲（渠道里配的 `longArrayOf(0,60,40,60,...)`），而 `res/raw/printer.wav` 是 9 次脉冲，两者节奏不同步，听感会散。

要求：重新生成 `printer.wav`，改成与震动同拍的 **5 组**「滋滋」脉冲（每组约 60ms，组间隔与震动 pattern 对齐）。脚本 `tools/gen_printer_wav.py` 同步改。**不要改通知渠道**（渠道创建后不可变）。

### 批次二开工前必须知道（批次一留下的现状）

- 批次一**没有预留任何动画参数或占位**，全项目当前仍是零动画
- 撕票提交目前是**同步**「写单 + 写宽限 + 取消通知 + `finish()`」。加撕纸动效时必须改成：**先写单据与宽限 → 再播动效 → 最后 `finish()`**，否则动效期间会丢单
- 批次一改过的文件（本批可继续改）：`CreditActivity.kt`、`notify/NotificationFactory.kt`、`ui/OnboardingCard.kt`、`ui/TodayTab.kt`、`ui/GoodsTab.kt`、`ui/ReceiptApp.kt`、`ui/receipt/ReceiptFields.kt`（新增：票面横线输入框 / 预设格 / 竖虚线 / 额度进度条）、`ui/receipt/DashedDivider.kt`、`ui/receipt/ReceiptTotals.kt`
- 批次一新建的可复用组件：`ReceiptLineField`（票面横线输入）、`ReceiptCell`（预设格）、`VerticalDashedDivider`、`QuotaProgressBar`（额度进度条）——动效可挂在这几个组件上
- §1.4 的落位现实：小米折叠卡只渲染 2 行正文，所以「点开写备注赊账 · 展开可退货」只加在 `OPEN_APP` 一路的正文首行；`DAILY_LIMIT` / `SESSION_LIMIT` 两路正文逐字未动，提示只在 `subText`。动效批次不要顺手改这两路正文

## 3. 落地顺序与文件归属

两批**串行**，每批独占真机（`AGENTS.md` 规则 7）。

| 批次 | 内容 | 可写范围 |
|---|---|---|
| 批次一 | §1.1 – §1.11 | `CreditActivity.kt`、`notify/NotificationFactory.kt`、`ui/**`（含 `ui/receipt/**`、`ui/charts/**`） |
| 批次二 | §2.1 – §2.4 | `CreditActivity.kt`、`ui/**`（含 `ui/receipt/**`、`ui/charts/**`）、`tools/gen_printer_wav.py`、`res/raw/printer.wav` |

**两批都不许**：改 `domain/**`、`data/**`、`service/**`、`AndroidManifest.xml`、构建脚本、`strings.xml`；不许引入新依赖；不许执行删除命令。

## 4. 验收方式

- **批次一**：真机截图，逐张读图确认——撕票页无紫色、时长选项不折行、通知文案不再是「0 分钟」、折叠通知能看懂有两个选择、引导卡不再占满首屏、设置区与小票语言一致
- **批次二**：**真机录屏**（`adb shell screenrecord`），逐段确认撕票、走纸、盖章、count-up、进度条到线、柱状图生长都按规格表时长与曲线播放；确认 5 秒刷新时未变化的数字不重播；确认系统动画缩放为 0 时动效关闭
- 两批结束后都要重跑 `X:\gradlew.bat :app:testDebugUnitTest` 与 `:app:assembleDebug` 确认无回归（`AGENTS.md` 规则 6）

## 5. 明确不做

弹跳 / 彩纸 / 呼吸 / 角色动效 / 页面转场 / 新的动画库 / 全屏 Intent / 第三个通知按钮 / 任何会切屏或抢焦点的提醒形式。

## 6. 第二轮静态 UI（2026-12-05 代码完成，视觉验收待真机）

- 实施工单：`docs/UI第二轮-实施工单.md`（视觉设计指导 Agent 两轮评审 + root 拍板；§1–§20 全部落地，偏差仅 import 清理级）
- 核心决定：accent 白名单（应付数字 / 到线进度条与红点 / 超额额度行 / 撕票主按钮填充 / 备注光标 / 今日损失数字段 / 票尾合计行）；`ReceiptPalette` 新增 `desk`（浅 `#E4DCCB` / 暗 `#0F0E0D`），**仅 Scaffold 背景用**；`ReceiptCard` 去 shadow 去 alpha（退货 = 删除线 + 墨色状态行）；撕票页 footer（虚线 + 合计行 + 撕口）钉底；`ReceiptCheck` 自绘勾选；账单首屏复用 `ReceiptTotals`
- 验证：59 单测全绿（49 + `QuotaLineTest` 10）+ `assembleDebug` 成功；**2026-12-05 已在模拟器（buaole_api36 / API 36 / AOSP）完成视觉验收**：工单 §三 除 MIUI 专属项外全部通过，截图 `shots/emu-01..24`；回退梯度见工单 §四
- 验收记录在案：① 键盘弹起不 resize → 票尾合计被遮（核心交互不受影响），修复候选 = 外层 Column 加 `imePadding()`，下一轮拍板；② 退货只加计数不进 receipts（规格 §7 既有语义），退货单删除线视觉仅预览页可达，是否进列表待规格级拍板；③ R28/R30 仍留待真机
- **对批次二的影响**：撕纸动效的撕裂对象改为 footer 合计行；`ReceiptCard` 无 shadow 后「走纸入场」挂点需重新确认（`ReceiptPanel` 未动）；提交链路仍须「先写单与宽限 → 播动效 → finish」
- 留待真机后再议：R28（GoodsTab 竖虚线补 width）、R30（Tab 指示器换 desk）
