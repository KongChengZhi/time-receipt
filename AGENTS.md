# 时间小票（time-receipt）· 协作硬规则

本文件是所有 Agent 的必读契约。违反任何一条都会破坏并行协作。

★ 规则 1 · 文件归属唯一：每个任务只允许创建/修改「自己名下」的文件（见 `docs/任务拆分.md` 的归属列）。需要动别人名下的文件时，**停下来在最终回复里说明**，不要自己改。

★ 规则 2 · 禁止删除：任何 Agent **不得执行任何删除命令**（`rm`、`del`、`Remove-Item`、`git clean`、`gradle clean` 之外的文件删除一律禁止）。写错了就改回来，不要删。

★ 规则 3 · 不碰共享文件：只有 T1 能写 `AndroidManifest.xml`、`app/build.gradle.kts`、根目录 `build.gradle.kts`、`settings.gradle.kts`、`gradle.properties`、`gradle/wrapper/**`。其他任务若必须新增组件或依赖，在最终回复里列出「需要 root 代改的内容」，由 root 统一改。**任何任务都不许改 `res/values/strings.xml`**——UI 文案直接写在各自的 Kotlin 文件里。

★ 规则 4 · 编码与命令：本机是 Windows PowerShell 5.1。写文件一律用 UTF-8（不要用 `Set-Content` / `Out-File` 处理含中文的文件，会被 GBK 破坏）。不要用 `&&` / `||`。native 命令可能往 stderr 写 warning，脚本里用 `$ErrorActionPreference='Continue'` 并检查 `$LASTEXITCODE`。

★ 规则 5 · 验证义务：每个任务都要在最终回复里给出**实际执行过的验证命令与结果**。没验证过的必须写「未验证」，不许把「写完了」说成「跑通了」。

## 事实基线（已由 root 实测，2026-12-04）

- 真机：`adb -s f6741974`，小米 M332BF，Android 17（SDK 37），1280×2772 / 520 dpi，已连接。
- 构建链：JDK 21（Zulu 21.38）、Gradle 8.14.6（`D:\gradle-8.14.6\bin\gradle.bat`，发行版已在 `C:\Users\singsky\.gradle\wrapper\dists\gradle-8.14.6-bin\aynuqaj6iwevsbr5c5qdwq08s` 解包）、Android SDK `C:\Users\singsky\AppData\Local\Android\Sdk`（platform 34/36，build-tools 34.0.0/35.0.0/36.1.0）。
- 网络：`dl.google.com` 与 `repo1.maven.org` 可达（200）；`services.gradle.org` 的 HEAD 请求超时，所以**优先用本地 Gradle**，wrapper 只作为可选项。
- 依赖版本参考（已验证 pom 存在）：AGP 8.13.2、Kotlin 2.4.21。Compose BOM 需 T1 实测可解析版本。

## 规格与任务

- 完整设计：`docs/设计规格.md`（**动手前必读**）
- 任务拆分、文件归属、验收标准：`docs/任务拆分.md`

## ★ 规则 6 · 跑单元测试必须用 ASCII 路径（2026-12-04 实测；2026-12-07 补充：根因 = subst 映射重启后会丢）

工程路径含中文（`D:\Minimax工作区\...`），Gradle 测试 worker 的 classpath 走 JDK 的 `@argfile` 机制，而本机 JDK 21 + 简体中文 Windows 无法在 `@argfile` 里传递非 ASCII 路径 → 所有单测都报 `ClassNotFoundException` → `initializationError`。**与测试代码无关**；编译能过，`assembleDebug` 也不受影响。

统一做法（不改任何构建文件）：先映射一个纯 ASCII 盘符，再从那里执行。

```
subst X: D:\Minimax工作区\time-receipt
Set-Location X:\
.\gradlew.bat :app:testDebugUnitTest
```

`subst` 映射在本次开机内有效，**不要解除**（别的任务可能正在用）。构建产物仍在原目录。

> **★ 2026-12-07 实测补充（务必先读）**：`subst` 映射**在机器重启后会丢失**！今早 X: 不存在 → Gradle 回落中文真实路径 → JDK 21 读 `@argfile` 用**平台 ANSI 编码（GBK）**解码 Gradle 写出的 UTF-8 → 路径乱码 → **全部单测 `ClassNotFoundException: initializationError`**。实测证据：`java @argfile` 读 UTF-8 BOM 被 GBK 解成「锘?」。
> **每次开工第一步**：`powershell -NoProfile -Command "subst"`；**没有 X: 就重建** `powershell -NoProfile -Command 'subst X: "D:\Minimax工作区\time-receipt"'`。
> 另注意：Gradle 会把 projectDir **规范化回真实路径**（报告链接显示 D:\Minimax工作区），所以 subst 有效纯粹是因为**磁盘上的路径是 ASCII**；`-Dorg.gradle.project.buildDir=<ASCII>` 与 `-PbuildDir=<ASCII>` 在 Gradle 8.14 **均不生效**（前者被当成任务名、后者不改变 buildDirectory），不要浪费时间试。
（另一条已验证可行的路是 `-Dorg.gradle.project.buildDir=<ASCII 路径>`，但统一用 `subst` 即可，不要各自发明。）

## ★ 规则 7 · 真机独占（一次只允许一个 Agent 碰设备）

`adb -s f6741974` 是**唯一**的真机。任何时刻只允许一个任务操作它：装 APK、启动应用、开关无障碍、发广播、点屏幕、截图、清通知。

如果你发现设备上有别的任务留下的痕迹（通知被清、进程被杀、配置被覆写、APK 刚被重装），说明有别的 Agent 在并行操作——**立刻停止设备操作**，把已经拿到的证据整理好，在最终回复里写明「被设备争用打断」，等 root 协调独占窗口。**不要和别的任务抢设备**。

