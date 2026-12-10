package com.timereceipt.app.platform

import com.timereceipt.app.data.AppGroupStore
import com.timereceipt.app.data.IosMirroredStore
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.ReminderGate
import com.timereceipt.app.ui.MainViewModel
import com.timereceipt.app.ui.ReminderCoordinator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * iOS 宿主的**装配层**（K7 · iosMain）。
 *
 * ★ 职责：把数据层（Settings / Ledger）、平台接缝（AppPorts）、ViewModel、
 *   提醒协调器（ReminderCoordinator）拼起来，并把 Swift → Kotlin 的桥接事件
 *   接到 commonMain 的逻辑上。
 *
 * ★ 桥接接线一览：
 * | Swift 事件 | 落到哪 |
 * |---|---|
 * | onUsageThreshold | 本类的用量 sink（账本累加 + 触发源判定 + 发提醒） |
 * | onSelectionChanged | 本类的 onSelectionChanged（镜像成 managedPackages） |
 * | onCreditDecision | IosInterceptionPresenter → InterceptionEvents.onTorn（写单） |
 * | onRefundDecision | IosInterceptionPresenter → InterceptionEvents.onRefunded（写退货单） |
 * | openCreditPage | IosInterceptionPresenter → InterceptionEvents.onTearToNotePage（去撕票页） |
 * | onNotificationAction | IosNotificationPort → NotificationActionListener |
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
internal class IosHostRuntime private constructor() {

    /** 存储：App Group + 宽限镜像（镜像给 Swift 的 ios.grace_until 用）。 */
    private val store = IosMirroredStore(AppGroupStore())

    private val settings = Settings(store)

    private val ledger = Ledger(store)

    private val clock: ClockPort = IosPlatform.clock

    private val catalog: IosAppCatalogPort = IosPlatform.appCatalog

    /** 通知授权轮询的作用域（UN 授权是异步的，要等 Swift 回写结果）。 */
    private val authScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 界面状态持有者。 */
    val viewModel: MainViewModel = MainViewModel(
        settings = settings,
        ledger = ledger,
        catalog = catalog,
        ports = AppPorts(
            permissions = IosPlatform.permissions,
            onboarding = IosPlatform.onboarding,
            serviceHealth = IosPlatform.serviceHealth,
            usageStats = IosPlatform.usageStats,
            icons = IosPlatform.icons,
            systemMotionEnabled = { IosSystemMotion.motionEnabled() }
        ),
        clock = clock
    )

    init {
        // 提醒协调器：拦截页（Shield）+ 通知（UN）→ 草稿 → 撕票页。
        // 拦截页不可用时它会自动降级发通知（commonMain 里的既有逻辑）。
        viewModel.attachReminderCoordinator(
            ReminderCoordinator(
                presenter = IosPlatform.interception,
                notifications = IosPlatform.notifications,
                actions = viewModel
            )
        )

        // 选择变更：Swift 侧是**选择的唯一真源**（token 不透明，只能报占位下标），
        // Kotlin 侧只镜像，不自己判断。
        IosBridgeBus.selectionChangedListener = { appIds ->
            onSelectionChanged(appIds)
        }

        // 用量事件：登记到桥接总线上（Swift 的阈值回调最终落在这里）。
        IosPlatform.usageTracker.start(IosUsageSink())
    }

    // ---- 通知授权 ----

