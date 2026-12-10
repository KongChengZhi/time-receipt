package com.timereceipt.app.service

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.util.Log
import android.view.KeyEvent
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.timereceipt.app.CreditActivity
import com.timereceipt.app.data.AppCatalog
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.data.RuntimeState
import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.SessionTracker
import com.timereceipt.app.domain.TrackerState
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.notify.NotificationFactory
import com.timereceipt.app.notify.ReminderControl
import com.timereceipt.app.overlay.AccessibilityOverlayHost
import com.timereceipt.app.overlay.OverlayEvents
import com.timereceipt.app.overlay.OverlayInlineTear
import com.timereceipt.app.overlay.OverlayHost
import com.timereceipt.app.overlay.OverlayRequest
import com.timereceipt.app.overlay.OverlayRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExecutorCoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 无障碍前台检测 + 消费累加 + 两级提醒（规格 §2、§3、§9，T4 核心）。
 *
 * 隐私契约：只读 [AccessibilityEvent.getPackageName]，不读任何窗口内容
 * （canRetrieveWindowContent=false 已由 T1 配好）。
 *
 * ★ 线程模型（2026-12-06 改，审计 B3）
 *
 * 以前 tick 与事件处理都跑在主线程，界面一卡（JSON 解析、应用枚举）就会拖慢计时，
 * 极端情况下主线程阻塞超过 15 秒还会被「间隔过大就丢弃」的规则吞掉真实消费。
 * 现在所有业务逻辑都跑在**单一后台线程**（单线程 Executor + 其协程调度器）：
 * - onAccessibilityEvent 只做取包名，然后投递到后台线程；
 * - 5 秒 tick 循环、结算、提醒、归档都在同一条线程上，天然串行；
 * - ReminderControl 的回调也投递到同一条线程，不与 tick 抢状态。
 *
 * 跨线程可见性由 [stateLock] 保护（只有服务销毁时才会从主线程碰状态）。
 *
 * 红线：绝不 startActivity 盖住用户的应用、绝不 fullScreenIntent、绝不锁屏、
 * 绝不启动前台服务。提醒只能是通知；强提醒的 30 秒重发由本服务协程完成。
 *
 * ★ 回桌面通道（2026-12-06，审计 A4.4 / E 段）
 *
 * 通知栏「退货」按钮原本由 [RefundReceiver] 自己后台 startActivity(HOME)，
 * 会被 MIUI / HyperOS 的「后台弹出界面」（MIUIOP 10021）静默拦截。
 * 现在改由本服务通过 [HomeAction] 通道执行 performGlobalAction(GLOBAL_ACTION_HOME)：
 * 零新增权限、不受后台启动限制（BAL）、也不受 MIUI 10021 拦截。
 */
class ReceiptAccessibilityService : AccessibilityService() {

    private lateinit var settings: Settings
    private lateinit var ledger: Ledger
    private lateinit var catalog: AppCatalog

    /**
     * 运行时状态（服务心跳时间戳）。
     *
     * 波次 3 · W18「保活可见化」：服务每次 tick 写一次心跳，
     * 界面据此判断「服务还活着没有」——进程被系统冻结时心跳会停住，
     * 首页就能显示「已冻结（最后心跳 X 分钟前）」而不是无声失联。
     */
    private lateinit var runtimeState: RuntimeState
    private lateinit var notificationManager: NotificationManager
    private lateinit var powerManager: PowerManager
    private lateinit var keyguardManager: KeyguardManager

    /**
     * 主线程 Handler：只用来执行 [performGlobalAction]（见 [performGlobalActionHome]）。
     *
     * 服务内部的业务逻辑跑在单后台线程上，但**全局动作要在主线程发起**：
     * AccessibilityService 的窗口/全局动作回调都发生在主线程，
     * 后台线程直接调用 performGlobalAction 存在竞态风险。
     */
    private val mainHandler = Handler(Looper.getMainLooper())

    // ★ 以下三个字段在主线程写（onServiceConnected / shutdown）、在 worker 线程读
    //   （evaluateAndRemind → startRealert 的 scope?.launch），必须 @Volatile，
    //   否则是 JMM 数据竞争（复核 P2-c）。
    @Volatile
    private var scope: CoroutineScope? = null

    @Volatile
    private var worker: ExecutorService? = null

    @Volatile
    private var workerDispatcher: ExecutorCoroutineDispatcher? = null

    /** 本实例的身份令牌与 generation（审计 B6：旧实例不得清掉新实例的状态）。 */
    private val instanceToken = Any()
    private var instanceGeneration: Long = 0L

    /** 受保护的可变状态：tracker 与 realertJob 只在 [stateLock] 里改。 */
    private val stateLock = Any()
    private var tracker = TrackerState()
    private var realertJob: Job? = null

    // ------------------------------------------------------------------
    // 波次 3 · W21（2026-12-09 真机 P0）：系统 UI 不算「离开」+ 延迟确认 + 补弹
    // ------------------------------------------------------------------

    /**
     * 「真的离开了被管控 App」的**待确认**定时器。
     *
     * 收到「既不是被管控 App、也不在系统 UI 清单」的包名时**不立即**当成离开，
     * 而是等 [SystemUiWindows.LEAVE_CONFIRM_DELAY_MS] 再确认（兜底没进清单的
     * 未知系统窗口）。延迟窗口内收到被管控 App 的窗口事件 → 这次离开作废。
     *
     * 协程跑在服务已有的 worker 单线程上（与事件处理同串行），
     * 服务断开时 scope.cancel() 一并收掉 —— 不会留下悬挂的定时器。
     */
    private var pendingLeaveJob: Job? = null

    /** 待确认的「离开」目标包名（延迟窗口内可能被新的窗口事件覆盖）。 */
    private var pendingLeavePkg: String? = null

    /** 延迟窗口内是否收到过被管控 App 的窗口事件（收到 = 这次「离开」作废）。 */
    private var managedEventDuringPending: Boolean = false

    /**
     * 上一次浮窗的处理结果（波次 3 · W21 ③：没下文的浮窗要补弹）。
     *
     * @property pkg 上一次浮窗对应的被管控包名
     * @property handled 用户是否已经做出决定（撕票 / 退货）
     * @property reoffered 本次「浮窗 episode」是否已经补弹过（防重复打扰）
     */
    private data class OverlayOutcome(
        val pkg: String,
        val handled: Boolean = false,
        val reoffered: Boolean = false
    )

    /** 上一次浮窗的处理结果；null = 从来没弹过浮窗（通知模式下一直是 null）。 */
    @Volatile
    private var lastOverlayOutcome: OverlayOutcome? = null

    /**
     * 当前自然日（yyyyMMdd），用于跨日撤掉昨天的陈旧通知。
     *
     * 主线程（onServiceConnected）写、worker 线程（checkDayRollover）读改 → @Volatile。
     */
    @Volatile
    private var currentDayDate: String? = null

    /**
     * 悬浮窗宿主（波次 2 硬拦截）。
     *
     * 实现是 [AccessibilityOverlayHost]（TYPE_ACCESSIBILITY_OVERLAY，零新增权限）；
     * 这里只用接口类型，服务不依赖具体实现。
     * 为 null 表示宿主不可用（此时提醒降级为通知）。
     */
    @Volatile
    private var overlayHost: OverlayHost? = null

    /**
     * 本服务实例是否仍在运行（主线程写、worker 线程读）。
     *
     * ★ 波次 2 复核 P1-1：worker 线程弹窗前必须复核「服务是否还活着」——
     * 否则主线程已经 onDestroy 撤了窗，worker 还拿着旧引用弹出一个残窗。
     */
    @Volatile
    private var serviceAlive: Boolean = false

    /**
     * 当前悬浮窗对应的请求：返回键 = 退货时要用它写单。
     * 主线程（onKeyEvent）读、后台线程写 → @Volatile。
     */
    @Volatile
    private var currentOverlayRequest: OverlayRequest? = null

    /**
     * 本次悬浮窗是否已经产生过用户动作（撕票 / 退货）。
     *
     * 返回键与票面按钮可能同时触发（用户手快），必须保证**只写一张单**。
     * 弹出新窗口时复位。
     */
    private val overlayActionTaken = AtomicBoolean(false)