root 承诺：需要真机的任务一律**串行**派发。

## 小米真机 runbook（T4 实测，2026-12-04，务必照做）

- **重装 APK 会清空无障碍开关**：`install -r` 之后必须重新执行
  `adb -s f6741974 shell settings put secure enabled_accessibility_services com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService`
  与 `adb -s f6741974 shell settings put secure accessibility_enabled 1`
- **僵尸绑定（2026-12-05 实测）**：重装后重设开关可能出现「Bound 里有服务、日志有 service connected、但事件不派发、计时恒 0」，`dumpsys accessibility` 的 Crashed services 留痕。恢复顺序：`am force-stop com.timereceipt.app` → 重设两条 secure → `am start` 主界面。**验证绑定有效要看 DEBUG_DUMP 的 totalSeconds 真的在涨**，不要信 Bound/connected 日志
- **展开通知栏用 `cmd statusbar expand-notifications`**（swipe 可能落进应用滚动）；**cmd 展开的通知栏几秒后自动关闭**：取坐标点击必须紧跟展开之后，中间不要插裁剪等耗时操作（实测插 2s 裁剪后点击落空）
- **HyperOS 折叠通知卡复核（2026-12-05）**：只显示标题+正文，action 按钮与 subText 提示**都不显示**（证据 `shots/rd2-05-shade-crop.png`）；可靠入口仍是点正文 → 撕票页（页内有退货按钮）。DAILY_LIMIT/SESSION_LIMIT 正文无选择提示是刻意决定，不改
- **无障碍只在本应用进程存活时才绑定**：开启后先 `am start -n com.timereceipt.app/.MainActivity` 一次，再用 `adb shell dumpsys accessibility` 确认 `Bound` 里有本服务
- **install 之后应用处于 stopped 态**：adb 广播要加 `-f 32`（`FLAG_INCLUDE_STOPPED_PACKAGES`），否则收不到
- **shell（uid 2000）无权向 `exported=false` 的组件发广播**：验证 `RefundReceiver` 要用
  `adb -s f6741974 shell run-as com.timereceipt.app am broadcast --user 0 ...`，或直接点通知按钮
- **锁屏会挡住注入的解锁手势**（上滑 / `keyevent 82` / `wm dismiss-keyguard` / `locksettings set-disabled` 实测均无效）：验证前请用户手动解锁，并 `adb shell svc power stayon true` 保持常亮，**测完必须恢复 `false`**
- **冷启动盲区**：服务连接时如果被管控 App 已经在前台，不会产生窗口事件，必须先切一次桌面再切回该 App 才会开始追踪。测试脚本要固定制造 `home → App` 的切换
- 息屏 / doze 期间 tick 间隔会拉长，服务对 **>15 秒**的间隔会丢弃时间差（不补记），所以验证时长类断言时要保持屏幕常亮
- 调试广播 `com.timereceipt.app.DEBUG_SET` 除规格里的八项外，还支持 `graceUntil`(Long) 与 `lastRemindedAt`(Long) 两个**复位** extras（作用于全部管控包），用于重置冷却与宽限

### T7 端到端验证补充（2026-12-04 实测，务必照做）

- **`adb shell uiautomator dump` 会让无障碍服务 unbind 约 1.1 秒并清零会话**（系统行为，非应用缺陷）。定位一律用截图 + 读图；断言用 `dumpsys notification` 与 `DEBUG_DUMP`
- **HyperOS 通知栏不显示通知的 action 按钮**（单指下滑只是滚动、heads-up 被每应用悬浮开关抑制）。点通知正文 = contentIntent（撕票页）已验证可用；退货按钮的可见性需用户手工确认
- **MIUI「后台弹出界面」（MIUIOP 10021）默认拒绝会静默拦截「退货回桌面」**（logcat：`ActivityTaskManager: Abort background activity starts`）。测试期可 `adb shell appops set com.timereceipt.app 10021 allow`；真实用户需手动允许
- 发给 `RefundReceiver` 的广播**必须带 `-n` 组件名**（Android 8+ 限制隐式广播给 manifest receiver），且要用 `run-as com.timereceipt.app am broadcast --user 0 ...`
- **PowerShell 5.1 读无 BOM 的 UTF-8 脚本会按 GBK 解码**，中文注释可能吞掉下一行首字符（实测把 `param` 的 `p` 吃掉，导致 `$Serial` 为空、`adb -s` 把 `shell` 当成序列号）。写给 PS 5.1 的脚本注释一律用纯 ASCII
- 设备无密码时 `wm dismiss-keyguard` 与注入上滑仍可能解不开滑动锁屏，需要用户手动滑一次
- 中文输入法会拦截 `adb shell input text` 的 ASCII 输入；Compose 的错误提示消失会导致布局上移，**点按钮前必须重新截图取坐标**，不要复用旧坐标
- 完整可复现序列见 `tools/verify-runbook.md`

## 已确认的实现决定（后续任务照此写，不要各自发明）

