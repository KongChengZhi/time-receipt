package com.timereceipt.app.service

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import com.timereceipt.app.data.InterventionEvent
import com.timereceipt.app.data.InterventionLog
import com.timereceipt.app.data.InterceptionState
import com.timereceipt.app.data.PlanStore
import com.timereceipt.app.data.Settings
import com.timereceipt.app.data.SharedPrefsStore
import com.timereceipt.app.domain.ContentInputs
import com.timereceipt.app.domain.InterceptionContentPolicy
import com.timereceipt.app.domain.InterceptionTiming
import com.timereceipt.app.domain.SoftDecisionRules
import com.timereceipt.app.overlay.SoftOverlayHost
import com.timereceipt.app.platform.AndroidAppCatalogPort
import com.timereceipt.app.platform.AndroidClockPort
import com.timereceipt.app.platform.AndroidSoftInterceptionPort
import com.timereceipt.app.platform.SoftInterceptionEvents
import com.timereceipt.app.platform.SoftInterceptionRequest
import com.timereceipt.app.platform.SoftRemovalReason
import java.util.concurrent.Executors
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicLong

/**
 * 形态 2 · 软拦截无障碍服务。
 *
 * 只做一件事：**用户进入被管控 App 时，弹一张写着「他自己写的目标」的小票**。
 * 弹完就散——不统计时长、不记账、不写欠条（规格 §0 / §9）。
 *
 * ## 订阅的事件
 *
 * 只订阅 `TYPE_WINDOW_STATE_CHANGED`，只读 `event.packageName`
 * （**不读窗口内容**，配置里 `canRetrieveWindowContent=false`）。
 *
 * ## 进入 / 离开 的判定流程
 *
 * 1. 包名为空 → 忽略。
 * 2. **系统层窗口**（通知栏 / 负一屏 / 搜索框 / 桌面 / 输入法 …，见 [SystemUiPackages]）
 *    → **完全忽略**：既不是「进入」也不是「离开」。
 *    ★ 这条是 1.0.0 真机 P0 的修法：原实现漏了搜索框与负一屏，
 *    导致用户下拉搜索时浮窗被误撤。
 * 3. 包名 ∈ 被管控清单：
 *    - 与当前前台包名**相同** → 同一 App 内的窗口变化（对话框 / 新页面），不是新进入，忽略；
 *    - 不同 → **进入**了被管控 App → 走一次拦截判定。
 * 4. 包名 ∉ 被管控清单 → **离开**了（若之前在被管控 App 里）→ 撤掉浮窗。
 *
 * ## 「是不是新会话」
 *
 * 离开被管控 App 超过 3 分钟（[SoftSessionRules.SESSION_BREAK_MS]）才算会话断开，
 * 「本次进入的第几次」归零；不到 3 分钟回来 → 会话延续，进入次数继续累加。
 *
 * ## 「弹不弹」的判定（2026-12-12 修订）
 *
 * 判定在 commonMain 的 InterceptionContentPolicy 里（Android 与 iOS 共用同一套决策）：
 * - **冷却期**（10 分钟）：同一个 App 刚弹过 → 这一轮不弹。
 *   「不重复打扰」是**时间维度**的，不是次数维度的。
 * - **划走静默期**（30 分钟）：连续划走 3 次 → 安静一会儿，期满**自动恢复**（惩罚为零）。
 * - 进入次数（entryIndex）**不再参与判定**，只作参考信息。
 *
 * ## 记账
 *
 * 干预事件**在浮窗撤掉时记一条**（而不是弹出的瞬间）：
 * `InterventionLog` 只有「追加」没有「改写」，弹的时候记一条、划走时再记一条
 * 会让「最近干预」列表每次弹窗出现两行、且分母被算坏。
 * 所以：撤窗时记一条，`dismissed` 按撤窗原因填，`reenteredWithin30s`
 * 对「用户划走」的情况等 30 秒看有没有再进同一个 App。
 */
