package com.timereceipt.app.ui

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
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 提醒协调器（[ReminderCoordinator]）的编排验证。
 *
 * 用假实现把三条入口跑一遍，证明：
 * - 拦截页不可用 → **降级发通知**（K5 契约，否则用户静默失联）；
 * - 拦截页内撕票 → 直接写单收尾（不进撕票页）；
 * - 「去撕票页写备注」→ **只导航不写单**（iOS Shield 无输入框走这条）；
 * - 通知两枚按钮 → 撕票开撕票页 / 退货写退货单；
 * - 只有 TORN / REFUNDED 产生账本副作用。
 */
class ReminderCoordinatorTest {

    // ---- 假实现 ----

    private class FakePresenter(
        private val available: Boolean
    ) : InterceptionPresenter {
        override var isShowing: Boolean = false
            private set
        var lastRequest: InterceptionRequest? = null
            private set
        var events: InterceptionEvents? = null
            private set
        var removeCount: Int = 0
            private set
        /** 最近一次解除拦截的原因（P1-5：撕票 / 退货写单后要放行）。 */
        var lastRemoveReason: InterceptionRemovalReason? = null
            private set

        override fun show(request: InterceptionRequest, events: InterceptionEvents): Boolean {
            lastRequest = request
            this.events = events
            isShowing = available
            return available
        }

        override fun remove(reason: InterceptionRemovalReason) {
            isShowing = false
            removeCount++
            lastRemoveReason = reason
        }
    }

    private class FakeNotifications(
        /** 系统通知此刻是否可用（false = 没授权 / 被用户关掉）。 */
        private val notificationsEnabled: Boolean = true
    ) : NotificationPort {
        var listener: NotificationActionListener? = null
            private set
        val sent = mutableListOf<ReceiptNotificationRequest>()
        var notifyResult: Boolean = true

        override val areNotificationsEnabled: Boolean get() = notificationsEnabled

        override fun notify(request: ReceiptNotificationRequest): Boolean {
            sent += request
            return notifyResult
        }

        val cancelled = mutableListOf<Int>()

        override fun cancel(notificationId: Int) {
            cancelled += notificationId
        }

        override fun setActionListener(listener: NotificationActionListener?) {
            this.listener = listener
        }
    }

    private class RecordingActions : CreditActions {
        /** 写单是否成功（false = 闸门不放行 / 备注不足 4 字）。 */
        var writeResult: Boolean = true
        var creditCount = 0
        var refundCount = 0
        var openCount = 0
        var closeCount = 0
        var lastNote: String? = null
        var lastGrace: Int? = null
        var lastDraft: ReceiptDraft? = null
        var lastReason: InterceptionRemovalReason? = null

        override fun writeCredit(
            draft: ReceiptDraft,
            note: String,
            graceMinutes: Int,
            reason: InterceptionRemovalReason
        ): Boolean {
            creditCount++
            lastNote = note
            lastGrace = graceMinutes
            lastDraft = draft
            lastReason = reason
            return writeResult
        }

        override fun writeRefund(
            draft: ReceiptDraft,
            graceMinutes: Int,
            reason: InterceptionRemovalReason
        ): Boolean {
            refundCount++
            lastGrace = graceMinutes
            lastDraft = draft
            lastReason = reason
            return writeResult
        }

        override fun openCreditPage(draft: ReceiptDraft, graceMinutes: Int) {
            openCount++
            lastGrace = graceMinutes
            lastDraft = draft
        }

        override fun closeCreditPage() {
            closeCount++
        }
    }

    private fun request(
        appId: String = "com.example.app",
        trigger: TriggerType = TriggerType.SESSION_LIMIT,
        appTodaySeconds: Long = 1200L
    ) = InterceptionRequest(
        appId = appId,
        appLabel = "示例应用",
        trigger = trigger,
        sessionSeconds = 600L,
        appTodaySeconds = appTodaySeconds,
        dailyLimitMinutes = 60,
        sessionLimitMinutes = 30,
        unitsPerHour = 100,
        unitName = "个单词",
        subjectName = "背单词"
    )

    private fun notificationRequest(appId: String? = "com.example.app") = ReceiptNotificationRequest(
        strength = ReminderStrength.LIGHT,
        title = "标题",
        body = "正文",
        appId = appId,
        trigger = TriggerType.SESSION_LIMIT,
        graceMinutes = 10,
        actionLabels = NotificationActionLabels(credit = "撕票", refund = "退货")
    )

