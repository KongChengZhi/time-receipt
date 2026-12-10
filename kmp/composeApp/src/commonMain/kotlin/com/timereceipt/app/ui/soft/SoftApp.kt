package com.timereceipt.app.ui.soft

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.data.InterventionEvent
import com.timereceipt.app.data.InterventionLog
import com.timereceipt.app.data.InterceptionState
import com.timereceipt.app.data.InterventionStats
import com.timereceipt.app.data.KeyValueStore
import com.timereceipt.app.data.PlanEntry
import com.timereceipt.app.data.PlanStore
import com.timereceipt.app.data.Settings
import com.timereceipt.app.platform.AppCatalogPort
import com.timereceipt.app.platform.AppPorts
import com.timereceipt.app.platform.ClockPort
import com.timereceipt.app.platform.ManagedApp
import com.timereceipt.app.platform.PermissionTarget
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.concurrent.Volatile

/**
 * 形态 2 · 主界面状态快照（**root 钉死的跨端契约**，字段不得删/改名）。
 *
 * 形态 2 **不统计时长、不记账**：这里没有 today / week / receipts / 额度这些字段。
 */
data class SoftUiState(
    /** 总开关。 */
    val enabled: Boolean = false,
    /** 被管控应用 id 集合。 */
    val managedPackages: Set<String> = emptySet(),
    /** 当前计划文本（手写体渲染）；无计划为空串。 */
    val planText: String = "",
    /** 当前计划起始小时（0..23）。 */
    val planStartHour: Int = 0,
    /** 当前计划结束小时（0..23）。 */
    val planEndHour: Int = 23,
    /** 是否有生效中的计划。 */
    val hasPlan: Boolean = false,
    /** 全部计划（倒序）。 */
    val plans: List<PlanEntry> = emptyList(),
    /** 干预统计（划走率是主指标）。 */
    val stats: InterventionStats = InterventionStats(0, 0, 0, 0f),
    /** 最近若干条干预事件（倒序）。 */
    val recent: List<InterventionEvent> = emptyList(),
    /** 可选应用清单。 */
    val apps: List<ManagedApp> = emptyList(),
    /** 无障碍服务是否就绪。 */
    val accessibilityOk: Boolean = false,
    /** 通知是否已授权。 */
    val notificationsGranted: Boolean = false,
    /** 真实快照是否已到（未到时不先闪一屏 0）。 */
    val dataReady: Boolean = false
)

/**
 * 形态 2 · 主界面状态持有类（**root 钉死的跨端契约**）。
 *
 * 构造参数与公开方法**不得删改**（Android MainActivity 与 iOS 宿主都要按这个签名装配）。
 * 需要加东西就**新增**成员，不要改已有签名。
 *
 * 数据来源：
 * - [settings]：总开关与被管控应用清单（复用形态 1 的字段）；
 * - [store]：与无障碍服务**共用同一个 KeyValueStore**，
 *   这样计划、计数、干预事件在 UI 与后台服务之间是同一份数据；
 * - [catalog] / [ports] / [clock]：平台接缝（应用清单 / 权限 / 时钟）。
 */
