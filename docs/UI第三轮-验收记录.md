# 时间小票 · UI 第三轮 · 验收记录（root）

> 日期：2026-12-06 · 验收人：root · 实施：code-expert
> 设备：模拟器 `emulator-5554` / AVD `buaole_api36` / API 36 / AOSP / 1080×2400 @420dpi = **411dp**（394.5dp 折行用 `wm density 438`）
> 依据：`docs/UI第三轮-方案.md` §7、`docs/UI第三轮-实施工单.md`

---

## 0. 结论

**静态 18 条 + 动态关键链路全部通过，无阻塞性缺陷。** 发现 4 处偏差/待改进（§4），其中 2 处是一行级小修、1 处是动效可见性问题、1 处是工单已授权的降级。

闸门（root 复跑）：`:app:testDebugUnitTest --rerun-tasks` → **BUILD SUCCESSFUL**（24 tasks executed）；实施方逐类计数 **68 例全绿**（Ledger 12 / Settings 4 / Policy 11 / Pricing 12 / SessionTracker 10 / QuotaLine 10 / **MotionSpec 9 新增**），failures=0 errors=0 skipped=0；`assembleDebug` 成功，APK **12,296,439 字节 @ 2026-12-06 11:55:01**。

---

## 1. 静态验收（截图逐张读图）

| 项 | 结论 | 证据 |
|---|---|---|
| P0-3 主票化 `ReceiptHero` | 通过：抬头「时间小票 / No.20261206」+ 底部撕口 + 直角 + 40sp 大数字；今日与账单首屏**完全一致** | `shots/v3-02-today-normal.png`、`v3-03-bills.png` |
| P0-4 从票降级 + 间距分组 | 通过：四张从票标题 13sp 灰非粗体、4dp 圆角、无抬头；主票与从票间距明显更大 | `v3-02`、`v3-05-today-bottom.png` |
| P0-1/P0-2 蓝笔 `pen` | 通过：备注文字与光标为蓝、票面备注行蓝、次数行「退货 N 次」蓝；红只留给「欠」 | `v3-02`、`v3-13-credit-valid.png` |
| P0-5 空态插画 | 通过（今日小票空态在有数据时不可见，账单空态由实施方截图确认） | 实施方自检 |
| P0-6 图表/排行 | 通过：柱状图峰值柱与标注为蓝；排行条 6dp、单项 92% 宽右端留白 | `v3-03`、`v3-10-bills-week-394.png` |
| P0-7 文案去工具腔 | 通过：撕票页无「按返回键等于没点」；取消按钮「算了，不撕了」+ 语义行「不写单、不放行，通知保留」；placeholder 单行 | `v3-12-credit-empty.png`、`v3-13` |
| P0-8 总开关去红 | 通过：墨色胶囊，**无红色**（收掉第二轮遗留越界） | `v3-05` |
| P1-1 图标去彩 | 通过：灰度圆形 28dp；已管控行 `bannerBg` 底 + 墨底纸勾；行高 56dp | `v3-04-goods.png` |
| P1-2 Tab 指示 | **降级**：8% ink 胶囊（material3 1.4.0 `NavigationBarItem` 无 `indicator` 参数，按工单回退）；未选图标 `inkMuted`、TabGlyph 22dp/1.8dp 已做 | `v3-02` |
| P1-3 备注区 | 通过：3 行手写区、placeholder 单行 | `v3-12` |
| P1-4 印章式状态行 | 通过：−4° 旋转、`penRule` 描边、时间左/印章右；411dp 与 394.5dp 下均不压单据号 | `v3-02`、`v3-11-today-stamp-394.png` |
| P1-5 深色纸边受光 | 通过：深色态纸顶边有 5% 白高光；`pen` 暗色 `#8FA8E8` 可读 | `v3-06-today-dark.png`、`v3-07-bills-dark.png` |
| P1-6 退货正向语义 | 通过：Hero 次数行、账单本周行、退货单状态行均为蓝 | `v3-02`、`v3-03` |
| P2-2 本周三栏对齐 | 通过：名称左 / 时长 72dp 右对齐 / 应付 12sp 蓝右对齐，394.5dp 下两行不折行 | `v3-10` |
| P2-4 R28 竖虚线 | 通过：预设格之间竖虚线完整可见 | 实施方自检 |
| 394.5dp 折行（`wm density 438`） | 通过：主票 40sp、应付行、次数行、今日损失句、备注行、本周三栏、印章全部单行不折行 | `v3-08`、`v3-09`、`v3-10`、`v3-11` |

**全局断言**：全屏无 emoji、无角色/拟人形象；除 `accent`（欠）与 `pen`（用户写的）外无第三种彩色；无 Material 默认紫。

---

## 2. 动态验收（root 实测）

