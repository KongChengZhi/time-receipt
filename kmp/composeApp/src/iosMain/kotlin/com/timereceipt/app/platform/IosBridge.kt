package com.timereceipt.app.platform

/**
 * Swift ↔ Kotlin 桥接（K7 · 实现 [kmp/iosApp/BRIDGE.md](file:///kmp/iosApp/BRIDGE.md) 的契约）。
 *
 * ★ 契约真源是 `kmp/iosApp/BRIDGE.md`（K6 写、K7 照此实现）。
 *   本文件与 K6 的 `kmp/iosApp/TimeReceipt/KotlinBridge.swift` **一一对应**：
 *   - 方向一（Swift → Kotlin 事件上报）：本文件的 `ComposeAppBridge`；
 *   - 方向二（Kotlin → Swift 能力请求）：本文件的 `ComposeAppHost`（Swift 实现）。
 *
 * ★ **双向方法全部只收一个 JSON 字符串**：
 *   Kotlin 导出到 ObjC 后，选择器由方法名 + 参数名拼成，参数一多就容易与 Swift 侧对不上，
 *   而 **Windows 上无法编译验证**（iOS target 被 `hostIsMac` 守卫跳过）。
 *   统一成「一个 String 参数」后：ObjC 选择器恒为 `name:`，Swift 侧恒为 `name(json: String)`，
 *   数值（`Long` / `Int`）也不再跨界。
 *
 * ★ 线程规则（BRIDGE.md §2.4）：
 *   - Swift → Kotlin：Swift 侧统一在**主线程**调用；Kotlin 实现**不假设**自己在主线程，
 *     需要动 Compose 状态时由宿主（[IosHostRuntime]）负责切回主线程。
 *   - Kotlin → Swift：可在任意线程发起，**碰 UI 的实现必须自己切主线程**（K6 已做）。
 *
 * ⚠️ 本文件在 Windows 上**不会被编译**（需 Mac + Xcode，见统筹方案 §6 门禁 A）。
 */

/**
 * Kotlin → Swift 的能力宿主（导出为 ObjC 协议 `ComposeAppHost`，**Swift 侧实现**）。
 *
 * ★ 返回 false = **宿主不可用**，调用方必须降级（见 BRIDGE.md §3.3）：
 *   `showShield` 返回 false 时，Kotlin 必须改发通知（否则用户静默失联）。
 *
 * ★ 方法集合**必须与 BRIDGE.md §2.1 完全一致**：
 *   Swift 侧的 `TimeReceiptHost`（KotlinBridge.swift）按**同样的 10 个方法**实现
 *   （形态 2 追加 `showSoftShield`），多一个少一个都会让 `ComposeAppHost` 协议不满足 → **编译失败**。
 *   需要新增能力时**先改 BRIDGE.md + Swift 实现**，不要在这里单方面加方法。
 *
 * ★ 参数形态（BRIDGE.md §2.2）：
 *   - **有载荷**的方法一律「一个 JSON 字符串」（`showShield` / `postNotification` /
 *     `openCreditPage` / `cancelNotification` / `openSettings`），
 *     避免 ObjC 选择器与方法名 + 参数名拼错（Windows 上无法编译验证）；
 *   - **无载荷**的方法一律零参（`presentPicker` / `requestAuthorization` /
 *     `requestNotificationAuthorization` / `removeShield`）。
 */
interface ComposeAppHost {

    /** 应用拦截（ManagedSettings + Shield）。json = ShieldRequest。false = 没拦住（调用方要降级发通知）。 */
    fun showShield(json: String): Boolean

    /** 发小票通知。json = NotificationRequest。false = 没发出去。 */
    fun postNotification(json: String): Boolean

    /** 呈现系统应用选择器（FamilyActivityPicker）。 */
    fun presentPicker()

    /** 请求 Screen Time 授权（自我管理 .individual）。 */
    fun requestAuthorization()

    /** 解除拦截（清空 ManagedSettings 的 shield）。 */
    fun removeShield()

    /** 去撕票页写备注；json = CreditPageRequest。 */
    fun openCreditPage(json: String)

    /**
     * 撤掉一条已发出的通知（撕票 / 退货后撤通知）。
     *
     * json = NotificationCancelRequest：`{ "notificationId": 2001 }`。
     *
     * ★ 之前没有这个方法 → 撕票 / 退货之后那条提醒**仍留在通知中心**
     *   （用户可手动清除）。commonMain 的 ReminderCoordinator 在两条路径上都会调
     *   `notifications.cancel(notificationId)`，iOS 侧以前是空实现（BRIDGE.md §2.1 缺口）。
     */
    fun cancelNotification(json: String): Boolean

