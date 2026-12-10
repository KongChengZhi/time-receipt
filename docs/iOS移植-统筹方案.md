# 时间小票 · iOS 移植统筹方案（KMP + Compose Multiplatform）

> 状态：统筹已定，K1 脚手架已派；两道硬门禁（Mac 构建、Apple entitlement）待用户确认。
> 本方案沿用 docs/设计规格.md 的词汇表/红线/常量，并采纳上一轮 iOS 可行性调研（session mvs_850a085691b442adb46187da45b2247c）的结论。

## 1. 框架决策

选 Kotlin Multiplatform + Compose Multiplatform（CMP），不选 Flutter / React Native。理由：
- 现有项目约 80% 是纯 Kotlin（domain/data 的 JsonCodec/Ledger/Settings/Policy/SessionTracker 零 Android 依赖）+ 自绘 Compose 视觉（ReceiptPaper/ZigzagTear/ReceiptCheck），规格写明签名不得改动 → 抽成 commonMain 成本极低，377 例单测可大部分直接搬。
- Flutter/RN 要把领域层与 UI 全部重写为 Dart/TS，丢掉既有测试资产，且 iOS 的 Screen Time 扩展仍须纯 Swift（扩展里跑不了 Flutter 引擎），并不省事。
- CMP iOS target 自 1.8.0（2026-05）离开 beta，1.12.1/1.13.0 为稳定版，JetBrains 称 production ready；本项目视觉大量自绘而非依赖 Material 控件，对 CMP 利好。

版本已钉死（K1 实测）：CMP 1.11.1 + Kotlin 2.4.21 + AGP 8.13.2 / Gradle 8.14.6（本地 D:\gradle-8.14.6）/ JDK 21 / compileSdk 36。原候选 CMP 1.13.0/1.12.x 本机不可用：其 Android 运行时依赖 androidx compose 1.12/1.13，读 AAR 元数据证实 minCompileSdk=37 / minAGP=9.1.0，需 Gradle 9（本机仅 SDK 34/36 + AGP 8.13.2，services.gradle.org 超时拿不到 Gradle 9）。CMP 1.11.1 → androidx compose 1.11.2（minCompileSdk 35 / minAGP 8.6.0）匹配本机；插件最低 Kotlin 2.2.0，故 2.4.21 合法且与正式版同版本、缓存齐全。升级 compileSdk 37 + AGP 9 才能解锁 CMP 1.12/1.13，属独立决策。K1 验收：android assembleDebug 成功（APK 21,947,933 B）、占位单测 2/2 绿、iOS target 在 Windows 被 hostIsMac 守卫跳过、Yozai 字体已打包、iosApp 四 target project.yml/plist/entitlements 静态校验通过（iOS 编译/签名/真机均未验证，需 Mac）。

## 2. 工程结构（新工程，原 Android app 不动）

在仓库根新建 kmp/ 自包含工程；已发布并真机验收的 app/（1.0.0）保持原样，零回归风险。

- kmp/composeApp/src/commonMain：domain + data + ui（共享核心与视觉）+ composeResources/font/yozai_regular.ttf（从 app 复制）。
- kmp/composeApp/src/androidMain：最小 Android 宿主（applicationId com.timereceipt.kmp，避免覆盖正式版），仅作 Windows 可构建的验证载体。
- kmp/composeApp/src/iosMain：iOS actuals + 与 Swift 的桥接接口。
- kmp/iosApp：Swift Xcode 工程（XcodeGen project.yml），4 个 target：主 App + ActivityMonitorExtension + ShieldConfiguration + ShieldAction，全部 family-controls + application-groups（同一 group id）。
- iOS target 用 HostManager.hostIsMac 守卫：Windows 上只配置/编译 android，ios 源码写好但留待 Mac 编译。

说明：commonMain 采用复制+适配（而非把正式版 app 改成 KMP），以保护已验收的 Android 产物；日后如需消除重复可再做统一重构，本轮不做。

## 3. 能力对照（Android → iOS，三档）

✅ 等价保留：
- 领域规则（换算/额度/单笔/冷却/宽限/会话断开/日结）→ commonMain 原样。
- 账本/设置/JSON 落盘 → commonMain + expect/actual 存储（android=SharedPreferences，ios=App Group NSUserDefaults，test=内存）。
- 小票视觉/纸纹/手写/红蓝语义/动效 → CMP commonMain（主 App 内完整保留）。
- 通知按钮（撕票/退货）→ UNNotificationAction，与 Android 等价。
- 三 Tab（今日/商品/账单）→ CMP；账单统计来源改 DeviceActivityReport 快照。

⚠️ 降级（间接机制）：
- 实时秒级计时/后台 5s tick → iOS 扩展只在事件时被唤醒，改为「阈值回调锚点 T0 + 相对时间 now−T0」与 DeviceActivityReport 快照（totalActivityDuration/longestActivity）。票面时间语义从实时值变快照值，文案加「截至 xx:xx」限定。
- 硬拦截悬浮窗（TYPE_ACCESSIBILITY_OVERLAY，自绘票面+浮窗备注）→ ManagedSettingsStore + Shield。Shield 官方字段固定（最多两按钮、无自定义视图、无输入框）→ 拦截页只能文字票面（title/subtitle 承载商品/应付/赊账），备注必须 deep link 回主 App 写（复用既有 TORN_TO_NOTE_PAGE 降级路径）。
- 退货回桌面（GLOBAL_ACTION_HOME）→ iOS 无等价；ShieldAction 返回 .close/.defer + 解除 ManagedSettings 限制，语义改为「解除拦截/放弃本次」，不强制回桌面。
- 强提醒打印声+30s 高频震动循环 → iOS 后台不可循环重发；保留一次性震动/声音，强提醒降级为一次性 + 通知保留。
- 商品选择（PackageManager 枚举+自绘可搜索勾选）→ FamilyActivityPicker（系统选择器，返回不透明 token，无法枚举/搜索/自绘列表）。

