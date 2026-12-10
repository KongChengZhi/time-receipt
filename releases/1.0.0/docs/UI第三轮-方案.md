# 时间小票 · UI 第三轮 · 年轻化与动效方案

> 版本：v3 方案稿（2026-12-06）· 状态：**待 root 拍板**（§5 十二问）
> 产出：视觉设计指导 · 范围：**只出方案**，不写代码、不动设备、不改任何其它文件
> 依据：第二轮模拟器验收截图 `shots/emu-01..25*.png`、真机截图 `shots/rd2-*.png`、源码 `app/src/main/java/com/timereceipt/app/ui/**` 与 `CreditActivity.kt`、`docs/UI与动效细化.md`、`docs/UI第二轮-实施工单.md`、`AGENTS.md`
> 交付对象：root 拍板 → 实施 Agent 落地 → 模拟器（`buaole_api36` / API 36 / 411dp）验收

---

## 0. 结论先行

**一句话诊断**：这个 App 不是「设计得简陋」，而是**每一屏都在用同一种重量说话**——五个等重的方框、等宽的灰色小字、零个动效、零个非黑非红的颜色。它把「克制」执行到了「没有主次」。

**本轮方案规模**

| 项 | 数量 |
|---|---|
| 诊断条目 | 12（D1–D12，每条指到截图或 `文件:行号`） |
| 视觉改动 | **P0 8 条 / P1 6 条 / P2 4 条**（共 18 条） |
| 动效条目 | **16 条可执行（M1–M16）+ 3 条明确不做（M17–M19）** |
| 与既有红线的冲突 | 12 条（C1–C12，其中 3 条是**约束自身的矛盾**，必须先解） |
| 开放问题 | 12 条（Q1–Q12，每条 2–4 个互斥选项 + 推荐 + 代价） |
| 新增色值 | 3 个字段（`pen` / `penRule` / `paperEdge`），现有 20 个色值**一个不改值** |

**最需要 root 先拍板的 3 件事**

1. **Q1 + Q2：是否引入第二强调色「蓝笔 `pen`」**（用户写下的东西 = 蓝；系统算出的欠 = 红）。这一条决定后面所有配色分叉——不拍板，P0-2 / P1-4 / P1-6 全部悬空。
2. **Q3：是否做「主票化」`ReceiptHero`**（今日合计从普通面板升级为一张有抬头、有撕口、40sp 大数字的主票），以及**账单首屏是否同步**（第二轮工单 §三.6 要求「账单首屏与今日完全一致」，不同步就会破坏这条已验收项）。
3. **Q8 + Q9：撕票提交动效的时长与粒子**（580ms / 6 片纸屑）。这是唯一的情绪重击，代价是 `submit()` 必须从同步函数改成「先写单 → 播动画 → `finish()`」，且主按钮要立刻置灰 0.58s。

**对既有文档的正式改写声明（执行方必读）**

- `docs/UI与动效细化.md` **§2.1「明确禁止 spring 弹跳 / 粒子彩纸 / 页面切换转场」自本方案起作废**（用户本轮已授权放宽）。
- `docs/UI与动效细化.md` **§2.2 动效规格表由本方案 §3 全量取代**。两份表格并存会误导执行方，实施时以本方案 §3 为唯一依据。
- `docs/UI与动效细化.md` §2.4（打印声与震动对齐）**本轮不做**——它要改 `res/raw/printer.wav` 与 `tools/gen_printer_wav.py`，与「本轮只动 UI」的边界冲突，留到单独一轮。

**我发现的约束内部矛盾（3 条，详见 §4 C2 / C7 / C8）**

| 编号 | 矛盾 | 我的替代方案 |
|---|---|---|
| **C2** | 「必须验证 394dp 不折行」但**本轮没有真机** | 用 `adb shell wm density 438` 把 411dp 模拟器临时压成 **394.5dp** 做折行验收，测完 `wm density reset`。这是唯一能在无真机条件下验 394dp 的办法 |
| **C7** | 第二轮工单 §四 的回退梯度写着「浅 desk 改 `#D9CFBA` / 暗 desk 改 `#0A0908`」，但本轮硬约束是**现有 20 个色值不许改值** | 回退梯度改为**新增字段**（如 `deskDeep`），绝不改 `desk` 的值。已写进 §8 |
| **C8** | 「Tab 切换用 `when` 硬切」+「柱状图只在首次进入该 Tab 时播」+「count-up 不重播」 | `remember` / `rememberSaveable` 在 `when` 分支切换时**都会丢**，标记必须放 `MainViewModel`。这是本方案里最容易翻车的实现陷阱，见 §3.2 |

---

## 1. 诊断：为什么显得「简陋 / 不像年轻用户的 App」

按成因分类。每条给证据。

### 1.1 层级平：所有面板等重（D1、D2、D12）

**D1 · 五个面板完全同构，没有一个被标记为「主」**
证据：`shots/emu-20-today-over.png`（今日 Tab，超额态）——「还需手动确认 3 项」「今日合计」「今日损失」「今日小票」「管控总开关」五个盒子：同宽、同 4dp 圆角、同 1dp `rule` 描边、同 14/13dp 内边距、同 14sp bold 标题。代码依据：`ui/TodayTab.kt:76`、`:105`、`:129`、`:148`、`:159` 全部调 `ReceiptPanel`（`ui/UiHelpers.kt:78-113`），该组件没有任何「主/次」参数。
观感后果：用户第一眼看到的是「五个框」，而不是「我今天欠了多少」。唯一的层级线索是 26sp 与 18sp 的字号差，而字号差在五个同构容器里被稀释了。

**D2 · 面板之间的间距与面板内边距几乎相同，纸与纸没有分组节奏**
证据：`TodayTab.kt:52` `verticalArrangement = Arrangement.spacedBy(12.dp)` 对 `ReceiptPanel` 的 `padding(horizontal = 14.dp, vertical = 13.dp)`（`UiHelpers.kt:93`）。12dp 与 13dp 只差 1dp。
观感后果：`emu-20` 里五个盒子挤成一片等距的网格，没有「主票 + 从票」的呼吸。

**D12 · 深色态下面板读作「线框图」**
证据：`shots/emu-06-today-dark.png`——paper `#1C1B19` 叠 desk `#0F0E0D`（对比 1.13:1，第二轮工单 §四 已记录），面板全靠 1dp `rule #454039` 描边撑住。五个近黑的框在近黑的底上，纸的质感消失，只剩线。

### 1.2 信息密度不足：大面积空态（D3、D4）

**D3 · 三处空态 + 一块空图表，占掉账单首屏约六成面积**
证据：`shots/emu-05-bills.png`——「商品排行」「本周账单」两处是 `EmptyReceiptHint`（上下两条虚线 + 两行灰字），「每小时消费」是 120dp 高的画布上**只有一条基线**（`ui/charts/HourlyBarChart.kt:56-63`，`maxValue <= 0` 时柱子循环直接 `continue`）。
代码依据：`EmptyReceiptHint.kt:29-56` 的结构就是「虚线 + 字 + 虚线」，没有任何图形。

**D4 · 有数据时依然稀疏：一根孤柱 + 一条读作分隔线的进度条**
证据：`shots/rd2-11-bills.png`（真机 394dp）——柱状图 24 个槽位里只有 12 点一根柱；「商品排行」只有一项，那条 `3dp` 高的条 `fraction = 1` 铺满整行（`ui/charts/RankList.kt:96-113`），视觉上就是一条分隔线，读不出「占比」。
观感后果：空态和有数据态都像「没做完」，用户会怀疑功能没生效。

### 1.3 缺色彩记忆点：全应用只有一个颜色，且它只代表「欠」（D5）

**D5 · 红色是唯一强调色，而红色在语义上只等于「欠」；正向行为（退货）零色彩**
证据：`ReceiptTheme.kt:43`（浅 `accent = #9B2F25`）/ `:57`（暗 `#E08A7C`）。`emu-20-today-over.png` 里红色只出现在「应付 2 个单词」「额度…已用尽」「到线进度条」三处——语义完全正确。
问题在于：**这个产品里唯一正向的行为是「退货 · 回去学习」，它在 UI 上是一行 13sp 墨色字**（`ReceiptTotals.kt:63-66` 的「退货 1 次」）。没有任何一个颜色或图形告诉用户「你做对了」。
对年轻用户而言，「只有一个红」= 报警器；「红 + 蓝」= 一张被批改过的作业。缺的不是彩色的数量，是**第二种语义**。

**D5b · 唯一的彩色来自第三方应用图标，与纸墨语言冲突**
证据：`shots/emu-04-goods.png`——Calendar / Camera / Chrome / Clock / Contacts / Drive / Files / Gmail 八个彩色系统图标（`GoodsTab.kt:186-191`，34dp 无裁切方形），是全应用仅有的彩色元素，且全部是别人的品牌色。
观感后果：纸墨语言在商品 Tab 被八个高饱和色块打断，这一屏看起来像「设置页」而不是「小票」。

### 1.4 缺动态反馈：全项目零动效（D6）

**D6 · 任何操作都是 0ms 硬切**
证据：`docs/UI与动效细化.md` §0.1 已实测 `animate*` / `Animatable` / `Transition` / `tween` / `spring` / `AnimatedVisibility` / `Crossfade` **全部 0 命中**；本轮我复查仍然为 0（`grep` 确认）。具体硬切点：
- `ui/receipt/ReceiptCheck.kt:32-70`：勾选框 `if (checked)` 条件绘制，选中/未选是瞬时替换；
- `ui/receipt/ReceiptFields.kt:122-127`：`ReceiptCell` 选中底色 `Color.Transparent → bannerBg` 瞬时；
- `ui/ReceiptApp.kt:87-92`：Tab 切换是 `when` 硬切；
- `ui/charts/HourlyBarChart.kt`：柱子一次性画出；
- `CreditActivity.kt:377-390`：提交后直接 `finish()`，没有任何「票被撕走」的过程。
观感后果：这是「简陋」最直接的体感来源——不是画得少，是**没有一件事有后果**。用户点了勾选框，屏幕瞬间变样，没有「我按了一下」的确认。

### 1.5 数字不是主角（D7）

**D7 · 大数字和它的标签、单位挤在同一行，缺少「标签上移 / 数字放大 / 单位缩小」的排版**
证据：`ui/receipt/ReceiptTotals.kt:36-49`——「今日消费 1 小时 12 分」26sp 一整行，「应付 48 个单词」18sp 一整行。`emu-20-today-over.png` 里最抢眼的是「今日消费 2 分钟」这**整句**，而不是「2」这个数字。
对比：一张真实小票上，金额是独立成行、右对齐或加粗放大的，标签退到左边小字。现在标签和数值同字号同基线，数字的重量被标签分走了一半。

### 1.6 文案语气偏工具（D8、D9）

**D8 · 用户界面上出现了给测试人员看的实现说明**
证据：`CreditActivity.kt:291-296`——「提交后该商品宽限 5 分钟，期间不再提醒。**按返回键等于没点：不写单、不放行、通知保留。**」后半句是实现语义，不是用户需要的信息。`shots/emu-09-credit.png` 里这一段和上面「这次赊账会记进账单，期末可以回看」构成撕票页下方约 1/4 屏的灰字堆。
同类：`ui/OnboardingCard.kt` 五项 hint 每条 30–60 字，最长的两条是完整操作路径（「操作路径：设置 → 应用设置 · 应用管理 → 时间小票 → 权限管理 → 后台弹出界面 → 允许」）。
观感后果：年轻用户不会读这些；读了也不会更想用。它把「产品说明书」直接印在了界面上。

**D9 · 按钮文案是功能描述，不是人说的话**
证据：`CreditActivity.kt:265-272` 的「取消（不写单、不放行）」——括号里是实现契约。`emu-09-credit.png` 里它孤零零地排在两个按钮下面，是全页最没有存在感的一行。

### 1.7 撕票页是表单，不是票（D10）

**D10 · 撕票页除底部撕口外，没有任何「纸」的形状**
证据：`shots/emu-09-credit.png`：
- 备注区 `minLines = 2`（`CreditActivity.kt:161-168`）但实际只渲染一行 placeholder，下面 4dp 就到「至少 4 个字」，手写区没有「可以写好几行」的暗示；
- 三个时长选项是 Material 原生 `RadioButton` 圆环（`CreditActivity.kt:213-227`），是小票语言里唯一的圆形；
- 两个按钮是 Material `Button` / `OutlinedButton`（`CreditActivity.kt:227-260`），禁用态是「1dp `inkFaint` 空框 + `inkFaint` 字」，读作「不可点」也读作「没画完」；
- 底部 `ZigzagTear()` 是全页唯一的小票元素。
观感后果：这是全应用情绪最重的页面（用户此刻正在刷手机、刚被提醒、要写理由），但它长得像一个后台表单。

### 1.8 越界与遗留（D11）