    /**
     * 界面上「去授权」的动作。
     *
     * ★ K8 补：以前这里只是**回读** App Group 里的缓存状态，**从不真的弹框**
     *   （那时 BRIDGE.md §2.1 的 ComposeAppHost 里没有「请求通知授权」）。
     *   现在 ComposeAppHost 有第 8 个方法 `requestNotificationAuthorization()` →
     *   Swift 侧调 `UNUserNotificationCenter.requestAuthorization`（BRIDGE.md §3.1）。
     *
     * ★ UN 授权是**异步**的（要等用户在系统弹框里回答）：
     *   Swift 把结果写回 App Group（`ios.notification_permission`），
     *   本方法轮询等这个值，拿到后再回报给界面（**不假装弹完就已有结果**）。
     * ★ iOS 只在**第一次**弹框；用户拒过之后 `requestAuthorization` 立刻回调 false，
     *   要改只能去系统设置页 → 与 Android 的「永久拒绝」同口径（canAskAgain = false）。
     */
    fun requestNotificationAuthorization() {
        val before = IosAppGroup.string(IosAppGroup.KEY_NOTIFICATION_PERMISSION)
        if (before == PERMISSION_GRANTED || before == PERMISSION_DENIED) {
            // 已经有结论 → UN 不会再弹框（iOS 只弹一次）→ 直接如实回报，不空等。
            applyNotificationPermission(granted = before == PERMISSION_GRANTED)
            return
        }
        val host = ComposeAppBridge.host
        if (host == null) {
            // 宿主不在 → 弹不了框；如实回报当前快照，**不假装弹过**。
            val snapshot = IosPlatform.permissions.snapshot()
            applyNotificationPermission(
                granted = snapshot.notificationsGranted,
                canAskAgain = !snapshot.notificationPermanentlyDenied
            )
            return
        }
        host.requestNotificationAuthorization()
        authScope.launch {
            // 轮询等 Swift 回写结果（最多约 10 秒）。
            repeat(AUTH_POLL_TIMES) {
                delay(AUTH_POLL_INTERVAL_MS)
                val now = IosAppGroup.string(IosAppGroup.KEY_NOTIFICATION_PERMISSION)
                if (now == PERMISSION_GRANTED || now == PERMISSION_DENIED) {
                    applyNotificationPermission(granted = now == PERMISSION_GRANTED)
                    return@launch
                }
            }
            // 超时没等到 → 读当前快照如实回报（**不假装已授权**）。
            val snapshot = IosPlatform.permissions.snapshot()
            applyNotificationPermission(
                granted = snapshot.notificationsGranted,
                canAskAgain = !snapshot.notificationPermanentlyDenied
            )
        }
    }

    /**
     * 把通知授权结果回报给界面。
     *
     * ★ `canAskAgain`：iOS 只弹一次框 → 用户拒过之后不能再弹，
     *   必须去系统设置页（与 Android 的永久拒绝同口径 → canAskAgain = false）。
     */
    private fun applyNotificationPermission(granted: Boolean, canAskAgain: Boolean = granted) {
        viewModel.onNotificationPermissionResult(
            granted = granted,
            canAskAgain = canAskAgain,
        )
    }

    // ---- 选择变更 ----

    private fun onSelectionChanged(appIds: List<String>) {
        settings.managedPackages = appIds.toSet()
        // 把结果交给界面等回调（MainViewModel.openSystemPicker 的那个）。
        catalog.onSelectionChanged(appIds)
        viewModel.refresh()
    }

    // ---- 用量事件 ----

    /**
     * 阈值回调 → 账本累加 + 触发源判定。
     *
     * ★ iOS 给的 elapsedMs 是**相对量**（距锚点 T0 的时长），不是增量，
     *   所以这里按应用记住上一次结算到的值，自己求增量再累加。
     */
    private inner class IosUsageSink : UsageEventSink {

        /** 每个应用已结算到的「距锚点时长」（毫秒）。 */
        private val settledElapsedMs = HashMap<String, Long>()

        override fun onForegroundChanged(appId: String?, atMs: Long) {
            // iOS 没有前台检测（BRIDGE.md §6）→ 永不触发，留空实现。
        }

        override fun onUsageTick(tick: UsageTick) {
            val pkg = tick.appId ?: return
            // ★ 第一次见到这个应用时，用**账本里已有的今日累计**当基线：
            //   iOS 的 elapsedMs 是「距当天锚点的累计时长」，
            //   而 settledElapsedMs 是内存态（进程重启就丢），
            //   不做这一步基线，重启后的第一次回调会把当天用量整段重复累加。
            val previous = settledElapsedMs[pkg]
                ?: ((ledger.today().perPackageSeconds[pkg] ?: 0L) * 1000L)
            val deltaMs = tick.elapsedMs - previous
            if (deltaMs <= 0L) return
            settledElapsedMs[pkg] = tick.elapsedMs
            val seconds = deltaMs / 1000L
            if (seconds <= 0L) return
            ledger.addSeconds(pkg, seconds, localHourOf(tick.atMs))
            evaluateReminder(pkg, tick)
        }
    }

