package com.timereceipt.app.ui

import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.ReminderTitles
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.platform.InterceptionEvents
import com.timereceipt.app.platform.InterceptionPresenter
import com.timereceipt.app.platform.InterceptionRemovalReason
import com.timereceipt.app.platform.InterceptionRequest
import com.timereceipt.app.platform.NotificationActionLabels
import com.timereceipt.app.platform.NotificationActionListener
import com.timereceipt.app.platform.NotificationPort
import com.timereceipt.app.platform.ReceiptNotificationRequest
import com.timereceipt.app.platform.ReminderStrength

/**
 * 提醒 → 草稿 → 撕票页 的**链路协调器**（平台无关，commonMain）。
 *
 * 三条入口，一条收口：
 * 1. **拦截页**（[InterceptionPresenter.show]）：
 *    - [InterceptionEvents.onTorn]：用户在拦截页内写完备注并撕票 → **直接写单收尾**（不经过撕票页）；
 *    - [InterceptionEvents.onTearToNotePage]：平台没有输入框（iOS Shield / HyperOS IME 不可用）
 *      → **导航到撕票页**写备注，此刻**不写单**；
 *    - [InterceptionEvents.onRefunded]：退货 → 写退货单收尾。
 * 2. **通知按钮**（[NotificationActionListener]）：
 *    - 撕票 → 打开撕票页（带 pkg / trigger / grace 草稿）；
 *    - 退货 → 写退货单收尾。
 * 3. **降级**：[InterceptionPresenter.show] 返回 false（宿主不可用）
 *    → 按 K5 契约**降级发通知**（否则用户静默失联）。
 *
 * ★ 账本副作用的唯一闸门是 [CreditFlow.writesLedger]：
 *   只有 [InterceptionRemovalReason.TORN] 与 [InterceptionRemovalReason.REFUNDED] 写账本。
 *   **判定发生在写单出口**（MainViewModel.submitCredit / submitRefund），
 *   本协调器只负责如实把 reason 带下去。
 *
 * ★ **拦截的解除**在写单成功出口（[releaseInterception]）：撕票 / 退货写完单就放行
 *   （规格 §14「撕票 = 放行 + 宽限期内不再提醒、退货 = 强制断开会话」）。
 *   iOS 的 Shield 是「持续拦截」，不显式撤 = 用户被拦在门外。
 *
 * 平台差异（Android 浮窗 vs iOS Shield）全部落在**实现**里，本类只保证语义一致。
 */
