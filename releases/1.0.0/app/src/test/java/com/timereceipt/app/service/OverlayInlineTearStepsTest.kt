package com.timereceipt.app.service

import com.timereceipt.app.overlay.OverlayInlineTear
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「浮窗内直接撕票」执行链的**服务侧**单测（波次 3 · W17）。
 *
 * 顺序：**写 CREDIT 单 → 设宽限 → 撤通知 → 撤窗**（先落账、再放行）。
 * 写单失败 → 中止并复位动作守卫（允许重试），窗口不撤。
 *
 * 既有 325 例的期望**一条未改**，本文件只补新链路的覆盖。
 */
class OverlayInlineTearStepsTest {

    @Test
    fun `浮窗内撕票链顺序是写单设宽限撤通知撤窗`() {
        assertEquals(
            listOf(
                OverlayServiceRules.InlineTearStep.WRITE_CREDIT,
                OverlayServiceRules.InlineTearStep.SET_GRACE,
                OverlayServiceRules.InlineTearStep.CANCEL_NOTIFICATION,
                OverlayServiceRules.InlineTearStep.REMOVE_OVERLAY
            ),
            OverlayServiceRules.inlineTearSteps()
        )
    }

    @Test
    fun `写单排在宽限之前宽限排在撤窗之前`() {
        val steps = OverlayServiceRules.inlineTearSteps()
        assertTrue(
            steps.indexOf(OverlayServiceRules.InlineTearStep.WRITE_CREDIT) <
                steps.indexOf(OverlayServiceRules.InlineTearStep.SET_GRACE)
        )
        assertTrue(
            steps.indexOf(OverlayServiceRules.InlineTearStep.SET_GRACE) <
                steps.indexOf(OverlayServiceRules.InlineTearStep.REMOVE_OVERLAY)
        )
    }

    @Test
    fun `链子恰好四步`() {
        assertEquals(4, OverlayServiceRules.inlineTearSteps().size)
    }

    @Test
    fun `与浮窗侧镜像顺序一致`() {
        assertEquals(
            OverlayInlineTear.steps().map { it.name },
            OverlayServiceRules.inlineTearSteps().map { it.name }
        )
    }

    @Test
    fun `写单失败要复位动作守卫允许重试`() {
        assertTrue(OverlayServiceRules.shouldResetActionGuard(writeSucceeded = false))
    }
}
