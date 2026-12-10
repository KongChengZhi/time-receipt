package com.timereceipt.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 服务侧悬浮窗链路纯判定的单测（波次 2 复核 P1-1 / P1-2 / P2-1 / P3-5）。
 *
 * [OverlayServiceRules] 零 Android / 零 Compose 依赖，可直接 JVM 单测。
 */
class OverlayServiceRulesTest {

    // ---- IME 降级链（复核 P1-2：通知兜底优先）----

    @Test
    fun `IME 降级链顺序是通知优先`() {
        assertEquals(
            listOf(
                OverlayServiceRules.ImeFallbackStep.POST_NOTIFICATION,
                OverlayServiceRules.ImeFallbackStep.REMOVE_OVERLAY,
                OverlayServiceRules.ImeFallbackStep.OPEN_CREDIT_ACTIVITY
            ),
            OverlayServiceRules.imeFallbackSteps()
        )
    }

    @Test
    fun `通知一定排在撤窗与拉起撕票页之前`() {
        val steps = OverlayServiceRules.imeFallbackSteps()
        assertEquals(
            OverlayServiceRules.ImeFallbackStep.POST_NOTIFICATION,
            steps.first()
        )
        assertTrue(
            steps.indexOf(OverlayServiceRules.ImeFallbackStep.POST_NOTIFICATION) <
                steps.indexOf(OverlayServiceRules.ImeFallbackStep.REMOVE_OVERLAY)
        )
        assertTrue(
            steps.indexOf(OverlayServiceRules.ImeFallbackStep.REMOVE_OVERLAY) <
                steps.indexOf(OverlayServiceRules.ImeFallbackStep.OPEN_CREDIT_ACTIVITY)
        )
    }

    @Test
    fun `降级链恰好三步`() {
        assertEquals(3, OverlayServiceRules.imeFallbackSteps().size)
    }

    // ---- 弹窗前置复核（复核 P1-1）----

    @Test
    fun `服务活着且宿主可用时允许弹窗`() {
        assertTrue(OverlayServiceRules.mayAttemptOverlay(hostAvailable = true, serviceAlive = true))
    }

    @Test
    fun `宿主不可用时不弹窗`() {
        assertFalse(OverlayServiceRules.mayAttemptOverlay(hostAvailable = false, serviceAlive = true))
    }

    @Test
    fun `服务已断开时不弹窗`() {
        assertFalse(OverlayServiceRules.mayAttemptOverlay(hostAvailable = true, serviceAlive = false))
    }

    @Test
    fun `服务已断开且宿主不可用时不弹窗`() {
        assertFalse(OverlayServiceRules.mayAttemptOverlay(hostAvailable = false, serviceAlive = false))
    }

    // ---- 写单失败可重试（复核 P2-1）----

    @Test
    fun `写单失败时复位动作守卫`() {
        assertTrue(OverlayServiceRules.shouldResetActionGuard(writeSucceeded = false))
    }

    @Test
    fun `写单成功时不复位动作守卫`() {
        assertFalse(OverlayServiceRules.shouldResetActionGuard(writeSucceeded = true))
    }

    // ---- 冷却回滚（复核 P3-5）----

    @Test
    fun `通知发失败时回滚到写入前的冷却值`() {
        assertEquals(
            1_234L,
            OverlayServiceRules.rollbackCooldown(previousRemindedAtMs = 1_234L, wroteCooldown = true)
        )
    }

    @Test
    fun `没写过冷却时不需要回滚`() {
        assertNull(
            OverlayServiceRules.rollbackCooldown(previousRemindedAtMs = 1_234L, wroteCooldown = false)
        )
    }

    @Test
    fun `从未提醒过时回滚值是零`() {
        assertEquals(
            0L,
            OverlayServiceRules.rollbackCooldown(previousRemindedAtMs = 0L, wroteCooldown = true)
        )
    }
}
