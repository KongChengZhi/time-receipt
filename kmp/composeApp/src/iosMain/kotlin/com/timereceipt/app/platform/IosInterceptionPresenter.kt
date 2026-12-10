package com.timereceipt.app.platform

/**
 * iOS 硬拦截实现（K7 · iosMain actual）。
 *
 * ★ iOS 的拦截 = ManagedSettingsStore 的 shield（BRIDGE.md §6）：
 *   - 票面只有 title / subtitle 两行（ShieldConfiguration 扩展），**没有输入框**；
 *   - 所以撕票只能走「回主 App 写备注」= [InterceptionEvents.onTearToNotePage]，
 *     **不能**就地写备注（Android 悬浮窗才有输入框）；
 *   - Shield 是**持续拦截**，撤掉必须显式调用 host.removeShield()，
 *     否则用户一直被拦在门外（红线：不得困住用户）。
 *
 * ★ 用户动作从哪来（BRIDGE.md §4）：
 *   Shield 上的两枚按钮由 ShieldAction 扩展处理，它写 App Group 的待处理决策 →
 *   主 App 消费 → KotlinBridge 转 ComposeAppBridge → 本类把事件转给 commonMain 的
 *   [InterceptionEvents]。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosInterceptionPresenter : InterceptionPresenter {

    override var isShowing: Boolean = false
        private set

    /** 最近一次拦截请求（Swift 侧决策回来时用它补上下文）。 */
    var lastRequest: InterceptionRequest? = null
        private set

    /** 最近一次事件回调。 */
    var lastEvents: InterceptionEvents? = null
        private set

    init {
        // 撕票（Shield 无输入框）：Swift 记 pendingDecision(.tearToNotePage) →
        // 深链回主 App → KotlinBridge.sendOpenCreditPage → ComposeAppBridge.openCreditPage
        // → 导航到撕票页写备注，**此刻不写单**。
        IosBridgeBus.openCreditPageListener = { _, _, graceMinutes ->
            val request = lastRequest
            val events = lastEvents
            if (request != null && events != null) {
                events.onTearToNotePage(request, graceMinutes)
            }
        }
        // 退货：Swift 记 pendingDecision(.refund) → ComposeAppBridge.onRefundDecision
        // → 写退货单 + 断会话。
        IosBridgeBus.refundDecisionListener = { _ ->
            val request = lastRequest
            val events = lastEvents
            if (request != null && events != null) {
                events.onRefunded(request)
            }
        }
        // 撕票决策（备注**已经写好**）：写赊账单 + 设宽限，一步到位（不经过撕票页）。
        IosBridgeBus.creditDecisionListener = { note, graceMinutes ->
            val request = lastRequest
            val events = lastEvents
            if (request != null && events != null) {
                events.onTorn(request, note, graceMinutes)
            }
        }
    }

    override fun show(request: InterceptionRequest, events: InterceptionEvents): Boolean {
        val host = ComposeAppBridge.host ?: return false
        lastRequest = request
        lastEvents = events
        // iOS 拿不到包名，只能用「选择列表里的下标」定位被拦截的应用。
        val json = IosPayloads.shield(
            request = request,
            appIndex = IosPayloads.appIndexOf(request.appId),
            preparedAtMs = IosClockPort().nowMs()
        )
        val applied = host.showShield(json)
        isShowing = applied
        // false = 宿主不可用 → 调用方（ReminderCoordinator）按契约降级发通知。
        return applied
    }

    override fun remove(reason: InterceptionRemovalReason) {
        isShowing = false
        val host = ComposeAppBridge.host
        // ★ 红线：iOS 的 Shield 就是「拦截」本身，不清空 = 用户一直被拦在门外。
        //   REPLACED 除外（新的 Shield 马上要盖上来，先撤再上会闪一下）。
        if (host != null && reason != InterceptionRemovalReason.REPLACED) {
            host.removeShield()
        }
        val events = lastEvents
        if (events != null) {
            events.onDismissed(reason)
        }
    }
}
