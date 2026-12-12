package com.timereceipt.app.ui

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.ImageBitmap
import com.timereceipt.app.data.DayRecord
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.platform.AppCatalogPort
import com.timereceipt.app.platform.AppPorts
import com.timereceipt.app.platform.ClockPort
import com.timereceipt.app.platform.InterceptionRemovalReason
import com.timereceipt.app.platform.InterceptionRequest
import com.timereceipt.app.platform.ManagedApp
import com.timereceipt.app.platform.OnboardingItem
import com.timereceipt.app.platform.PermissionTarget
import com.timereceipt.app.ui.receipt.isOverQuota
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
// ★ common 版的 volatile：kotlin.jvm.Volatile 只在 JVM 上存在（commonMain 隐式导入），
//   Kotlin/Native 上不存在 → 编译报 "Unresolved reference 'Volatile'"（run #10 实测）。
//   kotlin.concurrent.Volatile 是 1.9 起的 common expect 注解，JVM/Native 都有效。
import kotlin.concurrent.Volatile

/** 界面用的整体状态快照。 */
data class UiState(
    val today: DayRecord = EMPTY_DAY,
    val week: List<DayRecord> = emptyList(),
    val enabled: Boolean = false,
    val managedPackages: Set<String> = emptySet(),
    val dailyLimitMinutes: Int = Settings.DEFAULT_DAILY_LIMIT_MINUTES,
    val sessionLimitMinutes: Int = Settings.DEFAULT_SESSION_LIMIT_MINUTES,
    val reminderLevel: ReminderLevel = ReminderLevel.LIGHT,
    val reminderDelivery: String = Settings.DELIVERY_OVERLAY,
    val subjectName: String = Settings.DEFAULT_SUBJECT_NAME,
    val unitName: String = Settings.DEFAULT_UNIT_NAME,
    val unitsPerHour: Int = Settings.DEFAULT_UNITS_PER_HOUR,
    val serviceHealth: ServiceHealthStatus = ServiceHealthStatus.NEVER_CONNECTED,
    val lastHeartbeatMs: Long = 0L,
    val accessibilityEnabledInSystem: Boolean = false,
    val accessibilityOk: Boolean = false,
    val notificationsGranted: Boolean = false,
    val notificationDenied: Boolean = false,
    val guideCompleted: Boolean = false,
    val isXiaomiDevice: Boolean = false,
    val onboardingItems: List<OnboardingItem> = emptyList(),
    val manualConfirmed: Set<String> = emptySet(),
    val deviceTodaySeconds: Long? = null,
    val apps: List<ManagedApp> = emptyList(),
    val icons: Map<String, ImageBitmap> = emptyMap(),
    val dataReady: Boolean = false
) {
    /** 还没确认的手动项。 */
    val pendingManualItems: List<OnboardingItem>
        get() = onboardingItems.filter { it.manual && it.key !in manualConfirmed }

    companion object {
        val EMPTY_DAY: DayRecord = DayRecord(
            date = "00000000",
            totalSeconds = 0L,
            perPackageSeconds = emptyMap(),
            hourlySeconds = IntArray(24),
            receipts = emptyList(),
            refunds = 0
        )
    }
}

/**
 * 一次「提醒被处理」的草稿（撕票 / 退货共用）。
 *
 * K4d 的动效链路会从这里取数；本轮只做写单基础版。
 */
data class ReceiptDraft(
    /** 被管控应用 id（Android = 包名；iOS = 不透明 token）。 */
    val appId: String,
    /** 应用显示名。 */
    val appLabel: String,
    /** 本次会话时长（秒）。 */
    val sessionSeconds: Long,
    /** 本次应付数量。 */
    val dueUnits: Int,
    /** 触发源。 */
    val trigger: TriggerType
)