- `SessionTracker.isNewSession(previous, next)` 的实际语义：`next.isManaged` 且（`previous.sessionStartMs != next.sessionStartMs` 或 `previous.sessionStartMs == 0L`）。也就是说**离开被管控 App 未满 3 分钟再回来不算新会话**（与规格 §2 一致），不会重复触发「打开商品」提醒。
- JSON 编解码用**纯 Kotlin** 的 `data/JsonCodec.kt`，不用 `org.json`（它在 JVM 单测里会被 mock 成抛异常）。落盘格式仍是标准 JSON。
- `DayRecord.copy()` 与原对象共享同一个 `hourlySeconds` 数组，修改时注意。
- 通知渠道 `receipt_light` / `receipt_strong` 已由 `BrainApp` 在启动时创建，**任何任务不得重建或修改渠道**（渠道创建后不可变；`receipt_strong` 的声音已指向 `raw/printer`）。
- `gradle.properties` 里的 `android.overridePathCheck=true` 必须保留，否则中文路径下 Gradle 在配置阶段直接失败。
- 最终选定的依赖版本：AGP 8.13.2 / Kotlin 2.4.21 / Compose BOM 2026.06.01（ui 1.11.4、material3 1.4.0）/ core-ktx 1.18.0 / activity-compose 1.13.0 / lifecycle 2.10.0 / junit 4.13.2。更新版本要求 compileSdk 37，本机未装，不要尝试升级。

### 第二轮静态 UI 决定（2026-12-05 定稿，实施工单 `docs/UI第二轮-实施工单.md`）

- **红色（accent）白名单**：只允许出现在应付数字/金额、额度到线进度条与红点、超额额度行、撕票主按钮填充、备注光标、今日损失句中的数字段、撕票页票尾合计行。其余选中/强调一律 `ink`(+bold)、`inkMuted` 或 `bannerInk`。后续任务不许把 accent 用回选中态。
- `ReceiptPalette` 新增 `desk` 桌面色（浅 `#E4DCCB` / 暗 `#0F0E0D`）。**只有 `ReceiptApp` 的 Scaffold 背景用 desk**；`ReceiptThemeRoot` 的 colorScheme.background、`CreditActivity` 的 Surface、`NavigationBar` 一律保持 paper。现有 20 个色值不许改。
- `ReceiptCard` **无 shadow、无整单 alpha**：退货单靠商品行删除线 + 墨色状态行表达作废；面板内单据之间只靠 ZigzagTear 分隔（连续纸卷隐喻）。
- 撕票页 **footer（虚线 + 合计行 + 撕口）钉在滚动内容 Column 之外下方**；内容 Column 保持 `weight(1f) + verticalScroll`。**批次二的撕纸动效撕裂对象就是这个 footer/合计行**；提交链路仍须「先写单与宽限 → 播动效 → finish」。键盘遮挡若真机复现，回退是给内容 Column 加 `imePadding()`（需重新拍板）。
- `quotaLineText` / `isOverQuota` 在 `ui/receipt/QuotaLine.kt`（纯函数、零 Compose 依赖）。**JVM 单测要测的纯函数不要放进 Compose 文件类**（该类其余签名引用 Compose 类型，加载有 classpath 风险；本项目已踩过 mockable jar 坑）。
- `VerticalDashedDivider` 实现只有 `height(30.dp)`，**在 Row 里不传 width 就是 0 宽**（竖线只露 0.5dp）。调用点必须传 width（新调用点用 `Modifier.width(9.dp)`）；实现本身不许改。
- 商品列表**不加行间分隔线**（desk 间隙即分隔）；勾选控件是自绘 `ReceiptCheck`（20dp 方格 + 48dp 触摸占位，选中墨底纸勾），不用 Material Checkbox。
- debug 预览页 `ReceiptPreviewActivity` 授权「**只新增 item**」；手机回来后的验收顺序见工单 §三（深色截图优先）。第二轮的可选项 R28（GoodsTab 竖虚线补 width）、R30（Tab 指示器换 desk）留待真机后再议。

## 模拟器验收 runbook（2026-12-05 实测，emulator-5554 / AVD `buaole_api36` / API 36）

- 本机已有 AVD `buaole_api36`（1080×2400 @420dpi = 411dp 宽，比真机 394dp 略宽）；启动 `emulator -avd buaole_api36 -no-boot-anim`；**`adb root` 可用**（userdebug 镜像）
- **模拟器进程要用 `Start-Process` 独立启动**，不要挂在带时限的后台 bash 下：实测挂后台命令 1 小时上限到点会连进程树一起回收（表现为 emulator 任务 failed、adb 设备消失，非崩溃）。独立进程不受命令生命周期影响；userdata 保留，重启后应用与账本数据都在
- **API 36 上 shell 无权启动 exported=false 的 Activity**：`am start` 报 SecurityException；`run-as <pkg> am start` 也报「package=com.android.shell does not belong to uid」。可靠路：① `adb root` 后 `am start`；② 走真实通知的 contentIntent
- 同任务内有其它 Activity 在顶时，`am start -n .../.MainActivity` 不会把它带到前台：加 `-f 0x10008000`（NEW_TASK|CLEAR_TOP）
- **adb shell 的空字符串 extra 会消失**（argv 按空格拼接丢空参），并导致后续 extras 错位（实测 `--es packages ''` 把 dailyLimit 吞成 pkg）：空值要写成整条远程命令内的引号——`adb shell "am broadcast ... --es packages '' ..."`
- 模拟器键盘弹起**不 resize 窗口**：撕票页 footer（合计+撕口）被键盘遮住；备注框/字数提示/提交按钮仍在视口，核心流程不受影响。修复候选 = **外层 Column** 加 `imePadding()`（只加内容 Column 不够，footer 在滚动区外），下一轮拍板
- **AOSP 通知栏显示 action 按钮**（撕票/退货都可见，与 HyperOS 相反）；「退货按钮可见性」问题仅限 MIUI/HyperOS
- Ledger 语义复核：`addReceipt(REFUND)` 只加 `refunds` 计数、**不进 `receipts`**（规格 §7 既有决定）→ 退货单视觉（删除线等）在真实列表不可达，仅预览页假数据可达；是否让退货单进列表属规格级决策，未拍板前不改
- 第二轮验收截图：`shots/emu-01..24`（含键盘两态、超额态、通知栏、勾选态、预览页新增 item、删除线放大图 `emu-23-crop-product.png`）

