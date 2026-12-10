package com.timereceipt.app.overlay

import com.timereceipt.app.service.OverlayServiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 备注输入路径判定的单测（波次 3 · W14，2026-12-07 真机 P0）。
 *
 * 真机现象：浮层里的平台 EditText（AndroidView 承载）不消费触摸 → 事件穿透到下层 App，
 * 键盘从未服务过我们的输入框。输入区已改成 Compose 原生 BasicTextField，
 * 这里覆盖「键盘能不能用 → 走哪条路径」与兜底链顺序。
 */
class OverlayInputPlanTest {

    @Test
    fun `键盘可见时走浮窗内直接输入`() {
        assertEquals(
            OverlayInputPlan.Path.INLINE,
            OverlayInputPlan.choosePath(imeVisible = true)
        )
    }

    @Test
    fun `键盘不可见时走完整撕票页降级`() {
        assertEquals(
            OverlayInputPlan.Path.FALLBACK_NOTE_PAGE,
            OverlayInputPlan.choosePath(imeVisible = false)
        )
    }

    @Test
    fun `没获得焦点时不展示兜底告警`() {
        assertFalse(
            OverlayInputPlan.shouldOfferFallback(
                focused = false,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = false
            )
        )
    }

    @Test
    fun `等待时间不足时不展示兜底告警`() {
        assertFalse(
            OverlayInputPlan.shouldOfferFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS - 1L,
                imeVisible = false
            )
        )
    }

    @Test
    fun `键盘可见时不展示兜底告警`() {
        assertFalse(
            OverlayInputPlan.shouldOfferFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = true
            )
        )
    }

    @Test
    fun `等够时间仍看不到键盘时展示兜底告警`() {
        assertTrue(
            OverlayInputPlan.shouldOfferFallback(
                focused = true,
                waitedMs = OverlayRules.IME_DETECT_DELAY_MS,
                imeVisible = false
            )
        )
    }

    @Test
    fun `兜底链顺序是先发通知再撤窗最后拉撕票页`() {
        assertEquals(
            listOf(
                OverlayInputPlan.FallbackStep.POST_NOTIFICATION,
                OverlayInputPlan.FallbackStep.REMOVE_OVERLAY,
                OverlayInputPlan.FallbackStep.OPEN_CREDIT_ACTIVITY
            ),
            OverlayInputPlan.fallbackStepOrder()
        )
    }

    @Test
    fun `兜底链顺序与服务侧执行真源一致`() {
        val overlaySide = OverlayInputPlan.fallbackStepOrder()
        val serviceSide = OverlayServiceRules.imeFallbackSteps()
        assertEquals(serviceSide.size, overlaySide.size)
        assertEquals(
            OverlayServiceRules.ImeFallbackStep.POST_NOTIFICATION,
            serviceSide[0]
        )
        assertEquals(
            OverlayServiceRules.ImeFallbackStep.REMOVE_OVERLAY,
            serviceSide[1]
        )
        assertEquals(
            OverlayServiceRules.ImeFallbackStep.OPEN_CREDIT_ACTIVITY,
            serviceSide[2]
        )
    }
}