**D11 · 管控总开关是红色的，而它不在第二轮的 accent 白名单里**
证据：`ui/TodayTab.kt:162` 的 `Switch` 未传 `colors`，落到 `ReceiptThemeRoot` 的 `primary = palette.accent`（`ui/UiHelpers.kt:66`）→ 开启态是红色胶囊，见 `emu-20-today-over.png` 右下角。
第二轮白名单（`AGENTS.md`「第二轮静态 UI 决定」）不含「总开关」，这是一个**已存在的越界项**，本轮顺手收掉（见 P0-8）。

**D11b · 三条遗留项（`AGENTS.md` 模拟器 runbook）**
① 键盘弹起不 resize → 撕票页 footer 被遮（`emu-10` / `emu-11` 两张键盘态截图）；② 退货单只加计数不进 `receipts`，「退货单删除线视觉」在真实列表不可达、仅预览页假数据可达；③ R28（`GoodsTab` 竖虚线未传 width）与 R30（Tab 指示器换 desk）待议。

### 1.9 诊断小结：三个成因的优先级

| 排序 | 成因 | 为什么它最伤「年轻化」 | 对应改动 |
|---|---|---|---|
| 1 | **缺动态反馈（D6）** | 「简陋」的体感 80% 来自这里。静态的克制会被读成「没做完」，动态的克制才会被读成「克制」 | §3 全部 16 条 |
| 2 | **层级平 + 密度低（D1、D2、D3、D4、D7）** | 首屏没有「一眼看到的那件事」；空态面积过大像功能没生效 | P0-3、P0-4、P0-5、P0-6 |
| 3 | **只有一个语义色 + 文案是工具腔（D5、D8、D9、D10）** | 没有记忆点，没有「你做对了」的信号，语气像后台管理系统 | P0-1、P0-2、P0-7、P1-4、P1-6 |

---

## 2. 年轻化视觉改动清单

### 2.0 视觉方向（不改隐喻，只加三件事）

**方向定调**：纸仍然是主角。本轮在现有「热敏小票」之上只加三样东西——

1. **主次**：一屏里有一张「主票」（今日合计，有抬头、有撕口、直角、40sp 数字），其余降级为「从票」（圆角、无抬头、标题退到次要层级）。
2. **第二语义色「蓝笔」**：红 = 系统算出来的欠（不变）；蓝 = 你自己写下的东西 / 你自己做的决定（备注、退货）。来源是「学生作业被红笔批改、蓝笔作答」的通用视觉惯例，与期末周场景直接对应，**不引入任何角色、宠物、拟人形象或 emoji**。
3. **纸的动态**：纸从打印机里出来（纵向位移 + 减速）、被撕开（错位 + 纸屑）、被盖章（缩放过冲）。所有动效都是纸的运动，没有卡通式的弹跳表演。

**明确不做**：卡片化（不把小票改成圆角卡片 App）、拟物阴影（不加 `shadow`）、渐变与霓虹色、任何角色 / 表情 / IP、任何新的动画库。

### 2.1 新增色值（`ui/receipt/ReceiptTheme.kt`）

现有 20 个色值（10 字段 × 2 主题）**一个不改值**。新增 3 个字段，`LightPalette` 与 `DarkPalette` **必须同时补齐**（`ReceiptPalette` 是 `data class`，漏一处编译失败；全项目只有这两处构造）：

| 字段 | 浅色 | 暗色 | 用途 | 对 paper 对比度 | 允许承载文字 |
|---|---|---|---|---|---|
| `pen` | `Color(0xFF2B4C9B)` | `Color(0xFF8FA8E8)` | 蓝笔：用户写下的文字（备注）、正向行为（退货） | 7.5:1 / 7.3:1 | **是**（≥4.5:1） |
| `penRule` | `Color(0xFFA9B4D3)` | `Color(0xFF4A5578)` | 蓝笔淡线：印章描边、删除线等**纯装饰** | 1.9:1 / 2.3:1 | **否**（禁止用于任何文字） |
| `paperEdge` | `Color(0x00000000)` | `Color(0x0DFFFFFF)` | 深色态纸边受光（白 5%），浅色态不画 | — | 否 |

> 对比度为按 WCAG 2.x 相对亮度公式手算（纸色浅 `#FAF7F0` / 暗 `#1C1B19`），**属设计推论，需实施后用截图取色复核**（待验证项 V3）。
> 语义边界（需 root 拍板，见 Q1）：`accent` = 系统算出来的账（应付、到线、超额、必须你决定的主按钮）；`pen` = 你自己写的 / 你自己选的（备注、退货）。二者**不得互换**，也不得用于「选中态」（选中态仍归 `ink` + bold，第二轮决定不变）。

---

### 2.2 P0 · 8 条（本轮必做）

#### P0-1 · 新增 `pen` / `penRule` / `paperEdge` 三个色值
- **类型**：新增色值
- **文件**：`ui/receipt/ReceiptTheme.kt`
- **改动**：
  - `ReceiptPalette` data class（`:26-37`）在 `bannerRule` 之后追加 `val pen: Color,` `val penRule: Color,` `val paperEdge: Color,`（各带一行 KDoc 说明语义边界）
  - `LightPalette`（`:39-51`）与 `DarkPalette`（`:53-65`）按 §2.1 表补齐
  - KDoc 补一句：`红 = 系统算出的欠；蓝 = 用户写下的字与用户自己的决定。选中态一律 ink。`
- **预期观感**：无（纯基础设施），但它是 P0-2 / P1-4 / P1-6 的前提
- **验收**：模拟器截图不因未使用的新色值产生任何变化（防误改）；`assembleDebug` 通过
- **风险**：低。若只改一处 palette → 编译失败（这是好事，会被立刻发现）

#### P0-2 · 备注文字与光标转蓝笔
- **类型**：改参数（颜色）+ 新增两个默认参数
- **文件 / 位置**：
  1. `ui/receipt/ReceiptFields.kt` 的 `ReceiptLineField`（`:57-111`）：新增参数 `textColor: androidx.compose.ui.graphics.Color = palette.ink`（默认值 = 现状，不影响任何现有调用点），`BasicTextField` 的 `textStyle` 与 placeholder 的 `monoStyle` 用它；**光标** `cursorBrush` 新增参数 `cursorColor: Color = palette.accent`（默认 = 现状）
  2. `CreditActivity.kt:161-168` 备注调用处传 `textColor = palette.pen`、`cursorColor = palette.pen`
  3. `ui/receipt/ReceiptCard.kt:86-91` 的「备注」`ReceiptRow`：`valueColor = palette.pen`（该 `ReceiptRow` 已有 `valueColor` 参数，无需改签名）
- **预期观感**：撕票页的备注是你用蓝笔写上去的；写完后回到小票卷，每一张票上「你自己写的理由」是全票唯一的蓝色。红色从此只属于「欠」。
- **验收**：S5（撕票页备注输入中）、S6（撕票页已达标态）、S9（小票卷含备注的单据）三张截图；深色态 S14
- **风险**：低。默认值保证 5 个现有 `ReceiptLineField` 调用点（`GoodsTab` 搜索框 / 三个输入框、`CreditActivity` 备注）行为不变

#### P0-3 · 今日合计「主票化」：新增 `ReceiptHero`
- **类型**：**新增组件** + 改参数（`QuotaProgressBar` 高度）
- **文件**：新建 `ui/receipt/ReceiptHero.kt`；改 `ui/receipt/ReceiptFields.kt` 的 `QuotaProgressBar`（`height(6.dp)` → `height(8.dp)`）
- **签名**：
  ```kotlin
  @Composable
  fun ReceiptHero(
      totalSeconds: Long,
      dueUnits: Int,
      unitName: String,
      limitMinutes: Int,
      credits: Int,
      refunds: Int,
      dateStamp: String,        // 形如 "20261206"，直接传 DayRecord.date，零新增依赖
      modifier: Modifier = Modifier
  )
  ```
- **精确参数**：

| 元素 | 参数 |
|---|---|
| 容器 | `fillMaxWidth()` + `background(palette.paper)` + `border(1.dp, palette.rule, RoundedCornerShape(0.dp))`（**直角**，与从票的 4dp 圆角区分）+ `padding(horizontal = 18.dp, vertical = 16.dp)` |
| 抬头 | `ReceiptHeader(noText = "No.$dateStamp")`（复用现有组件，17sp bold「时间小票」+ 12sp 单据号） |
| 分隔 | `DashedDivider(modifier = Modifier.padding(vertical = 10.dp))` |
| 标签「今日消费」 | `monoStyle(12.sp, palette.inkMuted)`，独立一行 |
| **大数字** | `Text(Pricing.formatDuration(totalSeconds), style = monoStyle(40.sp, palette.ink, bold = true, letterSpacing = (-1).sp), fontWeight = FontWeight.Bold)`，`Modifier.padding(top = 2.dp, bottom = 10.dp)`，`maxLines = 1` |
| 应付行 | `Row`：标签 `monoStyle(12.sp, palette.inkMuted)` + `Modifier.width(52.dp)`；数字 `monoStyle(24.sp, palette.accent, bold = true)`；单位 `monoStyle(13.sp, palette.accent)`，单位前一个半角空格；`padding(bottom = 10.dp)` |
| 额度行 | `quotaLineText(totalSeconds, limitMinutes)`，`monoStyle(13.sp, if (isOverQuota(...)) palette.accent else palette.inkMuted)`，`padding(bottom = 4.dp)` |
| 进度条 | `QuotaProgressBar(...)`，高度 8dp（由 6dp 改），`padding(bottom = 8.dp)` |
| 次数行 | `Row`：左 `Text("赊账 $credits 次", monoStyle(13.sp, palette.inkMuted), Modifier.weight(1f))`；右 `Text("退货 $refunds 次", monoStyle(13.sp, palette.pen))` |
| 票尾 | Column 末尾追加 `ZigzagTear()`（撕口在纸的底边） |

- **折行预算（必须写进实施自检）**：等宽字宽按 ASCII `0.6em` / CJK `1em` 估。最长形态「23 小时 59 分」= 3 CJK + 4 数字 + 3 空格 = `3×40 + 4×24 + 3×24 = 288dp`，减 `letterSpacing -1.sp × 10 字符 ≈ 10dp` → **278dp**。394dp 下可用宽度 = `394 − 28（LazyColumn 14+14）− 36（18+18）− 2（border）= 328dp`。**278 < 328，不折行**。应付行「196 道大题」≈ `43 + 14 + 39 = 96dp` + 标签 52dp = 148dp，同样安全。
- **调用点（两处，必须同步改）**：
  - `ui/TodayTab.kt:76-89`：`ReceiptPanel(title = "今日合计") { ReceiptTotals(...) }` → `ReceiptHero(..., dateStamp = state.today.date)`（**去掉外层 `ReceiptPanel`**，Hero 自带容器）
  - `ui/BillsTab.kt:74-87`：同样替换。**理由**：第二轮工单 §三.6 的验收项是「账单首屏与今日完全一致」，只改一处会破坏这条已通过的验收。
  - `ReceiptTotals` **保留不删**（预览页 `ReceiptPreviewActivity` 现有 item 在用它，第二轮授权是「预览页只新增 item、不改现有 item」）；Hero 上线后预览页**新增**一个 Hero item 做验收。
- **预期观感**：今日 Tab 首屏从「五个等重的框」变成「一张主票 + 四张从票」。40sp 的时长是全屏最大的元素，标签退到 12sp，红色应付数字紧随其后。
- **验收**：S1（今日首屏 411dp）、S2（今日首屏 394dp 模拟）、S7（账单首屏）、S14（深色）。断言：主票有抬头与撕口、四角直角、40sp 数字单行不折行、从票仍为 4dp 圆角且无抬头。
- **风险**：中。容器体系变化。回退见 §8。

#### P0-4 · 从票降级 + 间距分组
- **类型**：改参数（新增默认参数）+ 改参数（间距）
- **文件 / 位置**：
  1. `ui/UiHelpers.kt` 的 `ReceiptPanel`（`:78-113`）新增参数 `secondary: Boolean = false`
     - `secondary = false`（默认，**完全等于现状**）：标题 `monoStyle(14.sp, palette.ink, bold = true)`
     - `secondary = true`：标题 `monoStyle(13.sp, palette.inkMuted)`（不 bold），`subtitle` 保持 12sp `inkMuted`；**其余一切不变**（4dp 圆角、1dp rule、14/13dp padding、`Spacer(10.dp)`）
  2. `ui/TodayTab.kt` 四处调 `secondary = true`：`:105`（今日损失）、`:129`（全机今日总时长）、`:148`（今日小票）、`:159`（管控总开关）
  3. `ui/TodayTab.kt:52` `spacedBy(12.dp)` → `spacedBy(10.dp)`；主票 item 外包 `Modifier.padding(bottom = 6.dp)`（主票与从票之间 16dp，从票之间 10dp）；`contentPadding` 的 `top = 14.dp` → `12.dp`