    /**
     * 请求**通知**授权（UN 授权框；与 `requestAuthorization()` 的 Screen Time 授权是两回事）。
     *
     * ★ 零参（与 `requestAuthorization()` 同族：都是「请系统弹框」，没有载荷）。
     *   授权结果是**异步**的：Swift 侧在用户回答后把结果写回 App Group
     *   （`ios.notification_permission`），Kotlin 侧靠刷新循环读到。
     */
    fun requestNotificationAuthorization()

    /**
     * 打开本应用的系统设置页。
     *
     * json = OpenSettingsRequest：`{ "target": "NOTIFICATION_SETTINGS" }`
     * （target 取值与 commonMain 的 `PermissionTarget` 同名）。
     *
     * ★ false = 打不开（Screen Time 与电池优化在 iOS 上没有公开的跳转 URL → 如实返回 false）。
     */
    fun openSettings(json: String): Boolean

    /**
     * **形态 2** · 软拦截（Screen Time Shield）。
     *
     * json = SoftShieldRequest：
     * `{ "title": "…", "body": "…", "tone": "GENTLE", "goalText": "…", "appIndex": 3 }`
     *
     * ★ title / body 是 **commonMain 的 domain/InterceptionContentPolicy.decide() 算好的**
     *   （两端共用同一套决策，Swift 侧只做渲染），Swift 侧不许自己拼文案。
     * ★ Swift 实现必须**先写内容进 App Group（`ios.soft.content`）再上盾**：
     *   Shield 由系统托管，`ShieldConfiguration` 扩展是在系统回调配置时才读 App Group 的内容
     *   （顺序反了就会显示上一条内容或空卡）。
     * ★ false = 宿主不可用（调用方必须降级）。
     */
    fun showSoftShield(json: String): Boolean
}

/**
 * Swift → Kotlin 的事件入口（**Swift 调用**）。
 *
 * 导出形态：Kotlin `object` → ObjC 类 `ComposeAppBridge`，Swift 侧用 `ComposeAppBridge.shared`。
 *
 * ★ 全部 7 个方法都只收一个 JSON 字符串，ObjC 选择器恒为 `name:`：
 *   `onUsageThreshold(json:)` / `onSelectionChanged(json:)` / `onCreditDecision(json:)` /
 *   `onRefundDecision(json:)` / `openCreditPage(json:)` / `onNotificationAction(json:)` /
 *   `onSoftEvent(json:)`（形态 2 追加）。
 *
 * ★ `openCreditPage` 的实现**不得**再回调 `host.openCreditPage`（会自激死循环，BRIDGE.md §3.2）。
 */
object ComposeAppBridge {

    /**
     * Kotlin 侧持有的 Swift 宿主（主 App 启动时由 Swift 注入：
     * `KotlinBridge.shared.installHost()` → `ComposeAppBridge.shared.host = host`）。
     */
    var host: ComposeAppHost? = null

    /**
     * 到线事件。json = UsageThreshold。
     *
     * 载荷：`{ "appId": "ios.app.3", "anchorMs": 1767225600000, "elapsedMs": 5400000,
     * "trigger": "DAILY_LIMIT", "appLabel": "背单词" }`
     * → 转成 [UsageTick] 交给宿主登记的 [UsageEventSink]。
     *
     * ★ `trigger`（"DAILY_LIMIT" / "SESSION_LIMIT"）是**到线源的权威信息**：
     *   Swift 侧排的是两个独立事件（今日额度 / 单笔限额），到了哪个就是哪个；
     *   iOS 上「单笔限额」被近似成「当日累计达到该值」，两个额度可能**同时**到达，
     *   所以必须用 Swift 上报的 trigger 判源，不能靠 commonMain 的 Policy 顺序猜。
     *
     * ★ 时间口径（BRIDGE.md §4）：iOS 没有前台 tick，
     *   `anchorMs` = 监控区间起点 T0，`elapsedMs` = **相对量**（now − T0），不是增量秒数。
     */
    fun onUsageThreshold(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val appId = IosBridgeJson.string(map, "appId")
        val anchorMs = IosBridgeJson.long(map, "anchorMs", 0L)
        val elapsedMs = IosBridgeJson.long(map, "elapsedMs", 0L)
        val trigger = IosBridgeJson.string(map, "trigger")
        val appLabel = IosBridgeJson.string(map, "appLabel")
        IosBridgeBus.onUsageThreshold(
            appId = appId,
            anchorMs = anchorMs,
            elapsedMs = elapsedMs,
            trigger = trigger,
            appLabel = appLabel
        )
    }