    /**
     * 屏幕接收器**是否已注册**（波次 3 · W14，③）。
     *
     * 真机日志曾出现：
     * `W TimeReceipt: java.lang.IllegalArgumentException: Receiver not registered:
     * ...$screenReceiver$1` —— onUnbind 与 onDestroy 都会走 [shutdown]，
     * 两次 unregister 同一个接收器，第二次必然抛「未注册」。
     * 用标志位把重复注销挡掉，**同时不吞掉真正的注销失败**（见 [unregisterScreenReceiver]）。
     */
    @Volatile
    private var screenReceiverRegistered = false

    /**
     * 断开清理是否已经执行过（波次 3 · W14，③）。
     *
     * onUnbind 与 onDestroy 都会调 [shutdown]；只让第一次真正干活，
     * 免得重复注销、重复撤窗。
     */
    @Volatile
    private var shutdownDone = false

    /** 屏幕状态广播（运行时注册，不动 Manifest）。 */
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                Intent.ACTION_SCREEN_OFF -> postToWorker { onScreenOff() }
                Intent.ACTION_SCREEN_ON -> postToWorker { onScreenOn() }
                else -> Unit
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        val app = applicationContext
        settings = Settings(app)
        ledger = Ledger(app)
        catalog = AppCatalog(app)
        runtimeState = RuntimeState(app)
        // 服务刚连上：先记一次心跳，界面上「服务状态」立刻从「从未连接」变成「正常」
        runtimeState.recordHeartbeat(System.currentTimeMillis())
        // 恢复后撤掉「已停止统计」的常驻通知（否则会一直挂着）
        runCatching { notificationManager.cancel(NotificationFactory.NOTIF_ID_SERVICE_STOPPED) }
            .onFailure { Log.w(TAG, "cancel service-stopped notice failed", it) }
        notificationManager = getSystemService(NotificationManager::class.java)
        powerManager = getSystemService(PowerManager::class.java)
        keyguardManager = getSystemService(KeyguardManager::class.java)

        // 服务已连接：worker 线程可以开始弹窗（复核 P1-1）
        serviceAlive = true

        // 波次 2：硬拦截悬浮窗宿主（无障碍服务 → TYPE_ACCESSIBILITY_OVERLAY，零新增权限）
        val windowManager = runCatching { getSystemService(WindowManager::class.java) }.getOrNull()
        if (windowManager != null) {
            overlayHost = AccessibilityOverlayHost(app, windowManager)
        } else {
            Log.w(TAG, "WindowManager unavailable; overlay delivery disabled")
        }

        // B6：登记实例归属，之后只有本实例能清自己的状态
        instanceGeneration = ServiceState.onInstanceConnected(instanceToken)

        // 回桌面通道（审计 A4.4 / E 段）：登记 performGlobalAction(GLOBAL_ACTION_HOME) 回调。
        // 通知栏的「退货」按钮由 RefundReceiver 触发，它不再自己后台 startActivity(HOME)
        // （会被 MIUI「后台弹出界面」MIUIOP 10021 静默拦截），改走这里。
        // 令牌用本实例的 instanceToken：旧实例断开时不会误注销新实例的回调。
        HomeAction.register(instanceToken) { performGlobalActionHome() }

        // 单线程后台执行器：tick、事件、提醒、归档全部在这条线程上串行
        val exec = Executors.newSingleThreadExecutor { r ->
            Thread(r, WORKER_THREAD_NAME).apply { isDaemon = true }
        }
        val dispatcher = exec.asCoroutineDispatcher()
        worker = exec
        workerDispatcher = dispatcher
        scope = CoroutineScope(SupervisorJob() + dispatcher)

        currentDayDate = todayDate()
        // 归档是 IO，放后台线程
        postToWorker {
            runCatching { ledger.archiveIfNeeded() }
                .onFailure { Log.e(TAG, "archiveIfNeeded on connect failed", it) }
        }

        // 冷启动：当日累计由 Ledger 持久化恢复（evaluate 时读 today()），会话从 0 开始
        synchronized(stateLock) { tracker = TrackerState() }

        registerScreenReceiver()

        ReminderControl.register { notifId ->
            if (notifId == NotificationFactory.NOTIF_ID) {
                postToWorker { cancelRealert("user handled") }
            }
        }