- **预期观感**：标题不再和内容抢注意力；纸与纸之间出现「主票 — 从票 — 从票」的分组节奏。
- **验收**：S1 / S2 断言：四个从票标题为 13sp 灰、非粗体；主票与第一个从票间距明显大于从票之间。
- **风险**：低。默认参数保证 `GoodsTab`（4 处）、`BillsTab`（5 处）、`OnboardingCard`（1 处）共 10 个调用点不受影响。

#### P0-5 · 空态插画：一张「没打印的票」
- **类型**：新增参数 + 新增 Canvas 绘制
- **文件**：`ui/receipt/EmptyReceiptHint.kt`
- **改动**：新增参数 `illustration: Boolean = true`。为 `true` 时，在顶部 `DashedDivider` **之前**插入：
  - `Canvas(modifier = Modifier.size(width = 48.dp, height = 56.dp).padding(bottom = 10.dp))`
  - 票形：`drawRoundRect`（`topLeft = Offset(4f, 0f)`，`size = Size(w − 8f, h − 10f)`，`cornerRadius = CornerRadius(2.dp.toPx())`，`style = Stroke(1.5.dp.toPx())`，`color = palette.rule`）
  - 票内三条横线：`y = h × 0.28 / 0.48 / 0.68`，长度 `60% / 80% / 45%`（左对齐于 `w × 0.2`），`strokeWidth = 1.dp.toPx()`，`color = palette.rule`
  - 票底锯齿：4 齿折线（`path.moveTo` 起于票形左下角，齿高 6dp），`Stroke(1.5.dp.toPx())`，`color = palette.rule`
  - 文字排版随之居中：现有两行 `Text` 的 `textAlign = TextAlign.Center` 保持
- **调用点**：全部 5 处（`BillsTab.kt` 3 处、`GoodsTab.kt:85-89` 1 处、`ReceiptPaper.kt:26-31` 1 处）走默认值 `true`，**无需改调用点**
- **预期观感**：空态从「两行灰字夹在两条虚线里」变成「一张还没打印的票 + 两行字」。用户读到的信息从「这里没东西」变成「这里等着一张票」。
- **验收**：S3（今日小票空态）、S7（账单三处空态）、S11（商品搜索空态，`surface = true` 态）。断言：插画为线稿、无填充、`rule` 色不抢文字。
- **风险**：低。`surface = true` 时插画画在 paper 底上（`GoodsTab` 搜索空态），48dp 宽居中不会溢出 `padding(horizontal = 14.dp)`。

#### P0-6 · 图表与排行的空态 / 单项态不再留白
- **类型**：改参数（分支）+ 改参数（尺寸）
- **文件 / 位置**：
  1. `ui/charts/HourlyBarChart.kt`：
     - `maxValue <= 0` 时**不画 120dp 空画布**，改为 `EmptyHourlyChart`：`Column(fillMaxWidth().height(56.dp), verticalArrangement = Arrangement.Bottom)` 内含基线（`DashedDivider`）与一行 `Text("今天还没有消费分布", monoStyle(12.sp, palette.inkFaint), textAlign = Center)`
     - 有数据时保持 `height(120.dp)`、`axisHeight = 18.dp`、`topGap = 22.dp`、`barWidth = slot × 0.58`、`11.sp` 刻度**全部不变**
  2. `ui/charts/RankList.kt` 的 `RankRow`（`:96-113`）：
     - 条高 `3.dp` → `6.dp`，`clip(RoundedCornerShape(3.dp))`
     - 单项（`fraction == 1f`）不再铺满整行：条的最大宽度改为 `fillMaxWidth(fraction × 0.92f)`（任何单项最多 92% 宽），并在条右端留 8dp
     - 条色保持 `palette.inkMuted`（不变）
- **预期观感**：账单首屏空白面积从约 60% 降到 30% 以下；单项排行不再读作分隔线。
- **验收**：S7（账单全空态）、S8（账单单柱态，对照 `rd2-11-bills.png`）。断言：空态图表高度 56dp 且有一行字；单项排行条高 6dp、右端留白。
- **风险**：低–中。`HourlyBarChart` 需在 `Canvas` 外层加分支，注意 `rememberTextMeasurer()` 必须在 `@Composable` 作用域调用，不能移进 `Canvas` 的 lambda。

#### P0-7 · 文案去工具腔（中文成品句，禁 emoji、禁角色化）
- **类型**：改参数（文案与字号）
- **原则**：只改语气，**不改语义、不改词汇表核心词**（商品 / 消费 / 今日额度 / 单笔限额 / 赊账 / 撕票 / 退货 / 应付 / 备注 等一律保留）。中文文案直接写在各自的 Kotlin 文件里，**不改 `res/values/strings.xml`**。

| # | 位置 | 现在 | 改为 | 字号 / 色 |
|---|---|---|---|---|
| 1 | `CreditActivity.kt:291-296` | 「提交后该商品宽限 5 分钟，期间不再提醒。按返回键等于没点：不写单、不放行、通知保留。」 | 删掉后半句；前半句改 **「提交后 {app} 宽限 {N} 分钟，这段时间不再提醒。」** | 12sp `inkMuted`，`maxLines = 2`（说明性文字允许两行） |
| 2 | `CreditActivity.kt:279-284` | 「这次赊账会记进账单，期末可以回看」（12sp `inkMuted`，排在取消按钮下方） | 文案不变，**移到主按钮正上方**，字号 12sp → **13sp**，色 `inkMuted` → **`ink`** | 13sp `ink` |
| 3 | `CreditActivity.kt:265-272` | 按钮「取消（不写单、不放行）」 | 按钮文案 **「算了，不撕了」**；其下补一行 **「不写单、不放行，通知保留」** | 按钮 13sp `inkMuted`；补行 12sp `inkFaint` |
| 4 | `OnboardingCard.kt` 第 3 项 hint | 「小米系统需要在「自启动」里放行本应用，否则重启后不再统计。」 | **「重启后要继续统计，需要在自启动里放行。」** | 12sp `inkMuted` |
| 5 | `OnboardingCard.kt` 第 4 项 hint | 「操作路径：设置 → 应用设置 · 应用管理 → 时间小票 → 省电策略 → 选「无限制」。」 | **「设置 → 应用管理 → 时间小票 → 省电策略 → 无限制」** | 12sp `inkMuted` |
| 6 | `OnboardingCard.kt` 第 5 项 hint | 「退货要回到桌面，靠这个权限；不放行的话退货单会写好、但人还留在被刷的 App 里。操作路径：设置 → … → 允许。」 | **「不放行的话退货单会写好，但人还留在被刷的 App 里。设置 → 应用管理 → 时间小票 → 权限管理 → 后台弹出界面 → 允许」** | 12sp `inkMuted`，`maxLines = 3` |
| 7 | `TodayTab.kt:118` | 「今天还没有消费记录」 | **「今天还没开始计时」** | 13sp `inkMuted` |
| 8 | `ReceiptPaper.kt:27-28` | 「今天还没有小票」/「打开被管控的商品，小票会自动打印」 | **「今天还没开张」** / **「去刷点什么，小票会自己打出来」** | 13sp `inkMuted` / 12sp `inkFaint` |
| 9 | `BillsTab.kt` 三处空态 | 「今天还没有消费记录 / 打开被管控的商品后，这里会开始计时」「本周还没有消费记录 / 打开被管控的商品后，这里会按天累计」「最近 7 天还没有单据 / 撕票或退货后，单据会留在这里」 | **「今天还没开始计时 / 打开商品后这里开始计时」**、**「本周还是空的 / 打开商品后按天累计」**、**「最近 7 天没有单据 / 撕票或退货后会留在这里」** | 同上 |
| 10 | `HourlyBarChart` 空态（P0-6 新增） | — | **「今天还没有消费分布」** | 12sp `inkFaint` |

- **预期观感**：说明文字总量约减 40%；「按返回键等于没点」这类实现说明从用户界面消失；「今天还没开张」把购物隐喻说完整了。
- **验收**：S5 / S6（撕票页两态）、S1（今日）、S7（账单）、S12（引导卡展开态）。断言：**全文无 emoji、无角色化称呼**；所有「数字 + 单位」行单行不折行；说明性文字折行 ≤2 行（撕票页）/ ≤3 行（引导卡第 5 项）。
- **风险**：低。但**第 3 条必须同时补上「不写单、不放行，通知保留」这一行**——否则「算了，不撕了」会让用户以为「点它等于退货」，语义丢失。

#### P0-8 · 管控总开关去红（收掉既有越界）
- **类型**：改参数（颜色）
- **文件**：`ui/TodayTab.kt:162`
- **改动**：`Switch` 补 `colors = SwitchDefaults.colors(checkedThumbColor = palette.paper, checkedTrackColor = palette.ink, uncheckedThumbColor = palette.paper, uncheckedTrackColor = palette.rule, uncheckedBorderColor = palette.inkMuted, checkedBorderColor = palette.ink)`
- **预期观感**：开关从红色胶囊变成墨色胶囊。红色白名单从此真正收紧到「欠」这一件事。
- **验收**：S1 / S2（开启态与关闭态各一张）。断言：开关无红色。
- **风险**：低。需 `import androidx.compose.material3.SwitchDefaults`。
- **附带（触感）**：`onCheckedChange` 里加一次 `LocalHapticFeedback.current.performHapticFeedback(HapticFeedbackType.TextHandleMove)`（见 M11）。

---

### 2.3 P1 · 6 条（强烈建议，可与 P0 同批）

#### P1-1 · 第三方图标去彩 + 圆形裁切 + 已管控行底色
- **类型**：改参数
- **文件**：`ui/GoodsTab.kt` 的 `ManagedAppRow`（`:177-212`）
- **改动**：
  - 图标 `size(34.dp)` → **`size(28.dp)`**，加 `clip(CircleShape)`
  - 加 `colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(0f) })`（灰度）
  - 取不到图标时的占位 `Box`（`:192-196`）同步改 `28.dp` + `CircleShape`，底色 `bannerBg` 保持
  - 整行 `background(if (managed) palette.bannerBg else palette.paper)`（现在恒为 `paper`，`GoodsTab.kt:183`）
- **预期观感**：商品 Tab 从「八个彩色品牌图标」变成「一列灰度圆形图标 + 墨色勾选框」，与纸墨统一；被管控的行整行有底色，一眼可辨。
- **验收**：S10（商品列表含已管控项）、S11（搜索空态）。断言：图标为灰度圆形；已管控行有 `bannerBg` 底。
- **代价**：灰度图标损失品牌识别度（用户认 App 主要靠图标形状 + 文字，损失可接受）。备选见 Q5。
- **风险**：中。需 `import androidx.compose.ui.graphics.ColorFilter` 与 `ColorMatrix`；`setToSaturation` 是 `androidx.compose.ui.graphics.ColorMatrix` 的方法（BOM 2026.06.01 应可用，**待验证 V4**）。

#### P1-2 · Tab 栏指示与图标
- **类型**：改参数
- **文件**：`ui/ReceiptApp.kt`（`:56-79`）、`ui/UiHelpers.kt` 的 `TabGlyph`（`:118-176`）
- **改动**：
  - `indicatorColor = palette.bannerBg` → **`palette.paper`**，并给选中胶囊加 1.5dp `ink` 描边。实现方式：`NavigationBarItem` 的 `indicator` 换成自绘 `Box(Modifier.clip(CircleShape).border(1.5.dp, palette.ink, CircleShape))`（**不用 `palette.desk`**，以保持第二轮「desk 仅 Scaffold 背景」的决定，见 C3）
  - 未选图标色 `palette.inkFaint` → **`palette.inkMuted`**（`emu-03` 里未选图标太淡）
  - `TabGlyph` 的 `size(20.dp)` → **`22.dp`**，`stroke = 1.6.dp` → **`1.8.dp`**
- **预期观感**：选中态从「淡色胶囊」变成「墨色描边胶囊」，缩图 50% 也能分辨。
- **验收**：S1 / S7 / S10 三屏的 Tab 栏局部放大。断言：选中项有 1.5dp 墨色圆环；未选图标为 `inkMuted`。
- **风险**：中。`NavigationBarItem` 的 `indicator` 参数签名在 material3 1.4.0 下为 `@Composable (indicatorColor: Color) -> Unit`（**待验证 V5**）；若签名不同，退回「`indicatorColor = palette.ink.copy(alpha = 0.08f)`」的折中方案（不新增色值）。

#### P1-3 · 撕票页备注区加高 + placeholder 改写
- **类型**：改参数 + 新增默认参数
- **文件**：`ui/receipt/ReceiptFields.kt` 的 `ReceiptLineField`、`CreditActivity.kt:161-168`
- **改动**：
  - 备注 `minLines = 2` → **`minLines = 3`**
  - `ReceiptLineField` 新增参数 `lineHeight: TextUnit? = null`，非空时覆盖 `monoStyle` 的 `lineHeight = size × 1.45f`；备注处传 `lineHeight = 22.sp`（14sp × 1.57，给手写感留呼吸）
  - placeholder「写下你为什么还要刷」→ **「为什么还要刷？写下来，期末你自己看」**
