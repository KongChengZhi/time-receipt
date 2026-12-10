package com.timereceipt.app.overlay

import com.timereceipt.app.service.OverlayServiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「撕票 → 前台撕票页」链路的单测（波次 3 · W15，2026-12-07 真机 P0 → 路线 D）。
 *
 * 路线 D：浮窗**不做输入**（HyperOS 不给无障碍悬浮窗 IME 输入），浮窗只做决策；
 * 「撕票」= 撤窗 → 前台撕票页写备注并赊账，**同时**发一条通知兜底
 * （通知兜底优先，复核报告 P1-2 的约定落实到主路径）。
 *
 * 既有 293 例的期望**一条未改**，本文件只补新增链路的覆盖。
 */
class OverlayTearPlanTest {

    // ---- 步骤顺序（通知兜底优先）----

    @Test
    fun `撕票链顺序是通知优先撤窗再拉撕票页`() {
        assertEquals(
            listOf(
                OverlayTearPlan.Step.POST_NOTIFICATION,
                OverlayTearPlan.Step.REMOVE_OVERLAY,
                OverlayTearPlan.Step.OPEN_CREDIT_ACTIVITY
            ),
            OverlayTearPlan.stepOrder()
        )
    }

    @Test
    fun `通知一定排在撤窗与拉起撕票页之前`() {
        val steps = OverlayTearPlan.stepOrder()
        assertEquals(OverlayTearPlan.Step.POST_NOTIFICATION, steps.first())
        assertTrue(
            steps.indexOf(OverlayTearPlan.Step.POST_NOTIFICATION) <
                steps.indexOf(OverlayTearPlan.Step.REMOVE_OVERLAY)
        )
        assertTrue(
            steps.indexOf(OverlayTearPlan.Step.REMOVE_OVERLAY) <
                steps.indexOf(OverlayTearPlan.Step.OPEN_CREDIT_ACTIVITY)
        )
    }

    @Test
    fun `撕票链恰好三步`() {
        assertEquals(3, OverlayTearPlan.stepOrder().size)
    }

    @Test
    fun `撕票链顺序与服务侧执行真源一致`() {
        val overlaySide = OverlayTearPlan.stepOrder()
        val serviceSide = OverlayServiceRules.tearToNotePageSteps()
        assertEquals(serviceSide.size, overlaySide.size)
        assertEquals(OverlayServiceRules.TearToNotePageStep.POST_NOTIFICATION, serviceSide[0])
        assertEquals(OverlayServiceRules.TearToNotePageStep.REMOVE_OVERLAY, serviceSide[1])
        assertEquals(OverlayServiceRules.TearToNotePageStep.OPEN_CREDIT_ACTIVITY, serviceSide[2])
    }

    // ---- 票面文案（路线 D：无输入框，诚实说明）----

    @Test
    fun `主按钮文案是撕票写备注赊账`() {
        assertEquals("撕票 · 写备注赊账", OverlayRules.notePageTornButtonText())
    }

    @Test
    fun `票面说明备注写在下一页写完才放行`() {
        assertEquals("备注要写在下一页；写完才放行。", OverlayRules.notePageHintText())
    }

    @Test
    fun `票面说明时长会带到下一页`() {
        assertEquals("时长会带到下一页，下一页也能改。", OverlayRules.durationCarryText())
    }

    @Test
    fun `票尾说明写出撕票与退货的后果`() {
        val text = OverlayRules.tearFooterText(10)
        assertTrue(text.contains("10 分钟"))
        assertTrue(text.contains("不再提醒"))
        assertTrue(text.contains("回桌面"))
    }

    @Test
    fun `次按钮文案是退货回去学习`() {
        assertEquals("退货 · 回去学习", OverlayRules.refundButtonText())
    }

    // ---- 撤窗原因：去撕票页此刻不写单 ----

    @Test
    fun `去撕票页此刻不写单`() {
        assertEquals(
            OverlayRules.LedgerEffect.NONE,
            OverlayRules.ledgerEffect(OverlayRules.RemovalReason.TORN_TO_NOTE_PAGE)
        )
    }

    @Test
    fun `撕票页写入的仍是赊账单并设宽限`() {
        assertEquals(
            OverlayRules.LedgerEffect.WRITE_CREDIT_AND_SET_GRACE,
            OverlayRules.ledgerEffect(OverlayRules.RemovalReason.TORN)
        )
    }

    // ---- 票面字段纯函数 ----

    @Test
    fun `商品行是应用名与会话时长`() {
        assertEquals("抖音 · 12 分钟", OverlayTearPlan.productValue("抖音", 720L))
    }

    @Test
    fun `应付行是数字与单位名`() {
        assertEquals("24 个单词", OverlayTearPlan.dueValue(24, "个单词"))
    }

    @Test
    fun `赊账时长选项文案`() {
        assertEquals("5 分钟", OverlayTearPlan.graceValue(5))
        assertEquals("30 分钟", OverlayTearPlan.graceValue(30))
    }

    @Test
    fun `商品行无障碍描述含应用名`() {
        assertTrue(OverlayTearPlan.productDescription("抖音", 720L).contains("抖音"))
    }

    @Test
    fun `应付行无障碍描述含应付与单位`() {
        assertEquals("应付 24 个单词", OverlayTearPlan.dueDescription(24, "个单词"))
    }
}
