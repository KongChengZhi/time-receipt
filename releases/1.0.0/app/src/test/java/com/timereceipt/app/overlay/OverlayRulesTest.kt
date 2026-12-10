package com.timereceipt.app.overlay

import com.timereceipt.app.domain.SessionTracker
import com.timereceipt.app.domain.TrackerState
import com.timereceipt.app.domain.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮窗纯判定的单测（波次 2，工单 §十.1）。
 *
 * [OverlayRules] 零 Android / 零 Compose 依赖，可直接 JVM 单测：
 * - 提醒方式解析（默认硬拦截）
 * - 宽限 / 冷却免打扰
 * - 备注校验（≥4 字）与「还差 N 个字」
 * - 返回键映射（悬浮窗显示 = 退货，否则放行）
 * - 关闭原因 → 账本副作用
 * - 撤窗原因映射、IME 降级判定、降级发通知判定
 * - 退货后的强制断会话（下次进入按新会话处理）
 */
class OverlayRulesTest {

    // ---- 提醒方式（工单 §三）----

    @Test
    fun `未设置提醒方式时默认硬拦截`() {
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf(null))
    }

    @Test
    fun `提醒方式为空串时按硬拦截处理`() {
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf(""))
    }

    @Test
    fun `提醒方式为 notify 时走仅通知`() {
        assertEquals(OverlayRules.Delivery.NOTIFY, OverlayRules.deliveryOf("notify"))
    }

    @Test
    fun `提醒方式为 overlay 时走硬拦截`() {
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf("overlay"))
    }

    @Test
    fun `未知提醒方式值按硬拦截处理而不是静默失联`() {
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf("garbage"))
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf("NOTIFY"))
    }

    @Test
    fun `isOverlayDelivery 与 deliveryOf 同口径`() {
        assertTrue(OverlayRules.isOverlayDelivery(null))
        assertTrue(OverlayRules.isOverlayDelivery("overlay"))
        assertFalse(OverlayRules.isOverlayDelivery("notify"))
    }

    // ---- 宽限 / 冷却免打扰（工单 §二）----

    @Test
    fun `宽限期内不弹`() {
        assertTrue(OverlayRules.isSuppressed(nowMs = 1_000L, graceUntilMs = 5_000L, lastRemindedAtMs = 0L))
    }

    @Test
    fun `宽限期已过且没提醒过则不抑制`() {
        assertFalse(OverlayRules.isSuppressed(nowMs = 6_000L, graceUntilMs = 5_000L, lastRemindedAtMs = 0L))
    }

    @Test
    fun `冷却期内不弹`() {
        assertTrue(
            OverlayRules.isSuppressed(
                nowMs = 10_000L,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L
            )
        )
    }

    @Test
    fun `冷却期已过则不抑制`() {
        assertFalse(
            OverlayRules.isSuppressed(
                nowMs = 70_000L,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L
            )
        )
    }

    @Test
    fun `从未提醒过不冷却`() {
        assertFalse(OverlayRules.isSuppressed(nowMs = 1_000L, graceUntilMs = 0L, lastRemindedAtMs = 0L))
    }

    // ---- 备注校验（工单 §五.5）----

    @Test
    fun `空备注不达标且还差四个字`() {
        val status = OverlayRules.checkNote("")
        assertFalse(status.valid)
        assertEquals(4, status.missing)
        assertEquals("", status.trimmed)
    }

    @Test
    fun `null 备注按空处理`() {
        val status = OverlayRules.checkNote(null)
        assertFalse(status.valid)
        assertEquals(4, status.missing)
    }

    @Test
    fun `两个字还差两个`() {
        val status = OverlayRules.checkNote("ab")
        assertFalse(status.valid)
        assertEquals(2, status.missing)
    }

    @Test
    fun `三个字还差一个`() {
        val status = OverlayRules.checkNote("abc")
        assertFalse(status.valid)
        assertEquals(1, status.missing)
    }

    @Test
    fun `四个字刚好达标`() {
        val status = OverlayRules.checkNote("abcd")
        assertTrue(status.valid)
        assertEquals(0, status.missing)
    }

    @Test
    fun `首尾空格不计入字数`() {
        val status = OverlayRules.checkNote("  abcd  ")
        assertTrue(status.valid)
        assertEquals("abcd", status.trimmed)
    }

    @Test
    fun `只有空格按空处理`() {
        val status = OverlayRules.checkNote("     ")
        assertFalse(status.valid)
        assertEquals(4, status.missing)
    }

    @Test
    fun `最少字数是四`() {
        assertEquals(4, OverlayRules.MIN_NOTE_CHARS)
    }

    // ---- 返回键（工单 §六）----

    @Test
    fun `悬浮窗显示时返回键映射为退货`() {
        assertEquals(OverlayRules.BackKeyAction.REFUND, OverlayRules.backKeyAction(true))
    }

    @Test
    fun `悬浮窗没显示时返回键放行`() {
        assertEquals(OverlayRules.BackKeyAction.PASS_THROUGH, OverlayRules.backKeyAction(false))
    }

    // ---- 关闭原因 → 账本副作用（工单 §八）----

    @Test
    fun `撕票写赊账单并设宽限`() {
        assertEquals(
            OverlayRules.LedgerEffect.WRITE_CREDIT_AND_SET_GRACE,
            OverlayRules.ledgerEffect(OverlayRules.RemovalReason.TORN)
        )
    }

    @Test
    fun `退货写退货单`() {
        assertEquals(
            OverlayRules.LedgerEffect.WRITE_REFUND,
            OverlayRules.ledgerEffect(OverlayRules.RemovalReason.REFUNDED)
        )
    }

    @Test
    fun `其余关闭原因不写单`() {
        val others = listOf(
            OverlayRules.RemovalReason.LEFT_MANAGED_APP,
            OverlayRules.RemovalReason.SCREEN_OFF,
            OverlayRules.RemovalReason.SCREEN_INACTIVE,
            OverlayRules.RemovalReason.SERVICE_DISCONNECTED,
            OverlayRules.RemovalReason.HOME,
            OverlayRules.RemovalReason.REPLACED,
            OverlayRules.RemovalReason.NOTE_FALLBACK,
            OverlayRules.RemovalReason.MASTER_OFF
        )
        others.forEach { reason ->
            assertEquals(
                "reason=$reason 不应写单",
                OverlayRules.LedgerEffect.NONE,
                OverlayRules.ledgerEffect(reason)
            )
        }
    }

    // ---- 撤窗原因映射（工单 §六）----

    @Test
    fun `外部事件映射到撤窗原因`() {
        assertEquals(
            OverlayRules.RemovalReason.LEFT_MANAGED_APP,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.LEFT_MANAGED_APP)
        )
        assertEquals(
            OverlayRules.RemovalReason.SCREEN_OFF,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.SCREEN_OFF)
        )
        assertEquals(
            OverlayRules.RemovalReason.SCREEN_INACTIVE,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.SCREEN_INACTIVE)
        )
        assertEquals(
            OverlayRules.RemovalReason.SERVICE_DISCONNECTED,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.SERVICE_DISCONNECTED)
        )
        assertEquals(
            OverlayRules.RemovalReason.HOME,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.HOME)
        )
        assertEquals(
            OverlayRules.RemovalReason.REPLACED,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.NEW_REMINDER)
        )
        assertEquals(
            OverlayRules.RemovalReason.NOTE_FALLBACK,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.NOTE_FALLBACK)
        )
        assertEquals(
            OverlayRules.RemovalReason.MASTER_OFF,
            OverlayRules.removalReason(OverlayRules.OverlayTrigger.MASTER_OFF)
        )
    }

    // ---- 宽限截止时间（工单 §八）----

    @Test
    fun `宽限截止时间是现在加 N 分钟`() {
        assertEquals(1_000L + 5 * 60_000L, OverlayRules.graceUntilMs(1_000L, 5))
        assertEquals(1_000L + 30 * 60_000L, OverlayRules.graceUntilMs(1_000L, 30))
    }

    @Test
    fun `赊账时长选项是五十三十且默认五`() {
        assertEquals(listOf(5, 10, 30), OverlayRules.graceOptionsMinutes())
        assertEquals(5, OverlayRules.defaultGraceMinutes())
    }

    // ---- 应付与时长文案（工单 §五.2 / §五.3）----

    @Test
    fun `应付单位数与撕票页同口径`() {
        // 5 分钟 × 40 单位/小时 = 3.33 → 四舍五入 3
        assertEquals(3, OverlayRules.dueUnitsForMinutes(5, 40))
        // 30 分钟 × 40 单位/小时 = 20
        assertEquals(20, OverlayRules.dueUnitsForMinutes(30, 40))
    }

    @Test
    fun `会话时长文案`() {
        assertEquals("45 秒", OverlayRules.sessionLabel(45L))
        assertEquals("1 分钟", OverlayRules.sessionLabel(90L))
        assertEquals("1 小时", OverlayRules.sessionLabel(3600L))
    }

    @Test
    fun `触发源标题三套口径`() {
        assertEquals(
            "你在 抖音 刚开始消费",
            OverlayRules.triggerTitle(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = 0L,
                sessionSeconds = 0L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
        assertEquals(
            "你在 抖音 已消费 12 分钟",
            OverlayRules.triggerTitle(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = 12 * 60L,
                sessionSeconds = 60L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
        assertEquals(
            "单笔已满 20 分钟 · 抖音",
            OverlayRules.triggerTitle(
                trigger = TriggerType.SESSION_LIMIT,
                appLabel = "抖音",
                appTodaySeconds = 600L,
                sessionSeconds = 1200L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
        assertEquals(
            "今日额度已用尽（90 分钟）",
            OverlayRules.triggerTitle(
                trigger = TriggerType.DAILY_LIMIT,
                appLabel = "抖音",
                appTodaySeconds = 5400L,
                sessionSeconds = 600L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    // ---- IME 降级（工单 §七）----

    @Test
    fun `没获得焦点时不判降级`() {
        assertFalse(
            OverlayRules.shouldShowImeFallback(
                focused = false,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = false
            )
        )
    }

    @Test
    fun `等待时间不足时不判降级`() {
        assertFalse(
            OverlayRules.shouldShowImeFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS - 1L,
                imeVisible = false
            )
        )
    }

    @Test
    fun `键盘可见时不判降级`() {
        assertFalse(
            OverlayRules.shouldShowImeFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = true
            )
        )
    }

    @Test
    fun `等够时间仍看不到键盘时给出兜底入口`() {
        assertTrue(
            OverlayRules.shouldShowImeFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = false
            )
        )
    }

    @Test
    fun `IME 降级延迟是一秒半`() {
        assertEquals(1_500L, OverlayRules.IME_DETECT_DELAY_MS)
    }

    // ---- 降级发通知（工单 §三 / §七）----

    @Test
    fun `悬浮窗显示成功时不降级发通知`() {
        assertFalse(OverlayRules.shouldFallbackToNotification(true))
    }

    @Test
    fun `悬浮窗显示失败时必须降级发通知`() {
        assertTrue(OverlayRules.shouldFallbackToNotification(false))
    }

    // ---- 退货后的强制断会话（规格 D3）----

    @Test
    fun `断会话后不残留会话数据`() {
        val before = TrackerState(
            currentPkg = "com.example.app",
            isManaged = true,
            sessionStartMs = 1_000L,
            lastTickMs = 2_000L,
            sessionSeconds = 300L,
            awaySinceMs = 0L
        )
        val after = OverlayRules.disconnectSession(before, nowMs = 5_000L)
        assertEquals(null, after.currentPkg)
        assertFalse(after.isManaged)
        assertEquals(0L, after.sessionStartMs)
        assertEquals(0L, after.sessionSeconds)
        assertEquals(0L, after.awaySinceMs)
        assertEquals(5_000L, after.lastTickMs)
    }

    @Test
    fun `断会话后再次进入被管控应用算新会话`() {
        val managed = setOf("com.example.app")
        val before = TrackerState(
            currentPkg = "com.example.app",
            isManaged = true,
            sessionStartMs = 1_000L,
            lastTickMs = 2_000L,
            sessionSeconds = 300L
        )
        val disconnected = OverlayRules.disconnectSession(before, nowMs = 5_000L)
        val next = SessionTracker.onForeground(disconnected, "com.example.app", 6_000L, managed)
        assertTrue(next.isManaged)
        assertEquals(6_000L, next.sessionStartMs)
        assertEquals(0L, next.sessionSeconds)
        assertTrue(SessionTracker.isNewSession(disconnected, next))
    }

    @Test
    fun `不断会话时再次进入不算新会话`() {
        val managed = setOf("com.example.app")
        val before = TrackerState(
            currentPkg = "com.example.app",
            isManaged = true,
            sessionStartMs = 1_000L,
            lastTickMs = 2_000L,
            sessionSeconds = 300L
        )
        val next = SessionTracker.onForeground(before, "com.example.app", 6_000L, managed)
        assertFalse(SessionTracker.isNewSession(before, next))
    }

    // ---- 文案（工单 §五）----

    @Test
    fun `票面文案固定`() {
        assertEquals("时间小票", OverlayRules.ticketTitle())
        assertEquals("撕票 · 赊账 5 分钟", OverlayRules.tornButtonText(5))
        assertEquals("退货 · 回去学习", OverlayRules.refundButtonText())
        assertEquals("还差 2 个字", OverlayRules.noteMissingText(2))
        assertEquals("还差 1 个字", OverlayRules.noteMissingText(0))
        assertEquals("已达标 · 6 字", OverlayRules.noteOkText(6))
        assertEquals("键盘没出来？点这里写备注", OverlayRules.imeFallbackText())
    }

    @Test
    fun `票面布局常量`() {
        assertEquals(0.12f, OverlayRules.TICKET_TOP_FRACTION, 0.0001f)
        assertEquals(0.70f, OverlayRules.TICKET_MAX_HEIGHT_FRACTION, 0.0001f)
        assertTrue(OverlayRules.SCRIM_ALPHA in 0.0f..1.0f)
    }
}