### 第三轮 · 年轻化与动效决定（2026-12-06 用户拍板，实施工单 `docs/UI第三轮-实施工单.md`）

- **唯一规格来源是 `docs/UI第三轮-方案.md`**（视觉 §2、动效 §3）。`docs/UI与动效细化.md` 的 **§2.1「禁止 spring / 粒子 / 页面转场」自本轮起作废**，**§2.2 动效规格表被方案 §3 全量取代**，§2.4（打印声对齐）本轮不做。读到旧文档不许据此拒绝实施。
- **仍然有效的红线**：无角色 / 宠物 / 拟人 / emoji；无全屏覆盖 / 强制跳转 / 锁屏 / 通知到达时的自定义弹窗；**不引入任何新依赖或动画库**（只用 Compose 原生动画 API + Canvas）。
- **新增第二语义色「蓝笔 `pen`」**（浅 `#2B4C9B` / 暗 `#8FA8E8`）：红 `accent` = 系统算出来的欠；蓝 `pen` = 用户写下的 / 用户自己做的决定（备注文字与光标、退货）。**选中态仍归 `ink`(+bold)**，`pen` 不得用于选中态。`penRule` 是纯装饰色，**禁止承载任何文字**。现有 20 个色值一个不许改值，只许新增 `pen` / `penRule` / `paperEdge`（回退若需更深桌面色用新增字段 `deskDeep`，**绝不改 `desk`**）。
- **主票化 `ReceiptHero`**：今日合计升级为主票（抬头 + 撕口 + 直角 + 40sp），今日与账单**两处同步**（保住第二轮「账单首屏与今日一致」）；其余面板用 `ReceiptPanel(secondary = true)` 降级。`ReceiptTotals` 保留不删（预览页在用）。
- **商品 Tab 图标灰度 + 圆形裁切 28dp**；**R30（Tab 指示器换 `desk`）不采纳**，`desk` 仍只有 Scaffold 背景一处用，Tab 指示改为 `paper` 底 + 1.5dp `ink` 描边。
- **动效「不重播」标记必须放 `MainViewModel`**（`lastDisplayedSeconds/Units`、`quotaHitPlayed`、`hourlyChartGrown`、`homeEntered`）。Tab 是 `when` 硬切，`remember`/`rememberSaveable` 在分支切换时都会丢 → 放错位置就会违反「5 秒轮询不重播」「只在首次进入该 Tab 时播」。
- **写单顺序不变**：先写单与宽限 → 播动效 → `finish()`（退货的 `startActivity(HOME)` 同样延后到盖章动效之后）。动效关闭时跳过动画直接收尾，**仍必须先写单**。动效期间两按钮置灰、返回键被吞（撕票 580ms / 退货 400ms）。
- **需要单测的纯函数放零 Compose 依赖的文件**（本轮新建 `ui/receipt/MotionSpec.kt`，只 import `kotlin.*`；Compose 侧读取放调用方）。参照 `QuotaLine.kt`。
- **无真机验 394dp 折行**：`adb shell wm density 438` 把 411dp 模拟器压到 394.5dp，测完 `wm density reset`。
- **本轮不动**：退货单是否进 `receipts` 列表（规格级决策）、`res/raw/printer.wav` 与 `tools/gen_printer_wav.py`、任何 `domain/data/service/notify` 文件。

### 第三轮验收方法与已知偏差（2026-12-06 root 实测，验收记录 `docs/UI第三轮-验收记录.md`）