class SoftViewModel(
    private val settings: Settings,
    private val store: KeyValueStore,
    private val catalog: AppCatalogPort,
    private val ports: AppPorts,
    private val clock: ClockPort
) {

    /** 计划存储（规格 §5）。 */
    private val planStore = PlanStore(store)

    /** 干预事件表（规格 §6）。 */
    private val interventionLog = InterventionLog(store)

    /** 每 App 的拦截计数（支撑「进入几次 / 连续划走几次」两个判定输入）。 */
    private val interceptionState = InterceptionState(store)

    /**
     * 状态快照的持有者。
     *
     * 用 `mutableStateOf` 而不是普通字段：界面读 [state] 时会订阅这个快照，
     * 数据一变就重组（不需要界面层自己搞事件总线）。
     */
    private val _state = mutableStateOf(SoftUiState())

    /** 宿主是否已释放（释放后不再做无谓的读取）。 */
    private var disposed = false

    /**
     * 应用清单的缓存。
     *
     * 枚举在后台线程完成，结果**不直接写进快照状态**（后台线程写 Compose 快照
     * 状态容易和主线程的写入撞在一起），只放在这里，由主线程的 [refresh] 取用。
     */
    @Volatile
    private var appsCache: List<ManagedApp>? = null

    /** 界面状态快照。 */
    val state: SoftUiState get() = _state.value

    /** 重新读取全部数据源。 */
    fun refresh() {
        if (disposed) return
        val snapshot = ports.permissions.snapshot()
        val current = planStore.current()
        _state.value = _state.value.copy(
            enabled = settings.enabled,
            managedPackages = settings.managedPackages,
            planText = current?.text ?: "",
            // 没有计划时保留上一次的选择，界面正在写的草稿不该被轮询冲掉。
            planStartHour = current?.startHour ?: _state.value.planStartHour,
            planEndHour = current?.endHour ?: _state.value.planEndHour,
            hasPlan = current != null,
            plans = planStore.list(),
            stats = interventionLog.stats(),
            recent = interventionLog.recent(RECENT_LIMIT),
            apps = appsCache ?: _state.value.apps,
            accessibilityOk = snapshot.accessibilityReady || snapshot.accessibilityEnabledInSystem,
            notificationsGranted = snapshot.notificationsGranted,
            dataReady = true
        )
    }

    /** 写总开关。 */
    fun setEnabled(enabled: Boolean) {
        settings.enabled = enabled
        refresh()
    }

    /** 勾选/取消勾选某个被管控应用。 */
    fun toggleManaged(id: String, managed: Boolean) {
        val current = settings.managedPackages
        settings.managedPackages = if (managed) current + id else current - id
        refresh()
    }

    /**
     * 保存一条计划（新的自动取代旧的）。
     *
     * @return true = 保存成功；false = 文案非法（空白 / 超过 40 字）。
     */
    fun savePlan(text: String, startHour: Int, endHour: Int): Boolean {
        if (!SoftUiRules.isPlanTextValid(text)) return false
        if (startHour !in 0..23 || endHour !in 0..23) return false
        return try {
            planStore.add(text, startHour, endHour, clock.nowMs())
            // 用户重新写计划 = 连续划走计数清零（InterceptionState 的既定语义：
            // 新目标是一段新的开始，不该被上一段计划的划走次数牵连）。
            settings.managedPackages.forEach { interceptionState.resetDismissals(it) }
            refresh()
            true
        } catch (e: IllegalArgumentException) {
            // PlanStore 对非法输入抛异常且不写入；这里统一降级为 false。
            false
        }
    }

    /** 停用一条计划。 */
    fun clearPlan(id: String) {
        planStore.deactivate(id)
        refresh()
    }

    /** 打开系统应用选择器（iOS 走 FamilyActivityPicker；Android 是空操作）。 */
    fun openSystemPicker() {
        val opened = catalog.openSystemPicker { picked ->
            if (picked.isNotEmpty()) {
                // 系统选择器返回的条目 = 用户明确要管控的应用，直接并入清单。
                settings.managedPackages = settings.managedPackages + picked.map { it.id }
            }
            // 回调可能来自平台线程（iOS 桥接）：用可变快照回写，避免与主线程的写撞车。
            Snapshot.withMutableSnapshot { refresh() }
        }
        if (!opened) {
            // 平台不支持系统选择器（Android）：界面退回自绘清单，这里只刷新一次状态。
            refresh()
        }
    }

    /** 应用显示名（拿不到时统一叫「被管控 App」）。 */
    fun labelOf(id: String): String =
        catalog.labelOf(id)?.takeIf { it.isNotBlank() } ?: ManagedApp.FALLBACK_LABEL

    /** 通知权限请求回调。 */
    fun onNotificationPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        ports.permissions.recordNotificationPermissionResult(granted, canAskAgain)
        refresh()
    }

    /** 跳系统设置页（权限 / 引导项的「去设置」）。 */
    fun openPermissionSettings(target: PermissionTarget): Boolean {
        val opened = ports.permissions.openSettings(target)
        refresh()
        return opened
    }

    /** 宿主释放时调用。 */
    fun dispose() {
        disposed = true
    }

    // ── 以下为新增成员（不改已有签名）──────────────────────────────

    /** 平台是否支持自绘应用清单（iOS = false，只能走系统选择器）。 */
    val supportsEnumeration: Boolean get() = catalog.supportsEnumeration

    /** 当前小时（0..23，本地时区）。 */
    fun currentHour(): Int = SoftUiRules.currentHour(clock.nowMs(), clock.utcOffsetMinutes())

    /** 当前时刻（Unix 毫秒）。 */
    fun nowMs(): Long = clock.nowMs()

    /** 本地时区偏移（分钟；东八区 = 480），事件时刻 / 日期文本要用。 */
    fun utcOffsetMinutes(): Int = clock.utcOffsetMinutes()

    /** 系统动效是否开启（关闭时不做过渡动画）。 */
    val motionEnabled: Boolean get() = ports.systemMotionEnabled()

    /**
     * 枚举可选应用清单。
     *
     * 枚举很慢（Android 走 PackageManager），所以单独拆出来给后台线程调用，
     * 不放进 [refresh] 的轮询里。
     */
    fun loadApps() {
        if (disposed) return
        val list = if (catalog.supportsEnumeration) catalog.listSelectableApps() else emptyList()
        appsCache = list
    }

    /** 通知权限是否已被永久拒绝（系统不会再弹框，只能去设置页）。 */
    fun notificationPermanentlyDenied(): Boolean =
        ports.permissions.snapshot().notificationPermanentlyDenied

    companion object {
        /** 「今天」页最多显示多少条干预事件。 */
        const val RECENT_LIMIT = 20
    }
}

