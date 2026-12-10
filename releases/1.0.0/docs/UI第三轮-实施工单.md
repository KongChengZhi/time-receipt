# 时间小票 · UI 第三轮 · 实施工单（root 拍板版）

> 日期：2026-12-06 · 状态：**已拍板，可开工**
> 方案依据：`docs/UI第三轮-方案.md`（视觉设计指导产出，962 行）——**本轮唯一的视觉与动效规格来源**
> 拍板人：root（用户 4 项 + root 8 项，共 12 项全部关闭）
> 实施方：code-expert（单 Agent 串行，独占模拟器窗口）
> 验收方：root（模拟器截图 + 录屏）

---

## 0. 唯一依据声明（实施方必读，违反即返工）

1. **视觉改动以 `docs/UI第三轮-方案.md` §2 为准**（P0-1…P0-8、P1-1…P1-6、P2-1…P2-4，共 18 条）。
2. **动效以 `docs/UI第三轮-方案.md` §3 为准**（M1–M16 可执行，M17–M19 明确不做）。
3. `docs/UI与动效细化.md` **§2.1「明确禁止 spring 弹跳 / 粒子彩纸 / 页面切换转场」自本工单起作废**（用户 2026-12-06 授权放宽动效）。
4. `docs/UI与动效细化.md` **§2.2 动效规格表由方案 §3 全量取代**。两份表并存会误导执行方——遇到冲突一律以方案 §3 为准。
5. `docs/UI与动效细化.md` **§2.4（打印声与震动对齐）本轮不做**（要改 `res/raw/printer.wav` 与 `tools/gen_printer_wav.py`，超出本轮「只动 UI」边界）。
6. 仍然有效的旧红线（一条都不许松）：**无角色 / 宠物 / 拟人 / emoji**；**无全屏覆盖 / 强制跳转 / 锁屏 / 通知到达时的自定义弹窗**；不引入任何新依赖或动画库。

---

## 1. 拍板结果（12 项，全部关闭）

### 1.1 用户拍板（4 项）

| 编号 | 决定 |
|---|---|
| **Q1** | **引入第二语义色「蓝笔 `pen`」**——浅 `#2B4C9B` / 暗 `#8FA8E8`。语义边界：红 `accent` = 系统算出来的欠；蓝 `pen` = 用户写下的 / 用户自己做的决定。**选中态仍归 `ink`（+bold），不因蓝笔松动** |
| **Q2** | 备注**文字与光标都**用 `pen`（`accent` 从此少一处光标） |
| **Q3** | **做主票化 `ReceiptHero`，今日 + 账单两处同步**（保住第二轮已验收的「账单首屏与今日一致」） |
| **Q5** | 商品 Tab 第三方图标**灰度 + 圆形裁切 28dp**，已管控行加 `bannerBg` 底色 |
| **范围** | **全量：P0 8 条 + P1 6 条 + P2 4 条 + 动效 16 条**，一轮到位 |

### 1.2 root 拍板（8 项，均采纳指导推荐）

| 编号 | 决定 | 代价（已接受） |
|---|---|---|
| **Q4** | **做退货盖章**（印章 + 400ms + 30ms 震动） | `refund()` 的 `startActivity(HOME)` 延后 400ms |
| **Q6** | Tab 选中指示 = **`paper` 底 + 1.5dp `ink` 描边胶囊**；**不采纳 R30**（`desk` 仍只有 Scaffold 背景一处用） | 描边胶囊比纯色胶囊重一点 |
| **Q7** | 动效总开关**只读 `ANIMATOR_DURATION_SCALE`**（不加应用内设置项） | 用户只能在系统设置里关 |
| **Q8** | 撕票提交动效 **580ms**（80 + 380 + 120） | 主按钮 0.58s 不可点；返回键在动效期间吞掉（见 §4.3） |
| **Q9** | 纸屑 **6 片 4×6dp 三角**（Canvas） | 无 |
| **Q10** | **做空态插画**「没打印的票」48×56dp 线稿 | 5 个空态调用点全部受影响（默认 `true`） |
| **Q11** | 柱状图空态改 **56dp（基线 + 一行字）**，不再留 120dp 空画布 | `HourlyBarChart` 加分支 |
| **Q12** | 本轮**一并修** `imePadding`（撕票页外层 Column）+ R28（`GoodsTab` 两处竖虚线补 `width(9.dp)`） | `imePadding` 需在模拟器键盘态复现验证 |

### 1.3 明确不在本轮

- **遗留②「退货单是否进 `receipts` 列表」不动**——那是规格级决策（要改 `data/Ledger` 语义），超出本轮边界。退货单视觉仍只在预览页假数据可达。
- **R30（Tab 指示器换 `desk`）不采纳**（见 Q6）。
- 打印声与震动对齐（§2.4）不做。
- 真机验收不做（本轮无真机；394dp 折行用 `wm density 438` 模拟，见方案 §4 C2）。