    /**
     * 选择变更。json = SelectionChanged。
     *
     * 载荷：`{ "appIds": ["ios.app.0", "ios.app.1"] }`
     *
     * ★ iOS 的 token 不透明，Swift 只能报**占位下标**（`ios.app.<下标>`），
     *   拿不到显示名 → 界面用「被管控 App」兜底（BRIDGE.md §6）。
     */
    fun onSelectionChanged(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val appIds = IosBridgeJson.stringList(map, "appIds")
        IosBridgeBus.onSelectionChanged(appIds)
    }

    /**
     * 撕票决策（备注已写好）。json = CreditDecision。
     *
     * 载荷：`{ "note": "今天状态不好", "graceMinutes": 5 }`
     * → 写赊账单 + 设宽限（BRIDGE.md §8.6）。
     */
    fun onCreditDecision(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val note = IosBridgeJson.string(map, "note").orEmpty()
        val graceMinutes = IosBridgeJson.int(map, "graceMinutes", DEFAULT_GRACE_MINUTES)
        IosBridgeBus.onCreditDecision(note, graceMinutes)
    }

    /**
     * 退货决策。json = RefundDecision。
     *
     * 载荷：`{ "appId": null }`
     * → 写退货单 + 断会话（BRIDGE.md §8.6）。
     */
    fun onRefundDecision(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val appId = IosBridgeJson.string(map, "appId")
        IosBridgeBus.onRefundDecision(appId)
    }

    /**
     * 导航：去撕票页。json = CreditPageRequest。
     *
     * 载荷：`{ "appId": "ios.app.3", "trigger": "DAILY_LIMIT", "graceMinutes": 5 }`
     *
     * ★ 本方法**只做导航**（切到撕票页等用户写备注），**此刻不写单**：
     *   写单由撕票页提交时完成（Android 侧 `onTearToNotePage` 同一语义）。
     * ★ **不得**回调 `host.openCreditPage`（自激死循环，BRIDGE.md §3.2）。
     */
    fun openCreditPage(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val appId = IosBridgeJson.string(map, "appId")
        val trigger = IosBridgeJson.string(map, "trigger")
        val graceMinutes = IosBridgeJson.int(map, "graceMinutes", DEFAULT_GRACE_MINUTES)
        IosBridgeBus.onOpenCreditPage(appId, trigger, graceMinutes)
    }

    /**
     * 通知按钮动作。json = NotificationAction。
     *
     * 载荷（**K8 已补进 BRIDGE.md §2.1**）：
     * `{ "action": "credit" | "refund", "appId": "ios.app.3", "trigger": "DAILY_LIMIT", "graceMinutes": 5 }`
     *
     * → 转成 [NotificationActionListener] 回调（撕票 / 退货）。
     *
     * ★ 为什么需要它：iOS 后台通知 action **不能**拉起前台 UI，
     *   用户点「撕票」只能先记决策，等回到主 App 再进撕票页（BRIDGE.md §6）。
     *   K6 目前走的是「App Group 待处理决策」这条路（[onRefundDecision] / [openCreditPage]），
     *   本方法是给「K6 直接把通知 action 转给 Kotlin」预留的**同义入口**。
     */
    fun onNotificationAction(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val action = IosBridgeJson.string(map, "action").orEmpty()
        val appId = IosBridgeJson.string(map, "appId")
        val trigger = IosBridgeJson.string(map, "trigger")
        val graceMinutes = IosBridgeJson.int(map, "graceMinutes", DEFAULT_GRACE_MINUTES)
        IosBridgeBus.onNotificationAction(action, appId, trigger, graceMinutes)
    }

    /**
     * **形态 2** · 软拦截事件（Swift → Kotlin）。
     *
     * 载荷：`{ "kind": "dismissed" | "recordPlan", "appId": "ios.app.3",
     * "appLabel": "背单词", "atMs": 1767225600000, "tone": "GENTLE" }`
     *
     * ★ 来源：用户在 Shield 上点了按钮 → ShieldAction 扩展写 App Group 事件队列
     *   → 主 App drain → KotlinBridge.sendSoftEvent → 本方法。
     * ★ 「dismissed」= 用户点「继续」（划走）；「recordPlan」= 用户点「先记一下」。
     */
    fun onSoftEvent(json: String) {
        val map = IosBridgeJson.parseObject(json) ?: return
        val kind = IosBridgeJson.string(map, "kind").orEmpty()
        val appId = IosBridgeJson.string(map, "appId")
        val appLabel = IosBridgeJson.string(map, "appLabel")
        val atMs = IosBridgeJson.long(map, "atMs", 0L)
        val tone = IosBridgeJson.string(map, "tone")
        IosBridgeBus.onSoftEvent(
            kind = kind,
            appId = appId,
            appLabel = appLabel,
            atMs = atMs,
            tone = tone
        )
    }

    /** 默认赊账时长（分钟）= domain 三档里的第一档（5 / 10 / 30）。 */
    private const val DEFAULT_GRACE_MINUTES = 5
}