    /**
     * 触发源判定 → 要不要弹提醒。
     *
     * ★ iOS 没有「会话」概念（BRIDGE.md §6）：
     *   - 单笔限额按「距锚点的累计时长」近似（Swift 的阈值事件也是这么排的）；
     *   - 打开商品（OPEN_APP）在 iOS 上不存在 → isNewSession 恒为 false。
     *
     * ★ K8 补：**触发源以 Swift 上报的 `trigger` 为准**。
     *   iOS 上「今日额度」与「单笔限额」被近似成同一口径（当日累计），两个阈值可能**同时**到达；
     *   只看 Policy 的判定顺序会把 DAILY_LIMIT 误判成 SESSION_LIMIT（BRIDGE.md §5.3）。
     *   免打扰（宽限 / 冷却）仍由 [ReminderGate] 单独先判，**不受**到线源覆盖。
     */
    private fun evaluateReminder(pkg: String, tick: UsageTick) {
        if (!settings.enabled) return
        if (!settings.managedPackages.contains(pkg)) return

        val now = tick.atMs
        val elapsedSeconds = tick.elapsedMs / 1000L
        val today = ledger.today()
        val todaySeconds = today.perPackageSeconds[pkg] ?: 0L
        val lastRemindedAtMs = settings.lastRemindedAt(pkg)
        val graceUntilMs = settings.graceUntil(pkg)

        // ★ 免打扰先判（真源是 domain/ReminderGate，与 Policy 同一套）：
        //   用户刚撕过票（宽限内）或刚被提醒过（冷却内）→ 不再打扰。
        if (ReminderGate.isSuppressed(now, graceUntilMs, lastRemindedAtMs, Policy.COOLDOWN_MS)) return

        val policyTrigger = Policy.evaluate(
            pkg = pkg,
            nowMs = now,
            isNewSession = false,
            todaySeconds = todaySeconds,
            sessionSeconds = elapsedSeconds,
            dailyLimitMinutes = settings.dailyLimitMinutes,
            sessionLimitMinutes = settings.sessionLimitMinutes,
            lastRemindedAtMs = lastRemindedAtMs,
            graceUntilMs = graceUntilMs
        )

        // ★ 触发源：Swift 上报的到线源权威；Swift 没带才退回 Policy 的结果。
        val trigger = IosReminderTrigger.resolve(
            swiftTrigger = IosBridgeBus.lastUsageEvent?.trigger,
            policyTrigger = policyTrigger
        ) ?: return

        val request = InterceptionRequest(
            appId = pkg,
            // ★ K8 补：iOS 的 token 不透明，但扩展侧能拿到 Application.localizedDisplayName
            //   → Swift 把它随到线事件带上来（BRIDGE.md §5.3 的 appLabel）；
            //   拿不到才退回「被管控 App」（不编造名字）。
            appLabel = IosBridgeBus.lastUsageEvent?.appLabel?.takeIf { it.isNotBlank() }
                ?: catalog.labelOf(pkg)
                ?: ManagedApp.FALLBACK_LABEL,
            trigger = trigger,
            sessionSeconds = elapsedSeconds,
            appTodaySeconds = todaySeconds,
            dailyLimitMinutes = settings.dailyLimitMinutes,
            sessionLimitMinutes = settings.sessionLimitMinutes,
            unitsPerHour = settings.unitsPerHour,
            unitName = settings.unitName,
            subjectName = settings.subjectName
        )
        // 提醒的落地由 commonMain 的 ReminderCoordinator 决定（拦截页优先，失败降级通知）。
        viewModel.presentReminder(request)
    }

    /**
     * 事件时刻落在本地时区的第几小时（账本按小时分桶）。
     *
     * ★ 只用 % 与 +，不引 floorMod（少一个跨平台 API 依赖）。
     */
    private fun localHourOf(atMs: Long): Int {
        val offsetMs = clock.utcOffsetMinutes().toLong() * 60_000L
        val localMs = atMs + offsetMs
        val hours = localMs / 3_600_000L
        return (((hours % 24L) + 24L) % 24L).toInt()
    }

    companion object {
        /** 进程内唯一实例（Compose 侧多次重建视图控制器时复用同一个 ViewModel）。 */
        val shared: IosHostRuntime by lazy { IosHostRuntime() }

        /** App Group 里「已授权」的字面量（与 Swift 的 NotificationBridge 一致）。 */
        private const val PERMISSION_GRANTED = "granted"

        /** App Group 里「已拒绝」的字面量（与 Swift 的 NotificationBridge 一致）。 */
        private const val PERMISSION_DENIED = "denied"

        /** 授权结果轮询间隔（毫秒）。 */
        private const val AUTH_POLL_INTERVAL_MS = 500L

        /** 授权结果轮询次数（500ms × 20 ≈ 10 秒）。 */
        private const val AUTH_POLL_TIMES = 20
    }
}