    // ---- 降级 ----

    @Test
    fun `拦截页不可用_降级发通知`() {
        val presenter = FakePresenter(available = false)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)

        val shown = coordinator.presentReminder(request())

        // 拦截页不可用 → 降级发通知；通知发出去了就算「用户被提醒到了」
        assertTrue(shown)
        assertEquals(1, notifications.sent.size)
        assertEquals(0, actions.creditCount)
        assertEquals(0, actions.refundCount)
        assertEquals(0, actions.openCount)
    }

    @Test
    fun `拦截页不可用且通知也失败_返回未送达`() {
        val presenter = FakePresenter(available = false)
        val notifications = FakeNotifications()
        notifications.notifyResult = false
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        val shown = coordinator.presentReminder(request())

        assertFalse(shown)
        assertEquals(1, notifications.sent.size)
    }

    @Test
    fun `拦截页可用_不发通知`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)

        val shown = coordinator.presentReminder(request())

        assertTrue(shown)
        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun `降级通知带两枚按钮与草稿上下文`() {
        val presenter = FakePresenter(available = false)
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        coordinator.presentReminder(request(), graceMinutes = 10)

        val sent = notifications.sent.single()
        assertEquals("com.example.app", sent.appId)
        assertEquals(10, sent.graceMinutes)
        assertTrue(sent.actionLabels.credit.contains("10"))
        assertTrue(sent.body.isNotBlank())
    }

    // ---- 拦截页动作 ----

    @Test
    fun `拦截页内撕票_直接写单收尾`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)
        coordinator.start()
        coordinator.presentReminder(request())

        val events = assertNotNull(presenter.events)
        events.onTorn(request(), note = "写一句", graceMinutes = 10)

        assertEquals(1, actions.creditCount)
        assertEquals(0, actions.refundCount)
        assertEquals(0, actions.openCount)
        assertEquals(1, actions.closeCount)
        assertEquals("写一句", actions.lastNote)
        assertEquals(10, actions.lastGrace)
    }

    @Test
    fun `去撕票页写备注_只导航不写单`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)
        coordinator.start()
        coordinator.presentReminder(request())

        val events = assertNotNull(presenter.events)
        events.onTearToNotePage(request(), graceMinutes = 30)

        assertEquals(1, actions.openCount)
        assertEquals(0, actions.creditCount)
        assertEquals(0, actions.refundCount)
        assertEquals(0, actions.closeCount)
        assertEquals(30, actions.lastGrace)
    }

    @Test
    fun `拦截页退货_写退货单收尾`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)
        coordinator.start()
        coordinator.presentReminder(request(), graceMinutes = 10)

        val events = assertNotNull(presenter.events)
        events.onRefunded(request())

        assertEquals(1, actions.refundCount)
        assertEquals(0, actions.creditCount)
        assertEquals(1, actions.closeCount)
    }

    @Test
    fun `拦截页被移除_不写单`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, notifications, actions)
        coordinator.start()
        coordinator.presentReminder(request())

        val events = assertNotNull(presenter.events)
        events.onDismissed(InterceptionRemovalReason.LEFT_MANAGED_APP)

        assertEquals(0, actions.creditCount)
        assertEquals(0, actions.refundCount)
        assertEquals(0, actions.openCount)
    }

    // ---- 通知按钮 ----

    @Test
    fun `通知撕票按钮_打开撕票页且不写单`() {
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(FakePresenter(available = false), notifications, actions)
        coordinator.start()
        coordinator.remember(request())

        val listener = assertNotNull(notifications.listener)
        listener.onCredit(notificationRequest())

        assertEquals(1, actions.openCount)
        assertEquals(0, actions.creditCount)
        assertEquals(0, actions.refundCount)
        assertEquals(10, actions.lastGrace)
    }

    @Test
    fun `通知退货按钮_写退货单收尾`() {
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(FakePresenter(available = false), notifications, actions)
        coordinator.start()
        coordinator.remember(request())

        val listener = assertNotNull(notifications.listener)
        listener.onRefund(notificationRequest())

        assertEquals(1, actions.refundCount)
        assertEquals(0, actions.creditCount)
        assertEquals(1, actions.closeCount)
    }

    @Test
    fun `通知按钮缺上下文_不动作`() {
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(FakePresenter(available = false), notifications, actions)
        coordinator.start()
        // 没有 remember 过 → 补不回会话秒数 → 宁可不动作，也不要写一张空单
        val listener = assertNotNull(notifications.listener)
        listener.onCredit(notificationRequest())
        listener.onRefund(notificationRequest())

        assertEquals(0, actions.openCount)
        assertEquals(0, actions.creditCount)
        assertEquals(0, actions.refundCount)
    }

    // ---- 正文模板与草稿 ----

    @Test
    fun `正文三套模板都非空且带应付`() {
        assertTrue(reminderBody(request(trigger = TriggerType.OPEN_APP)).contains("应付"))
        assertTrue(reminderBody(request(trigger = TriggerType.SESSION_LIMIT)).contains("应付"))
        assertTrue(reminderBody(request(trigger = TriggerType.DAILY_LIMIT)).contains("账上就多"))
    }

    @Test
    fun `草稿应付数量按会话秒数折算`() {
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(FakePresenter(available = false), notifications, actions)
        coordinator.start()
        coordinator.remember(request())

        val listener = assertNotNull(notifications.listener)
        listener.onCredit(notificationRequest())

        val draft = assertNotNull(actions.lastDraft)
        // 600 秒 × 100 个/小时 = 16.67 → 四舍五入 17（Pricing.dueUnits 口径）
        assertEquals(17, draft.dueUnits)
        assertEquals("com.example.app", draft.appId)
        assertEquals(TriggerType.SESSION_LIMIT, draft.trigger)
    }

    @Test
    fun `无应用标识的通知不产生动作`() {
        val notifications = FakeNotifications()
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(FakePresenter(available = false), notifications, actions)
        coordinator.start()

        val listener = assertNotNull(notifications.listener)
        listener.onCredit(notificationRequest(appId = null))

        assertNull(actions.lastDraft)
        assertEquals(0, actions.openCount)
    }

    // ---- 正文模板（正式版 NotificationFactory 口径） ----

    @Test
    fun `打开商品正文首行是折叠提示`() {
        val body = reminderBody(request(trigger = TriggerType.OPEN_APP))
        assertTrue(body.startsWith(HINT_FOLDED))
        assertTrue(body.contains("\n"))
    }

    @Test
    fun `打开商品今日累计为零时给二十分钟前瞻代价`() {
        val body = reminderBody(
            request(trigger = TriggerType.OPEN_APP, appTodaySeconds = 0L)
        )
        // 20 分钟 × 100 个/小时 = 33.33 → 四舍五入 33（Pricing.dueUnits 口径）
        assertTrue(body.contains("继续刷 20 分钟，应付 33 个单词。"))
        assertFalse(body.contains("应付 0 个单词"))
    }

    @Test
    fun `打开商品今日累计为正时按累计折算`() {
        val body = reminderBody(request(trigger = TriggerType.OPEN_APP))
        // 1200 秒 × 100 个/小时 = 33.33 → 33
        assertTrue(body.contains("应付 33 个单词。"))
    }

    @Test
    fun `单笔限额与今日额度的正文不带折叠提示前缀`() {
        val session = reminderBody(request(trigger = TriggerType.SESSION_LIMIT))
        val daily = reminderBody(request(trigger = TriggerType.DAILY_LIMIT))
        assertFalse(session.startsWith(HINT_FOLDED))
        assertFalse(daily.startsWith(HINT_FOLDED))
        assertTrue(session.startsWith("这 10 分钟应付"))
        assertTrue(daily.startsWith("再刷一分钟，账上就多 2 个单词。"))
    }

    @Test
    fun `降级通知的折叠态补充提示是同一句`() {
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(
            FakePresenter(available = false),
            notifications,
            RecordingActions()
        )
        coordinator.presentReminder(request(trigger = TriggerType.DAILY_LIMIT))

        val sent = notifications.sent.single()
        assertEquals(HINT_FOLDED, sent.subText)
    }

    // ---- 写单出口带 reason + 撤通知 ----

    @Test
    fun `拦截页撕票时把TORN原因带进写单出口`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        assertNotNull(presenter.events).onTorn(request(), note = "写一句理由", graceMinutes = 10)

        assertEquals(InterceptionRemovalReason.TORN, actions.lastReason)
    }

    @Test
    fun `拦截页退货时把REFUNDED原因带进写单出口`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        assertNotNull(presenter.events).onRefunded(request())

        assertEquals(InterceptionRemovalReason.REFUNDED, actions.lastReason)
    }

    @Test
    fun `撤通知用固定的待处理通知ID`() {
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(
            FakePresenter(available = false),
            notifications,
            RecordingActions()
        )

        coordinator.cancelReminderNotification()

        assertEquals(listOf(2001), notifications.cancelled)
    }

    // ---- P1-6：「提醒方式」必须真的生效（设置项不许虚标） ----

    @Test
    fun `仅通知模式_不弹拦截页只发通知`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        val shown = coordinator.presentReminder(request(), delivery = ReminderDelivery.NOTIFY)

        // 「仅通知」= 不弹拦截页，只发一条通知
        assertTrue(shown)
        assertNull(presenter.lastRequest)
        assertEquals(1, notifications.sent.size)
    }

    @Test
    fun `仅通知但通知不可用_降级弹拦截页`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications(notificationsEnabled = false)
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        val shown = coordinator.presentReminder(request(), delivery = ReminderDelivery.NOTIFY)

        // 通知不可用 → 降级弹拦截页（正式版 deliveryPlan 的 OVERLAY_FALLBACK_FROM_NOTIFY），
        // 绝不静默跳过（用户彻底失联）
        assertTrue(shown)
        assertNotNull(presenter.lastRequest)
        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun `拦截页模式_弹拦截页不发通知`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        val shown = coordinator.presentReminder(request(), delivery = ReminderDelivery.OVERLAY)

        assertTrue(shown)
        assertNotNull(presenter.lastRequest)
        assertEquals(0, notifications.sent.size)
    }

    @Test
    fun `默认取值按拦截页处理`() {
        val presenter = FakePresenter(available = true)
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())

        // 不传 delivery（null / 坏值）= 默认「小票拦截」
        coordinator.presentReminder(request())

        assertNotNull(presenter.lastRequest)
        assertEquals(0, notifications.sent.size)
    }

    // ---- P1-5：写单成功后必须解除拦截（撕票 = 放行） ----

    @Test
    fun `拦截页撕票_写单成功后解除拦截`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        assertNotNull(presenter.events).onTorn(request(), note = "写一句理由", graceMinutes = 10)

        assertEquals(1, presenter.removeCount)
        assertEquals(InterceptionRemovalReason.TORN, presenter.lastRemoveReason)
    }

    @Test
    fun `拦截页退货_写单成功后解除拦截`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        assertNotNull(presenter.events).onRefunded(request())

        assertEquals(1, presenter.removeCount)
        assertEquals(InterceptionRemovalReason.REFUNDED, presenter.lastRemoveReason)
    }

    @Test
    fun `通知退货按钮_写单成功后解除拦截`() {
        val presenter = FakePresenter(available = false)
        val notifications = FakeNotifications()
        val coordinator = ReminderCoordinator(presenter, notifications, RecordingActions())
        coordinator.start()
        coordinator.remember(request())

        assertNotNull(notifications.listener).onRefund(notificationRequest())

        assertEquals(1, presenter.removeCount)
        assertEquals(InterceptionRemovalReason.REFUNDED, presenter.lastRemoveReason)
    }

    @Test
    fun `写单失败_不解除拦截`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        actions.writeResult = false
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        assertNotNull(presenter.events).onTorn(request(), note = "写一句理由", graceMinutes = 10)

        // 闸门不放行 → 没写单 → 也不放行，拦截页留着
        assertEquals(0, presenter.removeCount)
        assertNull(presenter.lastRemoveReason)
    }

    @Test
    fun `同一次提醒只解除一次拦截`() {
        val presenter = FakePresenter(available = true)
        val actions = RecordingActions()
        val coordinator = ReminderCoordinator(presenter, FakeNotifications(), actions)
        coordinator.presentReminder(request())

        val events = assertNotNull(presenter.events)
        // 写单出口与协调器回调都指向同一次放行 → 不许解除两次
        events.onTorn(request(), note = "写一句理由", graceMinutes = 10)
        events.onTorn(request(), note = "再写一句", graceMinutes = 10)

        assertEquals(1, presenter.removeCount)
    }
}
