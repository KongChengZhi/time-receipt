# 时间小票 · UI 第四轮 · 分层手写感与纸纹理 · 实施工单（root 拍板版）

> 日期：2026-12-06 · 状态：**已拍板，可开工**
> 规格来源：`docs/UI第三轮-分层手写与纸纹理方案.md`（视觉设计指导产出，904 行）——**本轮唯一依据**
> 拍板人：root（用户 6 项 + root 2 项，全部关闭）
> 实施方：code-expert（单 Agent 串行，独占模拟器）
> 验收方：root（模拟器截图 + 局部放大 + 取色）

---

## 0. 拍板结果

### 0.1 用户拍板（6 项）

| 项 | 决定 |
|---|---|
| **方向** | **分层**：机器层（时间 / 应付 / 额度 / 合计 / 统计 / 图表标注 / 按钮 / 标签 / 编号）保持等宽打印体；人写层（撕票页备注正文、票面备注行、落款）用手写体 |
| **Q1 字体** | **引 Yozai 悠哉字体**（`Yozai-Regular.ttf`，14.9 MB，SIL OFL 1.1）——用户已知体积代价并接受：APK 12.3 MB → **约 27.2 MB（+118%）** |
| **Q2 覆盖范围** | 备注正文（撕票页输入 + 票面备注行）+ 落款；**印章文字保持等宽**（12sp + −4° 旋转 + 描边已三重视觉负担，再叠手写体必糊） |
| **Q3 落款** | **做静态装饰落款**（零数据改动） |
| **Q3 落款文案** | **「— {yyyy.MM.dd} 你自己认的账」**（日期取 `receipt.timestamp`） |
| **Q5 纹理强度** | **轻档**：纸面极淡颗粒 + 撕票页备注区横线 + 票面备注行横线。**落款不做**（Q3 选②静态落款，已包含；T9 印章印泥不均、T4 主票厚度线、格线**一律不做**） |

### 0.2 root 拍板（2 项）

| 项 | 决定 |
|---|---|
| **Q6** | 票面备注行**加**横线（T3）。它是轻档里唯一可无损摘掉的一项（`underline = false` 即回退） |
| **Q7** | **5 处 `inkFaint` 文字改 `inkMuted`**——实测 `inkFaint` 对纸面 2.84:1（浅）/ 3.16:1（暗），低于 4.5:1，是**既有越界**；纹理会进一步压低它（2.84 → 2.57）。改的是**用法**，不改色值，不违反「20 色值不许改值」 |
| **Q8a** | **不新增**「逐行打印 / 书写」入场动效。事实纠正：现状**根本没有**逐行打印动效（全仓库检索 0 命中），M8 新单据入场是唯一入场动效，保持现状 |
| **Q8b** | 备注自由文本**不过滤 emoji**，记为**既有漏洞**（用户可以在备注里打 emoji，"无 emoji"红线在用户输入时被打破，现状已如此，非本轮引入） |

---

## 1. 新增资源（root 已备好，实施方直接用）

| 文件 | 说明 |
|---|---|
| `app/src/main/res/font/yozai_regular.ttf` | Yozai v0.868 `Yozai-Regular.ttf`，**14.9 MB**，SHA256 `25071998a0fe6a72f54c235e714986d259633e5ff670b1a2b5e264387f3316ac`（root 已核对 GitHub 官方 digest） |
| `docs/licenses/Yozai-OFL.txt` | SIL OFL 1.1 授权原文（OFL 允许嵌入软件/应用；本项目只嵌入不衍生，**无命名义务**；唯一合规动作就是把 OFL.txt 一起放进仓库） |

- `res/font` 是标准资源目录，**不需要改 `app/build.gradle.kts`**（AGP 自动打包）。**若发现必须改构建脚本，停下报 root**（AGENTS 规则 3）。
- **只引 Regular 一份**。**不要**引 Medium/Light（各再 +14.5 MB，用户已明确只接受单文件体积）。暗色态笔画"发虚"的缓解手段是 `pen` 暗色已提亮（`#8FA8E8`，对纸 7.32:1），**不是**加字重。
- 字体文件名只用小写字母 / 数字 / 下划线（`yozai_regular.ttf` ✓）。
- **不许删改这两个文件**，也不许改名。