class ReminderCoordinator(
    private val presenter: InterceptionPresenter,
    private val notifications: NotificationPort,
    private val actions: CreditActions
) {

    /** 一次提醒的上下文：够构造草稿与通知。 */
    private data class Context(
        val request: InterceptionRequest,
        val graceMinutes: Int
    )

    /** 已提醒过的上下文（按应用 id）：通知按钮回调时用它补回会话秒数等信息。 */
    private val contexts = mutableMapOf<String, Context>()

    /**
     * 最近一次**解除拦截**的原因。
     *
     * 同一个原因不重复解除：撕票链路会经过两处出口（写单出口 + 协调器回调），
     * 两次调用指向同一次放行，重复解除会让平台侧的 onDismissed 回调翻倍。
     * 换一次提醒就在 [presentReminder] 里清零。
     */
    private var lastReleasedReason: InterceptionRemovalReason? = null

    /**
     * **解除拦截**（规格 §14：撕票 = 放行 + 宽限期内不再提醒；退货 = 强制断开会话）。
     *
     * ★ 为什么要显式调：正式版 Android 的悬浮窗在撕票 / 退货时都会撤窗
     *   （`service/OverlayServiceRules.tearToNotePageSteps` 的 REMOVE_OVERLAY 步）；
     *   iOS 的 Shield 是「持续拦截」，不显式撤 = 用户被拦在门外。
     *
     * @param reason 解除原因；调用方只传 [InterceptionRemovalReason.TORN] /
     *   [InterceptionRemovalReason.REFUNDED]（用户做出决定 → 放行）。
     */
    fun releaseInterception(reason: InterceptionRemovalReason) {
        if (lastReleasedReason == reason) return
        lastReleasedReason = reason
        presenter.remove(reason)
    }

    /**
     * 注册通知按钮回调（宿主在启动时调一次）。
     */
    fun start() {
        notifications.setActionListener(notificationListener)
    }

    /**
     * 记一次提醒上下文（平台自己发的通知也要先 [remember]，通知按钮回调才拿得到草稿）。
     */
    fun remember(request: InterceptionRequest, graceMinutes: Int = DEFAULT_GRACE_MINUTES) {
        contexts[request.appId ?: ""] = Context(request, graceMinutes)
    }

    /**
     * 弹提醒：**按「提醒方式」分流**（P1-6：设置项写了什么就必须做什么）。
     *
     * - 「小票拦截」（默认）：先试拦截页，宿主不可用则降级发通知；
     * - 「仅通知」：**不弹拦截页**，直接发通知（界面文案不许虚标）；
     * - 「仅通知」但通知不可用（权限没给 / 用户在系统里关掉）：**降级弹拦截页**，
     *   绝不静默跳过（对齐正式版 `OverlayRules.deliveryPlan` 的 OVERLAY_FALLBACK_FROM_NOTIFY）。
     *
     * @param delivery 提醒方式（`"overlay"` / `"notify"`；null / 坏值一律按默认拦截页）。
     * @return true = 用户**已被提醒到**（拦截页已显示，**或**通知已发出去）；
     *   false = 通知也没发出去（彻底静默，调用方可据此报警）。
     */
    fun presentReminder(
        request: InterceptionRequest,
        graceMinutes: Int = DEFAULT_GRACE_MINUTES,
        delivery: String? = null
    ): Boolean {
        remember(request, graceMinutes)
        // 新的一次提醒：允许再次解除拦截
        lastReleasedReason = null
        val plan = ReminderDelivery.planOf(delivery, notifications.areNotificationsEnabled)
        if (!ReminderDelivery.isOverlayPlan(plan)) {
            // 「仅通知」：不弹拦截页，只发通知
            return notifications.notify(buildNotification(request, graceMinutes))
        }
        val shown = presenter.show(request, events)
        if (!shown) {
            // K5 契约：show 返回 false = 宿主不可用 → 必须降级发通知
            return notifications.notify(buildNotification(request, graceMinutes))
        }
        return true
    }

    /** 拦截页的用户动作。 */
    private val events = object : InterceptionEvents {
        override fun onTorn(request: InterceptionRequest, note: String, graceMinutes: Int) {
            // 浮窗内撕票：写单 + 宽限，收尾（不进撕票页）
            // ★ 账本闸门在**写单出口**（MainViewModel.submitCredit → CreditWriteRules.writeFor），
            //   这里只负责如实把 reason 带下去，不再另写一份恒真守卫。
            val written = actions.writeCredit(
                draftOf(request),
                note,
                graceMinutes,
                InterceptionRemovalReason.TORN
            )
            actions.closeCreditPage()
            // ★ P1-5：写单成功 → **解除拦截**（撕票 = 放行）。
            //   写单失败（闸门不放行 / 备注不足 4 字）→ 不放行，拦截页留着。
            if (written) releaseInterception(InterceptionRemovalReason.TORN)
        }

        override fun onTearToNotePage(request: InterceptionRequest, graceMinutes: Int) {
            // 平台无输入框：去撕票页写备注，**此刻不写单**
            actions.openCreditPage(draftOf(request), graceMinutes)
        }

        override fun onRefunded(request: InterceptionRequest) {
            // ★ 闸门在写单出口（见 onTorn 的说明），这里只传 reason。
            val written = actions.writeRefund(
                draftOf(request),
                graceOf(request),
                InterceptionRemovalReason.REFUNDED
            )
            actions.closeCreditPage()
            // ★ P1-5：写单成功 → **解除拦截**（退货 = 强制断开会话）。
            if (written) releaseInterception(InterceptionRemovalReason.REFUNDED)
        }

        override fun onDismissed(reason: InterceptionRemovalReason) {
            // 被移除但没有写单（离开 App / 息屏 / 服务断开 / 被替换 …）
            // 按契约这里**不写单**：写单只发生在 onTorn / onRefunded 两条动作回调里。
        }
    }

    /** 通知的两枚按钮。 */
    private val notificationListener = object : NotificationActionListener {
        override fun onCredit(request: ReceiptNotificationRequest) {
            val grace = request.graceMinutes ?: DEFAULT_GRACE_MINUTES
            val draft = draftOfNotification(request)
            if (draft == null) return
            actions.openCreditPage(draft, grace)
        }

        override fun onRefund(request: ReceiptNotificationRequest) {
            val draft = draftOfNotification(request) ?: return
            val written = actions.writeRefund(
                draft,
                request.graceMinutes ?: graceOfNotification(request),
                InterceptionRemovalReason.REFUNDED
            )
            actions.closeCreditPage()
            // ★ P1-5：写单成功 → 解除拦截（通知按钮这条路上也可能压着拦截页）。
            if (written) releaseInterception(InterceptionRemovalReason.REFUNDED)
        }
    }

    // ---- 草稿构造 ----

    /** 拦截页请求 → 撕票页草稿。 */
    private fun draftOf(request: InterceptionRequest): ReceiptDraft = ReceiptDraft(
        appId = request.appId ?: "",
        appLabel = request.appLabel ?: "",
        sessionSeconds = request.sessionSeconds,
        dueUnits = Pricing.dueUnits(request.sessionSeconds, request.unitsPerHour),
        trigger = request.trigger
    )

    /**
     * 通知请求 → 撕票页草稿。
     *
     * 通知里只有 pkg / trigger，会话秒数要靠 [remember] 时记下的上下文补回；
     * 补不回来就返回 null（宁可不打开空草稿，也不要写一张没有应付的单）。
     */
    private fun draftOfNotification(request: ReceiptNotificationRequest): ReceiptDraft? {
        val appId = request.appId ?: return null
        val context = contexts[appId] ?: return null
        val trigger = request.trigger ?: context.request.trigger
        return ReceiptDraft(
            appId = appId,
            appLabel = context.request.appLabel ?: "",
            sessionSeconds = context.request.sessionSeconds,
            dueUnits = Pricing.dueUnits(context.request.sessionSeconds, context.request.unitsPerHour),
            trigger = trigger
        )
    }

    private fun graceOf(request: InterceptionRequest): Int =
        contexts[request.appId ?: ""]?.graceMinutes ?: DEFAULT_GRACE_MINUTES

    private fun graceOfNotification(request: ReceiptNotificationRequest): Int =
        contexts[request.appId ?: ""]?.graceMinutes ?: DEFAULT_GRACE_MINUTES

    // ---- 降级通知 ----

    /**
     * 撤掉待处理的那条提醒通知（撕票 / 退货之后调用）。
     *
     * 正式版 CreditActivity.submit() 与 RefundReceiver.handleRefund() 都在写单后
     * 显式 cancel 通知；这里转发给端口（不存在时端口必须空操作）。
     */
    fun cancelReminderNotification(notificationId: Int = NotificationPort.DEFAULT_NOTIFICATION_ID) {
        notifications.cancel(notificationId)
    }

    /**
     * 构造降级通知（K5 契约：标题 / 正文由 commonMain 算好，平台只负责发）。
     *
     * 标题取 [ReminderTitles]（单一真源），正文按设计规格 §5 的模板。
     */
    private fun buildNotification(
        request: InterceptionRequest,
        graceMinutes: Int
    ): ReceiptNotificationRequest {
        val appLabel = request.appLabel ?: ""
        val title = ReminderTitles.title(
            trigger = request.trigger,
            appLabel = appLabel,
            appTodaySeconds = request.appTodaySeconds,
            dailyLimitMinutes = request.dailyLimitMinutes,
            sessionLimitMinutes = request.sessionLimitMinutes
        )
        return ReceiptNotificationRequest(
            strength = ReminderStrength.LIGHT,
            title = title,
            body = reminderBody(request),
            // 折叠态的补充提示：**所有**提醒都带（正式版 NotificationFactory.setSubText）。
            subText = HINT_FOLDED,
            appId = request.appId,
            trigger = request.trigger,
            graceMinutes = graceMinutes,
            actionLabels = NotificationActionLabels(
                credit = "撕票 · 再刷 " + graceMinutes + " 分钟",
                refund = "退货 · 回去学习"
            )
        )
    }
}