- **模拟器 `screenrecord` 不能用于动效取证**：实测帧率只有约 2.6fps（4.7 秒仅 18 帧），且 pts 与真实时间不对齐（点击落点与抽帧错位）。**有效方法 = 点击后立即连拍 `screencap`**（每张约 150–250ms，可抓到起止与 1–2 个中间帧）+ `DEBUG_DUMP` 校验落盘。
- **「调大 `ANIMATOR_DURATION_SCALE` 放慢动效」只对 Compose 重组内动画有效**；M5/M6 跑在 `lifecycleScope + withContext(AndroidUiDispatcher.Main)` 的 frame clock 上，不走 `MotionDurationScale`（实测 scale=10 动画不变慢）。关闭（=0）由 `motionEnabled` gate 生效（瞬时结束、无纸屑、仍写单）。
- **已知偏差 1**：撕票动效期间主按钮底色仍为红色（`buttonContainer` 目标值用 `submitReady` 而非 `canSubmit`）；功能上已安全（`enabled = canSubmit` + `submitted` 守卫 + `submit()` 内 `if (submitted) return`），只是视觉未置灰。修法 = 目标值改 `canSubmit`。
- **已知偏差 2**：纸屑起点在钉底撕口、向下落 60–120dp，多数落在屏幕外，可见性偏弱；建议生成点上移或改为向两侧散开。
- **已知偏差 3**：P1-2 Tab 描边胶囊降级为 8% ink 胶囊（material3 1.4.0 `NavigationBarItem` **没有** `indicator` 参数，已用 javap 证实）。
- **实施期踩过的两个坑（已修，勿重犯）**：① `Animatable.animateTo` 在 `lifecycleScope` 里缺 `MonotonicFrameClock` → FATAL 崩溃、异步 `apply()` 丢单，必须 `withContext(AndroidUiDispatcher.Main)`；② `animateColorAsState` 在 BOM 2026.06.01 位于 `androidx.compose.animation`（不在 animation-core），`Modifier.graphicsLayer` 在 `androidx.compose.ui.graphics`（不在 `ui.draw`）。
- **无真机验 394dp 折行**：`adb shell wm density 438`（394.5dp）→ 测完 `wm density reset`；注意改密度后 **Tab 栏坐标会变**，必须重新截图取坐标（本轮实测 411dp 的 (900,2250) 在 438 密度下要改成 (912,2226)）。
- **第三轮两处偏差已修（2026-12-06 12:39）**：① 撕票动效期间主按钮改为「纸底 + 淡边框 + 淡字」（`CreditActivity.kt` 的 `buttonContainer` / `buttonBorder` 目标值条件由 `submitReady` 改为 `canSubmit`）；② 纸屑改为**向上抛物线**（撕口上方 6dp 生成、峰值 26–51dp、6×9dp、`inkMuted`、alpha = 1−p²、横向散开），常量与纯函数在 `MotionSpec.kt`（`confettiArc` / `confettiAlpha`）。闸门 **71 例全绿**（原 59 + MotionSpec 12），APK 12,296,808 字节。
- **抓 100ms 级动效帧的办法**：普通 `screencap` 连拍约 300ms/帧会错过窗口；改用**设备端 raw screencap**（`adb shell screencap` 原始 16 字节头 + RGBA，约 60ms/帧），再剥头转 PNG（fmt=1 RGBA）。上一轮就是这样抓到纸屑帧的。
- **环境性 ANR（2026-12-06 实测）**：模拟器上偶发 ANR，trace 显示主线程等 RenderThread、RenderThread 卡在 `libEGL_emulation swapBuffers → BufferQueueProducer::dequeueBuffer`（模拟器图形管线饥饿），**阻塞链里没有 app 代码帧**，同代码前后提交均成功 → **不是应用回归**。按 runbook `am force-stop` 恢复即可，不要当成代码缺陷去改业务逻辑。
- **本机连不上 github.com**（`curl` 超时；`dl.google.com` / `repo1.maven.org` 可达）。取 GitHub 二进制用镜像：`https://gh-proxy.com/https://github.com/...`（release 资产）、`https://cdn.jsdelivr.net/gh/<owner>/<repo>@<ref>/<path>`（仓库内文件）、`https://raw.githubusercontent.com/<owner>/<repo>/<ref>/<path>`（小文件）。**注意** `web_fetch` 走服务端中转，能读 API/页面但**取不到二进制**。
- **字体体积实数（2026-12-06 核实）**：Yozai-Regular 15,605,374 B（14.9 MB）/ Yozai-Medium 15,238,394 B；LongCang-Regular 5,162,508 B；LXGWWenKai-Regular 25,928,940 B。**子集化对「用户自由文本」不可行**（子集外字符 fallback 成系统字体 → 同行两种字形 = 读成渲染 bug）。

### 第四轮 · 分层手写感与纸纹理决定（2026-12-06 用户拍板，验收记录 `docs/UI第四轮-验收记录.md`）

- **分层原则（红线）**：**机器层**（时间 / 应付 / 额度 / 合计 / 统计 / 图表标注 / 按钮 / 标签 / 编号 / 印章文字）一律 `monoStyle` 等宽；**人写层**只有 3 处可用手写体——撕票页备注正文、票面备注值、票尾落款。**手写体不得小于 13sp**（`handStyle` 内 `require` 强制）。
- **字体**：Yozai 悠哉 Regular，`app/src/main/res/font/yozai_regular.ttf`（15,605,374 B，SHA256 已核对），授权原文 `docs/licenses/Yozai-OFL.txt`。**只引 Regular**，不引 Medium/Light。**不许子集化**（自由文本会 fallback → 同行两种字形）。`res/font` 是标准资源目录，**不改构建脚本**。
- **⚠️ Compose 颜色写 hex 必须写满 8 位**：`Color(0x3A3733)` 会被当 **ARGB** 解析 → alpha=0 **全透明**。工单里暗色 `handRule` 曾因此写错，已订正为 `0xFF3A3733`。
- **新增色值**：`grain`（浅 `0x0F6B655C` / 暗 `0x0F9A948B`，alpha 6%）、`handRule`（浅 `0xFFD8D1C2` / 暗 `0xFF3A3733`，对纸 1.42/1.45:1，**必须轻于 `rule`**）。既有 20 色值零改动。
- **纹理**：低频受光不均 + 微点，固定 seed、**烘焙成缓存位图**、每帧 1 次 `drawImage`、光栅操作 ≤8；画在 paper 背景的 `drawBehind` **内部**（跟随纸的 transform）。**不碰 `desk`**。
- **落款**：仅 CREDIT 单据，「— {yyyy.MM.dd} 你自己认的账」，追加在「时间 + 印章」行**之后**，零数据改动；退货单不加。**日期用手写体是刻意的**（整行是一句手写），但单据号 / 应付 / 时间戳仍严格等宽。
- **已修的对比度越界**：`inkFaint` 承载 5 处文字（2.84:1）→ 改用 `inkMuted`（5.39:1），**只改用法不改色值**。
- **APK 体积实数**：22,056,096 B（21.0 MB）——比预估 27.2 MB 小，**因 TTF 在 APK 内被 deflate 压缩**（15.6 MB → ≈9.7 MB）。
- **回退**：字体文件**不可单独删除**（`R.font.yozai_regular` 引用会失效），需连带 `Handwriting.kt` 的字体引用一起处理；**删除操作由 root 执行**（AGENTS 规则 2 禁止 Agent 执行删除）。

### 第五轮 · 问题修复与硬拦截决定（2026-12-06 20:01 用户拍板，审计清单 `docs/问题审计-20261206.md`）