/**
 * 主界面的状态持有类（K4c · 平台无关版）。
 *
 * 正式版这里是 `AndroidViewModel`（依赖 android.content.Context 与 androidx.lifecycle），
 * commonMain 放不下，因此改成**纯 Kotlin + Compose 状态**的持有者：
 * - 状态用 [mutableStateOf] 发布，界面读它即订阅快照；
 * - 作用域自建（[SupervisorJob] + [Dispatchers.Default]），宿主不需要额外的依赖。
 *
 * 依赖全部由宿主注入（Android MainActivity / iOS 宿主）：
 * - 数据：[Settings] / [Ledger] / [RuntimeState]（K3 的 commonMain 实现）；
 * - 平台事实：[AppPorts]（权限 / 引导 / 服务健康 / 用量统计 / 图标）；
 * - 应用目录与时钟：[AppCatalogPort] / [ClockPort]（K5 的平台端口）。
 *
 * 账本由后台服务持续累加，所以界面需要定时刷新：宿主在可见时每 5 秒调一次 [refresh]。
 */
class MainViewModel(
    private val settings: Settings,
    private val ledger: Ledger,
    private val catalog: AppCatalogPort,
    private val ports: AppPorts,
    private val clock: ClockPort
) : CreditActions {

    /** 自建作用域：不需要额外的依赖；宿主调 [dispose] 时随之一起取消。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 状态发布的互斥锁：刷新任务与写设置任务可能并发。 */
    private val publishLock = Mutex()

    private val mutableState = mutableStateOf(UiState())

    /** 界面状态快照。读取它即订阅 Compose 快照，界面会自动重组。 */
    val state: UiState get() = mutableState.value

    private var appsLoaded = false

    /** 应用清单缓存（枚举一次即可，每次刷新都查 PackageManager 太重）。 */
    @Volatile // kotlin.concurrent.Volatile：JVM 上映射到 kotlin.jvm.Volatile，Native 上是原生 volatile
    private var appsCache: List<ManagedApp>? = null
    private var refreshJob: Job? = null

    /** 冷启动基线是否就绪；未就绪时不发布状态（避免第一帧播 count-up）。 */
    private var baselineReady = false

    private val mutableMotionEnabled = mutableStateOf(true)

    /** 动效总开关：读系统「减少动态效果」（Android = ANIMATOR_DURATION_SCALE）。 */
    val motionEnabled: Boolean get() = mutableMotionEnabled.value

    fun updateMotionEnabled(enabled: Boolean) {
        mutableMotionEnabled.value = enabled
    }

    // ---- 第三轮动效「不重播」标记 ----
    // ReceiptApp 的 Tab 切换是 when 硬切：分支切换会销毁该分支的组合，
    // remember / rememberSaveable 都会丢，所以标记必须放在这里。

    /** M3 count-up 起点：今日消费秒数（触发那一刻更新为目标值）。 */
    var lastDisplayedSeconds: Long = 0L

    /** M3 count-up 起点：应付数量。 */
    var lastDisplayedUnits: Int = 0

    /** M3 count-up 起点：全机今日总时长。 */
    var lastDisplayedDeviceSeconds: Long = 0L

    /** M4 到线动效已播过（超额态轮询不重播）。 */
    var quotaHitPlayed: Boolean = false

    /** M7 柱状图已生长过（只在首次进入账单 Tab 播）。 */
    var hourlyChartGrown: Boolean = false

    /** M1 首屏入场已播过（切 Tab 回来 / 退后台再回不播）。 */
    var homeEntered: Boolean = false

    /** M8 今日小票卷上次见过的单据数（size 未变不播）。 */
    var lastTodayReceiptCount: Int = 0

    /** M8 账单全部单据卷上次见过的单据数。 */
    var lastAllReceiptCount: Int = 0

    init {
        updateMotionEnabled(readSystemMotionEnabled())
        scope.launch {
            val snapshot = readSnapshot()
            lastDisplayedSeconds = snapshot.today.totalSeconds
            lastDisplayedUnits = Pricing.dueUnits(snapshot.today.totalSeconds, snapshot.unitsPerHour)
            lastDisplayedDeviceSeconds = snapshot.deviceTodaySeconds ?: 0L
            lastTodayReceiptCount = snapshot.today.receipts.size
            lastAllReceiptCount = snapshot.week.sumOf { it.receipts.size }
            quotaHitPlayed = isOverQuota(snapshot.today.totalSeconds, snapshot.dailyLimitMinutes)
            baselineReady = true
            applySnapshot(snapshot)
            refresh()
        }
    }

    /** 重新读取全部数据源。界面可见时每 5 秒调一次；重 IO 在后台线程做。 */
    fun refresh() {
        refreshJob?.cancel()
        refreshJob = scope.launch {
            updateMotionEnabled(readSystemMotionEnabled())
            val snapshot = readSnapshot()
            if (!baselineReady) return@launch
            applySnapshot(snapshot)
        }
    }

    /** 读一次全部数据源（只在后台线程调用）。 */
    private fun readSnapshot(): Snapshot {
        val today = ledger.today()
        val week = ledger.last7Days()
        val permission = ports.permissions.snapshot()
        // 波次 3 · W18：服务健康状态（心跳可见化）。
        // 心跳时间戳是落盘的，连接标志是进程内的易失布尔；两者合起来才敢下判断。
        val lastHeartbeatMs = ports.serviceHealth.lastHeartbeatMs()
        val serviceHealth = ServiceHealth.evaluate(
            lastHeartbeatMs = lastHeartbeatMs,
            nowMs = clock.nowMs(),
            serviceConnected = ports.serviceHealth.serviceConnected()
        )
        return Snapshot(
            today = today,
            week = week,
            enabled = settings.enabled,
            managedPackages = settings.managedPackages,
            dailyLimitMinutes = settings.dailyLimitMinutes,
            sessionLimitMinutes = settings.sessionLimitMinutes,
            reminderLevel = settings.reminderLevel,
            // 波次 2：归一化，坏值一律当默认（拦截页）。
            reminderDelivery = ReminderDelivery.normalize(settings.reminderDelivery),
            subjectName = settings.subjectName,
            unitName = settings.unitName,
            unitsPerHour = settings.unitsPerHour,
            accessibilityOk = permission.accessibilityReady,
            accessibilityEnabledInSystem = permission.accessibilityEnabledInSystem,
            serviceHealth = serviceHealth,
            lastHeartbeatMs = lastHeartbeatMs,
            notificationsGranted = permission.notificationsGranted,
            notificationDenied = permission.notificationPermanentlyDenied,
            guideCompleted = ports.onboarding.guideCompleted(),
            manualConfirmed = ports.onboarding.confirmedKeys(),
            isXiaomiDevice = ports.serviceHealth.isXiaomiDevice(),
            onboardingItems = ports.onboarding.items(),
            deviceTodaySeconds = ports.usageStats.todayForegroundSeconds(),
            apps = loadAppsIfNeeded()
        )
    }

    /** 把快照发布到界面状态。 */
    private suspend fun applySnapshot(snapshot: Snapshot) {
        publishLock.withLock {
            val current = mutableState.value
            mutableState.value = current.copy(
                today = snapshot.today,
                week = snapshot.week,
                enabled = snapshot.enabled,
                managedPackages = snapshot.managedPackages,
                dailyLimitMinutes = snapshot.dailyLimitMinutes,
                sessionLimitMinutes = snapshot.sessionLimitMinutes,
                reminderLevel = snapshot.reminderLevel,
                reminderDelivery = snapshot.reminderDelivery,
                subjectName = snapshot.subjectName,
                unitName = snapshot.unitName,
                unitsPerHour = snapshot.unitsPerHour,
                accessibilityOk = snapshot.accessibilityOk,
                accessibilityEnabledInSystem = snapshot.accessibilityEnabledInSystem,
                serviceHealth = snapshot.serviceHealth,
                lastHeartbeatMs = snapshot.lastHeartbeatMs,
                notificationsGranted = snapshot.notificationsGranted,
                notificationDenied = snapshot.notificationDenied,
                guideCompleted = snapshot.guideCompleted,
                manualConfirmed = snapshot.manualConfirmed,
                isXiaomiDevice = snapshot.isXiaomiDevice,
                onboardingItems = snapshot.onboardingItems,
                deviceTodaySeconds = snapshot.deviceTodaySeconds,
                apps = snapshot.apps,
                // P3-d：真实快照到了才置位，界面在此之前只画占位
                dataReady = true
            )
        }
    }

    /** 宿主释放时调用：取消自建作用域。 */
    fun dispose() {
        scope.cancel()
    }

    // ---- 应用清单与图标 ----

    /** 可启动应用列表。枚举一次即可，缓存住（每次刷新都查 PackageManager 太重）。 */
    fun ensureAppsLoaded() {
        if (appsLoaded) return
        appsLoaded = true
        scope.launch {
            val list = loadAppsIfNeeded()
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(apps = list)
            }
        }
    }

    /** 枚举可启动应用（后台线程；结果缓存住）。 */
    private fun loadAppsIfNeeded(): List<ManagedApp> {
        appsCache?.let { return it }
        val list = catalog.listSelectableApps()
        appsCache = list
        return list
    }

    /** 已缓存的图标；没有则返回 null（界面画占位圆）。 */
    fun iconOf(id: String): ImageBitmap? = mutableState.value.icons[id]

    /**
     * 按需加载一个应用图标（后台线程解码，完了自动重组）。
     *
     * 图标解码是重 IO，所以不放在列表枚举里，而是哪一行露出来就加载哪一个。
     */
    fun loadIcon(id: String) {
        if (mutableState.value.icons.containsKey(id)) return
        scope.launch {
            val bitmap = ports.icons.iconOf(id) ?: return@launch
            publishLock.withLock {
                val current = mutableState.value
                if (current.icons.containsKey(id)) return@withLock
                mutableState.value = current.copy(
                    icons = current.icons + (id to bitmap)
                )
            }
        }
    }

    /** 平台是否支持「自行枚举可选应用」（Android = true；iOS = false，只能走系统选择器）。 */
    fun supportsEnumeration(): Boolean = catalog.supportsEnumeration

    /** 打开系统应用选择器（iOS 走 FamilyActivityPicker）。 */
    fun openSystemPicker(): Boolean =
        catalog.openSystemPicker { picked ->
            scope.launch {
                val next = LinkedHashSet(settings.managedPackages)
                picked.forEach { next.add(it.id) }
                settings.managedPackages = next
                publishLock.withLock {
                    mutableState.value = mutableState.value.copy(managedPackages = next)
                }
                refresh()
            }
        }

    /** 应用显示名；取不到时用统一兜底称呼。 */
    fun labelOf(id: String): String = catalog.labelOf(id) ?: ManagedApp.FALLBACK_LABEL

    // ---- 写设置 ----

    fun setEnabled(value: Boolean) {
        settings.enabled = value
        // 写完立刻更新界面（不等后台 IO），再触发一次完整刷新
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(enabled = value)
            }
            refresh()
        }
    }

    fun toggleManaged(id: String, managed: Boolean) {
        scope.launch {
            val next = LinkedHashSet(settings.managedPackages)
            if (managed) next.add(id) else next.remove(id)
            settings.managedPackages = next
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(managedPackages = next)
            }
            refresh()
        }
    }

    fun setDailyLimit(minutes: Int) {
        val next = minutes.coerceIn(0, 600)
        settings.dailyLimitMinutes = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(dailyLimitMinutes = next)
            }
            refresh()
        }
    }

    fun setSessionLimit(minutes: Int) {
        val next = minutes.coerceIn(0, 240)
        settings.sessionLimitMinutes = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(sessionLimitMinutes = next)
            }
            refresh()
        }
    }

    fun setReminderLevel(level: ReminderLevel) {
        settings.reminderLevel = level
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(reminderLevel = level)
            }
            refresh()
        }
    }

    /**
     * 写「提醒方式」（波次 2）：拦截页硬拦截（默认）/ 仅通知。
     * 写完立刻更新界面；归一化保证界面与落盘值始终一致。
     */
    fun setReminderDelivery(value: String) {
        val next = ReminderDelivery.normalize(value)
        settings.reminderDelivery = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(reminderDelivery = next)
            }
            refresh()
        }
    }

    fun setSubjectName(name: String) {
        if (name.isBlank()) return
        val next = name.take(MAX_NAME_LENGTH)
        settings.subjectName = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(subjectName = next)
            }
            refresh()
        }
    }

    fun setUnitName(name: String) {
        if (name.isBlank()) return
        val next = name.take(MAX_NAME_LENGTH)
        settings.unitName = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(unitName = next)
            }
            refresh()
        }
    }

    fun setUnitsPerHour(perHour: Int) {
        val next = perHour.coerceIn(1, 999)
        settings.unitsPerHour = next
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(unitsPerHour = next)
            }
            refresh()
        }
    }

    /** 应用一组换算预设（科目名 / 单位名 / 每小时数量一起改）。 */
    fun applyConversion(subject: String, unit: String, perHour: Int) {
        val nextSubject = subject.take(MAX_NAME_LENGTH)
        val nextUnit = unit.take(MAX_NAME_LENGTH)
        val nextPerHour = perHour.coerceIn(1, 999)
        settings.subjectName = nextSubject
        settings.unitName = nextUnit
        settings.unitsPerHour = nextPerHour
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(
                    subjectName = nextSubject,
                    unitName = nextUnit,
                    unitsPerHour = nextPerHour
                )
            }
            refresh()
        }
    }

    // ---- 引导与权限 ----

    /** 关闭引导卡片，记住「引导已完成」。 */
    fun dismissGuide() {
        ports.onboarding.setGuideCompleted(true)
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(guideCompleted = true)
            }
            refresh()
        }
    }

    /** 手动确认项打勾（「我已完成」）。 */
    fun confirmManualItem(key: String) {
        ports.onboarding.confirm(key)
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(
                    manualConfirmed = ports.onboarding.confirmedKeys()
                )
            }
            refresh()
        }
    }

    /** 通知权限请求回调（已授予 / 被拒）。 */
    fun onNotificationPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        ports.permissions.recordNotificationPermissionResult(granted, canAskAgain)
        scope.launch {
            publishLock.withLock {
                mutableState.value = mutableState.value.copy(
                    notificationsGranted = granted,
                    notificationDenied = !granted && !canAskAgain
                )
            }
            refresh()
        }
    }

    /** 全部引导项都完成时的一句话总结（各平台措辞不同）。 */
    fun onboardingCompletedSummary(): String = ports.onboarding.completedSummary()

    /** 跳系统设置页（权限 / 引导项的「去设置」）。 */
    fun openPermissionSettings(target: PermissionTarget): Boolean =
        ports.permissions.openSettings(target)

    // ---- 写单（撕票 / 退货的基础版链路） ----

    /**
     * 赊账（撕票）：写单 + 记宽限。
     *
     * ★ 口径（正式版 CreditActivity.submit()）：**票面与落库永远一致**——
     * `minutes` = 用户选定的赊账时长（不是本次会话时长），
     * `dueUnits` = `Pricing.dueUnits(minutes * 60, unitsPerHour)`。
     *
     * @param reason 移除原因；账本闸门在出口（[CreditFlow.writesLedger]），
     *   不放行就**不写单、不设宽限**。
     * @return true = 写了单；false = 闸门不放行（或备注不足 4 字）。
     */
    fun submitCredit(
        draft: ReceiptDraft,
        note: String,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean {
        val write = CreditWriteRules.writeFor(
            reason = reason,
            kind = ReceiptKind.CREDIT,
            graceMinutes = graceMinutes,
            unitsPerHour = settings.unitsPerHour,
            note = note
        ) ?: return false
        val now = clock.nowMs()
        val receipt = Receipt(
            id = now,
            timestamp = now,
            pkg = draft.appId,
            appLabel = draft.appLabel,
            minutes = write.minutes,
            dueUnits = write.dueUnits,
            note = write.note,
            kind = ReceiptKind.CREDIT,
            trigger = draft.trigger
        )
        ledger.addReceipt(receipt)
        settings.setGrace(draft.appId, now + graceMinutes * 60_000L)
        settings.setLastRemindedAt(draft.appId, now)
        refresh()
        return true
    }

    /**
     * 退货：写单（只让 refunds 加 1）+ 记宽限。
     *
     * ★ 口径（正式版 RefundReceiver.handleRefund()）：`minutes = 0`、`dueUnits = 0`、`note = ""`。
     *
     * @param reason 移除原因；闸门与撕票同一条（[CreditFlow.writesLedger]）。
     * @return true = 写了单；false = 闸门不放行。
     */
    fun submitRefund(
        draft: ReceiptDraft,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean {
        val write = CreditWriteRules.writeFor(
            reason = reason,
            kind = ReceiptKind.REFUND,
            graceMinutes = graceMinutes,
            unitsPerHour = settings.unitsPerHour,
            note = ""
        ) ?: return false
        val now = clock.nowMs()
        val receipt = Receipt(
            id = now,
            timestamp = now,
            pkg = draft.appId,
            appLabel = draft.appLabel,
            minutes = write.minutes,
            dueUnits = write.dueUnits,
            note = write.note,
            kind = ReceiptKind.REFUND,
            trigger = draft.trigger
        )
        ledger.addReceipt(receipt)
        // 退货＝强制断开会话，不设宽限/冷却（规格 §14；正式版 RefundReceiver 只写单+撤通知+回桌面，无 setGrace）
        refresh()
        return true
    }

    // ---- 撕票页导航与副作用出口（K4d） ----

    /** 撕票页的当前草稿；null = 撕票页没开。 */
    private val mutableCreditPage = mutableStateOf<CreditPageDraft?>(null)

    /** 撕票页草稿（公开读；界面据此决定要不要画撕票页）。 */
    val creditPage: CreditPageDraft? get() = mutableCreditPage.value

    /** 撕票页阶段（宿主据此吞掉返回键）。 */
    private val mutableCreditPhase = mutableStateOf(CreditPhase.IDLE)

    /** 撕票页阶段：动效期间为 [CreditPhase.MOTION]。 */
    val creditPhase: CreditPhase get() = mutableCreditPhase.value

    /** 撕票页阶段回报（由撕票页调用）。 */
    fun setCreditPhase(phase: CreditPhase) {
        mutableCreditPhase.value = phase
    }

    /**
     * [CreditActions] 出口：写赊账单 + 宽限（拦截页内撕票 / 撕票页提交都走这里）。
     *
     * 写成功后**撤掉那条待处理提醒通知**（正式版 CreditActivity.submit() 同样显式 cancel）。
     *
     * ★ P1-5：写单成功还要**解除拦截**（撕票 = 放行）。
     *   撕票页那条路（通知按钮 / 「去撕票页写备注」）不经过拦截页事件回调，
     *   放行必须落在这里，否则 iOS 的 Shield 不撤 = 用户被拦在门外。
     */
    override fun writeCredit(
        draft: ReceiptDraft,
        note: String,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean {
        if (!submitCredit(draft, note, graceMinutes, reason)) return false
        cancelReminderNotification()
        releaseInterception(reason)
        return true
    }

    /**
     * [CreditActions] 出口：写退货单 + 宽限（同样撤通知，正式版 RefundReceiver 一致）。
     *
     * ★ P1-5：写单成功 → **解除拦截**（退货 = 强制断开会话）。
     */
    override fun writeRefund(
        draft: ReceiptDraft,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean {
        if (!submitRefund(draft, graceMinutes, reason)) return false
        cancelReminderNotification()
        releaseInterception(reason)
        return true
    }

    /**
     * 解除拦截（撕票 / 退货写单成功后放行；规格 §14）。
     *
     * 没装配协调器时是空操作（本来也没有拦截页可撤）。
     */
    private fun releaseInterception(reason: InterceptionRemovalReason) {
        reminderCoordinator?.releaseInterception(reason)
    }

    /**
     * 撤掉待处理的那条提醒通知。
     *
     * 通知端口由 [ReminderCoordinator] 持有（它才是发通知的人），
     * 这里只做转发：没装配协调器时是空操作（通知本来也不存在）。
     */
    private fun cancelReminderNotification() {
        reminderCoordinator?.cancelReminderNotification()
    }

    /** [CreditActions] 出口：打开撕票页（带草稿与预选宽限），此刻**不写单**。 */
    override fun openCreditPage(draft: ReceiptDraft, graceMinutes: Int) {
        mutableCreditPage.value = CreditPageDraft(draft = draft, graceMinutes = graceMinutes)
        mutableCreditPhase.value = CreditPhase.IDLE
    }

    /** [CreditActions] 出口：关闭撕票页。 */
    override fun closeCreditPage() {
        mutableCreditPage.value = null
        mutableCreditPhase.value = CreditPhase.IDLE
    }

    // ---- 提醒协调器（K4d：拦截 / 通知 → 草稿 → 撕票页） ----

    /** 提醒协调器（宿主装配：拦截页 + 通知端口 + 本 ViewModel 作副作用出口）。 */
    private var reminderCoordinator: ReminderCoordinator? = null

    /**
     * 装配提醒协调器并注册通知按钮回调。
     *
     * 宿主（Android MainActivity / iOS 宿主）调一次即可；
     * 协调器内部的降级逻辑（拦截页不可用 → 发通知）是 commonMain 的，平台无关。
     */
    fun attachReminderCoordinator(coordinator: ReminderCoordinator) {
        reminderCoordinator = coordinator
        coordinator.start()
    }

    /**
     * 弹一次提醒：**按「提醒方式」分流**（P1-6）。
     *
     * - 「小票拦截」（默认）：先试拦截页，宿主不可用则降级发通知；
     * - 「仅通知」：不弹拦截页，只发通知。
     *
     * 提醒方式取自设置（[state] 里的 `reminderDelivery`，写设置时立刻更新）。
     *
     * @return true = 用户**已被提醒到**（拦截页已显示，**或**通知已发出去）；
     *   false = 通知也没发出去（彻底静默）。
     */
    fun presentReminder(
        request: InterceptionRequest,
        graceMinutes: Int = DEFAULT_GRACE_MINUTES
    ): Boolean {
        val delivery = ReminderDelivery.normalize(state.reminderDelivery)
        return reminderCoordinator?.presentReminder(request, graceMinutes, delivery) ?: false
    }

    /** 当前时刻（毫秒）。 */
    fun nowMs(): Long = clock.nowMs()

    /** 读系统「减少动态效果」开关。 */
    private fun readSystemMotionEnabled(): Boolean = ports.systemMotionEnabled()

    companion object {
        /** 科目名 / 单位名的字数上限（B15）。 */
        const val MAX_NAME_LENGTH = 12

        /** 默认宽限分钟数（domain 的三档里的第一档）。 */
        val DEFAULT_GRACE_MINUTES: Int = Policy.GRACE_OPTIONS_MINUTES.first()
    }
}

/**
 * 撕票页的一次草稿（草稿单据 + 预选赊账时长）。
 *
 * K4d：拦截页「去撕票页写备注」与通知「撕票」按钮都会带一份进来。
 */
data class CreditPageDraft(
    val draft: ReceiptDraft,
    val graceMinutes: Int
)

/** 一次数据读取的结果（全部来自后台线程）。 */
private data class Snapshot(
    val today: DayRecord,
    val week: List<DayRecord>,
    val enabled: Boolean,
    val managedPackages: Set<String>,
    val dailyLimitMinutes: Int,
    val sessionLimitMinutes: Int,
    val reminderLevel: ReminderLevel,
    val reminderDelivery: String,
    val subjectName: String,
    val unitName: String,
    val unitsPerHour: Int,
    val accessibilityOk: Boolean,
    val accessibilityEnabledInSystem: Boolean,
    val serviceHealth: ServiceHealthStatus,
    val lastHeartbeatMs: Long,
    val notificationsGranted: Boolean,
    val notificationDenied: Boolean,
    val guideCompleted: Boolean,
    val manualConfirmed: Set<String>,
    val isXiaomiDevice: Boolean,
    val onboardingItems: List<OnboardingItem>,
    val deviceTodaySeconds: Long?,
    val apps: List<ManagedApp>
)
