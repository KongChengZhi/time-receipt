package com.timereceipt.app.ui

import android.app.Application
import android.content.Context
import android.graphics.drawable.Drawable
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import com.timereceipt.app.data.AppCatalog
import com.timereceipt.app.data.AppEntry
import com.timereceipt.app.data.DayRecord
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.data.RuntimeState
import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.service.ServiceState
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.isOverQuota
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** 界面用的整体状态快照。 */
data class UiState(
    val today: DayRecord = EMPTY_DAY,
    val week: List<DayRecord> = emptyList(),
    val enabled: Boolean = false,
    val managedPackages: Set<String> = emptySet(),
    val dailyLimitMinutes: Int = Settings.DEFAULT_DAILY_LIMIT_MINUTES,
    val sessionLimitMinutes: Int = Settings.DEFAULT_SESSION_LIMIT_MINUTES,
    val reminderLevel: ReminderLevel = ReminderLevel.LIGHT,
    /**
     * 提醒方式（波次 2）：[Settings.DELIVERY_OVERLAY] = 拦截页硬拦截（默认）/
     * [Settings.DELIVERY_NOTIFY] = 仅通知。
     */
    val reminderDelivery: String = Settings.DELIVERY_OVERLAY,
    val subjectName: String = Settings.DEFAULT_SUBJECT_NAME,
    val unitName: String = Settings.DEFAULT_UNIT_NAME,
    val unitsPerHour: Int = Settings.DEFAULT_UNITS_PER_HOUR,
    /**
     * 服务健康状态（波次 3 · W18「保活可见化」）。
     *
     * 判定见 [ServiceHealth]：输入是「最后一次心跳时间戳 + 现在 + 服务连接标志」。
     * 失联（被系统冻结 / 被杀）时界面必须显形，不能让用户面对静默失效。
     */
    val serviceHealth: ServiceHealthStatus = ServiceHealthStatus.NEVER_CONNECTED,
    /** 服务最后一次心跳时间戳（毫秒）；0 = 从未写过心跳。 */
    val lastHeartbeatMs: Long = 0L,
    /** 系统设置里是否已经勾选了本应用的无障碍服务（用户开过没有）。 */
    val accessibilityEnabledInSystem: Boolean = false,
    /** 无障碍服务「就绪」= 系统里已勾选 **且** 服务当前确实连着。 */
    val accessibilityOk: Boolean = false,
    val notificationsGranted: Boolean = false,
    /** 通知权限被永久拒绝（系统不再弹窗，只能去系统设置里开）。 */
    val notificationDenied: Boolean = false,
    val guideCompleted: Boolean = false,
    /** 是否小米家族（小米 / 红米 / POCO）：决定引导卡里的手动项内容。 */
    val isXiaomiDevice: Boolean = false,
    /** 需要用户手动确认的项（按厂商不同，小米三项 / 其它品牌一项）。 */
    val manualItems: List<ManualGuideItem> = emptyList(),
    /** 已经手动确认过的项（键 = [ManualGuideItem.key]）。 */
    val manualConfirmed: Set<String> = emptySet(),
    val deviceTodaySeconds: Long? = null,
    val apps: List<AppEntry> = emptyList(),
    /**
     * 首份真实快照是否已到达（P3-d）。
     *
     * 冷启动时重 IO 在后台线程，期间界面手里只有一份默认的空状态。
     * false 时界面只画中性占位，不画「今日 0 分钟 / 应付 0 个」，避免闪一下 0。
     */
    val dataReady: Boolean = false
) {
    /** 还没确认的手动项。 */
    val pendingManualItems: List<ManualGuideItem>
        get() = manualItems.filter { it.key !in manualConfirmed }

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
 * 主界面的 ViewModel（T6）。
 *
 * - 只读 [Settings] / [Ledger] / [AppCatalog]，写操作立刻落盘。
 * - 账本由后台服务持续累加，所以界面需要定时刷新：MainActivity 在 RESUMED 状态下每 5 秒调一次 [refresh]。
 * - 引导完成标记存在本包自己的 SharedPreferences 里（不改动 data/Settings 的键位）。
 *
 * C2：账本 JSON 解析、UsageStats 查询、应用枚举都是重 IO，
 * 全部放到 [Dispatchers.IO] 上做，结果回主线程更新状态；主线程只留状态发布。
 */
class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val settings = Settings(application)
    private val ledger = Ledger(application)
    /** 运行时状态（服务心跳时间戳）；与用户配置 [Settings] 分开存。 */
    private val runtimeState = RuntimeState(application)
    private val catalog = AppCatalog(application)
    private val uiPrefs = application.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)

    /** 自建作用域：不新增依赖；ViewModel 销毁时随 onCleared 一起取消。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private val iconCache = HashMap<String, Drawable?>()
    private val labelCache = HashMap<String, String>()
    private var appsLoaded = false

    /** 应用列表缓存（IO 线程写入，主线程读取）。 */
    @Volatile
    private var appsCache: List<AppEntry>? = null

    /** 刷新代次：只有最新一次刷新的结果才允许发布（防止旧快照覆盖新写入）。 */
    private var refreshGeneration = 0L

    /** 已经发布过的最新代次：比它旧的快照一律丢弃。 */
    private var appliedGeneration = 0L

    private var refreshJob: Job? = null

    /** 冷启动基线是否就绪；未就绪时不发布状态（避免第一帧播 count-up）。 */
    private var baselineReady = false

    /** 厂商：小米家族才有自启动 / 后台弹出界面那两项。 */
    private val isXiaomi = PermissionParse.isXiaomiFamily(Build.MANUFACTURER)

    private val mutableState = mutableStateOf(UiState())

    /** 界面状态快照。读取它即订阅 Compose 快照，界面会自动重组。 */
    val state: UiState get() = mutableState.value

    // ---- 第三轮动效「不重播」标记（工单 §4.1 / 方案 C8）----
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

    private val mutableMotionEnabled = mutableStateOf(true)

    /** 动效总开关：只读系统 ANIMATOR_DURATION_SCALE（Q7），onResume 各读一次。 */
    val motionEnabled: Boolean get() = mutableMotionEnabled.value

    fun updateMotionEnabled(enabled: Boolean) {
        mutableMotionEnabled.value = enabled
    }

    private fun readSystemMotionEnabled(context: Context): Boolean =
        MotionSpec.motionEnabled(
            SystemSettings.Global.getFloat(
                context.contentResolver,
                SystemSettings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        )

    init {
        updateMotionEnabled(readSystemMotionEnabled(application))
        // 手动确认项按厂商决定（小米三项 / 其它品牌一项）
        mutableState.value = mutableState.value.copy(
            isXiaomiDevice = isXiaomi,
            manualItems = PermissionParse.manualGuideItems(isXiaomi)
        )
        // 冷启动基线：已有数据不算「变化」，避免把旧数据当新数据重播动效。
        // 重 IO 放后台线程（C2），基线就绪后再发布状态。
        scope.launch {
            val snapshot = withContext(Dispatchers.IO) { readSnapshot(application) }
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
        val generation = ++refreshGeneration
        refreshJob?.cancel()
        refreshJob = scope.launch {
            val app = getApplication<Application>()
            val snapshot = withContext(Dispatchers.IO) { readSnapshot(app) }
            // 旧代次的结果直接丢弃，避免覆盖更新的写入
            if (generation <= appliedGeneration) return@launch
            if (!baselineReady) return@launch
            appliedGeneration = generation
            applySnapshot(snapshot)
        }
    }

    /** 读一次全部数据源（只在 IO 线程调用）。 */
    private fun readSnapshot(context: Context): Snapshot {
        val today = ledger.today()
        val week = ledger.last7Days()
        val inSystem = PermissionSupport.accessibilityEnabledInSystem(context)
        val granted = PermissionSupport.notificationsGranted(context)
        // 波次 3 · W18：服务健康状态（心跳可见化）。
        // 心跳时间戳是落盘的，连接标志是进程内的易失布尔；两者合起来才敢下判断。
        val lastHeartbeatMs = runtimeState.lastHeartbeatMs
        val serviceHealth = ServiceHealth.evaluate(
            lastHeartbeatMs = lastHeartbeatMs,
            nowMs = System.currentTimeMillis(),
            serviceConnected = ServiceState.accessibilityConnected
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
            accessibilityOk = ServiceState.accessibilityConnected && inSystem,
            accessibilityEnabledInSystem = inSystem,
            serviceHealth = serviceHealth,
            lastHeartbeatMs = lastHeartbeatMs,
            notificationsGranted = granted,
            // 已经授予了就不算「永久拒绝」（标志留着也不影响判断）
            notificationDenied = !granted && uiPrefs.getBoolean(KEY_NOTIFICATION_DENIED, false),
            guideCompleted = uiPrefs.getBoolean(KEY_GUIDE_COMPLETED, false),
            manualConfirmed = readManualConfirmed(),
            deviceTodaySeconds = UsageStatsReader.todayForegroundSeconds(context),
            apps = loadAppsIfNeeded()
        )
    }

    /** 把快照发布到界面状态（主线程）。 */
    private fun applySnapshot(snapshot: Snapshot) {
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
            deviceTodaySeconds = snapshot.deviceTodaySeconds,
            apps = snapshot.apps,
            // P3-d：真实快照到了才置位，界面在此之前只画占位
            dataReady = true
        )
    }

    /** 可启动应用列表。枚举一次即可，缓存住（每次刷新都查 PackageManager 太重）。 */
    fun ensureAppsLoaded() {
        if (appsLoaded) return
        appsLoaded = true
        scope.launch {
            val list = withContext(Dispatchers.IO) { loadAppsIfNeeded() }
            mutableState.value = mutableState.value.copy(apps = list)
        }
    }

    /** 枚举可启动应用（IO 线程）。 */
    private fun loadAppsIfNeeded(): List<AppEntry> {
        appsCache?.let { return it }
        val list = catalog.launchableApps()
        appsCache = list
        return list
    }

    /** 应用图标（带缓存；图标加载保留同步，见 C2 说明）。 */
    fun iconOf(pkg: String): Drawable? {
        if (iconCache.containsKey(pkg)) return iconCache[pkg]
        val drawable = catalog.iconOf(pkg)
        iconCache[pkg] = drawable
        return drawable
    }

    /** 应用名（带缓存）。 */
    fun labelOf(pkg: String): String {
        labelCache[pkg]?.let { return it }
        val label = catalog.labelOf(pkg)
        labelCache[pkg] = label
        return label
    }

    // ---- 写设置 ----

    fun setEnabled(value: Boolean) {
        settings.enabled = value
        // 写完立刻更新界面（不等后台 IO），再触发一次完整刷新
        mutableState.value = mutableState.value.copy(enabled = value)
        refresh()
    }

    fun toggleManaged(pkg: String, managed: Boolean) {
        val next = LinkedHashSet(settings.managedPackages)
        if (managed) next.add(pkg) else next.remove(pkg)
        settings.managedPackages = next
        mutableState.value = mutableState.value.copy(managedPackages = next)
        refresh()
    }

    fun setDailyLimit(minutes: Int) {
        val next = minutes.coerceIn(0, 600)
        settings.dailyLimitMinutes = next
        mutableState.value = mutableState.value.copy(dailyLimitMinutes = next)
        refresh()
    }

    fun setSessionLimit(minutes: Int) {
        val next = minutes.coerceIn(0, 240)
        settings.sessionLimitMinutes = next
        mutableState.value = mutableState.value.copy(sessionLimitMinutes = next)
        refresh()
    }

    fun setReminderLevel(level: ReminderLevel) {
        settings.reminderLevel = level
        mutableState.value = mutableState.value.copy(reminderLevel = level)
        refresh()
    }

    /**
     * 写「提醒方式」（波次 2）：
     * [Settings.DELIVERY_OVERLAY] = 拦截页硬拦截（默认），
     * [Settings.DELIVERY_NOTIFY] = 仅通知。
     *
     * 写完立刻更新界面（不等后台 IO），再触发一次完整刷新；
     * 归一化保证界面与落盘值始终一致。
     */
    fun setReminderDelivery(value: String) {
        val next = ReminderDelivery.normalize(value)
        settings.reminderDelivery = next
        mutableState.value = mutableState.value.copy(reminderDelivery = next)
        refresh()
    }

    fun setSubjectName(name: String) {
        if (name.isBlank()) return
        val next = name.take(MAX_NAME_LENGTH)
        settings.subjectName = next
        mutableState.value = mutableState.value.copy(subjectName = next)
        refresh()
    }

    fun setUnitName(name: String) {
        if (name.isBlank()) return
        val next = name.take(MAX_NAME_LENGTH)
        settings.unitName = next
        mutableState.value = mutableState.value.copy(unitName = next)
        refresh()
    }

    fun setUnitsPerHour(perHour: Int) {
        val next = perHour.coerceIn(1, 999)
        settings.unitsPerHour = next
        mutableState.value = mutableState.value.copy(unitsPerHour = next)
        refresh()
    }

    /** 应用一组换算预设（科目名 / 单位名 / 每小时数量一起改）。 */
    fun applyConversion(subject: String, unit: String, perHour: Int) {
        val nextSubject = subject.take(MAX_NAME_LENGTH)
        val nextUnit = unit.take(MAX_NAME_LENGTH)
        val nextPerHour = perHour.coerceIn(1, 999)
        settings.subjectName = nextSubject
        settings.unitName = nextUnit
        settings.unitsPerHour = nextPerHour
        mutableState.value = mutableState.value.copy(
            subjectName = nextSubject,
            unitName = nextUnit,
            unitsPerHour = nextPerHour
        )
        refresh()
    }

    /** 关闭引导卡片，记住「引导已完成」。 */
    fun dismissGuide() {
        uiPrefs.edit().putBoolean(KEY_GUIDE_COMPLETED, true).apply()
        mutableState.value = mutableState.value.copy(guideCompleted = true)
        refresh()
    }

    /** 通知权限请求回调（已授予）。 */
    fun onNotificationPermissionResult(granted: Boolean) {
        if (granted) {
            uiPrefs.edit().remove(KEY_NOTIFICATION_DENIED).apply()
            mutableState.value = mutableState.value.copy(
                notificationsGranted = true,
                notificationDenied = false
            )
        } else {
            mutableState.value = mutableState.value.copy(notificationsGranted = false)
        }
        refresh()
    }

    /**
     * 通知权限被拒绝时的回调。
     *
     * @param canAskAgain 系统是否还愿意再弹一次授权框（shouldShowRequestPermissionRationale）。
     *   false = 用户选了「不再询问」或连续拒绝两次，属于永久拒绝，只能去系统设置里开。
     */
    fun onNotificationPermissionDenied(canAskAgain: Boolean) {
        val denied = !canAskAgain
        if (denied) {
            uiPrefs.edit().putBoolean(KEY_NOTIFICATION_DENIED, true).apply()
        } else {
            uiPrefs.edit().remove(KEY_NOTIFICATION_DENIED).apply()
        }
        mutableState.value = mutableState.value.copy(
            notificationsGranted = false,
            notificationDenied = denied
        )
        refresh()
    }

    /** 手动确认项打勾（「我已完成」）。 */
    fun confirmManualItem(key: String) {
        uiPrefs.edit().putBoolean(PermissionParse.MANUAL_KEY_PREFIX + key, true).apply()
        mutableState.value = mutableState.value.copy(manualConfirmed = readManualConfirmed())
        refresh()
    }

    /** 读已确认的手动项。 */
    private fun readManualConfirmed(): Set<String> {
        val confirmed = LinkedHashSet<String>()
        PermissionParse.manualGuideItems(isXiaomi).forEach { item ->
            if (uiPrefs.getBoolean(PermissionParse.MANUAL_KEY_PREFIX + item.key, false)) {
                confirmed.add(item.key)
            }
        }
        return confirmed
    }

    override fun onCleared() {
        super.onCleared()
        scope.cancel()
    }

    companion object {
        private const val UI_PREFS_NAME = "time_receipt_ui_prefs"
        private const val KEY_GUIDE_COMPLETED = "guide_completed"
        private const val KEY_NOTIFICATION_DENIED = "notification_denied"

        /** 科目名 / 单位名的字数上限（B15）。 */
        const val MAX_NAME_LENGTH = 12
    }
}

/** 一次数据读取的结果（全部来自 IO 线程）。 */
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
    val deviceTodaySeconds: Long?,
    val apps: List<AppEntry>
)