- **硬拦截路线已拍板：无障碍悬浮窗 `TYPE_ACCESSIBILITY_OVERLAY`，零新增权限**。规格 v1「禁止全屏覆盖/强制跳转」红线就此修订（悬浮窗方案确认后同步改规格/README/strings.xml 无障碍描述，strings 仍只能 root 改）。触发范围/返回键语义/通知共存三点咨询用户中，**确认前不动工悬浮窗**。
- **波次 1 并行修复包（Worker 归属互斥）**：W1=T6 `ui/**`（不含 ui/receipt、ui/charts）+ 新增 `ui/PermissionParse.kt` 与其单测；W2=T4 `service/**`、`notify/**`、`CreditActivity.kt`、`RefundReceiver.kt` + 新增 `service/` 纯函数与 `test/.../service/` 单测；W3=T3 `data/**` + `test/.../data/**`；W4=T5 `ui/receipt/QuotaLine.kt` + `test/.../ui/QuotaLineTest.kt`。**root 已批准 ServiceState 增加实例归属字段（generation token），对外读 API 不变**（修 B6 多实例竞态）。
- **root 已改共享文件（规则 3 申报）**：main Manifest 删 `RECEIVE_BOOT_COMPLETED` 与 RefundReceiver 的 BOOT filter（功能冗余）、`allowBackup=false`（E1）；debug Manifest 调试广播加 `com.timereceipt.app.permission.DEBUG`（signature）。**此后 DEBUG_SET/DEBUG_DUMP 必须 `run-as com.timereceipt.app am broadcast ...` 或模拟器 adb root**，普通 adb shell 会被拒；verify-runbook 已由 W7 更新为 run-as 形式（2026-12-06；r4_* 脚本本无广播调用）。新增 `values-night/`（B18 深色启动白闪）。
- **退货前台化并入波次 2**
- **W2 已落地（2026-12-06 20:16）**：服务线程模型改为**单后台线程**（单线程 Executor + asCoroutineDispatcher，tick/事件/提醒/归档同串行，stateLock 保护跨线程可见性）；`ServiceState` 新增 `onInstanceConnected/onInstanceDisconnected`（generation 归属，对外读 `accessibilityConnected` 语义不变）；新增纯函数文件 `service/ServiceRules.kt`（零 Android import）+ 19 例单测。**真机窗口优先验**：管控 App 内计时增长、强提醒重发、关→开无障碍后 serviceConnected 稳定为 true。
- **波次 2 销项（2026-12-07 12:33，root 实测）**：W13 修完 P1-1/P1-2/P2-1~P2-5/P3-1~P3-5，**278 例全绿**（239 基线 + 39 新增，既有期望一条未改）；root 串行 `packageDebug --rerun-tasks` → APK **21,971,312 B**（12:34:06，md5 CF8FF054…），符号核验通过。**P1-2 修法 = 通知兜底优先**（降级时先补发通知再撤窗；通知点击不受 MIUI 10021 拦截）。**波次 2 静态侧闭合，下一步 = 真机串行窗口**（清单 `docs/波次2-真机验收清单.md`，含 Verifier 的 A/B/C/D 四组）。
- **波次 2 Verifier 复核（2026-12-07 11:49）：PARTIAL，无 P0**，报告 `docs/波次2-复核报告-20261207.md`。2 项 P1（`overlayHost` 缺 @Volatile + 断连残留遮罩；IME 降级单点且被 10021 拦截时提醒消失）+ 5 项 P2 + 8 项 P3 → 派 W13 修。**root 拍板 P1-2 修法 = 通知兜底优先**（先发通知再撤窗，通知点击不受 10021 拦截）。**root 已把 service/**、overlay/**、notify/**、domain/** 划归 W13**（P2-5 需在 domain 放标题单一真源）。
- **波次 2 全部落地（2026-12-07 11:10，root 实测）**：W11 悬浮窗本体重做完成——`overlay/OverlayHost.kt`（TYPE_ACCESSIBILITY_OVERLAY、全屏吞触摸、可聚焦、SOFT_INPUT_ADJUST_NOTHING、主线程增删、show 等 3s 超时、addView 异常返回 false）/ `OverlayTicket.kt`（票面 Compose + 平台 EditText 备注 ≥4 字）/ `OverlayIme.kt` / `OverlayViewOwners.kt`（手搓 Compose 属主）/ `OverlayRules.kt` 补充 / 服务窄口 carve（onKeyEvent 返回键=退货、提醒方式分流、失败降级发通知、撕票/退货链路、IME 降级）。root 最终闸门：**239 例全绿**（197 基线 + 42 新增），APK **21,971,312 B**（11:10:39，md5 5461B6A6…），已核验含全部新符号。Verifier 波次 2 复核已派出。
- **波次 2 落地进度（2026-12-06 22:05）**：W8/W9/W10/W12 全部交付完毕，共享树 **197 例全绿**；W11（悬浮窗本体）仍在跑。真机验收清单已备好：`docs/波次2-真机验收清单.md`。
- **波次 2 落地进度（2026-12-06 22:00）**：W8 退货前台化完成（`service/HomeAction.kt` + `service/HomeRules.kt`，服务侧 `performGlobalAction(GLOBAL_ACTION_HOME)`，失败回退后台 intent；16 例单测）；W12 提醒方式设置项完成（`ui/ReminderDelivery.kt` + `MainViewModel.reminderDelivery` + `GoodsTab` 单选 + 引导三态提示；10 例单测）。当前共享树 **194 例全绿**。W10（UI P3）、W11（悬浮窗本体）仍在跑。**W8 遗留沙箱 `build/w8-sandbox`（69M）与 `Y:` 映射已由 root 用 mavis-trash 移入回收站（可恢复）并解除映射**。
- **波次 2 悬浮窗工单（2026-12-06 21:52，用户拍板三个设计点）**：①触发范围=三种提醒都弹拦截页；②与通知的关系=加设置项「提醒方式」、默认「拦截页」（可选「仅通知」）；③返回键=退货。工单 `docs/波次2-悬浮窗实施工单.md`。**root 已代改共享文件**：`data/Settings.kt` 追加 `reminderDelivery`（overlay/notify，默认 overlay）、`res/xml/accessibility_service_config.xml` 加 `flagRequestFilterKeyEvents`（拦截返回键）、`strings.xml` 无障碍描述如实改为「可在受管控应用上方弹出小票拦截页」、规格 §0/§3/§13 修订 + 新增 §14。
- **退货前台化并入波次 2**：通知退货按钮改走前台链路；服务侧回桌面用 `performGlobalAction(GLOBAL_ACTION_HOME)`（零权限、不受 BAL/MIUI 10021 限制）。悬浮窗内直接完成备注输入（ComposeView），不跳 Activity。
- 波次 1 完成后：root 复跑闸门（assembleDebug + 全量单测）→ Verifier 复核 → 真机串行窗口验证（规则 7）。并行 Worker 编译闸门若撞到他人半成品文件，重试一次后如实报告，不许改别人文件。
- **波次 1 闸门已过（2026-12-06 21:47，root 实测）**：`--rerun` 全量单测 **138 例全绿**（84 旧 + 54 新：ServiceRules 29 / PermissionParse 14 / Ledger+Settings 9 / QuotaLine 12 中的 2 例改写等），assembleDebug 成功。**当前 APK = 21,905,680 B（2026-12-06 21:44:11，md5 443E2A09…），已核验含波次 1 与 W5 的全部符号。** ⚠️ 此前记录的 22,056,436 B（20:16）经复核是**波次 1 之前的陈旧产物**，已作废。**真机窗口优先验**：B3 单后台线程模型（计时增长/强提醒重发/关→开无障碍后 serviceConnected 稳定）、A1 两态横幅与永久拒绝路由、B2 息屏/锁屏暂停、B1 离开结算。W1 的失焦回退依赖 onFocusChanged 挂祖先 Column，真机需确认。
- **Verifier 有条件通过（2026-12-06 21:33，报告 `docs/波次1-复核报告-20261206.md`）**：无 P0/P1。2 项 P2 派 W5（T4）修复中：①离开/息屏结算必须与 runTick 共用 >15s gap 丢弃规则（下沉 ServiceRules 纯函数+单测）；②scope/worker/workerDispatcher 加 @Volatile。**W7（T7）已完成 tools/ 调试广播命令 run-as 化（2026-12-06 21:37）**；真机窗口第一步先实测 run-as + DEBUG_DUMP 组合可用性（该组合尚未上设备验证）。焦点回退静态成立（androidx 官方取证），真机只需确认 dirty 交互。
- **W5 已落地（2026-12-06 21:44）**：P2-b 三条结算路径（离开/息屏/tick）统一走 `ServiceRules.settle`（>15s 丢弃、≤15s 正常、余数保留），domain/SessionTracker 未动；P2-c scope/worker/workerDispatcher/currentDayDate 加 @Volatile；新增 10 例单测（ServiceRules 19→29）。
- **W15 完成（2026-12-07 14:48）**：路线 D 落地为**兜底**——浮窗无输入框，「撕票 · 写备注赊账」→ 补发兜底通知 → 撤窗 → 前台拉起 `CreditActivity` 写备注；新增 `overlay/OverlayTearPlan.kt` + `RemovalReason.TORN_TO_NOTE_PAGE` + `OverlayEvents.onTearToNotePage` + `NotificationFactory.EXTRA_GRACE_MINUTES`（**CreditActivity 尚未读它**→浮窗选的时长不生效，已划归 W17）。**325 例全绿**。
- **W18 完成（2026-12-07 15:00）· 保活可见化**：新建 `data/RuntimeState.kt`（心跳落盘，**15 秒节流**、断开不归零，否则界面说不出「X 分钟前」）+ `ui/ServiceHealth.kt`（四态纯函数：CONNECTED / DISCONNECTED / NEVER_CONNECTED / **FROZEN**（标志说连着但心跳停了 = 僵尸态）；时钟回拨判为正常）+ `ui/ServiceHealthCard.kt`（状态条；正常时一行淡墨、异常时横幅 + 「关一次再开」「小米自启动」两个动作）+ `MainViewModel`/`TodayTab`/`OnboardingCard`/`PermissionParse` 接线（小米三项升为「必做 + 后果说明」，今日页删掉旧的重复横幅，补 D12「服务正常但没勾商品不会统计」）。**348 例全绿**（325 + 23）。**root 已代改** `notify/NotificationFactory.kt`：`NOTIF_ID_SERVICE_STOPPED = 2002` + `buildServiceStopped()`（常驻通知「时间小票已停止统计」，点正文回主界面，复用 receipt_light 渠道不新建）。**root 待代改**（W17 仍在改 service/，避免冲突）：服务每 tick 写心跳 + onServiceConnected 取消 2002 + shutdown 时发 2002 通知（代码已由 W18 给出）。
- **★ 波次 3 定案（2026-12-07 15:12，root 真机实测）**：**IME 只服务 Activity 窗口**——四路全败（Compose BasicTextField / 原生 EditText+requestFocus / restartInput+反射 startInput / 换输入法），HyperOS 的 `hyos_spawner` IME 层只认 Activity 窗口的输入目标。**零权限前提下「浮窗内自由打字」在 HyperOS 上不可实现**，最终形态 = 浮窗决策（撕票主按钮「撕票 · 写备注赊账」→ 撕票页写备注 / 退货次按钮）+ IME 不可用时**不显示输入框**。root 代改：`OverlayNoteField` 加 `onImeRejected`（`showSoftInput` 返回 false = IME 明确拒绝 → 立即降级，不等 1.5 秒）+ `TicketButtons` 两种形态（撕票主按钮在「去撕票页」与「浮窗内直接写单」之间切换，**退货始终保留**）+ 服务侧写心跳/断连通知。**真机验证**：撕票链路全通（撤窗 → 撕票页前台 → `mServedView=DecorView[CreditActivity]` → 时长透传 5 分钟）。
- **W17 派单（进行中）**：**浮窗内直接打字的主路径**——原生 `EditText`（AndroidView 承载）+ 显式 `requestFocus()` + `showSoftInput()`（根因：IME 靠 `getCurrentFocusedView()` 选目标，Compose 的 `focusRequester` 不调 `View.requestFocus()` → `mServedView=null`）；同时恢复服务侧 `writeCreditAndDismiss`（浮窗内直接写单+宽限）与 `CreditActivity` 读 `EXTRA_GRACE_MINUTES`。归属：overlay/**、service/**、CreditActivity.kt。
- **W18 派单（进行中）**：保活心跳可见化（心跳时间戳 + 状态纯函数 + 首页显示「已冻结/最后心跳 X 分钟前」+ 小米自启动升为必做项 + 恢复入口）；归属 ui/** + data/**。
- **★ 1.0.0 正式版落地（2026-12-08）**：版本号 1.0.0 / versionCode 1；release 用 debug 签名（可直装，上架前需换签名）；**移除全工程零引用的 `ui-tooling-preview` 依赖**（它把调试探针带进了正式包）；README 重写为正式版（290 行）；W19 措辞正式化（377 例全绿，用户可见文案里「拦截页/心跳/解绑/pkg」等内部术语零残留）；版本快照 `releases/1.0.0/`（151 文件 / 16.9 MB，含字体与文档，可独立构建）+ `RELEASE-NOTES.md`。**release 正式包真机验证通过**（浮窗弹出 / 退货回桌面 / 正式版文案 / 数据联动 / 「统计状态：正常」心跳条）。**AOSP 对照实验证明「悬浮窗拿不到键盘」是 Android 平台级限制**（模拟器同样 `mInputShown=false`），文档措辞已修正。
- **W21 完成（2026-12-09 16:05）**：修真机报告的两个缺陷（系统 UI 误撤浮窗 / 切到别的管控 App 不弹）→ **406 例全绿**；新增 `service/SystemUiWindows.kt`、`service/OverlayReofferRules.kt`；`domain/SessionTracker` 加 `sessionPkg`（会话延续必须同包，3 分钟规则仍成立）。release 已重打（18,562,446 B）。**待真机复验**。
- **W16 完成（2026-12-07 13:38）**：仅通知模式的通知权限提示（设置面板 + 今日横幅），**304 例全绿**。
- **★ 小米「自启动」实测有效（2026-12-07 13:53）**：用户开启自启动后 8 分钟复查——服务仍绑定、进程存活、tick 正常；冻结日志从 `reason=freeze_able` + `freezeUid SUCCESS` 变为 `reason=NO_RESTRICT_APP` 且**不再冻结**。**引导卡「小米自启动」应从建议升为必做项**（有实机依据）。
- **★ 浮窗 IME 根因（2026-12-07 13:50）**：**Compose 焦点 ≠ Android View 焦点**——IME 用 `mCurRootView.getCurrentFocusedView()` 选输入目标，而 Compose `focusRequester` 不调 `View.requestFocus()` → `mServedView=null` → 键盘不弹。正解=原生 EditText + 显式 `requestFocus()` + `showSoftInput()`。MIUIOP 10021 已 allow 且无关。
- **★ 小米保活真相（2026-12-07 13:34 真机实测）**：**MIUI 会冻结本应用进程（`PolicyMaker freezeUid SUCCESS`）→ 无障碍服务被系统解绑（`Bound services:{}`）→ 提醒与统计静默失效**。用户表现为「刚加的 App 进去没弹窗」，实为**间歇性失联**。恢复顺序：`am force-stop`（解冻）→ 重设 `enabled_accessibility_services` + `accessibility_enabled` → `am start` 主体 → 确认 `Bound services` 含本服务 → **以 `DEBUG_DUMP.totalSeconds` 真的在涨为准**（不信 Bound 日志）。真机测试前必查这一项。
- **★ 闸门纪律（2026-12-06 21:47 root 实测教训）**：**`assembleDebug` 报 BUILD SUCCESSFUL ≠ APK 已刷新**。并行 Worker 同时从 `X:\` 与原路径构建、共享同一 `app/build` 时出现过 packageDebug 已执行但 APK 内容仍是旧代码的情况（W5 用 `--rerun-tasks` 才重打成功）。因此：**装机前必须核对 APK 的 mtime/大小，并用符号检查确认含目标类**；必要时 `:app:packageDebug --rerun-tasks`。闸门一律串行执行，不要与其它 Worker 同时构建。**2026-12-07 又踩一次**：root 在 W19 跑单测期间并行起了 `assembleRelease` → Gradle 锁竞争 → 900 秒超时、白跑一次。**root 自己的构建也算并发**，同样要等 Worker 结束。**2026-12-06 21:50 起新规：Worker 只跑 `:app:testDebugUnitTest`（可在 X:\ 下跑），一律不要跑 assembleDebug / packageDebug**——打包与 APK 符号核验由 root 串行执行，避免并发写 `app/build` 造成产物互相覆盖。