- **折行预算**：placeholder 14sp 等宽，15 个中文字 = `15 × 14 = 210dp` < 328dp（394dp 下），**单行**。备注输入本身 `singleLine = false`，多行是预期行为。
- **预期观感**：备注区从「一行输入框」变成「三行手写区」，暗示「可以写长一点」；placeholder 直接把产品的核心机制（期末回看）说给用户听。
- **验收**：S5（空态）、S6（写满 3 行以上）、S13（键盘弹起）。断言：3 行可见；placeholder 单行；键盘弹起时备注区仍可滚动。
- **风险**：低–中。`minLines` 生效需 `singleLine = false`（已满足）；`lineHeight` 是新增默认参数，不影响其它调用点。

#### P1-4 · 印章式状态行（单据时间行）
- **类型**：改参数（新增一个私有组件）
- **文件**：`ui/receipt/ReceiptCard.kt` 的时间行（`:99-113`）
- **改动**：把现在的 `Text("赊账 ${receipt.minutes} 分钟", 13sp inkMuted)` 换成一枚「印章」：
  - `Box(Modifier.rotate(-4f).border(1.5.dp, palette.penRule, RoundedCornerShape(2.dp)).padding(horizontal = 6.dp, vertical = 2.dp))`
  - 内 `Text("赊账 ${receipt.minutes} 分钟", monoStyle(12.sp, palette.pen, bold = true))`
  - 位置：时间行 `Row` 内，`Spacer(Modifier.weight(1f))` 推到右端（现在时间是左、状态紧跟；改成「时间左 / 印章右」）
  - 退货单的「退货」两字同样处理（`pen` 色）
- **预期观感**：每张票的右下角有一枚蓝色印章。这是「盖章」隐喻的静态版，与 M6 的动态盖章是同一套语言。
- **验收**：S9（小票卷多张单据）、S15（预览页退货单）。断言：印章旋转 −4°、1.5dp `penRule` 描边、文字 `pen` 色、不压住单据号。
- **代价**：`ReceiptCard` 结构变化（第二轮工单 §二 第 20 条只锁了「3dp shape 与 14/12dp padding」，本条不动这两项，**不冲突**）。印章文字限定 ≤8 字（「赊账 30 分钟」= 7 字符），超出则退回普通文字。
- **风险**：中。旋转在窄屏可能压字，需在 394dp 模拟下确认（`wm density 438`）。

#### P1-5 · 深色态纸边受光
- **类型**：新增色值（`paperEdge`，见 §2.1）+ 改参数
- **文件**：`ui/UiHelpers.kt` 的 `ReceiptPanel`（`:84-95`）、`ui/receipt/ReceiptHero.kt`（P0-3 新增）
- **改动**：在 `background(palette.paper)` 之后、`border` 之前插入一条顶部高光线：`Modifier.drawBehind { drawLine(color = palette.paperEdge, start = Offset(1f, 1f), end = Offset(size.width - 1f, 1f), strokeWidth = 1.dp.toPx()) }`
- **预期观感**：深色态下每张纸的顶边有一道 5% 白的高光，纸从「线框」变成「有厚度的片」。浅色态 `paperEdge` 为全透明，视觉零变化。
- **验收**：S14（深色今日）、S16（深色账单）。断言：浅色态截图与改动前**视觉一致**（可对比第二轮 `emu-03`）；深色态纸顶边有可辨高光。
- **风险**：低。浅色 `Color(0x00000000)` 画线等于不画。

#### P1-6 · 「退货」的正向语义用蓝笔
- **类型**：改参数（颜色）
- **文件 / 位置**：
  1. `ui/receipt/ReceiptHero.kt`（P0-3）次数行右侧「退货 N 次」→ `palette.pen`（已在 P0-3 参数表中）
  2. `ui/receipt/ReceiptCard.kt:74-81` 退货单「状态  已退货 · 未计入」`valueColor = palette.ink` → **`palette.pen`**（`bold = true` 保持）
  3. `ui/BillsTab.kt:122` 「赊账 N 次 · 退货 N 次」拆成两段：左 `inkMuted`、右 `pen`，用 `Row` + `weight`（与 Hero 次数行一致）
- **预期观感**：全应用第一次出现「蓝色 = 你做对了」。退货不再是一行灰字。
- **验收**：S1（今日次数行）、S9（退货单）、S15（预览页退货单）、S7（账单本周行）。
- **风险**：低。但这是**语义边界最敏感的一条**——若 root 否决 Q1（不引入蓝笔），本条自动降级为「`ink` + bold」。
- **注意**：退货单在真实列表**不可达**（规格 §7 既有语义，遗留②），所以第 2 小项只在预览页可见；第 1、3 小项在真实界面可见。

---

### 2.4 P2 · 4 条（有余量再做）

#### P2-1 · 商品行高 50dp → 56dp
- **文件**：`ui/GoodsTab.kt:183-186`
- **改动**：`padding(horizontal = 8.dp, vertical = 8.dp)` → `padding(horizontal = 10.dp, vertical = 14.dp)`（28dp 图标 + 28dp 上下 = 56dp）
- **观感**：列表从「紧凑」变成「可点」，与 48dp 触摸目标匹配。
- **验收**：S10。断言：行高 56dp；`ReceiptCheck` 的 48dp 触摸占位仍垂直居中。

#### P2-2 · 本周账单行改三栏对齐
- **文件**：`ui/BillsTab.kt:139-160`
- **改动**：现在是「名称 `weight(1f)` + `时长 · 应付 N 单位` 一整段右对齐」。改为三栏：名称 `weight(1f)` + `maxLines = 1` + `TextOverflow.Ellipsis`；时长 `Modifier.width(72.dp)` + `textAlign = TextAlign.End` + 13sp `inkMuted`；应付 `textAlign = TextAlign.End` + 12sp `pen`（P1-6 同步）
- **折行预算（394dp）**：可用 328dp − 72（时长）− 16（间距）= 240dp 给「名称 + 应付」。应付最长「应付 196 道大题」≈ 12sp 下 `2×12 + 3×7.2 + 1×7.2 + 3×12 = 84dp` → 名称列剩 156dp ≈ 13sp 下 12 个中文字，够；超出走 ellipsis。
- **观感**：三栏对齐后，「本周账单」从一段挤在一起的小字变成可扫读的表。
- **验收**：S7 / S8。断言：时长右对齐、应付右对齐、名称超长出省略号不折行。

#### P2-3 · 柱状图峰值柱用蓝笔
- **文件**：`ui/charts/HourlyBarChart.kt:72-80`
- **改动**：`peakHour` 那根柱的 `color = palette.pen`，其余保持 `palette.inkMuted`；峰值标注文字（`:82-95`）色 `palette.ink` → `palette.pen`
- **观感**：一眼看出「哪一小时最贵」。
- **验收**：S8（单柱态应整根为蓝）、S7（多柱态）。
- **风险**：低。`peakHour` 是 `indexOfFirst { it > 0 && it == maxValue }`（并列取最左），不变。

#### P2-4 · R28 遗留：`GoodsTab` 竖虚线补 width
- **文件**：`ui/GoodsTab.kt:249`（`QuickValues` 内）与 `:288`（`ConversionPresets` 内）
- **改动**：`VerticalDashedDivider()` → `VerticalDashedDivider(modifier = Modifier.width(9.dp))`（**实现本身不改**，只改调用点，符合 `AGENTS.md` 硬约束）
- **观感**：预设格之间的竖虚线从 0.5dp 的残线变成完整虚线。
- **验收**：S12（商品 Tab 滚到「今日额度」与「换算设置」两处）。断言：竖虚线可见且与 `ReceiptCell` 垂直居中。
- **风险**：极低。需 `import androidx.compose.foundation.layout.width`（文件已 import）。

---

### 2.5 改动清单汇总

| 编号 | 标题 | 类型 | 主要文件 | 风险 |
|---|---|---|---|---|
| P0-1 | 新增 `pen` / `penRule` / `paperEdge` | 新增色值 | `ReceiptTheme.kt` | 低 |
| P0-2 | 备注文字与光标转蓝笔 | 改参数 + 新增默认参数 | `ReceiptFields.kt`、`CreditActivity.kt`、`ReceiptCard.kt` | 低 |
| P0-3 | 今日合计主票化 `ReceiptHero` | **新增组件** | 新建 `ReceiptHero.kt`、`TodayTab.kt`、`BillsTab.kt`、`ReceiptFields.kt` | 中 |
| P0-4 | 从票降级 + 间距分组 | 改参数 | `UiHelpers.kt`、`TodayTab.kt` | 低 |
| P0-5 | 空态插画（没打印的票） | 新增参数 + Canvas | `EmptyReceiptHint.kt` | 低 |
| P0-6 | 图表 / 排行空态与单项态 | 改参数 | `HourlyBarChart.kt`、`RankList.kt` | 低–中 |
| P0-7 | 文案去工具腔（10 处成品句） | 改参数 | `CreditActivity.kt`、`OnboardingCard.kt`、`TodayTab.kt`、`ReceiptPaper.kt`、`BillsTab.kt` | 低 |
| P0-8 | 总开关去红 | 改参数 | `TodayTab.kt` | 低 |
| P1-1 | 图标去彩 + 圆形裁切 + 已管控底色 | 改参数 | `GoodsTab.kt` | 中 |
| P1-2 | Tab 栏指示与图标 | 改参数 | `ReceiptApp.kt`、`UiHelpers.kt` | 中 |
| P1-3 | 备注区加高 + placeholder | 改参数 + 新增默认参数 | `ReceiptFields.kt`、`CreditActivity.kt` | 低–中 |
| P1-4 | 印章式状态行 | 新增私有组件 | `ReceiptCard.kt` | 中 |
| P1-5 | 深色纸边受光 | 新增色值 + 改参数 | `UiHelpers.kt`、`ReceiptHero.kt` | 低 |
| P1-6 | 退货的正向语义用蓝笔 | 改参数 | `ReceiptHero.kt`、`ReceiptCard.kt`、`BillsTab.kt` | 低 |
| P2-1 | 商品行高 56dp | 改参数 | `GoodsTab.kt` | 低 |
| P2-2 | 本周账单三栏对齐 | 改参数 | `BillsTab.kt` | 低 |
| P2-3 | 峰值柱用蓝笔 | 改参数 | `HourlyBarChart.kt` | 低 |
| P2-4 | R28 竖虚线补 width | 改参数 | `GoodsTab.kt` | 极低 |

---

## 3. 动效系统规格表

### 3.0 全局规则

**时长档**（只用这 13 个值，不许自由取值）：90 / 120 / 160 / 180 / 220 / 240 / 280 / 320 / 360 / 380 / 400 / 500 / 580 ms。

**曲线档**（只用这 4 组 spring + 3 组 tween）：

| 档位 | 参数 | 用途 |
|---|---|---|
| press | `spring(dampingRatio = 0.9f, stiffness = 900f)` | 按压回弹，几乎无过冲 |
| settle | `spring(dampingRatio = 0.82f, stiffness = 380f)` | 纸到位（入场、列表项），轻微过冲一次 |
| pop | `spring(dampingRatio = 0.55f, stiffness = 260f)` | 撕纸、到线红点，明显过冲 |
| stamp | `spring(dampingRatio = 0.45f, stiffness = 700f)` | 盖章，硬落定 |
| tween 短 | `tween(120..180, LinearEasing)` | 纯色变化 |
| tween 入 | `tween(220..360, LinearOutSlowInEasing)` | 减速到位 |
| tween 出 | `tween(180..380, FastOutLinearInEasing)` | 加速离开 |

**触感三档**：轻 = `HapticFeedbackType.TextHandleMove`；中 = `HapticFeedbackType.LongPress`；重 = `Vibrator` 20–30ms（**仅 M5 / M6**，全应用只有这两处允许用 Vibrator）。

**全局禁令**：不做无限循环动画（呼吸、闪烁、脉冲）；不做 >1s 的动效；除 M8（单据高度展开）与 M13（引导卡折叠）外，**不许有改变布局尺寸的动效**；不许有横向滑动转场（纸从打印机里是纵向出来的）。

**动效总开关（必须实现，且必须实测）**

新建 `ui/receipt/MotionSpec.kt`（**零 Compose 依赖**，可 JVM 单测，见 §3.2 第 5 条）：

```kotlin
package com.timereceipt.app.ui.receipt

/**
 * 动效常量与开关判定。纯 Kotlin，零 Compose 依赖，方便 JVM 单测。
 * （参照 QuotaLine.kt 的做法：需要单测的纯函数不要放进 Compose 文件类。）
 */
internal object MotionSpec {
    const val PRESS_MS = 90
    const val SHORT_MS = 120
    const val BASE_MS = 220
    const val ENTER_MS = 320
    const val COUNT_UP_MS = 500
    const val TEAR_MS = 380
    const val TEAR_TOTAL_MS = 580
    const val STAMP_MS = 220

    /** 系统动画缩放为 0（用户开了「减少动态效果」）或读不到时，整体关闭动效。 */
    internal fun motionEnabled(animatorDurationScale: Float): Boolean =
        animatorDurationScale > 0f
}
```