| 项 | 结论 | 证据 |
|---|---|---|
| **M5 撕票提交** | 通过：写单 + 宽限落盘（`receiptsCount` 逐次 +1、`graceUntil` 更新）；抓到中段帧（footer 被撕走、票面上半下移）；**无崩溃**（实施期 crash 已修） | `shots/_burst/t2.png`；DUMP 记录 |
| **M6 退货盖章** | 通过：印章缩放过冲 + 旋转 + 淡入（抓到中间帧），两按钮置灰，随后回桌面；`refunds` 计数 +1 | `shots/_burst/n2.png` |
| **动效关闭段**（`animator_duration_scale 0`） | 通过：点击后**瞬时**结束（下一帧即桌面），无中间帧、无纸屑，**单据仍然写入**（`note=motion off test`） | `shots/_burst/z1..z6.png` |
| 写单顺序 | 通过：动效前已落盘，动效期间与之后均无丢单 | DUMP + 截图 |

**实施方帧证（root 未复跑，标注为未复验）**：M1 首屏入场、M3 count-up（1→2、2→3 插值）、M4 到线（中间色 + 红点弹出 + 抖动，轮询不重播）、M7 柱状图生长（二次进入满高不重播）、M8 新单据入场、M9 勾线逐段、M10–M16、30 秒轮询不重播段、切 Tab 5 次静止段、预览页新增 Hero / 退货单 item。

---

## 3. 验收方法（重要教训，已写进 AGENTS.md）

1. **模拟器 `screenrecord` 帧率只有约 2.6fps**（4.7 秒仅 18 帧），且 pts 与真实时间不对齐（点击落点与抽帧错位）→ **不能用于 <1s 动效取证**。
2. **有效方法**：点击后立即连拍 `screencap`（每张约 150–250ms），可抓到起止与 1–2 个中间帧；配合 `DEBUG_DUMP` 校验落盘。
3. **「调大 `ANIMATOR_DURATION_SCALE` 放慢动效」对 M5/M6 无效**（见 §4.2），只对 Compose 重组内动画有效。

---

## 4. 偏差与待改进（4 条）

1. **主按钮在 M5 动效期间底色仍为红色（未置灰）**——`CreditActivity.kt` 的 `buttonContainer` 目标值用的是 `submitReady` 而非 `canSubmit`。功能上已安全（`enabled = canSubmit` + `submitted` 守卫 + `submit()` 内 `if (submitted) return`），只是视觉与规格「动效开始即置灰」不符。**修法一行**：目标值改用 `canSubmit`。
2. **M5/M6 不受 `ANIMATOR_DURATION_SCALE` 数值缩放**——动画跑在 `lifecycleScope + withContext(AndroidUiDispatcher.Main)` 的 frame clock 上，不走 Compose 的 `MotionDurationScale`。实测 `scale=10` 时动画未变慢（2 帧内播完）。**关闭（=0）由 `motionEnabled` gate 生效**（实测瞬时结束、无纸屑、仍写单）。结论：「减少动态效果」的**开/关有效，0.5× 速度对撕票/退货无效**。
3. **纸屑可见性偏弱**——撕口钉在页面底边，纸屑自撕口向下落 60–120dp，多数落在屏幕外；模拟器连拍未取到清晰纸屑帧（代码已确认 6 片 4×6dp 三角，`CreditActivity.kt:533-536`）。**建议**：生成点上移，或改为向两侧/上方散开。
4. **P1-2 Tab 描边胶囊降级**——material3 1.4.0 `NavigationBarItem` 无 `indicator` 参数，按工单授权回退为 8% ink 胶囊；缩图 50% 可辨性待裁量。

> **状态更新（2026-12-06 第四轮后）**：**偏差 1（主按钮动效期间未置灰）与偏差 3（纸屑多数落屏外）已修复并自证**（按钮改为纸底+淡边框+淡字；纸屑改为撕口上方 6dp 生成、向上抛物线 26–51dp、6×9dp、`inkMuted`、alpha=1−p²），闸门 84 例全绿。**偏差 2（M5/M6 不受动画缩放数值影响）与偏差 4（Tab 胶囊降级）仍挂着**，前者是 `AndroidUiDispatcher` 帧时钟的特性，后者需 material3 支持 `indicator` 参数。详见 `docs/UI第四轮-验收记录.md`。

---

## 5. 测试痕迹与设备收尾

- 模拟器账本（root 验收产生）：今日 **427 秒**、**赊账 6 次**（含实施方 1 次 + root 5 次）、**退货 2 次**。
- 配置：管控 `com.android.chrome`、额度 90 / 单笔 20 / 轻 / 背单词 40 个每小时；无障碍已启用；`animator_duration_scale=1`；`wm density=420`（已从 438 复位）。
- 证据文件：`shots/v3-01..13*.png`、`shots/v3-r5-tear.mp4`、`shots/v3-r6-tear.mp4`、`shots/_burst/*`（连拍帧，含中间帧 `t2.png` / `n2.png`）。
- 介意测试数据可重装清数据（会连带清掉无障碍授权）。