class SoftInterceptAccessibilityService : AccessibilityService() {

    /** 单后台线程：所有业务逻辑串行，避免并发改计数。 */
    private val worker = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "soft-intercept").apply { isDaemon = true }
    }

    /** 主线程 Handler：只用来做延迟任务（30 秒复访观测窗）。 */
    private val mainHandler = Handler(Looper.getMainLooper())

    private val pendingLock = Any()

    /** 待定事件（用户划走后等 30 秒看有没有再进同一个 App）。 */
    private val pendingEvents = LinkedHashMap<String, PendingEvent>()

    /** 事件 id 自增序列（保证同毫秒两条事件不撞 id）。 */
    private val eventSeq = AtomicLong(0L)

    @Volatile
    private var running: Boolean = false

    /** 当前前台包名（系统层窗口不计入）。 */
    @Volatile
    private var foregroundPkg: String? = null

    private lateinit var settings: Settings
    private lateinit var planStore: PlanStore
    private lateinit var state: InterceptionState
    private lateinit var interventionLog: InterventionLog
    private lateinit var clock: AndroidClockPort
    private lateinit var catalog: AndroidAppCatalogPort
    /** 浮窗宿主；服务没拿到 WindowManager 时为 null（此时拦截降级为「不弹」）。 */
    private var host: SoftOverlayHost? = null
    private var port: AndroidSoftInterceptionPort? = null

    /** 一条待定事件：等 30 秒判定「划走后有没有再进同一个 App」。 */
    private class PendingEvent(val event: InterventionEvent, val dismissedAtMs: Long)

    // ---- 生命周期 ----

    override fun onServiceConnected() {
        super.onServiceConnected()
        val appContext = applicationContext
        // 与主界面共用同一个 SharedPreferences 文件（名字见 SharedPrefsStore.PREFS_NAME），
        // 这样计划、计数、干预事件在 UI 与后台服务之间是同一份数据。
        val store = SharedPrefsStore(appContext)
        settings = Settings(store)
        planStore = PlanStore(store)
        state = InterceptionState(store)
        interventionLog = InterventionLog(store)
        clock = AndroidClockPort()
        catalog = AndroidAppCatalogPort(appContext)
        // ★ 2026-12-10 真机 P0 修复：TYPE_ACCESSIBILITY_OVERLAY（2038）只有**无障碍服务**
        //   有权添加 —— 系统按「窗口 token 归属哪个进程」判定。
        //   用 applicationContext.getSystemService(WINDOW_SERVICE) 拿到的是 **App 级**
        //   WindowManager，加窗会被系统拒：
        //     BadTokenException: permission denied for window type 2038
        //   1.0.0 的已验证实现是在**服务实例上**调 getSystemService(WindowManager::class.java)，
        //   拿到的才是服务自己的 WindowManager。这里照搬那条已验证路径。
        val serviceWindowManager = runCatching {
            getSystemService(WindowManager::class.java)
        }.getOrNull()
        host = if (serviceWindowManager != null) {
            // Context 传**服务实例**（this），让窗口 token 归属无障碍服务所在进程。
            SoftOverlayHost(this, serviceWindowManager)
        } else {
            Log.w(TAG, "WindowManager unavailable; soft overlay disabled")
            null
        }
        val createdPort = host?.let { AndroidSoftInterceptionPort(it) }
        port = createdPort
        // 端口层的回调多带一个「是不是用户划走」的标记（区分划走 / 忽略）。
        createdPort?.removalListener = { request, reason, userInitiated ->
            onCardRemoved(request, reason, userInitiated)
        }
        running = true
        Log.i(TAG, "soft intercept service connected")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        // ★ 2026-12-10 诊断：确认事件是否真的派发到本服务。
        //   真机症状：dumpsys 显示服务已 Bound（eventTypes=TYPE_WINDOW_STATE_CHANGED、
        //   无 Crashed），但切到被管控 App 时日志一条都没有 → 需要区分
        //   「事件没到」与「到了但被过滤」。
        Log.i(TAG, "a11y event type=" + (event?.eventType ?: -1) + " pkg=" + event?.packageName)
        if (event == null) return
        if (event.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = event.packageName?.toString()
        if (pkg.isNullOrEmpty()) return
        Log.i(TAG, "dispatch to worker pkg=" + pkg)
        runOnWorker { handleWindowEvent(pkg) }
    }

    override fun onInterrupt() {
        Log.w(TAG, "onInterrupt")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        running = false
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        running = false
        // 还没等到 30 秒复访结论的事件：按「没有再进入」落账，别丢。
        flushPendingEvents()
        port?.remove(SoftRemovalReason.SERVICE_DISCONNECTED)
        super.onDestroy()
    }

    // ---- 事件处理（跑在 worker 单线程上） ----

    private fun handleWindowEvent(pkg: String) {
        if (!running) return

        // ★ 2026-12-12 真机 P0 修复（三处改动）：
        //
        // (1) **自身窗口**必须忽略：浮窗挂上时系统会派发一条 packageName = 本应用包名 的事件。
        //     不忽略 -> 被当成「用户离开了被管控 App」-> 浮窗约 170ms 就被撤掉（真机实测）。
        //     正解在服务侧（形态 1 的 SystemUiWindows 早有同款实现）。
        //
        // (2) **桌面等「真离开」的系统窗口要重置前台状态**。
        //     真机实测：按 HOME 回桌面后，HyperOS **只派发负一屏（quicksearchbox）的事件**，
        //     根本不派发 com.miui.home 自己的窗口事件：
        //       按 HOME -> mCurrentFocus=com.miui.home
        //               -> 但 a11y event 只有 pkg=com.android.quicksearchbox
        //     而 quicksearchbox 属于「仍浮在被管控 App 上方」的一类（不能重置），
        //     于是 foregroundPkg 永远停在被管控 App 上 ->
        //     用户「退出再回来」被误判成「同一 App 内窗口变化」-> **小票再也不弹**。
        //
        // (3) **「同一 App 内窗口变化」不能只看包名**，还要看**时间**：
        //     同一 App 在短时间内变窗口 = App 内部导航；
        //     隔了很久再回来 = 一次新的进入（要重新判定要不要弹）。
        val now = clock.nowMs()
        val managed = settings.managedPackages

        // (1) 自身窗口：忽略（不重置前台状态，也不撤浮窗）
        if (packageName != null && pkg == packageName) return

        // (2) 桌面这类「真离开」的系统窗口：重置前台状态（用户不在被管控 App 里了）
        if (SystemUiPackages.leavesApp(pkg)) {
            val previous = foregroundPkg
            foregroundPkg = null
            if (previous != null && managed.contains(previous)) {
                onLeaveManaged(previous)
            }
            return
        }

        // 其余系统层窗口（负一屏 / 搜索框 / 通知栏 / 输入法…）：
        // 用户仍「浮在被管控 App 上方」-> 完全忽略（不撤浮窗、不重置前台状态）
        if (SystemUiPackages.isSystemUi(pkg)) return

        if (managed.contains(pkg)) {
            // (3) 同一 App 内的窗口变化：靠**时间**区分「App 内部导航」与「离开后回来」
            if (pkg == foregroundPkg) {
                val lastSeen = state.lastSeenAt(pkg)
                val gapMs = if (lastSeen <= 0L) Long.MAX_VALUE else (now - lastSeen)
                if (gapMs < SoftSessionRules.SAME_APP_WINDOW_GAP_MS) {
                    // 短时间内同一 App 变窗口 = App 内部导航 -> 不重复判定
                    return
                }
                // 隔了很久又回到同一个 App = 一次**新的进入** -> 继续往下走
                foregroundPkg = null
            }
            foregroundPkg = pkg
            onEnterManaged(pkg)
        } else {
            val previous = foregroundPkg
            foregroundPkg = pkg
            if (previous != null && managed.contains(previous)) {
                onLeaveManaged(previous)
            }
        }
    }

    private fun onEnterManaged(pkg: String) {
        val now = clock.nowMs()

        // 划走后 30 秒内又进了同一个 App → 上一条事件的 reenteredWithin30s 置真。
        settlePendingOnEntry(pkg, now)

        // 会话断点（3 分钟）：离开太久 → 进入次数归零（由 breakSessionIfStale 执行）。
        // isSessionBroken 与 breakSessionIfStale 用的是同一条规则（> 3 分钟才算断开），
        // 前者是纯函数（可单测），后者负责落盘。
        val newSession = SoftSessionRules.isSessionBroken(state.lastSeenAt(pkg), now)
        state.breakSessionIfStale(pkg, now, SoftSessionRules.SESSION_BREAK_MS)

        val entryIndex = state.bumpEntryIndex(pkg)
        // ★ 2026-12-12：带 nowMs → 划走静默期过期时计数自动归零（惩罚为零，不永久封死）。
        val dismissals = state.consecutiveDismissals(pkg, now)
        val hour = SoftSessionRules.localHourOfDay(now, clock.utcOffsetMinutes())
        val goalText = planStore.goalAt(hour)
        val hasActivePlan = planStore.current() != null

        // 总开关关着 → 不弹；若正显示着，按「总开关被关」撤掉。
        if (!settings.enabled) {
            val currentPort = port
            if (currentPort != null && currentPort.isShowing) {
                currentPort.remove(SoftRemovalReason.MASTER_OFF)
            }
            return
        }

        val inputs = ContentInputs(
            hourOfDay = hour,
            goalText = goalText,
            entryIndex = entryIndex,
            consecutiveDismissals = dismissals,
            hasActivePlan = hasActivePlan
        )
        // ★ 2026-12-12：「弹不弹」改成**时间维度**（冷却期 + 可恢复的划走静默期），
        //   进入次数（entryIndex）不再参与判定，只作参考信息（规格 §4.3 修订）。
        val timing = InterceptionTiming(
            nowMs = now,
            lastShownAtMs = state.lastShownAt(pkg),
            lastDismissedAtMs = state.lastDismissedAt(pkg)
        )
        val silenceActive = SoftDecisionRules.isSilenceActive(
            dismissCount = dismissals,
            lastDismissedAtMs = timing.lastDismissedAtMs,
            nowMs = timing.nowMs
        )
        val cooldownActive = SoftDecisionRules.isCooldownActive(timing.lastShownAtMs, timing.nowMs)
        // 弹不弹、弹什么全部由 commonMain 的内容决策层说了算（跨端共用同一套决策）。
        if (!InterceptionContentPolicy.shouldShow(true, inputs, timing)) {
            Log.i(
                TAG,
                "skip interception pkg=$pkg entry=$entryIndex dismiss=$dismissals " +
                    "silence=$silenceActive cooldown=$cooldownActive"
            )
            return
        }
        val content = InterceptionContentPolicy.decide(inputs)
        val label = catalog.labelOf(pkg) ?: pkg
        val request = SoftInterceptionRequest(
            appId = pkg,
            appLabel = label,
            content = content,
            entryIndex = entryIndex,
            consecutiveDismissals = dismissals
        )
        val shown = port?.show(request, cardEvents) ?: false
        if (!shown) {
            // 宿主不可用（部分 ROM 禁止无障碍悬浮窗 / 挂窗超时）。
            // 形态 2 没有通知兜底（规格里没有这一项），这里只留痕：
            // 不写单、不记账、不改计划。
            Log.w(TAG, "overlay unavailable; skip interception pkg=$pkg")
            return
        }
        // 冷却期起点：只有真的弹出来才记（没弹出来 → 不算弹过）。
        state.markShown(pkg, now)
        Log.i(TAG, "interception shown pkg=$pkg entry=$entryIndex newSession=$newSession")
    }

    /** 离开被管控 App：撤掉浮窗（撤窗事件会走 onCardRemoved 记账）。 */
    private fun onLeaveManaged(pkg: String) {
        val currentPort = port
        if (currentPort != null && currentPort.isShowing) {
            currentPort.remove(SoftRemovalReason.LEFT_MANAGED_APP)
        }
    }

    /** 契约回调（端口层只在没设 removalListener 时才会用到）。 */
    private val cardEvents = object : SoftInterceptionEvents {
        override fun onDismissed(request: SoftInterceptionRequest, reason: SoftRemovalReason) {
            onCardRemoved(request, reason, userInitiated = true)
        }
    }

    /** 浮窗被撤掉：记一条干预事件。 */
    private fun onCardRemoved(
        request: SoftInterceptionRequest,
        reason: SoftRemovalReason,
        userInitiated: Boolean
    ) {
        val appId = request.appId
        if (appId.isNullOrEmpty()) return
        runOnWorker {
            val now = clock.nowMs()
            // 只有「用户划走」才算划走：系统自动淡出（忽略）与服务侧主动撤窗都不算。
            val dismissed = userInitiated && reason == SoftRemovalReason.DISMISSED
            if (dismissed) {
                state.recordDismissal(appId, now)
            }
            val event = InterventionEvent(
                id = "iv-" + now + "-" + (eventSeq.incrementAndGet()),
                timestampMs = now,
                appId = appId,
                appLabel = request.appLabel ?: "",
                shown = true,
                dismissed = dismissed,
                reenteredWithin30s = false,
                tone = request.content.tone.name
            )
            if (dismissed) {
                // 划走：等 30 秒看有没有再进同一个 App（规格 §1 的辅助指标）。
                synchronized(pendingLock) {
                    pendingEvents[appId] = PendingEvent(event, now)
                }
                mainHandler.postDelayed({
                    runOnWorker { finalizePending(appId, reentered = false) }
                }, SoftSessionRules.REENTRY_WINDOW_MS)
            } else {
                interventionLog.record(event)
            }
        }
    }

    /** 又进入了同一个 App：结算待定事件的「30 秒内是否复访」。 */
    private fun settlePendingOnEntry(appId: String, now: Long) {
        val pending = synchronized(pendingLock) { pendingEvents[appId] } ?: return
        val reentered = SoftSessionRules.isReentryWithin(pending.dismissedAtMs, now)
        finalizePending(appId, reentered)
    }

    /** 结算并落账一条待定事件（先到先得，幂等）。 */
    private fun finalizePending(appId: String, reentered: Boolean) {
        val pending = synchronized(pendingLock) { pendingEvents.remove(appId) } ?: return
        interventionLog.record(pending.event.copy(reenteredWithin30s = reentered))
    }

    /** 服务断开时：把还没等到结论的事件按「没有复访」落账。 */
    private fun flushPendingEvents() {
        val all = synchronized(pendingLock) {
            val copy = pendingEvents.values.toList()
            pendingEvents.clear()
            copy
        }
        for (pending in all) {
            interventionLog.record(pending.event.copy(reenteredWithin30s = false))
        }
    }

    /** 把任务丢到 worker 单线程；线程已关掉时就地执行，不丢事件。 */
    private fun runOnWorker(block: () -> Unit) {
        Log.i(TAG, "runOnWorker enter")
        try {
            worker.execute(block)
        } catch (e: RejectedExecutionException) {
            Log.w(TAG, "worker rejected; run inline")
            block()
        } catch (t: Throwable) {
            Log.e(TAG, "worker dispatch failed", t)
        }
    }

    companion object {
        private const val TAG = "SoftInterceptService"
    }
}