---

## 2. 新增色值（只许新增，一个旧值都不许改）

在 `ui/receipt/ReceiptTheme.kt` 的 `ReceiptPalette` data class 末尾追加 2 个字段（浅暗两套**必须同时补齐**，漏一处编译失败）：

| 字段 | 浅色 | 暗色 | 用途 | 关键约束 |
|---|---|---|---|---|
| `grain` | `Color(0x0F6B655C)` | `Color(0x0F9A948B)` | 纸面低频受光不均 / 微颗粒（alpha 已烘焙 6%） | 纹理叠加后 `inkMuted` 最坏仍需 ≥4.5:1（5.1% 上限的由来） |
| `handRule` | `Color(0xFFD8D1C2)` | `Color(0xFF3A3733)` ⚠️订正 | 手写横线 | 对纸面 **1.20–1.45:1**，**必须低于 `rule`**（浅 1.57 / 暗 1.71:1）——横线一旦等于或重于虚线分隔，整块读成「表格 / 表单」 |

> **⚠️ 2026-12-06 订正（root 自己写错，实施方发现）**：暗色 `handRule` 原写作 `Color(0x3A3733)`，但这是 **6 位 hex**——Compose 的 `Color(Int)` 按 **ARGB** 解析，`0x3A3733` 的 alpha=0x00 会渲染成**全透明**，横线直接不可见。按本表自身的对比度约束（1.20–1.45:1、低于 `rule`）意图必为不透明，故订正为 **`0xFF3A3733`**（实测 1.454:1）。**教训：Compose 里写带 alpha 的颜色必须写满 8 位 hex。**

`pen` / `penRule` / `paperEdge` / `desk` / `rule` 等**全部不改值**。

---

## 3. 实施清单

### 3.1 新建文件（实施方名下）

| 文件 | 内容 | 约束 |
|---|---|---|
| `ui/receipt/Handwriting.kt` | `HandFontFamily = FontFamily(Font(R.font.yozai_regular))` + `handStyle(size, color)`（`androidx.compose.ui.text.font.Font` / `FontFamily` 属 compose-ui，**零新依赖**） | `monoStyle`（`ReceiptTheme.kt`）**一个字符都不改**；两套 style 并存 |
| `ui/receipt/PaperTexture.kt` | 纸面纹理绘制 + `PaperSpec` 纯常量/纯函数 | `PaperSpec` **零 Compose 依赖**（便于 JVM 单测）；纹理必须**静态缓存**，不能每次重组或每帧重画 |
| `app/src/test/java/com/timereceipt/app/ui/PaperSpecTest.kt` | `PaperSpec` 单测（**root 本轮授权新增此测试类**；现有 7 个测试类一个都不许动） | 不许 @Ignore、不许删用例 |

### 3.2 改参数 / 改调用点