        scope?.launch {
            while (isActive) {
                delay(TICK_INTERVAL_MS)
                // 单次 tick 失败不杀死循环；异常完整暴露到 logcat
                runCatching { runTick() }.onFailure { Log.e(TAG, "tick failed", it) }
            }
        }
        Log.i(TAG, "service connected; tick=${TICK_INTERVAL_MS}ms gen=$instanceGeneration")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null || event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        if (!::settings.isInitialized) return
        val pkg = event.packageName?.toString() ?: return
        if (isIgnoredPackage(pkg)) return
        // 主线程只做取包名，状态处理全部丢到后台线程（与 tick 串行）
        postToWorker { handleWindowChanged(pkg) }
    }

    override fun onInterrupt() {
        // 系统要求的回调；本服务无反馈通道，无需处理
    }

    /**
     * 系统按键拦截（波次 2，工单 §六）：悬浮窗显示时，**返回键 = 退货**。
     *
     * 依赖 res/xml/accessibility_service_config.xml 里的 flagRequestFilterKeyEvents
     * （root 已加）。**只在悬浮窗显示时消费**；没显示时返回 false 放行，
     * 返回键继续落到被管控 App（现状行为不变）。
     *
     * HOME 键始终可用：撤掉悬浮窗，HOME 语义交给系统（返回 false）。
     */
    override fun onKeyEvent(event: KeyEvent?): Boolean {
        val e = event ?: return false
        val keyCode = e.keyCode
        if (keyCode != KeyEvent.KEYCODE_BACK && keyCode != KeyEvent.KEYCODE_HOME) return false
        val host = overlayHost ?: return false
        if (!host.isShowing) return false
        if (keyCode == KeyEvent.KEYCODE_HOME) {
            removeOverlayFor(OverlayRules.OverlayTrigger.HOME)
            return false
        }
        val request = currentOverlayRequest ?: return false
        return when (OverlayRules.backKeyAction(host.isShowing)) {
            OverlayRules.BackKeyAction.REFUND -> {
                // 消费事件（不让它落到被管控 App），退货动作在后台线程做
                postToWorker { writeRefundAndGoHome(request) }
                true
            }
            OverlayRules.BackKeyAction.PASS_THROUGH -> false
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        shutdown("onUnbind")
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        shutdown("onDestroy")
        super.onDestroy()
    }

    /**
     * 断开清理。
     *
     * 只有**仍是当前实例**的时候才清全局连接状态与 ReminderControl 监听：
     * 用户在设置里快速「关 → 开」时，旧实例的 onDestroy 可能晚于新实例的
     * onServiceConnected 执行，无条件清理会把新连接抹掉（审计 B6 / A1.2）。
     */
    private fun shutdown(reason: String) {
        // ★ 波次 3 · W14（③）：onUnbind 与 onDestroy 都会进来，只让第一次真正干活
        if (shutdownDone) {
            Log.i(TAG, "service already shut down; ignore ($reason)")
            return
        }
        shutdownDone = true
        val owned = ServiceState.onInstanceDisconnected(instanceToken, instanceGeneration)
        if (owned) {
            ReminderControl.register(null)
        }
        // 回桌面通道注销：令牌不匹配（新实例已接管）时 HomeAction 内部会自行忽略，
        // 避免旧实例把新实例的 performGlobalAction 回调抹掉。
        HomeAction.unregister(instanceToken)
        // 波次 2：服务断开必须撤掉悬浮窗（防残留）
        // ★ 复核 P1-1：顺序固定 —— 先标记服务已死（worker 线程弹窗前会复核），
        // 再撤窗，最后把宿主置 null；避免 worker 读到「非 null 但已撤」的中间态。
        serviceAlive = false
        val host = overlayHost
        host?.remove(OverlayRules.removalReason(OverlayRules.OverlayTrigger.SERVICE_DISCONNECTED))
        overlayHost = null
        cancelRealert(reason)
        scope?.cancel()
        scope = null
        unregisterScreenReceiver()
        runCatching { workerDispatcher?.close() }
            .onFailure { Log.w(TAG, "worker dispatcher close failed", it) }
        workerDispatcher = null
        worker = null
        Log.i(TAG, "service disconnected ($reason) ownsState=$owned")
        // 波次 3 · W18：断连时尽力发一条常驻通知告诉用户「已停止统计」。
        // 进程被冻结时走不到这里（物理限制），所以首页心跳状态才是主路径。
        runCatching { postServiceStoppedNotification(reason) }
            .onFailure { Log.w(TAG, "service-stopped notice failed ($reason)", it) }
    }

    /**
     * 断连通知：服务断开时告诉用户「已经停止统计，请重新开启无障碍服务」。
     *
     * 常驻通知（ongoing）：不点掉就一直挂在通知栏，直到服务恢复时被取消。
     */
    private fun postServiceStoppedNotification(reason: String) {
        if (!notificationManager.areNotificationsEnabled()) {
            Log.w(TAG, "notifications disabled; service-stopped notice skipped ($reason)")
            return
        }
        val notification = NotificationFactory.buildServiceStopped(context = this)
        notificationManager.notify(NotificationFactory.NOTIF_ID_SERVICE_STOPPED, notification)
        Log.i(TAG, "service-stopped notice posted ($reason)")
    }

    /**
     * 执行「回桌面」全局动作（[HomeAction] 通道的落地实现）。
     *
     * 线程：**必须切到主线程**。本服务的业务逻辑跑在单后台线程上，
     * 而 AccessibilityService 的全局动作属于窗口系统调用，发起方线程不固定时
     * 存在竞态；这里统一用 [mainHandler] 切主线程执行。
     *
     * 调用方（[RefundReceiver]）通常已经在主线程（BroadcastReceiver.onReceive），
     * 此时直接执行，避免多余的一次投递与等待。
     *
     * @return true = 系统接受并执行了本次全局动作；false = 被拒绝或抛异常
     */
    private fun performGlobalActionHome(): Boolean {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            return runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
                .getOrElse {
                    Log.e(TAG, "performGlobalAction(HOME) failed", it)
                    false
                }
        }
        // 后台线程调用：投递到主线程执行，并同步等结果（超时按失败处理）。
        val done = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        mainHandler.post {
            ok.set(
                runCatching { performGlobalAction(GLOBAL_ACTION_HOME) }
                    .getOrElse {
                        Log.e(TAG, "performGlobalAction(HOME) failed", it)
                        false
                    }
            )
            done.countDown()
        }
        val finished = runCatching { done.await(GLOBAL_ACTION_TIMEOUT_MS, TimeUnit.MILLISECONDS) }
            .getOrDefault(false)
        if (!finished) Log.w(TAG, "performGlobalAction(HOME) timed out")
        return finished && ok.get()
    }

    /** 把任务投递到后台线程；服务已销毁时直接忽略。 */
    private fun postToWorker(block: () -> Unit) {
        val exec = worker ?: return
        runCatching { exec.execute(block) }
            .onFailure { Log.w(TAG, "worker rejected task", it) }
    }

    /**
     * 系统 UI 与自身包名不参与前台判定（拉通知栏、截图、多任务、权限弹窗、撕票页都不算「离开」）。
     *
     * ★ 波次 3 · W21（2026-12-09 真机 P0 ①）：判定清单搬到纯函数
     * [SystemUiWindows]（零 Android 依赖、可单测），本方法只做转发；
     * 自身包名由运行时给出（[packageName]）。
     */
    private fun isIgnoredPackage(pkg: String): Boolean =
        SystemUiWindows.isSystemUiPackage(pkg, packageName)

    /**
     * 前台包名变化：**分派**（波次 3 · W21，2026-12-09 真机 P0 ①）。
     *
     * 三条分支：
     * 1. **系统 UI / 自身窗口** → 完全忽略：不撤窗、不改会话状态、不结算、不计时。
     *    （截图、多任务、通知栏、权限弹窗、输入法…… 都不算「离开被管控 App」）
     * 2. **被管控 App** → 立即处理，并作废待确认的「离开」。
     * 3. **其它包名** → 不立即当成离开：延迟 [SystemUiWindows.LEAVE_CONFIRM_DELAY_MS]
     *    再确认（兜底没进清单的未知系统窗口）。
     */
    private fun handleWindowChanged(pkg: String) {
        val isSystemUi = isIgnoredPackage(pkg)
        val isManagedPkg = settings.managedPackages.contains(pkg)
        when (
            SystemUiWindows.resolveWindowEvent(
                isSystemUi = isSystemUi,
                isManagedPkg = isManagedPkg
            )
        ) {
            SystemUiWindows.WindowDecision.IGNORE -> {
                // 系统 UI：浮窗与会话都不受影响
                Log.d(TAG, "window ignored (system ui): $pkg")
                return
            }

            SystemUiWindows.WindowDecision.PROCESS_MANAGED -> {
                // 用户回到了被管控 App → 待确认的「离开」作废
                managedEventDuringPending = true
                processForegroundChange(pkg)
            }

            SystemUiWindows.WindowDecision.DEFER_LEAVE -> {
                schedulePendingLeave(pkg)
            }
        }
    }

    /**
     * 真正的前台切换：先结算再切状态（审计 B1）。
     *
     * 旧实现直接切状态，把距上次 tick 的 0–5 秒真实消费丢掉了（每次离开平均丢 ~2.5 秒）。
     * 现在先 [ServiceRules.settle] 结算上一段，入账后再切到新包名。
     *
     * ★ 波次 3 · W21：这里也是「浮窗没下文 → 补弹」的触发点。
     */
    private fun processForegroundChange(pkg: String) {
        val previous = synchronized(stateLock) { tracker }
        // 只在包名变化时处理（规格 §9 事件驱动）
        if (pkg == previous.currentPkg) {
            // 同一个包名：会话状态不变（多半是系统 UI 往返后回到原 App）。
            // 但上一次浮窗若「没下文」（被撤掉、用户什么也没做）→ 补弹一次。
            if (settings.managedPackages.contains(pkg)) {
                maybeReofferOverlay(pkg, previous, System.currentTimeMillis())
            }
            return
        }
        val now = System.currentTimeMillis()

        var base = previous
        if (previous.isManaged) {
            // 与 tick / 息屏共用同一条长间隔丢弃规则（复核 P2-b）
            val (settled, increment) = ServiceRules.settle(previous, now)
            base = settled
            synchronized(stateLock) { tracker = settled }
            billLeave(previous, increment, "leave")
        }

        val next = SessionTracker.onForeground(base, pkg, now, settings.managedPackages)
        synchronized(stateLock) { tracker = next }
        if (!next.isManaged) {
            // 波次 2：离开被管控 App → 撤掉悬浮窗（不写单、不放行）
            removeOverlayFor(OverlayRules.OverlayTrigger.LEFT_MANAGED_APP)
        }
        if (next.isManaged) {
            val isNewSession = SessionTracker.isNewSession(previous, next)
            evaluateAndRemind(pkg, next, now, isNewSession)
            if (!isNewSession) {
                // 会话延续（3 分钟内回**同一个** App）：上一次浮窗若没下文 → 补弹
                maybeReofferOverlay(pkg, next, now)
            }
        } else if (previous.isManaged) {
            // 已离开被管控 App：立刻停止强提醒重发（通知本身保留）
            cancelRealert("left managed app")
        }
    }

    /**
     * 「延迟确认离开」：收到既不是被管控 App、也不在系统 UI 清单的包名时，
     * **不立即**当成离开，等 [SystemUiWindows.LEAVE_CONFIRM_DELAY_MS] 再确认。
     *
     * 兜底的是**没进清单的未知系统窗口**（清单永远追不上 ROM 的花活）。
     * 延迟窗口内若收到被管控 App 的窗口事件 → 这次「离开」作废。
     *
     * 协程跑在服务已有的 worker 单线程上（与事件处理同串行），
     * 服务断开时 scope.cancel() 一并收掉 —— 不会留下悬挂的定时器。
     */
    private fun schedulePendingLeave(pkg: String) {
        val current = synchronized(stateLock) { tracker }
        if (current.currentPkg == pkg && pendingLeaveJob == null) {
            // 已经在那个 App 里（之前确认过），没有新东西
            return
        }
        if (pendingLeaveJob != null && !managedEventDuringPending) {
            // 同一个待确认窗口：只更新目标，不重启定时器
            // （否则频繁的窗口事件会把确认无限往后推）
            pendingLeavePkg = pkg
            return
        }
        // 旧的待确认窗口作废（期间已经收到过被管控 App 的事件），开一个新的
        pendingLeaveJob?.cancel()
        pendingLeaveJob = null
        managedEventDuringPending = false
        pendingLeavePkg = pkg
        val job = scope?.launch {
            delay(SystemUiWindows.LEAVE_CONFIRM_DELAY_MS)
            pendingLeaveJob = null
            val target = pendingLeavePkg
            pendingLeavePkg = null
            val managedSeen = managedEventDuringPending
            managedEventDuringPending = false
            if (target == null) return@launch
            if (!SystemUiWindows.confirmDeferredLeave(managedEventDuringDelay = managedSeen)) {
                Log.i(TAG, "leave cancelled: managed window during delay pkg=$target")
                return@launch
            }
            Log.i(
                TAG,
                "leave confirmed after ${SystemUiWindows.LEAVE_CONFIRM_DELAY_MS}ms pkg=$target"
            )
            processForegroundChange(target)
        }
        pendingLeaveJob = job
    }

    /**
     * 「浮窗没下文」的补弹（波次 3 · W21 ③）。
     *
     * 规格 §2 的 3 分钟规则原本是配合**通知**的（通知留在通知栏里能看见）；
     * 浮窗是一次性的 —— 被撤掉就没痕迹，用户等于没被提醒过。
     * 所以：**上一次浮窗没被处理**（用户没撕票、没退货）→ 3 分钟内回同一 App 再弹一次。
     *
     * 已处理（撕票 / 退货）→ 按规格不重复提醒。
     */
    private fun maybeReofferOverlay(pkg: String, state: TrackerState, now: Long) {
        val host = overlayHost ?: return
        val outcome = lastOverlayOutcome
        val should = OverlayReofferRules.shouldReofferOverlay(
            lastShownPkg = outcome?.pkg,
            lastHandled = outcome?.handled ?: true,
            currentPkg = pkg,
            sessionContinues = state.isManaged,
            overlayShowing = host.isShowing,
            alreadyReoffered = outcome?.reoffered ?: false
        )
        if (!should) return
        Log.i(TAG, "re-offer overlay (last one had no follow-up) pkg=$pkg")
        evaluateAndRemind(pkg, state, now, isNewSession = false, isReoffer = true)
    }

    /** 浮窗显示成功：记一次「浮窗 episode」的起点（未处理）。 */
    private fun markOverlayShown(pkg: String, isReoffer: Boolean) {
        lastOverlayOutcome = OverlayOutcome(pkg = pkg, handled = false, reoffered = isReoffer)
    }

    /** 用户已经做出决定（撕票 / 退货）：记为「已处理」。 */
    private fun markOverlayHandled(pkg: String) {
        val current = lastOverlayOutcome
        if (current != null && current.pkg != pkg) {
            // 陈旧回调（上一个浮窗的回调晚于新浮窗的显示）→ 忽略
            return
        }
        lastOverlayOutcome = OverlayOutcome(
            pkg = pkg,
            handled = true,
            reoffered = current?.reoffered ?: false
        )
    }

    /**
     * 浮窗被撤掉：按撤窗原因记「已处理 / 没下文」。
     *
     * 只有撕票 / 去撕票页 / 退货算「用户处理过」；
     * 离开、息屏、回桌面、被替换、服务断开、总开关关掉都**不算**
     * —— 这些情况下用户根本没机会做决定，等于没被提醒过。
     */
    private fun markOverlayDismissed(pkg: String, handled: Boolean) {
        val current = lastOverlayOutcome
        if (current != null && current.pkg != pkg) {
            // 陈旧回调 → 忽略
            return
        }
        lastOverlayOutcome = OverlayOutcome(
            pkg = pkg,
            handled = handled,
            reoffered = current?.reoffered ?: false
        )
    }

    /**
     * 5 秒计时驱动：累加消费 + 兜底判定（停在同一个 App 里刷爆额度也能触发）。
     */
    private fun runTick() {
        val now = System.currentTimeMillis()

        // 波次 3 · W18：每次 tick 写一次心跳（内部按 15 秒节流，不会每 5 秒写盘）。
        // 进程被系统冻结时这段不会执行 → 界面上的心跳停在原地 → 失联显形。
        if (::runtimeState.isInitialized) {
            runtimeState.recordHeartbeat(now)
        }

        // B5：跨日撤掉昨天的陈旧通知并归档
        checkDayRollover(now)

        if (!settings.enabled) {
            // 总开关关闭：不累加、不提醒、撤掉残留通知；会话清零，重新开启后按新会话处理
            synchronized(stateLock) {
                tracker = tracker.copy(
                    sessionSeconds = 0L,
                    sessionStartMs = 0L,
                    lastTickMs = now
                )
            }
            cancelStaleNotification("disabled")
            cancelRealert("disabled")
            // 波次 2：总开关关了 → 撤掉悬浮窗
            removeOverlayFor(OverlayRules.OverlayTrigger.MASTER_OFF)
            return
        }

        // B2：息屏 / 锁屏不算消费（README 承诺），但计时基准要推进
        if (!ServiceRules.shouldAccumulate(isScreenInteractive(), isKeyguardLocked())) {
            // 波次 2：息屏 / 锁屏 → 撤掉悬浮窗（不盖锁屏）
            removeOverlayFor(OverlayRules.OverlayTrigger.SCREEN_INACTIVE)
            synchronized(stateLock) { tracker = ServiceRules.resetBaseline(tracker, now) }
            return
        }

        val state = synchronized(stateLock) { tracker }
        // 息屏 / doze / 进程被 OEM 冻结会让 tick 停摆：间隔过大时**丢弃**这段时间，
        // 不把睡眠（可能长达数小时）算成消费。
        // ★ 这条规则与「离开被管控 App」「息屏结算」两条路径**完全共用**
        //   （复核 P2-b：以前守卫只在这里，三条路径不一致）。
        val (next, increment) = ServiceRules.settle(state, now)
        synchronized(stateLock) { tracker = next }

        val pkg = next.currentPkg
        if (next.isManaged && pkg != null) {
            if (increment > 0L) {
                ledger.addSeconds(pkg, increment, LocalTime.now().hour)
                Log.d(TAG, "tick +${increment}s pkg=$pkg session=${next.sessionSeconds}s")
            }
            evaluateAndRemind(pkg, next, now, isNewSession = false)
        } else {
            cancelRealert("not in managed app")
            // 波次 2：已经不在被管控 App 里 → 悬浮窗不该还挂着
            removeOverlayFor(OverlayRules.OverlayTrigger.LEFT_MANAGED_APP)
        }
    }

    /** 把结算出来的秒数写进账本（离开 / 息屏时用）。 */
    private fun billLeave(previous: TrackerState, increment: Long, reason: String) {
        val billable = ServiceRules.billableSeconds(previous.isManaged, increment, settings.enabled)
        val pkg = previous.currentPkg
        if (billable > 0L && pkg != null) {
            ledger.addSeconds(pkg, billable, LocalTime.now().hour)
            Log.d(TAG, "$reason settle +${billable}s pkg=$pkg")
        }
    }

    /** 息屏：立刻结算当前这一段，之后不再累加。 */
    private fun onScreenOff() {
        // 波次 2：息屏立刻撤掉悬浮窗
        removeOverlayFor(OverlayRules.OverlayTrigger.SCREEN_OFF)
        val now = System.currentTimeMillis()
        val previous = synchronized(stateLock) { tracker }
        if (!previous.isManaged) return
        // 与 tick / 离开共用同一条长间隔丢弃规则（复核 P2-b）
        val (settled, increment) = ServiceRules.settle(previous, now)
        synchronized(stateLock) { tracker = settled }
        billLeave(previous, increment, "screen off")
    }

    /** 亮屏：重置计时基准，避免醒来后第一个 tick 因间隔过大被丢弃规则吞掉真实使用。 */
    private fun onScreenOn() {
        val now = System.currentTimeMillis()
        synchronized(stateLock) { tracker = ServiceRules.resetBaseline(tracker, now) }
    }

    /** 屏幕是否点亮。 */
    private fun isScreenInteractive(): Boolean =
        runCatching { powerManager.isInteractive }.getOrDefault(true)

    /** 锁屏是否已上锁。 */
    private fun isKeyguardLocked(): Boolean =
        runCatching { keyguardManager.isKeyguardLocked }.getOrDefault(false)

    /** 运行时注册屏幕状态广播（不改 Manifest）。 */
    private fun registerScreenReceiver() {
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (screenReceiverRegistered) {
            Log.i(TAG, "screen receiver already registered; skip")
            return
        }
        runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("UnspecifiedRegisterReceiverFlag")
                registerReceiver(screenReceiver, filter)
            }
        }.onSuccess {
            screenReceiverRegistered = true
            Log.i(TAG, "screen receiver registered")
        }.onFailure {
            Log.e(TAG, "screen receiver register failed", it)
        }
    }

    /**
     * 注销屏幕接收器（波次 3 · W14，③）。
     *
     * - 没注册过 → 直接跳过，**不再重复 unregister**（真机那条
     *   `IllegalArgumentException: Receiver not registered` 就是这么来的）；
     * - 系统认为本来就没注册 → 记一条 warning，不当失败；
     * - 其它异常 → **按真失败记 error**（不吞掉真正的注销失败）。
     */
    private fun unregisterScreenReceiver() {
        if (!screenReceiverRegistered) {
            Log.i(TAG, "screen receiver not registered; skip unregister")
            return
        }
        try {
            unregisterReceiver(screenReceiver)
            Log.i(TAG, "screen receiver unregistered")
        } catch (e: IllegalArgumentException) {
            // 系统认为本来就没注册（被 ROM 回收 / 之前已注销）：不算真失败
            Log.w(TAG, "screen receiver was not registered (already unregistered)")
        } catch (t: Throwable) {
            Log.e(TAG, "screen receiver unregister failed", t)
        } finally {
            screenReceiverRegistered = false
        }
    }

    /** 跨日检测：撤掉昨天的陈旧通知 + 归档旧账本。 */
    private fun checkDayRollover(now: Long) {
        val today = todayDate(now)
        val last = currentDayDate
        if (ServiceRules.isDayRolled(last, today)) {
            Log.i(TAG, "day rolled $last -> $today; clearing stale notification")
            cancelStaleNotification("day changed")
            cancelRealert("day changed")
            runCatching { ledger.today() }
                .onFailure { Log.e(TAG, "ledger roll over failed", it) }
            runCatching { ledger.archiveIfNeeded() }
                .onFailure { Log.e(TAG, "archiveIfNeeded failed", it) }
        }
        currentDayDate = today
    }

    /** 撤掉可能已经过时的提醒通知。 */
    private fun cancelStaleNotification(reason: String) {
        runCatching { notificationManager.cancel(NotificationFactory.NOTIF_ID) }
            .onFailure { Log.w(TAG, "cancel notification failed ($reason)", it) }
    }

    /** 今天的日期键（与 Ledger 的 day_yyyyMMdd 同一格式与时区）。 */
    private fun todayDate(nowMs: Long = System.currentTimeMillis()): String =
        LocalDate.ofInstant(Instant.ofEpochMilli(nowMs), ZoneId.systemDefault())
            .format(DateTimeFormatter.BASIC_ISO_DATE)

    private fun evaluateAndRemind(
        pkg: String,
        state: TrackerState,
        now: Long,
        isNewSession: Boolean,
        isReoffer: Boolean = false
    ) {
        if (!settings.enabled) return
        if (settings.managedPackages.isEmpty()) return
        // 波次 2：先看「提醒方式」。硬拦截走悬浮窗（**不需要通知权限**），
        // 仅通知才受通知权限约束。
        // ★ 波次 3 · W14（2026-12-07 真机 P1）：分流决策抽成纯函数
        //   （OverlayRules.deliveryPlan，可单测）。
        // 「仅通知」模式 + 通知**不可用**（权限未授予 / 用户在系统里关掉通知）
        // → **降级为拦截页**，绝不静默跳过
        //   （原来会既不弹窗也不发通知，用户彻底失联，真机日志：
        //    `notifications disabled; reminder skipped pkg=com.tencent.mobileqq`）。
        // 硬拦截（overlay）不依赖通知权限，所以它能兜住这个洞。
        val notificationsEnabled = notificationManager.areNotificationsEnabled()
        val deliveryPlan = OverlayRules.deliveryPlan(settings.reminderDelivery, notificationsEnabled)
        if (deliveryPlan == OverlayRules.DeliveryPlan.OVERLAY_FALLBACK_FROM_NOTIFY) {
            Log.w(
                TAG,
                "notify delivery requested but notifications unavailable; " +
                    "falling back to overlay pkg=$pkg"
            )
        }
        if (deliveryPlan == OverlayRules.DeliveryPlan.NOTIFY) {
            // B10：通知被禁用时直接返回，**不写冷却时间戳**
            // （否则用户刚打开通知权限，60 秒内仍被冷却吞掉）
            if (!ServiceRules.shouldWriteCooldown(notificationsEnabled)) {
                Log.w(TAG, "notifications disabled; reminder skipped pkg=$pkg")
                return
            }
        }
        val today = ledger.today()
        // ★ 波次 3 · W21 ③（补弹）：上一次浮窗被撤掉、用户什么也没做 →
        //   用户等于没被提醒过 → 这次**绕过 60 秒冷却**（否则「刚被撤窗就回来」
        //   依然看不到弹窗，正是用户抱怨的那件事）。
        //   宽限期仍然生效（用户已经赊账了就不该再打扰）。
        val trigger = Policy.evaluate(
            pkg = pkg,
            nowMs = now,
            isNewSession = if (isReoffer) true else isNewSession,
            todaySeconds = today.totalSeconds,
            sessionSeconds = state.sessionSeconds,
            dailyLimitMinutes = settings.dailyLimitMinutes,
            sessionLimitMinutes = settings.sessionLimitMinutes,
            lastRemindedAtMs = if (isReoffer) 0L else settings.lastRemindedAt(pkg),
            graceUntilMs = settings.graceUntil(pkg)
        ) ?: return

        // 真正要发通知了才写冷却时间戳（规格 §2：同一包名 60 秒内不重复提醒）
        // ★ 复核 P3-5：先记下写入前的值 —— 通知发失败时要把冷却**回滚**回去，
        // 否则用户会被白白冷却 60 秒（收不到任何提醒）。
        val previousRemindedAtMs = settings.lastRemindedAt(pkg)
        settings.setLastRemindedAt(pkg, now)

        // 波次 2：按「提醒方式」分流（默认硬拦截悬浮窗；仅通知则完全走原路径）
        if (OverlayRules.isOverlayPlan(deliveryPlan)) {
            val request = OverlayRequest(
                pkg = pkg,
                appLabel = catalog.labelOf(pkg),
                trigger = trigger,
                sessionSeconds = state.sessionSeconds,
                appTodaySeconds = today.perPackageSeconds[pkg] ?: 0L,
                dailyLimitMinutes = settings.dailyLimitMinutes,
                sessionLimitMinutes = settings.sessionLimitMinutes,
                unitsPerHour = settings.unitsPerHour,
                unitName = settings.unitName,
                subjectName = settings.subjectName
            )
            // ★ 复核 P1-1：worker 线程弹窗前复核「服务是否还活着 + 宿主是否可用」，
            // 避免主线程已经撤了窗、worker 还拿着旧引用弹出残窗。
            val host = overlayHost
            val mayShow = OverlayServiceRules.mayAttemptOverlay(
                hostAvailable = host != null,
                serviceAlive = serviceAlive
            )
            val shown = if (!mayShow) {
                Log.w(TAG, "overlay skipped: service dead or host unavailable pkg=$pkg")
                false
            } else {
                runCatching { host?.show(request, overlayEvents) == true }
                    .getOrElse {
                        Log.e(TAG, "overlay show failed", it)
                        false
                    }
            }
            if (!OverlayRules.shouldFallbackToNotification(shown)) {
                // 弹窗期间不发通知（避免双重打扰），也不启动强提醒 30 秒重发
                cancelRealert("overlay shown")
                // ★ 复核 P3-4：弹出拦截页时清掉既有陈旧通知（通知与拦截页不该并存）
                cancelStaleNotification("overlay shown")
                currentOverlayRequest = request
                overlayActionTaken.set(false)
                // ★ 波次 3 · W21 ③：记一次「浮窗 episode」（未处理，等着用户决定）
                markOverlayShown(pkg, isReoffer)
                Log.i(TAG, "overlay shown pkg=$pkg trigger=$trigger")
                return
            }
            // 保底：悬浮窗不可用 → 降级发通知（用户不能静默失联）
            Log.w(TAG, "overlay unavailable; falling back to notification pkg=$pkg")
        }
        postReminder(
            pkg = pkg,
            trigger = trigger,
            sessionSeconds = state.sessionSeconds,
            appTodaySeconds = today.perPackageSeconds[pkg] ?: 0L,
            previousRemindedAtMs = previousRemindedAtMs,
            plan = deliveryPlan
        )
    }

    private fun postReminder(
        pkg: String,
        trigger: TriggerType,
        sessionSeconds: Long,
        appTodaySeconds: Long,
        previousRemindedAtMs: Long,
        plan: OverlayRules.DeliveryPlan
    ) {
        // ★ 波次 3 · W14（②）：通知**不可用**时不能假装提醒到了。
        //   - 纯「仅通知」模式：按 B10 回滚冷却，用户一开权限就能立刻再被提醒；
        //   - 降级模式（已经试过拦截页仍没送达）：保留冷却，避免每 5 秒重试刷屏，
        //     冷却窗口（60 秒）过后会自动再试一次。
        if (!notificationManager.areNotificationsEnabled()) {
            Log.w(TAG, "notifications unavailable; reminder not delivered pkg=$pkg plan=$plan")
            if (plan == OverlayRules.DeliveryPlan.NOTIFY) {
                OverlayServiceRules.rollbackCooldown(previousRemindedAtMs, wroteCooldown = true)
                    ?.let { settings.setLastRemindedAt(pkg, it) }
            }
            return
        }
        val level = settings.reminderLevel
        val notification = NotificationFactory.buildReminder(
            context = this,
            level = level,
            trigger = trigger,
            pkg = pkg,
            appLabel = catalog.labelOf(pkg),
            appTodaySeconds = appTodaySeconds,
            sessionSeconds = sessionSeconds,
            dailyLimitMinutes = settings.dailyLimitMinutes,
            sessionLimitMinutes = settings.sessionLimitMinutes,
            unitsPerHour = settings.unitsPerHour,
            unitName = settings.unitName,
            subjectName = settings.subjectName
        )
        cancelRealert("replaced by new reminder")
        // ★ 复核 P3-5：通知发送包 runCatching；发失败时把冷却时间戳**回滚**回去，
        // 否则用户会被白白冷却 60 秒（既没通知、又收不到下一次提醒）。
        val posted = runCatching {
            notificationManager.notify(NotificationFactory.NOTIF_ID, notification)
        }
        if (posted.isFailure) {
            Log.e(TAG, "reminder notify failed; rolling back cooldown", posted.exceptionOrNull())
            OverlayServiceRules.rollbackCooldown(previousRemindedAtMs, wroteCooldown = true)
                ?.let { settings.setLastRemindedAt(pkg, it) }
            return
        }
        Log.i(TAG, "reminder posted pkg=$pkg trigger=$trigger level=$level")
        if (level == ReminderLevel.STRONG) {
            startRealert(pkg, notification)
        }
    }

    /**
     * 强提醒催缴：首发之后每 6 秒重发一次（重新响铃震动），最多 5 次 ≈ 30 秒自停。
     * 用户点撕票/退货（ReminderControl）、离开被管控 App、被新提醒替换时立刻取消。
     */
    private fun startRealert(pkg: String, notification: Notification) {
        val job = scope?.launch {
            repeat(STRONG_REALERT_COUNT) { index ->
                delay(STRONG_REALERT_INTERVAL_MS)
                val s = synchronized(stateLock) { tracker }
                if (!s.isManaged || s.currentPkg != pkg) {
                    Log.i(TAG, "strong re-alert stopped: left $pkg")
                    return@launch
                }
                runCatching {
                    notificationManager.notify(NotificationFactory.NOTIF_ID, notification)
                }.onFailure {
                    // 重发失败不该打断整条催缴循环（复核 P3-5 同一口径）
                    Log.w(TAG, "strong re-alert notify failed", it)
                }
                Log.i(TAG, "strong re-alert ${index + 1}/${STRONG_REALERT_COUNT} pkg=$pkg")
            }
            Log.i(
                TAG,
                "strong re-alert auto-stop after $STRONG_REALERT_COUNT repeats " +
                    "(~${STRONG_REALERT_COUNT * STRONG_REALERT_INTERVAL_MS / 1000}s)"
            )
        }
        synchronized(stateLock) { realertJob = job }
    }

    private fun cancelRealert(reason: String) {
        val job = synchronized(stateLock) {
            val j = realertJob
            realertJob = null
            j
        }
        if (job != null && job.isActive) {
            job.cancel()
            Log.i(TAG, "strong re-alert cancelled: $reason")
        }
    }

    // ------------------------------------------------------------------
    // 波次 2：悬浮窗硬拦截（工单 docs/波次2-悬浮窗实施工单.md）
    // ------------------------------------------------------------------

    /**
     * 悬浮窗事件回调（宿主 → 服务）。
     *
     * 宿主只负责窗口与界面；**账本副作用、宽限、断会话、回桌面都在服务侧**做，
     * 且都投递到单后台线程（与 tick / 事件同串行），不阻塞主线程。
     */
    private val overlayEvents = object : OverlayEvents {
        /**
         * 用户在**浮窗内**写完备注、点「撕票 · 赊账 N 分钟」（波次 3 · W17 主路径）。
         *
         * 服务按固定顺序执行（[OverlayServiceRules.inlineTearSteps]）：
         * 写 CREDIT 单 → 设宽限 → 撤通知 → 撤窗。
         *
         * ★ 用户**留在被管控 App**（不拉 Activity、不回桌面）。
         */
        override fun onTorn(request: OverlayRequest, note: String, minutes: Int) {
            // 用户已经做出决定（撕票）→ 3 分钟内回同一 App 不再补弹
            markOverlayHandled(request.pkg)
            postToWorker { runTearInOverlay(request, note, minutes) }
        }

        /**
         * 用户点「撕票 · 写备注赊账」（路线 D）。
         *
         * 浮窗**不写单**：备注在完整撕票页里写（那一页的 IME 已真机验证可用）。
         * 本服务按固定顺序执行（[OverlayServiceRules.tearToNotePageSteps]）：
         * 补发兜底通知 → 撤掉悬浮窗 → 尝试拉起完整撕票页。
         */
        override fun onTearToNotePage(request: OverlayRequest, minutes: Int) {
            // 用户已经做出决定（去撕票页）→ 3 分钟内回同一 App 不再补弹
            markOverlayHandled(request.pkg)
            postToWorker { runTearToNotePage(request, minutes) }
        }

        override fun onRefunded(request: OverlayRequest) {
            // 用户已经做出决定（退货）→ 3 分钟内回同一 App 不再补弹
            markOverlayHandled(request.pkg)
            postToWorker { writeRefundAndGoHome(request) }
        }

        override fun onDismissed(reason: OverlayRules.RemovalReason) {
            val pkg = currentOverlayRequest?.pkg
            currentOverlayRequest = null
            if (pkg != null) {
                // ★ 波次 3 · W21 ③：被撤掉但用户没做任何决定（离开 / 息屏 / 回桌面 /
                //   被替换）→ 记为「没下文」，下次回到同一个 App 要补弹。
                markOverlayDismissed(pkg, OverlayReofferRules.isHandledRemoval(reason))
            }
            Log.i(TAG, "overlay dismissed: $reason")
        }
    }

    /**
     * 「撕票 → 完整撕票页」（路线 D 的**主路径**，W15）。
     *
     * 顺序固定（[OverlayServiceRules.tearToNotePageSteps]）：
     * 1. 补发一条指向撕票页的提醒通知 —— 先把「一定有一条能走的路」交给用户；
     * 2. 撤掉悬浮窗（此刻**不写单**：备注还没写）；
     * 3. 尝试拉起完整撕票页（可能被 ROM 静默拦截，此时通知那条路仍然通）。
     *
     * 写单与宽限由**撕票页**完成（CreditActivity：写 CREDIT 单 → setGrace →
     * 取消通知 → finish 回到被管控 App），服务侧这里**不重复写单**。
     */
    private fun runTearToNotePage(request: OverlayRequest, minutes: Int) {
        if (!overlayActionTaken.compareAndSet(false, true)) {
            Log.i(TAG, "overlay action already taken; ignore tear")
            return
        }
        try {
            for (step in OverlayServiceRules.tearToNotePageSteps()) {
                when (step) {
                    OverlayServiceRules.TearToNotePageStep.POST_NOTIFICATION ->
                        postTearToNotePageNotification(request, minutes)

                    OverlayServiceRules.TearToNotePageStep.REMOVE_OVERLAY ->
                        removeOverlay(OverlayRules.RemovalReason.TORN_TO_NOTE_PAGE)

                    OverlayServiceRules.TearToNotePageStep.OPEN_CREDIT_ACTIVITY ->
                        openCreditActivity(request, minutes)
                }
            }
        } catch (t: Throwable) {
            // 兜底：链子断了也必须把「能走的路」留下
            Log.e(TAG, "tear-to-note-page chain failed; posting fallback notification", t)
            runCatching { postTearToNotePageNotification(request, minutes) }
            // ★ 复核 P2-1 同一口径：链子断了 = 动作**没有**完成，
            //   必须复位动作守卫，否则用户再也点不动「撕票」（窗口也可能还在）。
            resetOverlayActionGuard(writeSucceeded = false)
        }
    }

    /**
     * 「撕票 → 撕票页」的第 1 步：补发一条指向撕票页的提醒通知。
     *
     * 通知的 contentIntent 指向完整撕票页（CreditActivity），
     * 用户点通知即可写备注 —— 这条路**不受**后台 Activity 启动拦截影响
     * （MIUI「后台弹出界面」MIUIOP 10021 只拦 Activity 启动，不拦通知点击）。
     *
     * ★ 与「拦截页模式不发通知」不冲突：拦截页弹出时**不发**通知（避免双重打扰），
     * 这条通知是**用户主动点了「撕票」之后**才发的兜底入口，指向同一件事
     * （去撕票页写备注），日志前缀也不同（tear-notification vs reminder）。
     */
    private fun postTearToNotePageNotification(request: OverlayRequest, minutes: Int) {
        val notification = NotificationFactory.buildReminder(
            context = this,
            level = settings.reminderLevel,
            trigger = request.trigger,
            pkg = request.pkg,
            appLabel = request.appLabel,
            appTodaySeconds = request.appTodaySeconds,
            sessionSeconds = request.sessionSeconds,
            dailyLimitMinutes = request.dailyLimitMinutes,
            sessionLimitMinutes = request.sessionLimitMinutes,
            unitsPerHour = request.unitsPerHour,
            unitName = request.unitName,
            subjectName = request.subjectName,
            graceMinutes = minutes
        )
        if (!notificationManager.areNotificationsEnabled()) {
            // 通知不可用 → 第 1 步落空（后面的撤窗 + 拉撕票页照走）
            Log.w(
                TAG,
                "tear notification unavailable (notifications disabled) " +
                    "pkg=${request.pkg}"
            )
            return
        }
        val posted = runCatching {
            notificationManager.notify(NotificationFactory.NOTIF_ID, notification)
        }
        if (posted.isFailure) {
            Log.e(TAG, "tear notification failed", posted.exceptionOrNull())
        } else {
            Log.i(TAG, "tear notification posted pkg=${request.pkg} minutes=$minutes")
        }
    }

    /*
     * ★ 路线 D（W15）：浮窗**不再写 CREDIT 单**。
     *
     * 原来的「撕票：写 CREDIT 单 → 设宽限 → 撤通知 → 撤窗口」整段已下线：
     * 浮窗不再收备注（HyperOS 不给无障碍悬浮窗 IME 输入），因此没有 note 可写；
     * 写单与宽限改由**撕票页**完成（CreditActivity：写 CREDIT 单 → setGrace →
     * 取消通知 → finish 回到被管控 App），服务侧**不重复写单**。
     *
     * 账本副作用的映射（OverlayRules.ledgerEffect）仍是单一真源：
     * 撕票页提交后写的仍是 CREDIT 单 + 宽限，只是执行方从服务换成了撕票页。
     */

    /**
     * 按关闭原因执行账本副作用（工单 §八）。
     *
     * ★ 复核 P2-3：映射的**单一真源**是 [OverlayRules.ledgerEffect]，
     * 服务不再各写各的分支（撕票写赊账单 + 设宽限；退货写退货单 + 断会话）。
     *
     * @return true = 副作用已执行（写单成功）；false = 写单失败
     *   （调用方负责复位动作守卫并保留窗口）
     */
    private fun applyLedgerEffect(
        reason: OverlayRules.RemovalReason,
        request: OverlayRequest,
        note: String,
        minutes: Int
    ): Boolean = when (OverlayRules.ledgerEffect(reason)) {
        // ★ 路线 D（W15）：WRITE_CREDIT_AND_SET_GRACE 分支**当前不可达**
        //   （撕票不再由服务侧写单，写单在撕票页完成）。
        //   保留它是为了让 [OverlayRules.ledgerEffect] 的映射与服务侧实现保持同构，
        //   避免「映射说写单、实现里没有」这类漂移。
        OverlayRules.LedgerEffect.WRITE_CREDIT_AND_SET_GRACE -> {
            val now = System.currentTimeMillis()
            // ★ 波次 3 · W17：写单与设宽限抽成两个小步骤（「浮窗内撕票」复用同一份实现，
            //   避免两处各写一遍导致漂移）。
            if (!writeCreditReceipt(request, note, minutes, now)) {
                false
            } else {
                setGraceFor(request, minutes, now)
                true
            }
        }

        OverlayRules.LedgerEffect.WRITE_REFUND -> {
            val now = System.currentTimeMillis()
            val written = runCatching {
                ledger.addReceipt(
                    Receipt(
                        id = now,
                        timestamp = now,
                        pkg = request.pkg,
                        appLabel = request.appLabel,
                        minutes = 0,
                        dueUnits = 0,
                        note = "",
                        kind = ReceiptKind.REFUND,
                        trigger = request.trigger
                    )
                )
            }
            if (written.isFailure) {
                Log.e(TAG, "overlay refund write failed", written.exceptionOrNull())
                false
            } else {
                forceSessionDisconnect(now)
                Log.i(TAG, "overlay refunded pkg=${request.pkg}")
                true
            }
        }

        OverlayRules.LedgerEffect.NONE -> true
    }

    /** 写单失败时复位「本次已产生动作」守卫，允许用户重试（复核 P2-1）。 */
    private fun resetOverlayActionGuard(writeSucceeded: Boolean) {
        if (OverlayServiceRules.shouldResetActionGuard(writeSucceeded)) {
            overlayActionTaken.set(false)
            Log.i(TAG, "overlay action guard reset; retry allowed")
        }
    }

    /**
     * 「浮窗内直接撕票」（波次 3 · W17 的**主路径**）。
     *
     * 顺序固定（[OverlayServiceRules.inlineTearSteps]）：
     * 1. 写 CREDIT 单（账本副作用）；
     * 2. 设宽限（now + N 分钟）；
     * 3. 撤掉提醒通知；
     * 4. 撤掉悬浮窗。
     *
     * ★ 用户**留在被管控 App**（不拉起任何 Activity、不回桌面）——
     * 这是「浮窗内直接撕票」相对路线 D（去撕票页）的唯一好处。
     *
     * ★ 写单失败 → 复位动作守卫（允许用户再点一次），**窗口不撤**
     *   （复核 P2-1 的同一口径：动作没完成就不能把守卫锁死）。
     */
    private fun runTearInOverlay(request: OverlayRequest, note: String, minutes: Int) {
        if (!overlayActionTaken.compareAndSet(false, true)) {
            Log.i(TAG, "overlay action already taken; ignore inline tear")
            return
        }
        try {
            val now = System.currentTimeMillis()
            for (step in OverlayServiceRules.inlineTearSteps()) {
                when (step) {
                    OverlayServiceRules.InlineTearStep.WRITE_CREDIT -> {
                        val ok = writeCreditReceipt(request, note, minutes, now)
                        if (!ok) {
                            Log.w(
                                TAG,
                                "inline tear aborted: credit write failed pkg=${request.pkg}"
                            )
                            resetOverlayActionGuard(writeSucceeded = false)
                            return
                        }
                    }
                    OverlayServiceRules.InlineTearStep.SET_GRACE ->
                        setGraceFor(request, minutes, now)
                    OverlayServiceRules.InlineTearStep.CANCEL_NOTIFICATION ->
                        cancelStaleNotification("overlay torn")
                    OverlayServiceRules.InlineTearStep.REMOVE_OVERLAY ->
                        removeOverlay(OverlayRules.RemovalReason.TORN)
                }
            }
            Log.i(TAG, "overlay torn in place pkg=${request.pkg} minutes=$minutes")
        } catch (t: Throwable) {
            Log.e(TAG, "inline tear chain failed", t)
            resetOverlayActionGuard(writeSucceeded = false)
        }
    }

    /**
     * 写一张 CREDIT 单（波次 3 · W17）。
     *
     * 单据内容由 [OverlayInlineTear.receiptDraft] 生成（纯函数）：
     * 票面显示的「应付」与落库单据的 dueUnits 因此永远一致。
     *
     * @return true = 写成功；false = 写失败（调用方复位动作守卫、保留窗口）
     */
    private fun writeCreditReceipt(
        request: OverlayRequest,
        note: String,
        minutes: Int,
        now: Long
    ): Boolean {
        val receipt = OverlayInlineTear.receiptDraft(request, note, minutes, now)
        val written = runCatching { ledger.addReceipt(receipt) }
        if (written.isFailure) {
            Log.e(TAG, "overlay credit write failed", written.exceptionOrNull())
            return false
        }
        Log.i(
            TAG,
            "overlay credit written pkg=${request.pkg} minutes=$minutes due=${receipt.dueUnits}"
        )
        return true
    }

    /** 设宽限（now + N 分钟）—— 放行的前提。 */
    private fun setGraceFor(request: OverlayRequest, minutes: Int, now: Long) {
        val until = OverlayRules.graceUntilMs(now, minutes)
        settings.setGrace(request.pkg, until)
        Log.i(TAG, "overlay grace set pkg=${request.pkg} minutes=$minutes until=$until")
    }

    /**
     * 退货：写 REFUND 单 + 强制断会话 → 撤通知 → 撤窗口 → 回桌面。
     *
     * 回桌面走 [performGlobalActionHome]（performGlobalAction(GLOBAL_ACTION_HOME)）：
     * 零新增权限，不受后台启动限制与 MIUI「后台弹出界面」拦截。
     */
    private fun writeRefundAndGoHome(request: OverlayRequest) {
        if (!overlayActionTaken.compareAndSet(false, true)) {
            Log.i(TAG, "overlay action already taken; ignore refund")
            return
        }
        // ★ 复核 P2-3：账本副作用的映射由 OverlayRules.ledgerEffect 单一真源给出
        // （退货 → 写 REFUND 单 + 强制断会话）。
        val ok = applyLedgerEffect(OverlayRules.RemovalReason.REFUNDED, request, note = "", minutes = 0)
        if (!ok) {
            // ★ 复核 P2-1：写单失败 → 复位动作守卫，允许用户再点一次（窗口不撤）
            resetOverlayActionGuard(writeSucceeded = false)
            return
        }
        cancelStaleNotification("overlay refund")
        removeOverlay(OverlayRules.RemovalReason.REFUNDED)
        performGlobalActionHome()
    }

    /**
     * 强制断开当前会话（规格 D3）：退货之后不许「3 分钟内复吸静默」。
     *
     * 先结算到此刻（不丢最后几秒真实消费），再把会话清空，
     * 让下次回到被管控 App 按**新会话**处理（重新触发「打开商品」提醒）。
     */
    private fun forceSessionDisconnect(now: Long) {
        val previous = synchronized(stateLock) { tracker }
        val (settled, increment) = ServiceRules.settle(previous, now)
        billLeave(previous, increment, "refund disconnect")
        synchronized(stateLock) {
            tracker = OverlayRules.disconnectSession(settled, now)
        }
    }

    /** 撤掉悬浮窗（幂等；窗口未显示时是空操作）。 */
    private fun removeOverlay(reason: OverlayRules.RemovalReason) {
        overlayHost?.remove(reason)
    }

    /**
     * 按「外部触发事件」撤掉悬浮窗。
     *
     * ★ 复核 P2-3：撤窗原因的**单一真源**是 [OverlayRules.removalReason]，
     * 调用方不再各写各的字面量。
     */
    private fun removeOverlayFor(trigger: OverlayRules.OverlayTrigger) {
        removeOverlay(OverlayRules.removalReason(trigger))
    }

    /**
     * 「撕票 → 撕票页」的第 3 步：前台启动 CreditActivity 完成备注（路线 D）。
     *
     * 这是硬拦截链路里**唯一**的 Activity 启动路径。
     * 部分 ROM 需要「后台弹出界面」权限（MIUIOP 10021），否则会被静默拦截
     * （不抛异常、不给回调，**无法检测**）——所以第 1 步已经先把通知兜底发出。
     *
     * @param minutes 用户在浮窗上选的赊账时长（5 / 10 / 30），带到撕票页预选。
     */
    private fun openCreditActivity(request: OverlayRequest, minutes: Int) {
        val intent = Intent(this, CreditActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            putExtra(NotificationFactory.EXTRA_PKG, request.pkg)
            putExtra(NotificationFactory.EXTRA_TRIGGER, request.trigger.name)
            putExtra(NotificationFactory.EXTRA_NOTIF_ID, NotificationFactory.NOTIF_ID)
            // 赊账时长带去撕票页（撕票页当前还没读这个 extra，见 root 代改清单）
            putExtra(NotificationFactory.EXTRA_GRACE_MINUTES, minutes)
        }
        // 排在撤窗之后（主线程任务队列 FIFO），避免「Activity 还没起来、悬浮窗还盖在上面」。
        mainHandler.post {
            runCatching { startActivity(intent) }
                .onFailure { Log.e(TAG, "tear to note page: start CreditActivity failed", it) }
        }
    }

    companion object {
        private const val TAG = "TimeReceipt"

        /** 计时驱动间隔（规格 §9：5 秒）。 */
        private const val TICK_INTERVAL_MS = 5_000L

        // 注：结算的长间隔上限在 [ServiceRules.MAX_GAP_MS]（15 秒 = 3 个 tick 间隔），
        // 三条结算路径（tick / 离开 / 息屏）统一走 [ServiceRules.settle]，不在这里另设阈值。

        /** 强提醒重发间隔与次数（规格 §3：每 6 秒一次，最多 5 次 = 30 秒）。 */
        private const val STRONG_REALERT_INTERVAL_MS = 6_000L
        private const val STRONG_REALERT_COUNT = 5

        /** 后台工作线程名（只用于日志）。 */
        private const val WORKER_THREAD_NAME = "tr-accessibility-worker"

        /**
         * 后台线程发起全局动作时，等待主线程执行结果的上限（毫秒）。
         *
         * ★ 波次 2 复核 P2-2：worker 线程**不得阻塞超过 1 秒**（所有业务逻辑串在这一条
         * 线程上，阻塞久了整条提醒链都停摆）。原来的 2 秒压到 1 秒。
         * 超时按「本次没执行成功」处理，调用方走既有回退路径。
         */
        private const val GLOBAL_ACTION_TIMEOUT_MS = 1_000L
    }
}