读取方式：`Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)`，在 `MainActivity.onResume` 与 `CreditActivity.onResume` 各读一次，写进 `MainViewModel` 的一个 `MutableState<Boolean>`（**不要每帧读，也不要只在首次组合读**——用户可能在设置里改）。

**待验证项 V1（必须先实测，因为它决定实现复杂度）**：Compose BOM 2026.06.01 下，`tween` / `spring` 是否**已经**受 `ANIMATOR_DURATION_SCALE` 缩放（`WindowRecomposer` 会从该设置提供 `MotionDurationScale`）。
- 若**已受控**：只需在 `motionEnabled == false` 时额外关闭**粒子（M5 纸屑）与触感**，动画本身会瞬时完成；
- 若**不受控**：所有 `animate*` 必须显式传 `snap()`（`androidx.compose.animation.core.snap`）替代 spring/tween。
验证方法：`adb shell settings put global animator_duration_scale 0` → 冷启动 → 录屏看撕票是否瞬时结束。**这是设计推论，不是已验证事实**，实施方必须先跑这一条再决定写法。

### 3.1 动效规格表

**列说明**：「受控」= 是否受 `ANIMATOR_DURATION_SCALE` 控制（关闭时全部退化为终值瞬时到位，且**无粒子、无触感**）。

| 编号 | 场景 | 动作（位移·缩放·透明度·形变·粒子） | 时长 | 曲线 | 触发条件 | 不重播条件 | 受控 | 触感 |
|---|---|---|---|---|---|---|---|---|
| **M1** | 首屏入场（今日 Tab） | 主票 `translateY 24dp → 0` + `alpha 0 → 1`；四张从票 stagger 70ms，每张 `translateY 12dp → 0` + `alpha 0 → 1` | 主票 360ms；从票 260ms/张（总 470ms） | 主票 settle；从票 `tween(260, LinearOutSlowInEasing)` | `TimeReceiptRoot` 首次组合（冷启动后第一次进今日 Tab） | Tab 切走再回不播；退后台再回不播；5 秒轮询不播 | 是 | 无 |
| **M2** | Tab 切换 | `Crossfade` 包裹 `when` 分支；新内容 `translateY 8dp → 0`，旧内容 `alpha 1 → 0` | 220ms | `tween(220, FastOutLinearInEasing)` | `tabIndex` 变化 | 点当前 Tab（index 未变）不播 | 是 | 轻 |
| **M3** | 数字变化（今日消费 / 应付 / 全机总时长） | 显示值从**上一次显示值**插值到目标值；变化量 ≥1 个显示单位时数字容器 `scale 1 → 1.06 → 1` | count-up 500ms；scale 220ms | count-up `tween(500, LinearOutSlowInEasing)`；scale `pop(0.6f, 500f)` | `totalSeconds` / `dueUnits` / `deviceTodaySeconds` 值变化 | **值未变不播**（5 秒轮询的主场景）；起点必须存 ViewModel（见 §3.2 第 2 条） | 是 | 无（太频繁） |
| **M4** | 额度到线 | 填充色 `inkMuted → accent`；整条 `translateX 0 → -3dp → 3dp → -2dp → 0`；末端红点 `scale 0 → 1.3 → 1` | 抖动 4×70 = 280ms；红点 240ms | 色 `tween(180)`；抖动 `keyframes`；红点 `pop(0.5f, 600f)` | `isOverQuota` 由 false 变 true 的**那一帧** | 已在超额态时轮询不播（ViewModel 里 `hasPlayedQuotaHit` 标记） | 是 | 中（LongPress 一次） |
| **M5** | **撕票提交（唯一情绪重击）** | **a** 票面 `scale 1 → 0.97`；**b** 撕纸：footer（虚线 + 合计行 + `ZigzagTear`）`translateY 0 → -36dp` + `rotation 0 → -2.5°` + `alpha 1 → 0`，票面上半 `translateY 0 → +10dp`（被扯动），撕口处生成 **6 片纸屑**（4×6dp 三角，Canvas）：`translateY 0 → 60~120dp`（每片不同）、`rotation 0 → ±180°`、`alpha 1 → 0`；**c** 整页 `alpha 1 → 0` → `finish()` | a 80 + b 380 + c 120 = **580ms** | a `tween(80, LinearEasing)`；b `pop(0.55f, 260f)`；纸屑 `tween(380, FastOutLinearInEasing)`；c `tween(120, LinearEasing)` | 点击主按钮且 `noteValid && targetPkg != null` | `submitted` 标志位 + 两个按钮立即 `enabled = false` | 是；关闭时跳过 a/b/c 直接 `finish()`（**仍必须先写单**） | a 段中；b 段开始时 **重**（Vibrator 20ms） |
| **M6** | 退货盖章 | 票面 `scale 1 → 0.98 → 1`；「已退货」印章 `scale 1.6 → 1` + `alpha 0 → 1` + `rotation -8° → -4°`；印章落下帧票面 `translateY 0 → 3dp → 0` | 票面 180ms + 印章 220ms = **400ms**，之后才跳转 | 印章 `stamp(0.45f, 700f)` | 点击「退货 · 回去学习」 | 一次性 | 是；关闭时直接跳转 | 印章落下帧 **重**（Vibrator 30ms） |
| **M7** | 柱状图生长 | 24 根柱高度比例 `0 → 目标`，stagger 12ms/根（从 0 点顺序）；峰值标注在全部长完后 `alpha 0 → 1` | 单根 280ms；全播 280 + 23×12 = 556ms；标注 160ms（delay 560ms） | 单根 `spring(0.75f, 420f)` | **首次**进入账单 Tab | 切 Tab 回来不播；轮询不播；数据变化不播（柱子直接到位）。**「首次」标记必须存 ViewModel** | 是；关闭时直接画满 | 无 |
| **M8** | 小票卷新增单据 | 新单据 `translateY -16dp → 0` + `alpha 0 → 1` + 高度 `0 → 自然高`（`animateContentSize`） | 位移/alpha 320ms；高度 220ms | settle | `state.today.receipts.size` 增加 | size 未变不播；轮询不播 | 是 | 无 |
| **M9** | 勾选框（`ReceiptCheck`） | 方格底色 `paper → ink`；方格 `scale 0.85 → 1`；勾线两段依次画出（段 1 60ms、段 2 80ms） | ≤180ms | 色 `tween(120)`；scale `pop(0.6f, 700f)`；勾线 `tween` | `onCheckedChange` | 状态未变不播 | 是 | 轻 |
| **M10** | 预设格 / 单选 | `ReceiptCell` 选中底色 `Transparent → bannerBg`；**字重不变**（避免文字抖动）；`RadioButton` 保持 Material 原生动画 | 150ms | `tween(150)` | 点击 | 状态未变不播 | 是（Material RadioButton 本身也受控） | 轻 |
| **M11** | 管控总开关 | 保持 Material `Switch` 内置动画；仅改色（P0-8） | Material 默认 | Material 默认 | `onCheckedChange` | — | 是 | 轻（Switch 不自带触感，需手动加） |
| **M12** | 按压反馈（主按钮 / 预设格 / 印章） | 按下 `scale 1 → 0.985`，松开回 1；ripple 用 `palette.ink.copy(alpha = 0.08f)`、bounded | 按下 90ms；松开 160ms | press | `interactionSource` 按下 / 抬起 | — | scale 是；ripple 由系统控制 | 无（ripple 已有反馈） |
| **M13** | 引导卡折叠（展开 ↔ 紧凑） | 高度 `animateContentSize` + 内容 `Crossfade` | 高度 220ms；内容 180ms | `tween` | `coreReady` 变化 | 状态未变不播 | 是 | 无 |
| **M14** | 「今日损失」句换字 | 整句 `Crossfade`（旧句 → 新句），**不做逐字** | 220ms | `tween(220)` | `seconds` 或 `units` 变化 | 值未变不播（与 M3 同源） | 是 | 无 |
| **M15** | 撕票页入场 | 整页纸 `translateY 40dp → 0` + `alpha 0 → 1`；footer 的 `ZigzagTear` 延后 120ms `alpha 0 → 1` | **240ms**（上限，见下） | `spring(0.85f, 320f)` | `CreditActivity.onCreate` 首次组合 | `onNewIntent` 复用同一实例不播（`singleTask`） | 是；关闭时直接显示 | 无 |
| **M16** | 备注达标瞬间 | 「还差 N 个字」→「已达标 · N 字」`Crossfade` 160ms；主按钮 `containerColor paper → accent`（`animateColorAsState`）+ border `1dp inkFaint → 无` | ≤200ms | `tween(180)` | `trimmed.length` **首次** ≥ 4 | 继续打字不重播（只在跨越阈值那一次） | 是 | 轻（一次） |
| **M17** | 通知到达 | **明确不做**。通知由系统绘制；不做自定义动效、不做弹窗、不做 heads-up 覆盖（红线） | — | — | — | — | — | — |
| **M18** | 搜索过滤（商品 Tab） | **明确不做**。结果列表 `alpha` 闪烁会显廉价，且会打断输入 | — | — | — | — | — | — |
| **M19** | 键盘弹起（撕票页） | **不做自定义动效**，交给 `Modifier.imePadding()`（系统 inset 动画，随系统） | 系统 | 系统 | 键盘弹起 | — | 系统控制 | 系统 |

**M5 / M6 的链路顺序（硬约束，违反会丢单）**

```
submit():  ledger.addReceipt(CREDIT) → settings.setGrace(...) → ReminderControl.notifyHandled(notifId)
            → NotificationManager.cancel(notifId) → 启动动画协程 → 动画播完 → finish()

refund():  ledger.addReceipt(REFUND) → ReminderControl.notifyHandled(notifId)
            → NotificationManager.cancel(notifId) → 播 400ms 盖章 → startActivity(HOME) → finish()
```

**不许**在动画期间写单；**不许**把 `finish()` 提到动画之前。现状 `CreditActivity.kt:377-390`（submit）与 `:392-427`（refund）都是同步函数，必须改成「写单部分保持同步 + 动画与收尾进协程」。

**M15 的时长上限理由**：撕票页是用户**点通知后要立刻用**的页面。入场动效超过 240ms 会让「点通知 → 能写字」的感知延迟变长。硬约束：**入场动效不得阻塞输入**，备注框必须在 240ms 内可点（用 `alpha` + `translateY`，不要用会拦截触摸的容器）。

### 3.2 实现要点与工程陷阱（实施方必读）

1. **动效开关必须实测（V1）**——见 §3.0。**不要**假设 Compose 已受 `ANIMATOR_DURATION_SCALE` 控制。

2. **三个标记必须放 `MainViewModel`，不能用 `remember` / `rememberSaveable`（C8，本方案最大的翻车点）**
   `ReceiptApp.kt:87-92` 的 Tab 切换是 `when` 硬切，**分支切换会销毁该分支的组合**。因此：
   - M3 的「上一次显示值」（count-up 起点）→ `MainViewModel.lastDisplayedSeconds` / `lastDisplayedUnits`
   - M4 的「到线动效已播过」→ `MainViewModel.quotaHitPlayed`
   - M7 的「柱状图已生长过」→ `MainViewModel.hourlyChartGrown`
   - M1 的「首屏入场已播过」→ `MainViewModel.homeEntered`
   `ui/MainViewModel.kt` 属于 UI 层，**本轮可改**（不改 `data/**` 与 `domain/**`）。若放在 `rememberSaveable` 里，切一次 Tab 就会全部丢失 → count-up 会从 0 重新数、柱状图会重复生长，**直接违反「5 秒轮询不重播」与「只在首次进入该 Tab 时播」两条硬约束**。

3. **M8 需要 `ReceiptPaper` 加 key**
   `ui/receipt/ReceiptPaper.kt:38` 现在是 `Column { ordered.forEachIndexed { ... } }`。整列表重建时没有稳定 key，动画会误触发。必须改成 `key(receipt.id) { ReceiptCard(...) }` 包裹（或外层换 `LazyColumn` 的 `items(key = { it.id })`——但它在 `ReceiptPanel` 里，**保持 `Column` + `key()` 更安全**）。

4. **M9 需要 `ReceiptCheck` 改造绘制方式**
   `ReceiptCheck.kt:53-69` 现在是 `if (checked) { Canvas { ... } }` 条件绘制。勾线生长动画要求**常驻 Canvas**，用 `progress: Float` 控制两段折线的绘制长度（`PathMeasure` 取段）。