/**
 * 形态 2 · 主界面（**root 钉死的跨端契约**）。
 *
 * Android MainActivity 与 iOS 宿主都调用这一个入口；
 * 页面结构（几个 Tab、怎么排版）由 W-B 决定，但**签名不许改**。
 */
@Composable
fun SoftApp(
    vm: SoftViewModel,
    onRequestNotification: () -> Unit
) {
    val palette = rememberReceiptPalette()
    var tabIndex by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    // 首帧先读一次真实快照（避免闪一屏 0）；应用清单枚举较慢，放后台线程。
    LaunchedEffect(Unit) {
        vm.refresh()
        withContext(Dispatchers.Default) { vm.loadApps() }
        // 后台枚举完了，把清单并进状态（写快照状态必须在主线程）。
        vm.refresh()
    }

    // 后台服务会持续写干预事件，界面定时刷新（与形态 1 一致，5 秒一次）。
    LaunchedEffect(Unit) {
        while (true) {
            delay(SOFT_REFRESH_INTERVAL_MS)
            vm.refresh()
        }
    }

    Scaffold(
        containerColor = palette.desk,
        bottomBar = {
            NavigationBar(containerColor = palette.paper) {
                SOFT_TABS.forEachIndexed { index, tab ->
                    val selected = index == tabIndex
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            // 点当前 Tab（index 未变）不播、不触感
                            if (index != tabIndex) {
                                if (vm.motionEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                tabIndex = index
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = palette.ink,
                            selectedTextColor = palette.ink,
                            indicatorColor = palette.ink.copy(alpha = 0.08f),
                            unselectedIconColor = palette.inkMuted,
                            unselectedTextColor = palette.inkMuted
                        ),
                        icon = {
                            SoftTabGlyph(
                                tab = tab,
                                color = if (selected) palette.ink else palette.inkMuted
                            )
                        },
                        label = {
                            Text(
                                text = tab.title,
                                fontSize = 12.sp,
                                color = if (selected) palette.ink else palette.inkMuted
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // 切换页：淡入淡出 + 纵向 8dp（与形态 1 的页签切换同一套参数）。
            Crossfade(
                targetState = tabIndex,
                animationSpec = tween(MotionSpec.BASE_MS, easing = FastOutLinearInEasing),
                label = "softTabSwitch"
            ) { index ->
                val dy = remember { Animatable(MotionSpec.TAB_DY_DP.toFloat()) }
                LaunchedEffect(Unit) { dy.animateTo(0f, tween(MotionSpec.BASE_MS, easing = FastOutLinearInEasing)) }
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { translationY = dy.value.dp.toPx() }
                ) {
                    when (SOFT_TABS[index]) {
                        SoftTab.PLAN -> SoftPlanTab(vm = vm)
                        SoftTab.TODAY -> SoftTodayTab(vm = vm)
                        SoftTab.SETTINGS -> SoftSettingsTab(vm = vm, onRequestNotification = onRequestNotification)
                    }
                }
            }
        }
    }
}

/** 界面刷新间隔（毫秒）：与形态 1 一致，5 秒一次。 */
const val SOFT_REFRESH_INTERVAL_MS = 5_000L