---

## 2. 实施范围与文件归属

### 2.1 可写范围（实施方名下）

- `app/src/main/java/com/timereceipt/app/ui/**`（含 `ui/receipt/**`、`ui/charts/**`、`ui/MainViewModel.kt`）
- `app/src/main/java/com/timereceipt/app/CreditActivity.kt`
- **新建**：`ui/receipt/ReceiptHero.kt`、`ui/receipt/MotionSpec.kt`（零 `androidx.*` 依赖）
- **新建测试**：`app/src/test/java/com/timereceipt/app/ui/MotionSpecTest.kt`（≥4 例，参照 `QuotaLineTest.kt`）
- 预览页 `app/src/debug/java/com/timereceipt/app/preview/ReceiptPreviewActivity.kt`：**只允许新增 item**，现有 item 一个不许改

### 2.2 不许碰（方案 §6 为准，摘要）

- `domain/**`、`data/**`、`service/**`、`notify/**`、`RefundReceiver.kt`
- `AndroidManifest.xml`（含 debug）、全部构建脚本、`gradle/**`、`res/values/strings.xml`、`res/raw/printer.wav`、`tools/**`
- 现有 5 个测试类（只许新增 `MotionSpecTest.kt`）
- `ReceiptPalette` **现有 20 个色值一个不许改值**（只许新增 `pen` / `penRule` / `paperEdge`；回退若需更深的桌面色，用**新增字段** `deskDeep`，绝不改 `desk`）
- `DashedDivider` / `VerticalDashedDivider` 实现 / `ZigzagTear` / `ReceiptCard` 的 3dp shape 与 14/12dp padding / `monoStyle` 的等宽字体 / `ReceiptCheck` 的 20dp 方格 + 48dp 占位
- 词汇表核心词、预设三档、`Policy.GRACE_OPTIONS_MINUTES`、单据号格式、Tab 结构、`submit()` / `refund()` 的**写单与宽限逻辑**
- **不许执行任何删除命令**（写错就改回来）

---

## 3. 实施顺序（建议，严格串行）

1. **阶段 A · 探针先行**（必须先跑，结果决定写法）
   - **V1**：`adb shell settings put global animator_duration_scale 0` → 冷启动 → 录屏看 Compose 动画是否瞬时完成。**结论决定要不要显式 `snap()`**（方案 §3.0）。
   - **V2**：查 material3 1.4.0 的 ripple API（`androidx.compose.material3.ripple()` 优先；`rememberRipple()` 可能已 deprecated）。都不行则退回 `indication = null` + 自绘按压 scale（**不许出现红色 ripple**）。
   - **V4**：`ColorMatrix.setToSaturation(0f)` 在 BOM 2026.06.01 是否可用。
   - **V5**：`NavigationBarItem` 的 `indicator` 参数签名；签名不同则退回 `indicatorColor = palette.ink.copy(alpha = 0.08f)`。
2. **阶段 B · 基础设施**：P0-1（新色值）→ 新建 `MotionSpec.kt` + `MotionSpecTest.kt` → `MainViewModel` 加 4 个「不重播」标记（见 §4.1）。
3. **阶段 C · 视觉**：P0-2 → P0-3（`ReceiptHero` + 今日/账单两处调用点）→ P0-4 → P0-5 → P0-6 → P0-7 → P0-8 → P1-1…P1-6 → P2-1…P2-4。
4. **阶段 D · 动效**：M1–M16（建议顺序：M2 Tab 转场 → M1 入场 → M3/M4 数字与到线 → M9/M10/M11/M12 交互反馈 → M7 柱状图 → M8 小票卷 → M13/M14/M16 → **最后做 M5/M6 撕票与退货**）。
5. **阶段 E · 自检 + 闸门**（§5）。

---

## 4. 关键陷阱（实施方必读，方案 §3.2 / §4 的浓缩）

### 4.1 动效「不重播」标记必须放 `MainViewModel`（最高翻车点，C8）

`ReceiptApp.kt` 的 Tab 切换是 `when` 硬切，**分支切换会销毁该分支的组合**，`remember` / `rememberSaveable` 都会丢。必须放进 `MainViewModel`（UI 层，本轮可改）：

- `lastDisplayedSeconds` / `lastDisplayedUnits`（M3 count-up 起点）
- `quotaHitPlayed`（M4 到线动效已播过）
- `hourlyChartGrown`（M7 柱状图已生长过）
- `homeEntered`（M1 首屏入场已播过）

放错位置 = 切一次 Tab 就重播，直接违反「5 秒轮询不重播」「只在首次进入该 Tab 时播」两条硬约束。**自检：切 Tab 5 次后录屏必须完全静止。**

### 4.2 写单顺序（丢单风险）

