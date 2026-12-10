package com.timereceipt.app.service

import com.timereceipt.app.overlay.OverlayTearPlan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「撕票 → 前台撕票页」执行链的**服务侧**单测（波次 3 · W15，路线 D）。
 *
 * 路线 D：浮窗不做输入，「撕票」= 撤窗 → 前台撕票页写备注并赊账，
 * 同时发一条通知兜底（**通知兜底优先**：先保证用户有一条能走的路）。
 *
 * 既有 293 例的期望**一条未改**，本文件只补新链路的覆盖。
 */
class OverlayTearStepsTest {

    @Test
    fun `撕票链顺序是通知优先`() {
        assertEquals(
            listOf(
                OverlayServiceRules.TearToNotePageStep.POST_NOTIFICATION,
                OverlayServiceRules.TearToNotePageStep.REMOVE_OVERLAY,
                OverlayServiceRules.TearToNotePageStep.OPEN_CREDIT_ACTIVITY
            ),
            OverlayServiceRules.tearToNotePageSteps()
        )
    }

    @Test
    fun `通知一定排在撤窗与拉起撕票页之前`() {
        val steps = OverlayServiceRules.tearToNotePageSteps()
        assertEquals(OverlayServiceRules.TearToNotePageStep.POST_NOTIFICATION, steps.first())
        assertTrue(
            steps.indexOf(OverlayServiceRules.TearToNotePageStep.POST_NOTIFICATION) <
                steps.indexOf(OverlayServiceRules.TearToNotePageStep.REMOVE_OVERLAY)
        )
        assertTrue(
            steps.indexOf(OverlayServiceRules.TearToNotePageStep.REMOVE_OVERLAY) <
                steps.indexOf(OverlayServiceRules.TearToNotePageStep.OPEN_CREDIT_ACTIVITY)
        )
    }

    @Test
    fun `撕票链恰好三步`() {
        assertEquals(3, OverlayServiceRules.tearToNotePageSteps().size)
    }

    @Test
    fun `新旧两条链的顺序一致`() {
        val newChain = OverlayServiceRules.tearToNotePageSteps().map { it.name }
        val oldChain = OverlayServiceRules.imeFallbackSteps().map { it.name }
        assertEquals(oldChain, newChain)
    }

    @Test
    fun `撕票链与浮窗侧镜像顺序一致`() {
        val overlaySide = OverlayTearPlan.stepOrder().map { it.name }
        val serviceSide = OverlayServiceRules.tearToNotePageSteps().map { it.name }
        assertEquals(serviceSide, overlaySide)
    }
}