/**
 * 折叠态的补充提示（正式版 NotificationFactory.HINT_FOLDED）。
 *
 * 正式版有两个落位，本移植两处都保留：
 * - 副标题位（subText）：**所有**提醒都带；
 * - 「打开商品」（OPEN_APP）的正文首行：MIUI 折叠卡只显示两行正文，
 *   提示放末尾会被截掉，所以放在正文最前面一行。
 */
internal const val HINT_FOLDED: String = "点开写备注赊账 · 展开可退货"

/**
 * 「刚打开、还没消费」时的前瞻时长（分钟，正式版 NotificationFactory.PREVIEW_MINUTES）。
 */
internal const val PREVIEW_MINUTES: Long = 20L

/**
 * 提醒正文（正式版 NotificationFactory.buildReminder 的三套模板，commonMain 纯函数）。
 *
 * - 打开商品（今日累计 > 0）：`[HINT_FOLDED]\n应付 {units} {unit}。撕票需写备注，可赊账 5 分钟；退货则回去{subject}。`
 * - 打开商品（今日累计 = 0）：`[HINT_FOLDED]\n继续刷 20 分钟，应付 {units} {unit}。撕票需写备注，可赊账 5 分钟；退货则回去{subject}。`
 * - 单笔限额：`这 {minutes} 分钟应付 {units} {unit}。`
 * - 今日额度：`再刷一分钟，账上就多 {units} {unit}。`
 *
 * ★ 撕票的「可赊账 N 分钟」固定写第一档（5）：正文按规格 §5 逐字不动，
 * 用户实际选的时长只体现在撕票页的按钮与票面（正式版同一口径）。
 */