5. **纯函数与单测文件（避免重踩 JVM classpath 坑）**
   - 新建 `app/src/main/java/com/timereceipt/app/ui/receipt/MotionSpec.kt`：**只 import `kotlin.*`**，零 `androidx.*`（见 §3.0 代码）
   - 新建 `app/src/test/java/com/timereceipt/app/ui/MotionSpecTest.kt`（参照现有 `QuotaLineTest.kt` 的位置与写法），至少覆盖：`motionEnabled(0f) == false`、`motionEnabled(0.5f) == true`、`motionEnabled(1f) == true`、以及各时长常量非负
   - **不许**把 `MotionEnabled` 的 Compose 读取（`LocalContext` / `Settings.Global`）放进 `MotionSpec.kt`——那会让整个文件带上 Android/Compose 依赖，单测又会在 classpath 上炸

6. **M12 的 ripple 待验证（V2）**：material3 1.4.0 下应使用 `androidx.compose.material3.ripple()`（`rememberRipple()` 在新版本已 deprecated）。若两者都不可用，退回 `Modifier.clickable()` 默认 indication（Material 默认 ripple，色为 `primary` 即 `accent`——**这会让红色出现在按压态**，需改用 `indication = null` + 自绘按压 scale）。**先查依赖再写**。

7. **动效不得引入新依赖**：全部用 `animateFloatAsState` / `animateIntAsState` / `animateColorAsState` / `Animatable` / `AnimatedVisibility` / `Crossfade` / `animateContentSize` / `Transition` / `spring` / `tween` / `keyframes` / `snap` + Canvas 绘制。**不许** Lottie、**不许**任何第三方动画库。

---

## 4. 与既有红线的冲突清单

| 编号 | 触碰的第二轮决定 | 本方案的做法 | 我的建议 | 代价 |
|---|---|---|---|---|
| **C1** | accent 白名单（只允许 7 处） | 新增第二语义色 `pen` | **采纳，但必须先拍板 Q1/Q2**。语义边界：红 = 系统算出的欠；蓝 = 用户写下的 / 用户自己选的。**选中态仍归 `ink`**，不因蓝笔而松动 | 新增 3 个色值 + 4 处改色；若否决，P0-2 / P1-4 / P1-6 全部降级（备注回 `ink`、退货回 `ink`+bold、印章回 `inkMuted`） |
| **C2** | 「新增文案与数字必须验证不折行（真机 394dp）」 | 本轮**没有真机** | **用 `adb shell wm density 438` 把模拟器压到 394.5dp 做折行验收**，测完 `wm density reset`。这是无真机条件下唯一可行的替代 | 需要在验收清单里多跑一轮（§7 已含 S2 / S17）；`wm density` 会改变截图分辨率（1080×2400 不变，dp 变小），不影响其它断言 |
| **C3** | `desk` **仅** `ReceiptApp` 的 Scaffold 背景用 | P1-2 提议把 Tab 指示器换 `desk`（R30） | **不采纳 R30**。改用 `paper` + 1.5dp `ink` 描边胶囊，保持 `desk` 唯一用途 | 描边胶囊比纯色胶囊重；换来 `desk` 语义不被稀释 |
| **C4** | `ReceiptCard` 无 shadow、无整单 alpha | P0-3 主票化想给主票加阴影 | **不加 shadow**。主次靠「抬头 + 撕口 + 直角 + 40sp」建立 | 若 root 觉得主票还不够重，只能靠继续放大数字（42→44sp），不能靠阴影 |
| **C5** | `ReceiptCard` 的 3dp shape 与 14/12dp padding 不改（工单 §二 第 20 条） | P1-4 印章改时间行结构 | **不冲突**。印章只改时间行内部，shape 与 padding 一个不动 | 无 |
| **C6** | `docs/UI与动效细化.md` §2.1 明确禁止 spring / 粒子 / 页面转场 | 本方案 §3 全部用到 | **正式声明 §2.1 作废、§2.2 被 §3 取代**（已在 §0 写明）。执行方若读到旧文档会拒绝实施 | 需要 root 在派发实施任务时**明确指向本方案**，避免两份动效表并存 |
| **C7** | 第二轮工单 §四 的回退梯度写「浅 desk 改 `#D9CFBA` / 暗 desk 改 `#0A0908`」 | 本轮硬约束「现有 20 个色值不许改值」 | **回退梯度改为新增字段**（如 `deskDeep`），绝不改 `desk` 的值。§8 已按此改写 | 多一个色值字段；换来「20 个色值不许改」这条硬约束不被破坏 |
| **C8** | Tab 用 `when` 硬切（第二轮未改） | M3 / M4 / M7 / M1 的「不重播」标记 | **标记必须放 `MainViewModel`**（`remember` / `rememberSaveable` 在 `when` 分支切换时都会丢）。这是本方案最大的实施陷阱 | `MainViewModel` 增加 4 个字段（UI 层，可改）；若放错位置，会直接违反「轮询不重播」「只在首次播」两条硬约束 |
| **C9** | 批次二 §2.3「动效不得阻塞交互」 | M5 撕票提交动效 580ms | **建议明确「M5 / M6 例外」**：动效期间两个按钮立即 `enabled = false`、`submitted = true`，返回键在动效期间被吞掉（`onBackPressedDispatcher` 拦截 580ms）。单据与宽限已在动效前落盘，所以吞返回键不会丢单 | 580ms 内用户不能取消（但此时已提交，取消本来也没意义）；若 root 认为不能吞返回键，改为允许返回但动效立即终止 |
| **C10** | 撕票提交链路「先写单与宽限 → 再播动效 → 最后 `finish()`」 | M5 / M6 依赖它 | **完全遵守**，已在 §3.1 写死顺序。实施方需注意：`submit()` 与 `refund()` 从同步函数改成「同步写单 + 协程播动画 + 收尾」 | `refund()` 的 `startActivity(HOME)` 也必须延后到动画之后（现状在 `finish()` 之前）；MIUI「后台弹出界面」拦截风险不变（仍是前台 Activity 发起） |
| **C11** | 5 秒轮询时数值未变化不得重播；柱状图生长只在首次进入该 Tab 时播 | M3 / M4 / M7 / M8 / M14 全部涉及 | 实现要点：**用值比较触发，不要用重组触发**——`LaunchedEffect(targetValue)` 只在值变化时启动；count-up 起点存 ViewModel | 见 C8 |
| **C12** | 退货单只加计数不进 `receipts`（规格 §7 既有语义，遗留②） | P1-6 第 2 小项（退货单状态行用蓝笔）、P1-4（退货印章） | **不碰规格**。M6 的印章盖在「撕票页当场这张票」上，**不依赖列表**，所以正向反馈在本轮依然可达；「退货单删除线视觉」仍只在预览页可达 | 退货单在真实列表仍不可见；是否让退货单进列表属规格级决策，本方案不越界（列为 Q12 的选项之一供 root 参考，但**不推荐本轮动**） |

**另有 3 条「不冲突但易被误判」的说明**

- `ReceiptTotals` 保留不删（P0-3）——预览页现有 item 在用它，第二轮授权是「预览页只新增 item、不改现有 item」。
- `VerticalDashedDivider` 实现不改（P2-4）——只改 `GoodsTab.kt:249` 与 `:288` 两个调用点传 `Modifier.width(9.dp)`。
- `ZigzagTear` 的 16 齿 / 14dp / 1.5dp 与 `DashedDivider` 的 dash5 / gap4 / 1dp **一个不动**——P0-5 的空态插画是新画的图形，不复用也不改这两个组件。

---

## 5. 开放问题（12 条，供 root 一次性拍板）

每条给互斥选项 + 我的推荐 + 代价。**不拍板不能开工**——P0 里的 P0-2 / P0-3 依赖 Q1 / Q3。

### Q1 · 是否引入第二强调色「蓝笔 `pen`」

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 引入 `pen`（推荐）** | 浅 `#2B4C9B` / 暗 `#8FA8E8`，语义 = 用户写下的 / 用户自己选的 | 新增 3 个色值字段 + 4 处改色；需要维护「红=欠、蓝=你写的」这条边界纪律 |
| ② 荧光笔高亮（只做底） | 浅 `#E4EE5A` 一类，只做高亮底块，不做文字 | 在暖白纸上对比约 1.3:1，**不能承载文字**，识别度完全依赖块面；暗色态需要另一套 |
| ③ 不加第二色，改用「墨色加粗 + 底纹」 | 零新增色值 | 记忆点弱，「你做对了」仍然没有视觉分量；年轻化收益减半 |
| ④ 绿色（完成） | 浅 `#2F7A4F` 一类 | 红绿在色觉障碍下难分；且绿色在「欠账」语境里容易读成「额度充足」 |

**推荐 ①**。理由：蓝笔 + 红笔是「作业被批改」的通用视觉惯例，与期末周场景直接对应；对比度 7.5:1 可承载文字；与纸墨语言协调（圆珠笔写在热敏纸上）；不引入角色或 emoji。

### Q2 · 备注文字与光标是否一并转蓝

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 备注文字 + 光标都 `pen`（推荐）** | 撕票页输入时就是蓝字 | `accent` 少一处（光标），白名单更纯；P0-2 一次做完 |
| ② 只备注文字 `pen`，光标留 `accent` | 改动更小 | 页面出现「蓝字 + 红光标」，两种语义在同一输入框里打架 |
| ③ 都不动 | 备注保持墨色 | 票面上没有第二种颜色，Q1 的收益归零 |

**推荐 ①**。

### Q3 · 是否做「主票化」`ReceiptHero`，账单首屏是否同步

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 做，且今日 + 账单两处同步（推荐）** | 40sp 数字 + 抬头 + 撕口 + 直角 | 新增组件 + 两处调用点改造；工作量中；保持第二轮「账单首屏与今日一致」的已验收项 |
| ② 做，但只改今日 Tab | 工作量减半 | **破坏**第二轮工单 §三.6 已通过的验收项（「账单首屏与今日完全一致」） |
| ③ 只把数字放大到 34sp，不改容器 | 风险最低 | 层级收益减半，五个面板仍然同构 |
| ④ 不做 | — | D1 / D7 的诊断无法解决，「简陋」的主要成因保留 |

**推荐 ①**。**注意**：选 ② 等于主动放弃一条已验收的一致性约定，需要 root 明确认可。

### Q4 · 撕票页是否加「退货盖章」

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 做（推荐）** | 印章 + 400ms 动效 + 30ms 震动 | 撕票页新增一个印章组件；退货链路的 `startActivity(HOME)` 延后 400ms |
| ② 不做 | 退货仍然零正向反馈 | M6 整条作废；「退货」在 UI 上永远是灰字 |

**推荐 ①**。这是全应用唯一能给「用户做对了」以反馈的地方。

### Q5 · 第三方应用图标是否去彩

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 灰度 + 圆形裁切 28dp（推荐）** | 与纸墨语言统一 | 品牌识别度下降（用户主要靠文字 + 图标形状识别，可接受） |
| ② 保留彩色，仅加圆形裁切 28dp | 品牌识别保留 | 八个高饱和色块仍在，商品 Tab 仍像设置页 |
| ③ 完全不动 | 零风险 | D5b 保留 |

**推荐 ①**。若 root 觉得灰度太狠，选 ② 也能拿到一半收益。

### Q6 · Tab 选中指示

| 选项 | 说明 | 代价 |
|---|---|---|
| **① `paper` 底 + 1.5dp `ink` 描边胶囊（推荐）** | 保持 `desk` 唯一用途 | 描边胶囊比纯色胶囊重一点 |
| ② `indicatorColor` 换 `desk`（R30） | 改动最小 | **破坏**第二轮「`desk` 仅 Scaffold 背景」的决定 |
| ③ 保持 `bannerBg` | 不动 | `bannerBg` 对 paper 仅 1.12:1，`emu-03` 缩图 50% 后难辨 |

**推荐 ①**。**待验证 V5**：`NavigationBarItem` 的 `indicator` 参数签名（material3 1.4.0）。

### Q7 · 动效总开关的粒度

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 只读 `ANIMATOR_DURATION_SCALE`（推荐）** | 尊重系统「减少动态效果」 | 用户无法在应用内单独关动效（但系统设置本来就能关） |
| ② 加应用内「减少动效」设置项 | 更可控 | 需新增设置项 + 存储（可用 `MainViewModel` 自己的 `uiPrefs`，**不碰 `data/Settings`**）；设置项 UI 又要占一屏 |
| ③ 不做开关 | — | 违反本轮硬约束（必须读 `ANIMATOR_DURATION_SCALE`） |

**推荐 ①**。

### Q8 · 撕票提交动效时长

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 580ms（推荐）** | 80 + 380 + 120 | 主按钮 0.58s 不可点；返回键需吞掉（C9） |
| ② 360ms | 更快，不易被误以为卡住 | 纸屑看不清，情绪重击减弱 |
| ③ 900ms | 更重 | 拖沓；用户可能以为卡死而强退 |

**推荐 ①**。若 root 担心「卡住」感，选 ② 并把纸屑减到 4 片。

### Q9 · 纸屑数量与形态

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 6 片 4×6dp 三角（推荐）** | Canvas 画 6 个 path | 成本可忽略；411dp 下不乱 |
| ② 10 片更小（3×4dp） | 更碎 | 偏乱，且在 411dp 下与撕口锯齿混在一起 |
| ③ 不做粒子，只做撕开 | 最简单 | 情绪重击明显减弱；用户已授权粒子，不必放弃 |

