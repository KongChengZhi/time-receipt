package com.timereceipt.app.overlay

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 提醒方式**执行计划**的单测（波次 3 · W14，2026-12-07 真机 P1）。
 *
 * 背景：真机实测「仅通知」模式 + 未授予 POST_NOTIFICATIONS 时，
 * 服务日志 `notifications disabled; reminder skipped pkg=com.tencent.mobileqq` ——
 * 既不弹窗也不发通知，用户彻底失联。
 *
 * 现在分流是纯函数（[OverlayRules.deliveryPlan]），语义：
 * - 硬拦截（overlay）→ 弹拦截页（不依赖通知权限）；
 * - 仅通知 + 通知可用 → 只发通知；
 * - 仅通知 + 通知不可用 → **降级弹拦截页**（不静默）。
 */
class OverlayDeliveryPlanTest {

    @Test
    fun `默认提醒方式走硬拦截`() {
        assertEquals(
            OverlayRules.DeliveryPlan.OVERLAY,
            OverlayRules.deliveryPlan(null, notificationsEnabled = true)
        )
    }

    @Test
    fun `脏数据按硬拦截处理而不是静默失联`() {
        assertEquals(
            OverlayRules.DeliveryPlan.OVERLAY,
            OverlayRules.deliveryPlan("garbage", notificationsEnabled = true)
        )
        assertEquals(
            OverlayRules.DeliveryPlan.OVERLAY,
            OverlayRules.deliveryPlan("", notificationsEnabled = false)
        )
    }

    @Test
    fun `仅通知且通知可用时只发通知`() {
        assertEquals(
            OverlayRules.DeliveryPlan.NOTIFY,
            OverlayRules.deliveryPlan(OverlayRules.DELIVERY_NOTIFY, notificationsEnabled = true)
        )
    }

    @Test
    fun `仅通知但通知不可用时降级为拦截页`() {
        assertEquals(
            OverlayRules.DeliveryPlan.OVERLAY_FALLBACK_FROM_NOTIFY,
            OverlayRules.deliveryPlan(OverlayRules.DELIVERY_NOTIFY, notificationsEnabled = false)
        )
    }

    @Test
    fun `硬拦截不受通知权限影响`() {
        assertEquals(
            OverlayRules.DeliveryPlan.OVERLAY,
            OverlayRules.deliveryPlan(OverlayRules.DELIVERY_OVERLAY, notificationsEnabled = false)
        )
    }

    @Test
    fun `只有纯仅通知计划不弹拦截页`() {
        assertTrue(OverlayRules.isOverlayPlan(OverlayRules.DeliveryPlan.OVERLAY))
        assertFalse(OverlayRules.isOverlayPlan(OverlayRules.DeliveryPlan.NOTIFY))
        // 降级计划也要弹（否则又变回静默失联）
        assertTrue(OverlayRules.isOverlayPlan(OverlayRules.DeliveryPlan.OVERLAY_FALLBACK_FROM_NOTIFY))
    }

    @Test
    fun `执行计划与提醒方式解析口径一致`() {
        listOf(null, "", "garbage", OverlayRules.DELIVERY_OVERLAY).forEach { raw ->
            assertEquals(
                "raw=$raw",
                OverlayRules.Delivery.OVERLAY,
                OverlayRules.deliveryOf(raw)
            )
        }
        assertEquals(
            OverlayRules.Delivery.NOTIFY,
            OverlayRules.deliveryOf(OverlayRules.DELIVERY_NOTIFY)
        )
    }
}