internal fun reminderBody(request: InterceptionRequest): String {
    val unitName = request.unitName
    val subject = request.subjectName
    val firstGrace = Policy.GRACE_OPTIONS_MINUTES.first()
    return when (request.trigger) {
        TriggerType.OPEN_APP -> {
            if (request.appTodaySeconds <= 0L) {
                // 刚打开、还没消费：说「应付 0 个」像坏了，改成给 20 分钟的前瞻代价。
                val previewUnits = Pricing.dueUnits(PREVIEW_MINUTES * 60L, request.unitsPerHour)
                HINT_FOLDED + "\n" +
                    "继续刷 " + PREVIEW_MINUTES + " 分钟，应付 " + previewUnits + " " + unitName + "。" +
                    "撕票需写备注，可赊账 " + firstGrace + " 分钟；退货则回去" + subject + "。"
            } else {
                val units = Pricing.dueUnits(request.appTodaySeconds, request.unitsPerHour)
                HINT_FOLDED + "\n" +
                    "应付 " + units + " " + unitName + "。撕票需写备注，可赊账 " + firstGrace + " 分钟；" +
                    "退货则回去" + subject + "。"
            }
        }
        TriggerType.SESSION_LIMIT -> {
            val minutes = request.sessionSeconds / 60L
            val units = Pricing.dueUnits(request.sessionSeconds, request.unitsPerHour)
            "这 " + minutes + " 分钟应付 " + units + " " + unitName + "。"
        }
        TriggerType.DAILY_LIMIT -> {
            val units = Pricing.dueUnits(60L, request.unitsPerHour)
            "再刷一分钟，账上就多 " + units + " " + unitName + "。"
        }
    }
}