```
submit():  ledger.addReceipt(CREDIT) → settings.setGrace(...) → ReminderControl.notifyHandled(notifId)
            → NotificationManager.cancel(notifId) → 播动画 → finish()

refund():  ledger.addReceipt(REFUND) → ReminderControl.notifyHandled(notifId)
            → NotificationManager.cancel(notifId) → 播 400ms 盖章 → startActivity(HOME) → finish()
```

**写单与宽限必须保持同步、在动效之前**；`finish()` / `startActivity(HOME)` 延后到动效播完。**不许**在动画协程里写单。动效关闭时跳过动画直接收尾（**仍必须先写单**）。

### 4.3 动效期间的交互（C9）

M5 / M6 期间：两个按钮立即 `enabled = false` + `submitted = true`；返回键在 580ms / 400ms 内被吞掉（`onBackPressedDispatcher` 拦截）。单据已落盘，吞返回键不会丢单。

### 4.4 其它实现要点

- **M8**：`ReceiptPaper` 的循环必须用 `key(receipt.id) { ReceiptCard(...) }` 包裹（`ZigzagTear` 留在 `key()` 之外），否则整列表重建会误触发动画。
- **M9**：`ReceiptCheck` 从 `if (checked)` 条件绘制改成**常驻 Canvas** + `progress: Float` 控制两段勾线长度（`PathMeasure` 取段）。
- **`MotionSpec.kt` 只 import `kotlin.*`**：不许出现 `androidx.*` / `LocalContext` / `Settings.Global`，否则 JVM 单测会在 classpath 上炸（`QuotaLine.kt` 是先例）。Compose 侧的读取放调用方。
- **动效不得引入新依赖**：只用 `animateFloatAsState` / `animateIntAsState` / `animateColorAsState` / `Animatable` / `AnimatedVisibility` / `Crossfade` / `animateContentSize` / `Transition` / `spring` / `tween` / `keyframes` / `snap` + Canvas。
- **全局禁令**：不做无限循环动画（呼吸 / 闪烁 / 脉冲）；不做 >1s 的动效；除 M8 / M13 外不许有改变布局尺寸的动效；**不许横向滑动转场**（纸是纵向出来的）。
- **`VerticalDashedDivider` 只改调用点**（`GoodsTab` 两处传 `Modifier.width(9.dp)`），实现不改。
- **文案**：中文直接写在各自的 Kotlin 文件里，不改 `strings.xml`；P0-7 第 3 条把取消按钮改成「算了，不撕了」时，**必须同时补上「不写单、不放行，通知保留」一行**，否则语义丢失。
- **折行**：方案 §2 的折行预算是手算估计（等宽字宽 ASCII 0.6em / CJK 1em），实施后必须在 `wm density 438`（394.5dp）下复核；翻车时按方案 §8.2 的梯度回退（40sp → 34sp 等）。

---

## 5. 闸门与汇报

### 5.1 闸门（必须给真实输出，AGENTS 规则 5 / 6）

```powershell
subst X: D:\Minimax工作区\time-receipt
Set-Location X:\
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks
.\gradlew.bat :app:assembleDebug
```

预期：原有 59 例（Ledger 12 / Settings 4 / Policy 11 / Pricing 12 / SessionTracker 10 / QuotaLine 10）+ 新增 `MotionSpecTest` 全绿；`assembleDebug` 成功。
**`MotionSpecTest` 失败属实现问题**：不许改 `MotionSpec.kt` 迁就测试、不许删用例、不许 `@Ignore`。

### 5.2 汇报必须包含

1. **V1–V5 五个探针的实测结论**（尤其 V1：Compose 是否已受 `ANIMATOR_DURATION_SCALE` 控制）。
2. **闸门真实输出**（单测逐类计数 + APK 字节数与时间戳）。
3. **逐条落地清单**：P0-1…P2-4、M1…M16 每条写「已做 / 降级 / 未做 + 原因」；与方案有任何偏差必须写明。
4. **需要 root 代改的内容**（如需动共享文件）。
5. **未验证项**：明确写「未验证」，不许把「写完了」说成「跑通了」。
6. **建议 root 验收时重点看的 3 处**（含已知风险点）。

### 5.3 验收分工

- 实施方：**不做完整验收**，只做阶段 E 自检 + 闸门（模拟器窗口仅用于 V1–V5 探针与自检截图）。
- root：方案 §7 全部内容——17 张静态截图（含 394.5dp 的 S2）+ 7 段录屏 + 不重播段 + 动效关闭段。设备由 root 独占。

---

## 6. 回退

按 `docs/UI第三轮-方案.md` §8 执行。要点：

- 每条 P0 都有独立最小回退（默认参数设计保证「删掉传参即回到现状」）。
- `ReceiptHero` 整条回退只需把今日 / 账单两处调用点改回 `ReceiptPanel(title = "今日合计") { ReceiptTotals(...) }`（`ReceiptTotals` 保留未删）。
- **不许用「改 `desk` 色值」做回退**（违反 20 色值不许改）——需要更深的桌面色时新增 `deskDeep` 字段。