**推荐 ①**。

### Q10 · 空态插画

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 空白小票线稿 48×56dp（推荐）** | 一张没打印的票 | 新增一段 Canvas 绘制；5 个空态调用点都受影响（都是正面影响） |
| ② 不加图形，只把两行字居中并加大 | 改动最小 | 仍然空洞，D3 保留 |
| ③ 保持现状 | — | D3 保留 |

**推荐 ①**。

### Q11 · 柱状图空态

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 56dp 空态（基线 + 一行字）（推荐）** | 空白面积从约 60% 降到 30% 以下 | `HourlyBarChart` 加一个分支 |
| ② 保留 120dp 空画布 | 不动 | D3 保留；账单首屏仍然空 |
| ③ 空态时整块隐藏 | 最省空间 | 面板会塌成一行字，破坏面板节奏；且用户不知道这里本来有图表 |

**推荐 ①**。

### Q12 · 三条遗留项是否本轮一并修

| 选项 | 说明 | 代价 |
|---|---|---|
| **① 修 `imePadding` + R28（推荐）** | 撕票页外层 Column 加 `Modifier.imePadding()`；`GoodsTab.kt:249` / `:288` 两处竖虚线补 `width(9.dp)` | `imePadding` 需模拟器复现验证（模拟器键盘弹起不 resize，**正是验证它的好环境**）；R28 极小 |
| ② 只修 R28 | 最小 | 撕票页 footer 继续被键盘遮（遗留①） |
| ③ 都不修 | 零额外风险 | 遗留①③ 继续挂着 |

**推荐 ①**。**不在本轮动**：遗留②（退货单是否进 `receipts` 列表）——那是规格级决策（改 `data/Ledger` 语义），超出本轮「只动 UI」的边界。

---

## 6. 不要动清单

### 6.1 文件级（本轮实施 Agent 一个都不许碰）

- `app/src/main/java/com/timereceipt/app/domain/**`
- `app/src/main/java/com/timereceipt/app/data/**`（`Pricing` / `Ledger` / `Settings` / `AppCatalog` 只读引用）
- `app/src/main/java/com/timereceipt/app/service/**`
- `app/src/main/java/com/timereceipt/app/notify/**`（渠道、NOTIF_ID、PendingIntent、§5 三路文案模板、`ReminderControl`）
- `app/src/main/java/com/timereceipt/app/RefundReceiver.kt`
- `app/src/main/AndroidManifest.xml`、`app/src/debug/AndroidManifest.xml`
- `app/build.gradle.kts`、根 `build.gradle.kts`、`settings.gradle.kts`、`gradle.properties`、`gradle/wrapper/**`
- `app/src/main/res/values/strings.xml`（**中文文案直接写在各自的 Kotlin 文件里**）
- `app/src/main/res/raw/printer.wav`、`tools/gen_printer_wav.py`（批次二 §2.4 本轮不做）
- 现有 5 个测试类（只允许**新增** `MotionSpecTest.kt`）
- 预览页 `ReceiptPreviewActivity.kt` 的**现有 item**（只允许新增 item）

### 6.2 色值级

- `ReceiptPalette` **现有 20 个色值（10 字段 × 2 主题）一个不许改值**——包括 `desk`（第二轮回退梯度里的 `#D9CFBA` / `#0A0908` 也**不许**直接改，见 C7）
- 只允许**新增**字段：`pen` / `penRule` / `paperEdge`（以及回退时可能需要的 `deskDeep`）
- `ReceiptThemeRoot` 的 `colorScheme.background` 保持 `paper`
- `CreditActivity` 的 `Surface` 保持 `paper`
- `NavigationBar` 的 `containerColor` 保持 `paper`
- `desk` **仍然只有** `ReceiptApp` 的 Scaffold 背景一处用

### 6.3 语义级（红线，改文案也不许改语义）

- **无任何角色 / 宠物 / 拟人形象 / emoji**（本方案全部文案与图形已逐条自检）
- **无全屏覆盖 / 强制跳转 / 锁屏 / 通知到达时的自定义弹窗**；提醒必须留在通知栏（M17 明确不做）
- 撕票页「取消」语义：**不写单、不放行、不取消通知**（P0-7 第 3 条改了文案，必须补上「不写单、不放行，通知保留」一行以保住语义）
- 词汇表核心词（`docs/设计规格.md` §1）：商品 / 消费 / 今日额度 / 单笔限额 / 赊账 / 撕票 / 退货 / 应付 / 小票通知 / 打印催缴 / 日结 / 账单 / 备注 —— 一个不许换同义词
- 预设三档（背单词 40 / 看书 20 / 刷题 15）与 `Policy.GRACE_OPTIONS_MINUTES`（5 / 10 / 30）不改
- 引导五项内容与跳转目标不改；`dismissGuide` 语义不改
- 单据号格式 `No.yyyyMMdd-HHmm`、单据字段顺序（商品 / 应付 / 备注 / 时间+状态）、小票卷排序（最新在上）不改
- Tab 结构（今日 / 商品 / 账单）不改
- `submit()` / `refund()` 的**写单与宽限逻辑**不改，只改「何时 `finish()` / 何时 `startActivity(HOME)`」

### 6.4 组件实现级

- `DashedDivider` 签名不改（dash 5dp / gap 4dp / 1dp 不变）
- `VerticalDashedDivider` **实现不改**（只允许调用点传 `Modifier.width(9.dp)`）
- `ZigzagTear` 不改（16 齿 / 14dp / 1.5dp）
- `ReceiptCard` 的 3dp shape 与 14/12dp padding 不改
- `monoStyle` 的等宽字体（`FontFamily.Monospace`）不改
- `ReceiptCheck` 的 20dp 方格 + 48dp 触摸占位不改（只改绘制方式，见 §3.2 第 4 条）
- 不引入任何依赖 / 动画库；不执行任何删除命令；**本方案阶段不操作真机与模拟器**（设备由 root 独占）

---

## 7. 验收清单（模拟器可执行）

### 7.0 环境准备

```powershell
# 模拟器（已启动则跳过；必须独立进程，不要挂带时限的后台 bash）
Start-Process emulator -ArgumentList '-avd','buaole_api36','-no-boot-anim'
adb -s emulator-5554 wait-for-device
adb -s emulator-5554 root

# 动效开启（默认 1）
adb -s emulator-5554 shell settings put global animator_duration_scale 1
# 基准密度 420dpi = 411dp
adb -s emulator-5554 shell wm density 420

# 装包（debug 源集含 DebugConfigReceiver 与预览页）
adb -s emulator-5554 install -r app\build\outputs\apk\debug\app-debug.apk

# 重装会清无障碍开关 → 按 AGENTS.md runbook 重设
adb -s emulator-5554 shell settings put secure enabled_accessibility_services com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService
adb -s emulator-5554 shell settings put secure accessibility_enabled 1
adb -s emulator-5554 shell am force-stop com.timereceipt.app
adb -s emulator-5554 shell am start -f 0x10008000 -n com.timereceipt.app/.MainActivity
```

**制造数据**（全部走 `DEBUG_SET`；`packages` 非空时不需内层引号）：

```powershell
# 管控 Chrome + 额度 1 分钟（用于超额态与到线动效）
adb -s emulator-5554 shell "am broadcast -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --ez enabled true --es packages com.android.chrome --ei dailyLimit 1 --ei sessionLimit 20 --es level LIGHT --ei unitsPerHour 40"

# 复位冷却与宽限（每轮测试前执行）
adb -s emulator-5554 shell "am broadcast -n com.timereceipt.app/.debug.DebugConfigReceiver -a com.timereceipt.app.DEBUG_SET --el graceUntil 0 --el lastRemindedAt 0"
```

**截图 / 录屏命令**（示例，其余同理）：

```powershell
adb -s emulator-5554 exec-out screencap -p > shots\v3-01-today.png
adb -s emulator-5554 shell screenrecord --time-limit 6 --bit-rate 8000000 /sdcard/r4.mp4
adb -s emulator-5554 pull /sdcard/r4.mp4 shots\r4.mp4
```

**抽帧核对时长**（30fps 换算，容差 ±30%）：

```powershell
ffmpeg -i shots\r4.mp4 -vf fps=30 shots\r4_f%03d.png
```

> 若本机无 ffmpeg：直接用播放器逐帧数，或用 `adb shell screenrecord --bit-rate 16000000` 提高码率后按帧数估算。**不要**用 `uiautomator dump` 定位（`AGENTS.md`：它会让无障碍服务 unbind 约 1.1 秒并清零会话）。

### 7.1 静态截图点（17 张）

| 编号 | 画面 | 断言 |
|---|---|---|
| **S1** | 今日 Tab 首屏，411dp，有数据 + 引导紧凑态 | 主票有抬头「时间小票 / No.yyyyMMdd」与底部撕口、四角直角、40sp 数字单行；四个从票标题 13sp 灰非粗体、4dp 圆角、无抬头；主票与第一个从票间距 > 从票之间间距；总开关为墨色（**无红色**） |
| **S2** | 同 S1，但 `adb shell wm density 438`（**394.5dp**） | **所有「数字 + 单位」行单行不折行**；主票 40sp 数字不折行；应付行不折行；次数行两格不折行。测完 `wm density reset` |
| **S3** | 今日小票空态 | 出现「没打印的票」线稿（48×56dp，`rule` 色，无填充）；文案为「今天还没开张 / 去刷点什么，小票会自己打出来」 |
| **S4** | 今日超额态（额度 1 分钟） | 额度行染 `accent`；进度条 8dp 高、封顶 100% + 末端红点；大数字单行 |
| **S5** | 撕票页，备注为空 | 备注区 3 行高；placeholder「为什么还要刷？写下来，期末你自己看」**单行**；光标与输入文字为蓝色（`pen`）；主按钮为 1dp `inkFaint` 空框；「这次赊账会记进账单，期末可以回看」在主按钮**上方**、13sp `ink`；底部 footer 合计行 + 撕口可见 |
| **S6** | 撕票页，备注 ≥4 字（含 3 行以上） | 「已达标 · N 字」；主按钮红色填充；说明文字只剩「提交后 {app} 宽限 {N} 分钟，这段时间不再提醒。」（**无「按返回键等于没点」**）；取消按钮为「算了，不撕了」且其下有「不写单、不放行，通知保留」 |
| **S7** | 账单 Tab 首屏，空态 | 主票与 S1 **完全一致**（第二轮一致性验收项）；柱状图空态 56dp + 「今天还没有消费分布」；商品排行与本周账单空态有插画；三处空态文案已改 |
| **S8** | 账单 Tab，单柱态（对照 `shots/rd2-11-bills.png`） | 单柱为蓝色（P2-3）；峰值标注蓝色；商品排行条高 6dp、右端留白（不铺满）；本周账单三栏对齐（P2-2） |
| **S9** | 小票卷含多张单据 | 每张票的备注行为蓝色；右下角有蓝色印章（旋转 −4°、1.5dp `penRule` 描边）；单据号与印章不重叠；退货单（若可达）状态行为蓝色 |
| **S10** | 商品 Tab 列表，含已管控项 | 图标为灰度圆形 28dp；已管控行有 `bannerBg` 底；勾选框墨底纸勾；行高 56dp（P2-1） |
| **S11** | 商品 Tab 搜索空态 | 空态有插画；`surface = true` 生效（paper 底 + padding） |
| **S12** | 商品 Tab 滚到「今日额度」与「换算设置」 | 竖虚线**完整可见**（R28 已修）；预设格选中底可见；引导卡展开态 hint 已压缩（每条 ≤24 字或纯路径） |
| **S13** | 撕票页键盘弹起（Q12 ① 生效时） | footer（合计 + 撕口）**不被键盘遮**；备注区仍可滚动；「还差 N 个字」在视口内 |
| **S14** | 深色态今日 Tab | 主票与从票的纸顶边有 5% 白高光（P1-5）；备注/印章蓝色在暗色下可读（`#8FA8E8`）；开关墨色 |
| **S15** | 预览页（新增 Hero item + 退货单 item） | Hero 与真实今日一致；退货单「状态」行蓝色 + 商品行删除线 |
| **S16** | 深色态账单 Tab | 柱状图峰值柱蓝色可读；空态插画在暗色下可见 |
| **S17** | 引导卡展开态（未完成无障碍/通知时） | 五项文案已压缩；无 emoji；第 5 项 ≤3 行 |

**全局断言（每张截图都查）**：无 emoji、无角色/宠物/拟人形象；除 `accent`（欠）与 `pen`（用户写的）外无第三种彩色；无 Material 默认紫。

### 7.2 录屏段（7 段）