❌ 平台性缺失（iOS 规格删除）：
- 前台 App 检测（typeWindowStateChanged 无等价）→ 没有「哪个 App 在前台」的实时信号。
- 「打开商品」第三触发源 → 删除；iOS 只保留 今日额度 / 单笔限额 两个到线闸门。
- 仅通知模式的 30s 循环重发 → 删除。
- 被管控 App 的名称/图标：token 不透明，主 App 与 Shield 可能都拿不到显示名（S1 spike 验证）。若拿不到，票面只能用「被管控 App」或类别名 → 核心表达「商品=抖音」受损，这是最大风险。

iOS 独有增强（可选，更好机制）：Live Activity/ActivityKit 把「今日消费」常驻锁屏/灵动岛；WidgetKit 桌面小组件；本地通知时间触发器（App 被杀也准时）；BGTaskScheduler 日结（非精确）。

## 4. 红线沿用

无角色/宠物/拟人/emoji；不困住用户（Shield 退货按钮始终可见、HOME 始终可用）；不读屏幕内容（Screen Time 只给 token/阈值，天然不读屏）；定位自我管理（AuthorizationCenter .individual，非家长管控 .child）；不碰 denyAppRemoval（卸载拦截）。App Store 5.2.5「勿像系统 Screen Time」：纸纹手写小票外观与系统完全不同是优势，审核沟通讲清自我管理定位。

## 5. 任务拆分（细粒度，Worker 执行 / Verifier 审核）

批次 K0（Windows 可验证，先行）：
- K1 脚手架：kmp/ 工程 + CMP/Kotlin 钉版 + android 宿主壳 + iosApp XcodeGen 骨架 + 字体资源。验收：android assembleDebug 成功 + 一条 commonTest 绿。归属 kmp/**（root 授权其写新工程构建文件）。
- K2 领域层：domain/ → commonMain + 单测搬。验收：domain commonTest 全绿。依赖 K1。
- K3 数据层：data/ → commonMain + expect/actual KeyValueStore + 单测。验收：data commonTest 全绿。依赖 K1。
- K4 UI（可再拆 K4a 视觉组件 / K4b 三Tab+ViewModel / K4c 撕票页+动效）：ui/ → CMP commonMain，平台相关改 expect/actual。验收：android 宿主渲染三Tab+撕票页并截图。依赖 K2/K3。
- K5 平台抽象：expect 接口 UsageTracker/InterceptionPresenter/NotificationPort/AppPicker/Clock/Storage + android/ios actuals 骨架。依赖 K1。

批次 K6（iOS 平台层，依赖门禁）：
- K6 Swift Screen Time：AuthorizationCenter(.individual)/FamilyActivityPicker/DeviceActivityMonitor 阈值/ManagedSettings+Shield/ShieldConfiguration 文字票面/ShieldAction(撕票 deep link+退货)/App Group 状态/UNNotification/Live Activity(可选)/BGTaskScheduler 日结。
- K7 iosMain actuals：Swift 桥接接回 Kotlin（事件→SessionTracker/Policy；通知→UN；拦截→Shield）。
- K8 Xcode 工程 + entitlements(4 份) + Mac 构建 runbook。
- K9 S1/S2/S3 spikes（需 Mac+entitlement+真机）：S1 身份可读性 / S2 阈值准点率 / S3 Shield 票面+deep link 链路。

批次 K10（验证交付）：
- K10 Windows 闸门：全量 commonTest + android assembleDebug。
- K11 Verifier 复核（静态+测试+能力对照一致性）。
- K12 Mac/iOS 构建与真机验收（依赖门禁）。
- K13 README + 能力对照表 + 移植说明。

## 6. 两道硬门禁（待用户确认）

- 门禁 A · Mac：iOS 编译/签名/真机测试必须 macOS+Xcode，本机 Windows 无法构建 iOS。决定验证深度（有 Mac 可真正编译验证 / 云 Mac CI / 仅交源码+runbook 标记 iOS 未验证）。
- 门禁 B · Apple entitlement：Screen Time 全部能力依赖 com.apple.developer.family-controls，需付费开发者账号并按 bundle ID 逐个申请（主 App+3 扩展=4 份，审批周期不可控）。无 entitlement 则自动管控不可用，只能手动/快捷指令辅助降级形态。建议第一天就提交 4 份申请再写代码。

## 7. 风险与未验证

- S1 app 名/图标可读性未实测（核心表达风险）。
- S2 eventDidReachThreshold 准点率未实测（社区报告迟 30 分钟–1 小时/不回调/提前触发/iOS 26 phantom thresholds）→「到线即提醒」在 iOS 不保证准时。
- S3 Shield 文字票面+deep link 备注链路未实测。
- DeviceActivityReport 沙箱（不能联网/移动文件，数据有延迟，只能用户打开 App 或 BGTask 择机拉）。
- Screen Time API 3.0 归属 iOS 26/27 来源冲突，未采信；可行性只依赖 iOS 16 起成熟 API。
- 以上 spike 全需 Mac+entitlement+真机，Windows 侧无法验证。

## 8. 验证口径

Windows 可验证：commonMain 领域/数据单测、android 目标 assembleDebug 与 UI 渲染截图。
需 Mac（标记未验证直到实测）：Kotlin/Native iOS 编译、Xcode 构建/签名、Screen Time 真机行为、S1–S3 spikes。
每个 Worker 交付须给实际执行命令与结果，没跑写「未验证」，不许把写完说成跑通。