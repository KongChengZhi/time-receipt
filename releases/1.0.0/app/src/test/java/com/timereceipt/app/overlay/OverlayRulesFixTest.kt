package com.timereceipt.app.overlay

import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.ReminderGate
import com.timereceipt.app.domain.ReminderTitles
import com.timereceipt.app.domain.TriggerType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮窗纯判定的**补充**单测（波次 2 复核 P2-3 / P2-5 / P3-1 / P2-2）。
 *
 * 与既有的 OverlayRulesTest 分开成文件：既有 239 例的期望**一条不改**，
 * 本文件只补新增判定的覆盖。
 */
class OverlayRulesFixTest {

    // ---- P3-1：提醒方式字面量不再硬编码 ----

    @Test
    fun `硬拦截取值与 Settings 一致`() {
        assertEquals(Settings.DELIVERY_OVERLAY, OverlayRules.DELIVERY_OVERLAY)
        assertEquals("overlay", OverlayRules.DELIVERY_OVERLAY)
    }

    @Test
    fun `仅通知取值与 Settings 一致`() {
        assertEquals(Settings.DELIVERY_NOTIFY, OverlayRules.DELIVERY_NOTIFY)
        assertEquals("notify", OverlayRules.DELIVERY_NOTIFY)
    }

    @Test
    fun `两个取值仍然可被解析成对应方式`() {
        assertEquals(OverlayRules.Delivery.OVERLAY, OverlayRules.deliveryOf(OverlayRules.DELIVERY_OVERLAY))
        assertEquals(OverlayRules.Delivery.NOTIFY, OverlayRules.deliveryOf(OverlayRules.DELIVERY_NOTIFY))
    }

    // ---- P2-2：worker 线程阻塞上限 < 1 秒 ----

    @Test
    fun `弹窗等待上限小于一秒`() {
        assertTrue(
            "worker 线程阻塞上限必须小于 1 秒，实际=${OverlayRules.OVERLAY_SHOW_TIMEOUT_MS}ms",
            OverlayRules.OVERLAY_SHOW_TIMEOUT_MS < 1_000L
        )
    }

    @Test
    fun `弹窗等待上限是八百毫秒`() {
        assertEquals(800L, OverlayRules.OVERLAY_SHOW_TIMEOUT_MS)
    }

    // ---- P2-3：免打扰判定与 ReminderGate 同一实现 ----

    @Test
    fun `宽限期判定与 ReminderGate 同口径`() {
        assertEquals(
            ReminderGate.isSuppressed(1_000L, 5_000L, 0L),
            OverlayRules.isSuppressed(1_000L, 5_000L, 0L)
        )
        assertEquals(
            ReminderGate.isSuppressed(6_000L, 5_000L, 0L),
            OverlayRules.isSuppressed(6_000L, 5_000L, 0L)
        )
    }

    @Test
    fun `冷却期判定与 ReminderGate 同口径`() {
        assertEquals(
            ReminderGate.isSuppressed(10_000L, 0L, 9_000L),
            OverlayRules.isSuppressed(10_000L, 0L, 9_000L)
        )
        assertEquals(
            ReminderGate.isSuppressed(70_000L, 0L, 9_000L),
            OverlayRules.isSuppressed(70_000L, 0L, 9_000L)
        )
    }

    // ---- P2-5：标题口径单一真源 ----

    @Test
    fun `票面标题与 ReminderTitles 同口径一刚打开`() {
        assertEquals(
            ReminderTitles.title(TriggerType.OPEN_APP, "抖音", 0L, 90, 20),
            OverlayRules.triggerTitle(TriggerType.OPEN_APP, "抖音", 0L, 0L, 90, 20)
        )
    }

    @Test
    fun `票面标题与 ReminderTitles 同口径一已消费`() {
        assertEquals(
            ReminderTitles.title(TriggerType.OPEN_APP, "抖音", 720L, 90, 20),
            OverlayRules.triggerTitle(TriggerType.OPEN_APP, "抖音", 720L, 60L, 90, 20)
        )
    }

    @Test
    fun `票面标题与 ReminderTitles 同口径一单笔限额`() {
        assertEquals(
            ReminderTitles.title(TriggerType.SESSION_LIMIT, "抖音", 600L, 90, 20),
            OverlayRules.triggerTitle(TriggerType.SESSION_LIMIT, "抖音", 600L, 1200L, 90, 20)
        )
    }

    @Test
    fun `票面标题与 ReminderTitles 同口径一今日额度`() {
        assertEquals(
            ReminderTitles.title(TriggerType.DAILY_LIMIT, "抖音", 5400L, 90, 20),
            OverlayRules.triggerTitle(TriggerType.DAILY_LIMIT, "抖音", 5400L, 600L, 90, 20)
        )
    }
}