| 编号 | 操作 | 时长判据（30fps 帧数，容差 ±30%） | 其它断言 |
|---|---|---|---|
| **R1** | 冷启动 → 今日 Tab（M1） | 主票 360ms ≈ 11 帧；全部到位 470ms ≈ 14 帧 | 主票从**下方**滑入；从票 stagger 70ms 依次出现；无横向位移 |
| **R2** | 今日 → 商品 → 账单 → 今日（M2） | 每次 220ms ≈ 7 帧 | 只有淡入 + 8dp 纵向位移；**无横向滑动**；重复点当前 Tab 不播 |
| **R3** | 制造消费增长 + 额度从 90 改 1（M3 / M4） | count-up 500ms ≈ 15 帧；到线抖动 280ms ≈ 8 帧 | 数字从**上一次显示值**开始数（不是从 0）；到线时填充变红 + 红点弹出 + 抖动；触感一次 |
| **R4** | 撕票提交（M5） | 580ms ≈ 17 帧 | 三段可辨：票面微缩 → footer 上移并左倾 + **6 片纸屑**下落 → 整页淡出 → 回到被管控 App；**单据已写入**（回今日 Tab 能看到这张票）；按钮在动效开始即置灰 |
| **R5** | 退货（M6） | 400ms ≈ 12 帧 | 印章从大到小盖下、有一次过冲；票面被震一下；随后回桌面；退货计数 +1 |
| **R6** | 首次进账单 Tab（M7） | 全播 556ms ≈ 17 帧；峰值标注在 560ms 后淡入 | 24 根柱从基线生长、stagger 可见；**切走再切回不重播**（第二遍必须静止） |
| **R7** | 勾选框 + 预设格（M9 / M10） | ≤180ms ≈ 5 帧 | 勾线**逐段画出**（不是整条出现）；方格有 0.85→1 的缩放；预设格底色淡入 |

### 7.3 不重播断言段（必跑）

```powershell
# 停留在今日 Tab 30 秒（5 秒轮询 6 次），全程录屏
adb -s emulator-5554 shell screenrecord --time-limit 30 --bit-rate 8000000 /sdcard/r9.mp4
adb -s emulator-5554 pull /sdcard/r9.mp4 shots\r9.mp4
```

**断言**：数值未变化的时段**没有任何动效**；到线抖动不重复；柱状图不重播；小票卷不闪；无任何无限循环动画（呼吸 / 闪烁 / 脉冲）。

### 7.4 动效关闭段（必跑，测完必须恢复）

```powershell
adb -s emulator-5554 shell settings put global animator_duration_scale 0
adb -s emulator-5554 shell am force-stop com.timereceipt.app
adb -s emulator-5554 shell am start -f 0x10008000 -n com.timereceipt.app/.MainActivity
# 录屏 R8：走一遍 撕票提交 / 退货 / 勾选 / 柱状图
adb -s emulator-5554 shell screenrecord --time-limit 12 /sdcard/r8.mp4
adb -s emulator-5554 pull /sdcard/r8.mp4 shots\r8.mp4
# 测完恢复
adb -s emulator-5554 shell settings put global animator_duration_scale 1
```

**断言（`motionEnabled == false` 时）**：
- 撕票提交：点按钮后**瞬时**结束（<100ms），**无纸屑**、**无震动**，且**单据仍然写入**
- 退货：直接回桌面，无印章
- 柱状图：直接满高，无生长
- 勾选框 / 预设格：无缩放、无淡入
- 数字：直接显示目标值，无 count-up
- **无任何动效残留、无空帧、无闪烁**

### 7.5 回归验证（`AGENTS.md` 规则 6）

```powershell
subst X: D:\Minimax工作区\time-receipt
Set-Location X:\
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks
.\gradlew.bat :app:assembleDebug
```

**预期**：原有 49 + `QuotaLineTest` 10 + `MotionSpecTest`（新增，≥4 例）全绿；`assembleDebug` 成功。**`MotionSpecTest` 若失败，属实现问题，不要改 `MotionSpec.kt` 迁就测试、不要删用例、不要 @Ignore。**

---

## 8. 风险与回退梯度

### 8.1 P0 逐条最小回退

| 编号 | 翻车表现 | 最小回退（按顺序试，第一步通常就够） |
|---|---|---|
| **P0-1** | 新色值导致编译失败或误改现有色值 | 删掉 `pen` / `penRule` / `paperEdge` 的**所有引用**（P0-2 / P1-4 / P1-5 / P1-6 的传参），字段本身可保留（未被引用即无副作用） |
| **P0-2** | 蓝字在某些背景下不可读 / 与红色打架 | 删掉 `CreditActivity.kt:161-168` 与 `ReceiptCard.kt:86-91` 的 `textColor` / `cursorColor` 传参 → 回到默认（零风险，参数默认值 = 现状） |
| **P0-3** | 主票与从票分不开（`paper` 对 `desk` 色差不足）／40sp 在 394dp 折行／主票破坏账单一致性 | ① 40sp → 34sp（折行时）；② 直角改回 4dp 圆角并加 1.5dp `ink` 描边（分不开时）；③ **整条回退**：两处调用点改回 `ReceiptPanel(title = "今日合计") { ReceiptTotals(...) }`——因为 `ReceiptTotals` 保留未删，回退只需改 2 处 |
| **P0-4** | 从票标题太淡导致面板「没标题」 | ① `secondary` 标题色 `inkMuted` → `ink`（保留 13sp 非粗体）；② 仍不行 → `secondary = false` 全删，`spacedBy` 改回 12.dp |
| **P0-5** | 插画在 `surface = true` 态溢出或与文字抢注意力 | 5 个调用点传 `illustration = false`（或把默认值改 `false`）→ 完全回到现状 |
| **P0-6** | 空态图表高度突变导致面板跳动／排行条改版破坏对齐 | ① 排行条改回 3dp、去掉 0.92 上限；② 柱状图空态分支去掉，恢复 120dp 空画布 |
| **P0-7** | 某条新文案在 394dp 折行或语气不合适 | **逐条独立回退**（10 条互不影响）：改回原句即可，无结构改动 |
| **P0-8** | 墨色开关在深色态不可辨 | `checkedTrackColor` 改 `palette.inkMuted`；仍不行 → 删掉 `colors` 参数回到 Material 默认（会重新出现红色，但功能正常） |

### 8.2 Top 3 翻车风险（按严重度）

**① 动效标记放错位置 → 轮询重播（最高）**
- 成因：见 C8——`remember` / `rememberSaveable` 在 `when` 分支切换时丢失。
- 表现：切一次 Tab，柱状图重新生长；数字从 0 重新数；到线抖动反复播。**直接违反两条硬约束**。
- 检查点：切 Tab 5 次后录屏，必须完全静止。
- 回退：把 4 个标记移进 `MainViewModel`（这是**正确做法**，不是回退）；若 `MainViewModel` 改动受阻，退而求其次把标记放 `TimeReceiptRoot` 作用域（`ReceiptApp.kt:34` 的 `remember`，它在 `when` 之外，Tab 切换不会丢）。

**② 撕票链路顺序错 → 丢单（最高）**
- 成因：把 `finish()` 提到动画之前，或在动画协程里写单。
- 表现：动效播完但今日小票里没有这张票 / 宽限没生效。
- 检查点：R4 录屏后立刻回今日 Tab，**必须能看到刚提交的那张票**；再用 `DEBUG_DUMP` 确认宽限已写入。
- 回退：把写单部分恢复成同步（现状 `CreditActivity.kt:377-390`），动画只包住 `finish()`。

**③ 394dp 折行（主票 40sp / 印章旋转 / 本周三栏）**
- 成因：§2 的折行预算是**手算估计**（等宽字宽按 ASCII 0.6em / CJK 1em），实际字体度量可能不同。
- 表现：S2 截图里大数字或应付行折成两行。
- 检查点：S2（`wm density 438`）是**必跑项**，不是可选项。
- 回退梯度：① 大数字 40sp → 34sp（省 60dp）；② 印章去掉 `rotate(-4f)`（旋转会增大占位）；③ 本周三栏的时长列 72dp → 64dp；④ 仍不行 → 该条 P 降级。

### 8.3 次级风险

- **`paperEdge` 高光在浅色态意外可见**：浅色值是 `Color(0x00000000)`（全透明），理论上不可见；若截图发现浅色态纸顶边有异常，检查是否误传了暗色 palette。
- **M12 ripple 不可用**：见 §3.2 第 6 条，退回 `indication = null` + 自绘按压 scale（不引入红色 ripple）。
- **M8 的 `key()` 包裹影响 `ZigzagTear` 顺序**：`key()` 只包 `ReceiptCard`，`ZigzagTear` 留在 `key()` 之外（`ReceiptPaper.kt:38-47` 的循环结构保持不变）。
- **预览页新增 item 超出授权**：第二轮授权是「只新增 item，不改现有 item」。P0-3 的 Hero 验收 item 与 P1-4 / P1-6 的退货单 item 都必须是**追加**，不得修改现有 14 个 item。

---

## 9. 交接：这份方案交给谁、下一步归谁

| 环节 | 归属 | 说明 |
|---|---|---|
| **拍板 §5 的 12 个开放问题** | **root** | 未拍板不能开工。Q1 / Q3 是 P0 的前置 |
| **确认 §0 的文档改写声明**（§2.1 作废、§2.2 被 §3 取代） | **root** | 派发实施任务时必须明确「以 `docs/UI第三轮-方案.md` 为唯一动效依据」，否则执行方会读到旧文档并拒绝实施 spring / 粒子 / 转场 |
| **实测 V1（`ANIMATOR_DURATION_SCALE` 是否已影响 Compose 动画）** | 实施 Agent，**开工第一件事** | 结果决定 §3.0 的实现复杂度（是否需要显式 `snap()`） |
| **实测 V2（ripple API）/ V4（`ColorMatrix.setToSaturation`）/ V5（`NavigationBarItem.indicator` 签名）** | 实施 Agent | 都在写代码前查依赖解决 |
| **落地 P0（8 条）+ P1（6 条）+ P2（4 条）+ 动效（16 条）** | 实施 Agent | 可写范围：`CreditActivity.kt`、`ui/**`（含 `ui/receipt/**`、`ui/charts/**`）、新建 `ui/receipt/ReceiptHero.kt` 与 `ui/receipt/MotionSpec.kt`、新建 `app/src/test/java/com/timereceipt/app/ui/MotionSpecTest.kt`、预览页**只新增 item** |
| **模拟器验收（§7 全部 17 张截图 + 7 段录屏 + 不重播段 + 动效关闭段）** | 实施 Agent（需 root 给设备独占窗口） | 设备由 root 独占；本方案阶段我未操作任何设备 |
| **回归验证（§7.5）** | 实施 Agent | 59 + `MotionSpecTest` 单测全绿 + `assembleDebug` 成功 |
| **本方案文档本身的迭代** | 视觉设计指导（我） | 拍板结果或验收反馈回来后，我在同一文件上修订，不另开新文件 |

**本轮我做了什么 / 没做什么**

- 做了：读全部必读文档、读 8 个关键源码文件、**实际读图 8 张**（`emu-01` 启动图、`emu-03` 今日紧凑态、`emu-04` 商品、`emu-05` 账单、`emu-06` 深色今日、`emu-09` 撕票页、`emu-20` 今日超额态、`rd2-11` 真机账单），并据此写出 12 条诊断
- 没做：不写代码、不改任何其它文件、不操作模拟器 / adb、不执行任何删除命令
- 唯一写入的文件：`D:\Minimax工作区\time-receipt\docs\UI第三轮-方案.md`

**事实 / 推论 / 待验证的分界（`docs/UI第三轮-方案.md` 全文遵守）**

| 类别 | 内容 |
|---|---|
| **已验证事实** | 全项目零动效（`grep` 复查 0 命中）；`Switch` 未传 colors 因此是红色（读源码确认）；`ReceiptPaper` 是 `Column + forEachIndexed` 无 key（读源码确认）；第二轮验收截图里的面板同构、空态面积、折行风险（实际读图）；`DEBUG_SET` 组件名 `com.timereceipt.app/.debug.DebugConfigReceiver`（读 `tools/verify-runbook.md` 与 debug Manifest 确认） |
| **设计推论** | §2.1 的对比度数值（按 WCAG 2.x 公式手算，未经取色复核）；§2 的折行预算（等宽字宽按 ASCII 0.6em / CJK 1em 估算）；「红蓝 = 批改作业」的记忆点判断；「动态的克制才会被读成克制」的诊断判断 |
| **待验证（V1–V5）** | V1 Compose 是否已受 `ANIMATOR_DURATION_SCALE` 影响；V2 material3 1.4.0 的 ripple API；V3 新色值实际对比度取色；V4 `ColorMatrix.setToSaturation` 可用性；V5 `NavigationBarItem.indicator` 签名 |
| **未确认** | `wm density 438` 在 `buaole_api36` 上是否精确给出 394.5dp（需实测；若偏差 >2dp，改用 436 或 440 重测）；模拟器 `screenrecord` 的实际帧率是否稳定 30fps（若不稳，时长判据改用「抽帧后数关键帧」而非帧数换算） |


