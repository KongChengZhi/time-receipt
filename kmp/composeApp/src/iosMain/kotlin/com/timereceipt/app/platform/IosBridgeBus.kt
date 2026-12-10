package com.timereceipt.app.platform

/**
 * 桥接事件的**内部总线**（K7 · internal）。
 *
 * ★ 为什么不让 [ComposeAppBridge] 直接持有 ViewModel：
 *   - `ComposeAppBridge` 是**导出给 Swift 的**对象，它的公开成员会进 ObjC 头文件；
 *     把 commonMain 的领域类型（[MainViewModel] / [ReceiptDraft]）挂在公开成员上，
 *     会把一串 Compose 类型拖进导出面，**iOS 编译风险陡增**（Windows 上无法验证）。
 *   - 所以：**导出面只留 JSON 字符串**，领域对象全部收在 internal 总线里。
 *
 * ★ 线程：Swift 侧在主线程调用 [ComposeAppBridge]，但本总线**不假设**这一点；
 *   需要动 Compose 状态时，由宿主（[IosHostRuntime]）切到主线程再落地。
 */
internal object IosBridgeBus {

    /** 最近一次到线事件的原始载荷（供撕票 / 退货时补上下文用）。 */
    var lastUsageEvent: IosUsageEvent? = null

    /** 到线事件 → 交给宿主登记的 [UsageEventSink]。 */
    fun onUsageThreshold(
        appId: String?,
        anchorMs: Long,
        elapsedMs: Long,
        trigger: String?,
        appLabel: String?
    ) {
        lastUsageEvent = IosUsageEvent(
            appId = appId,
            anchorMs = anchorMs,
            elapsedMs = elapsedMs,
            trigger = trigger,
            appLabel = appLabel
        )
        usageSink?.onUsageTick(
            IosUsageTicks.toTick(
                appId = appId,
                anchorMs = anchorMs,
                elapsedMs = elapsedMs,
                nowMs = IosClockPort().nowMs()
            )
        )
    }

    /** 选择变更 → 商品目录端口（Swift 侧 picker 的回执）。 */
    fun onSelectionChanged(appIds: List<String>) {
        selectionChangedListener?.invoke(appIds)
    }

    /** 撕票决策（备注已写好）→ 写赊账单 + 宽限。 */
    fun onCreditDecision(note: String, graceMinutes: Int) {
        creditDecisionListener?.invoke(note, graceMinutes)
    }

    /** 退货决策 → 写退货单 + 断会话。 */
    fun onRefundDecision(appId: String?) {
        refundDecisionListener?.invoke(appId)
    }

    /** 导航：去撕票页（**不写单**）。 */
    fun onOpenCreditPage(appId: String?, trigger: String?, graceMinutes: Int) {
        openCreditPageListener?.invoke(appId, trigger, graceMinutes)
    }

    /** 通知按钮动作 → [NotificationActionListener]。 */
    fun onNotificationAction(action: String, appId: String?, trigger: String?, graceMinutes: Int) {
        notificationActionListener?.invoke(action, appId, trigger, graceMinutes)
    }

    /**
     * **形态 2** · 软拦截事件（用户在 Shield 上按了按钮）→ 宿主。
     *
     * @param kind "dismissed"（点「继续」= 划走）/ "recordPlan"（点「先记一下」）。
     */
    fun onSoftEvent(kind: String, appId: String?, appLabel: String?, atMs: Long, tone: String?) {
        softEventListener?.invoke(kind, appId, appLabel, atMs, tone)
    }

    /** 宿主登记的用量事件接收器。 */
    var usageSink: UsageEventSink? = null

    /** 宿主登记的选择变更回调（参数 = 占位 id 列表）。 */
    var selectionChangedListener: ((List<String>) -> Unit)? = null

    /** 宿主登记的撕票决策回调（备注 + 赊账分钟）。 */
    var creditDecisionListener: ((String, Int) -> Unit)? = null

    /** 宿主登记的退货决策回调（被管控 appId）。 */
    var refundDecisionListener: ((String?) -> Unit)? = null

    /** 宿主登记的「去撕票页」回调。 */
    var openCreditPageListener: ((String?, String?, Int) -> Unit)? = null

    /** 宿主登记的通知动作回调（动作名 / appId / 触发源 / 赊账分钟）。 */
    var notificationActionListener: ((String, String?, String?, Int) -> Unit)? = null

    /**
     * 宿主登记的软拦截事件回调（动作名 / appId / 应用名 / 时刻 / 语气档位）。
     *
     * ★ 形态 2 专用：用户在 Shield 上点「继续」或「先记一下」时，
     *   Swift 侧（ShieldAction 扩展 → App Group → 主 App）回流到这里。
     */
    var softEventListener: ((String, String?, String?, Long, String?) -> Unit)? = null
}

/**
 * 一次到线事件的原始载荷（Swift → Kotlin）。
 *
 * ★ `elapsedMs` 是**相对量**（距锚点 T0 的时长），不是增量秒数：
 *   iOS 没有前台 tick，只有「阈值回调」这一个事件源（BRIDGE.md §6）。
 */
internal data class IosUsageEvent(
    val appId: String?,
    val anchorMs: Long,
    val elapsedMs: Long,
    val trigger: String?,
    val appLabel: String?
)