| 编号 | 内容 | 精确规格 |
|---|---|---|
| **T1** | 纸面低频受光不均 + 微颗粒 | 画在 `paper` 面上（`ReceiptPanel` / `ReceiptHero` / `ReceiptCard` 的 paper 背景之上）。**低频不均**：5–7 条横向极淡色带，高 80–160dp 错开分布，用 `grain` 色、alpha 0.025–0.035；**微点**：≤120 个/屏，直径 0.6–1.0dp。**总 draw 调用 ≤ 8**。固定 seed（每次启动一致，不得闪动）。**不得出现可辨的重复带**（100% 缩放下看不出周期）。**不碰 `desk`**（C3） |
| **T2** | 撕票页备注区横线 | `CreditActivity.kt` 备注输入区：3 条 1dp `handRule` 横线，横线间距与 `lineHeight = 22.sp` 对齐，宽度＝输入区宽度，**只画在输入区内**（随输入框滚动与键盘 inset 一起动）。位置在 placeholder 下方，不能压字 |
| **T3** | 票面备注行下方横线 | `ui/receipt/ReceiptCard.kt` 的「备注」行下方 1 条 1dp `handRule`，**左缘从值列起点（52dp）起**到内容右缘，间距 4dp。`ReceiptCard` 的 3dp shape 与 14/12dp padding **不改**（C8） |
| **T4** | 撕票页备注正文用手写体 | `CreditActivity.kt` 备注输入：`BasicTextField` 的 `textStyle` 与 placeholder 改用手写体；颜色仍 `pen`；`lineHeight` 仍 22.sp；**光标仍 `pen`**。`textColor` / `cursorColor` 参数机制保持第三轮成果 |
| **T5** | 票面备注行用手写体 | `ReceiptCard.kt` 的「备注」值（**仅值列**）用手写体，颜色仍 `pen`。**标签列「备注」保持等宽**；两列之间保持 `ReceiptRow` 现有的 52dp 固定列宽——标签与值是**两个语义单元**，不是同行混排 |
| **T6** | 静态装饰落款 | `ReceiptCard.kt`：**仅 CREDIT 单据**（`ReceiptKind.CREDIT`）追加一行，位置在「时间 + 印章」行**之后**（字段顺序红线 C6：只能追加在票尾）。文案格式：`— {yyyy.MM.dd} 你自己认的账`，日期由 `receipt.timestamp` 格式化（`java.time` + `DateTimeFormatter.ofPattern("yyyy.MM.dd")`）。样式：手写体 12sp、颜色 `pen`。**零数据改动**（不改 `domain/` / `data/`）。退货单不加落款 |
| **T7** | 5 处 `inkFaint` 文字改 `inkMuted` | `CreditActivity.kt` 的「不写单、不放行，通知保留」（12sp）；`ui/OnboardingCard.kt` 的序号（12sp bold）；`ui/charts/HourlyBarChart.kt` 的空态字「今天还没有消费分布」（12sp）；`ui/receipt/EmptyReceiptHint.kt` 的 hint（12sp）；`ui/receipt/ReceiptFields.kt` 的 placeholder（14sp）。**只改颜色用法，不改色值**；`inkFaint` 仍可用于非文字装饰 |
| **T8** | 手写体最小字号 | 手写体**不得小于 13sp**。撕票页备注 14sp（现状）；票面备注行 13sp（现状）；落款 12sp → **改为 13sp**（12sp 手写体笔画糊连）。若验收时 200% 放大判笔画间隙 <1px，**升到 14sp**，并在汇报里写明 |

### 3.3 不做（明确否决）

- **不做**格线 / 作文格 / 折痕 / 泛黄 / 纤维 / 做旧 —— 显脏显廉价，与"期末周大学生"冲突（方案 §1.3 重档否决理由）。
- **不做**印章印泥不均（T9）、**不做**主票厚度线（T4）、**不做**印章文字手写体、**不做**辅助说明文字手写体、**不做**任何数字 / 编号 / 标签 / 图表标注手写体。
- **不做**逐行打印 / 书写入场动效（Q8a）。
- **不过滤**用户备注里的 emoji（Q8b，记为既有漏洞）。
- **不改** `domain/**`、`data/**`、`service/**`、`notify/**`、`AndroidManifest.xml`、构建脚本、`res/values/strings.xml`、现有 7 个测试类、预览页现有 item、`monoStyle`、20 个既有色值、`DashedDivider` / `VerticalDashedDivider` / `ZigzagTear` 实现、`ReceiptCard` 的 shape 与 padding。

---

## 4. 实现要点与工程陷阱

1. **纹理必须跟随纸的 transform**——纹理画在 paper 背景的 `drawBehind` **内部**（同一 Modifier 链），这样撕票（`graphicsLayer` transform）、盖章震动、走纸入场时纹理跟着纸走，不能固定在屏幕上形成"贴膜感"。
2. **性能**：纹理静态缓存（`remember` / `drawWithCache`），`LazyColumn` 滚动与动效播放不得掉帧。**总 draw 调用 ≤ 8**。粒点与色带位置用**固定 seed**（如 `Random(20261206)`）生成一次并缓存——不能用时间或 `Random.Default`，否则每次重组纹理会跳。
3. **`PaperSpec` 零 Compose 依赖**（只 `kotlin.*`），便于 JVM 单测；Compose 侧读取放调用方（`QuotaLine.kt` / `MotionSpec.kt` 是先例）。
4. **混排红线**：任一**行内**不得同时出现两种字形。标签列等宽 + 值列手写 + 52dp 固定列宽是**两个语义单元**，不算混排；但**同一段文本内**（如备注正文里中英混排）必须统一手写体，不得逐字切换。
5. **字体缺字 fallback**：Yozai 覆盖 GB2312；用户备注可能含生僻字 → 会 fallback 成系统字体 → 同一行两种字形。**这是已知风险**，验收时用测试串覆盖 GB2312 一级字 + 生僻字 + 全角标点 + emoji 观察；若明显读成 bug，在汇报里记录（**本轮不换字体**）。
6. **APK 体积**：从 12,296,808 字节 → 约 **27.2 MB**（+118%），这是用户已知并接受的代价。汇报必须给出真实字节数。
7. **暗色态**：`pen` 暗色 `#8FA8E8` 对纸 7.32:1，对比不是问题；风险在**笔画粗细**（手写体笔画细、暗底发虚）——只靠提亮与字号缓解，**不加字重**。
8. **中英混排**：备注常含英文（现有数据 `just one more video` 就是全英文）——Yozai 的拉丁字形与汉字风格是否协调，**必须**在验收里用同一句中英混排测试串确认。

---

## 5. 闸门与验收

### 5.1 闸门（AGENTS 规则 5 / 6，必须给真实输出）

```powershell
subst X: D:\Minimax工作区\time-receipt
Set-Location X:\
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks
.\gradlew.bat :app:assembleDebug
```

预期：现有 **71 例**（Ledger 12 / Settings 4 / Policy 11 / Pricing 12 / SessionTracker 10 / QuotaLine 10 / MotionSpec 12）+ 新增 `PaperSpecTest` 全绿；`assembleDebug` 成功；**APK 体积 ≈ 27.2 MB**（给出真实字节数）。

### 5.2 实施方自证（必须在报告里给证据）

1. **截图**：撕票页（备注区 3 条横线 + 手写体输入）、票面单据（手写体备注行 + 其下横线 + 票尾落款）、今日首屏（主票 + 颗粒）、深色态。
2. **局部放大 + 取色**：颗粒 ΔRGB 落在 8–14（浅）/ 6–12（暗）；`handRule` 对纸面对比落在 1.20–1.45:1 且**低于** `rule`。
3. **手写体可读性**：200% 放大后相邻笔画间隙 ≥1px；同一句中英混排测试串字形统一。
4. **动效中纹理跟随**：撕票/盖章帧里纹理与纸一起动，不脱胶。
5. **滚动性能**：滚动账单 Tab 不掉帧（纹理 draw 调用 ≤ 8）。
6. **394.5dp 折行**：`adb shell wm density 438` 下手写体备注行、落款行**单行不折行**（测完 `wm density reset`）。
7. **回归**：手写体**只**出现在备注正文、票面备注值、落款三处；数字 / 编号 / 标签 / 图表标注 / 印章 / 按钮**全部仍为等宽**。

### 5.3 验收工具要点（root 已实测）

- 模拟器 `screenrecord` 只有约 2.6fps 且时间轴与点击错位 → **不能用于动效取证**；用「点击后立即连拍 `screencap`」，必要时用**设备端 raw screencap**（约 60ms/帧，剥 16 字节头转 PNG）——这是上一轮抓到纸屑帧的办法。
- PowerShell 5.1 **不要用 `>` 重定向** screencap 二进制。

---

## 6. 回退

- 全部纹理与手写层改动都必须是**「新增默认参数 + 调用点传参」**：删掉传参即回到第三轮已验收态。
- 落款：`ReceiptCard` 里一行，可整行移除。
- 手写体：`Handwriting.kt` 单文件隔离，移除两处调用点即回到等宽。
- 字体文件：`res/font/yozai_regular.ttf` 是新增资源，**删除它会让编译失败**（`R.font.yozai_regular` 引用不到）——**回退时必须同时移除 `Handwriting.kt` 里的字体引用**。**本轮实施方不许执行任何删除命令**；若需回退，在汇报里说明由 root 处理。
