package com.timereceipt.app.overlay

import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.service.OverlayServiceRules
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「浮窗内直接撕票」的纯判定单测（波次 3 · W17，2026-12-07 真机 P0 的正解）。
 *
 * 覆盖：备注有效性 → 撕票按钮文案与启用、步骤顺序（写单 → 宽限 → 撤窗）、
 * 浮窗内撕票的账本副作用（单据草稿）、时长透传缺省值。
 *
 * 既有 325 例的期望**一条未改**，本文件只补新增链路的覆盖。
 */
class OverlayInlineTearTest {

    private fun request() = OverlayRequest(
        pkg = "com.tencent.mobileqq",
        appLabel = "QQ",
        trigger = TriggerType.OPEN_APP,
        sessionSeconds = 720L,
        appTodaySeconds = 1800L,
        dailyLimitMinutes = 60,
        sessionLimitMinutes = 30,
        unitsPerHour = 40,
        unitName = "个单词",
        subjectName = "背单词"
    )

    // ---- 步骤顺序：先落账、再放行 ----

    @Test
    fun `浮窗内撕票的顺序是写单设宽限撤通知撤窗`() {
        assertEquals(
            listOf(
                OverlayInlineTear.Step.WRITE_CREDIT,
                OverlayInlineTear.Step.SET_GRACE,
                OverlayInlineTear.Step.CANCEL_NOTIFICATION,
                OverlayInlineTear.Step.REMOVE_OVERLAY
            ),
            OverlayInlineTear.steps()
        )
    }

    @Test
    fun `写单一定排在宽限之前`() {
        val steps = OverlayInlineTear.steps()
        assertTrue(
            steps.indexOf(OverlayInlineTear.Step.WRITE_CREDIT) <
                steps.indexOf(OverlayInlineTear.Step.SET_GRACE)
        )
    }

    @Test
    fun `宽限一定排在撤窗之前`() {
        val steps = OverlayInlineTear.steps()
        assertTrue(
            steps.indexOf(OverlayInlineTear.Step.SET_GRACE) <
                steps.indexOf(OverlayInlineTear.Step.REMOVE_OVERLAY)
        )
    }

    @Test
    fun `撤通知排在撤窗之前`() {
        val steps = OverlayInlineTear.steps()
        assertTrue(
            steps.indexOf(OverlayInlineTear.Step.CANCEL_NOTIFICATION) <
                steps.indexOf(OverlayInlineTear.Step.REMOVE_OVERLAY)
        )
    }

    @Test
    fun `浮窗侧与服务侧的步骤顺序镜像一致`() {
        val overlaySide = OverlayInlineTear.steps().map { it.name }
        val serviceSide = OverlayServiceRules.inlineTearSteps().map { it.name }
        assertEquals(serviceSide, overlaySide)
    }

    // ---- 备注有效性 → 撕票按钮启用 ----

    @Test
    fun `备注不足四个字不能撕`() {
        assertFalse(OverlayInlineTear.canTear(""))
        assertFalse(OverlayInlineTear.canTear("abc"))
        assertFalse(OverlayInlineTear.canTear("  ab  "))
    }

    @Test
    fun `备注满四个字可以撕`() {
        assertTrue(OverlayInlineTear.canTear("abcd"))
        assertTrue(OverlayInlineTear.canTear("  abcd  "))
        assertTrue(OverlayInlineTear.canTear("期末再看"))
    }

    @Test
    fun `不足时算出还差几个字`() {
        assertEquals(4, OverlayInlineTear.missingChars(""))
        assertEquals(1, OverlayInlineTear.missingChars("abc"))
        assertEquals(0, OverlayInlineTear.missingChars("abcd"))
    }

    @Test
    fun `不足时提示还差几个字`() {
        assertEquals("还差 4 个字", OverlayInlineTear.noteStatusText(""))
        assertEquals("还差 1 个字", OverlayInlineTear.noteStatusText("abc"))
    }

    @Test
    fun `达标时提示已达标`() {
        assertEquals("已达标 · 4 字", OverlayInlineTear.noteStatusText("abcd"))
        assertEquals("已达标 · 4 字", OverlayInlineTear.noteStatusText("期末再看"))
    }

    // ---- 票面文案 ----

    @Test
    fun `主按钮文案是撕票赊账N分钟`() {
        assertEquals("撕票 · 赊账 30 分钟", OverlayInlineTear.tearButtonText(30))
        assertEquals("撕票 · 赊账 5 分钟", OverlayInlineTear.tearButtonText(5))
    }

    @Test
    fun `备注区说明写出最少字数`() {
        val hint = OverlayInlineTear.noteAreaHint()
        assertTrue(hint.contains("4"))
        assertTrue(hint.contains("备注"))
    }

    @Test
    fun `时长说明指向下面的三选一`() {
        assertTrue(OverlayInlineTear.durationHint().contains("时长"))
    }

    // ---- 账本副作用（单据草稿）----

    @Test
    fun `浮窗内撕票写的是赊账单`() {
        val receipt = OverlayInlineTear.receiptDraft(request(), "期末再看", 30, 1_700_000_000_000L)
        assertEquals(ReceiptKind.CREDIT, receipt.kind)
    }

    @Test
    fun `单据内容与票面口径一致`() {
        val receipt = OverlayInlineTear.receiptDraft(request(), "期末再看", 30, 1_700_000_000_000L)
        assertEquals("com.tencent.mobileqq", receipt.pkg)
        assertEquals("QQ", receipt.appLabel)
        assertEquals(30, receipt.minutes)
        assertEquals(TriggerType.OPEN_APP, receipt.trigger)
        assertEquals(1_700_000_000_000L, receipt.id)
        assertEquals(1_700_000_000_000L, receipt.timestamp)
        // 应付口径与 OverlayRules.dueUnitsForMinutes 相同（票面与落库一致）
        assertEquals(OverlayRules.dueUnitsForMinutes(30, 40), receipt.dueUnits)
    }

    @Test
    fun `单据里的备注去掉首尾空格`() {
        val receipt = OverlayInlineTear.receiptDraft(request(), "  期末再看  ", 10, 1L)
        assertEquals("期末再看", receipt.note)
    }

    // ---- 时长透传缺省值 ----

    @Test
    fun `没带时长时用缺省值`() {
        assertEquals(
            5,
            OverlayInlineTear.resolveGraceMinutes(
                extra = null,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
    }

    @Test
    fun `带合法时长时预选该时长`() {
        assertEquals(
            30,
            OverlayInlineTear.resolveGraceMinutes(
                extra = 30,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
        assertEquals(
            10,
            OverlayInlineTear.resolveGraceMinutes(
                extra = 10,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
    }

    @Test
    fun `带非法时长时退回缺省值`() {
        assertEquals(
            5,
            OverlayInlineTear.resolveGraceMinutes(
                extra = 7,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
        assertEquals(
            5,
            OverlayInlineTear.resolveGraceMinutes(
                extra = 0,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
        assertEquals(
            5,
            OverlayInlineTear.resolveGraceMinutes(
                extra = -1,
                options = listOf(5, 10, 30),
                defaultMinutes = 5
            )
        )
    }

    @Test
    fun `缺省时长就是赊账选项里的第一个`() {
        assertEquals(
            OverlayRules.defaultGraceMinutes(),
            OverlayInlineTear.resolveGraceMinutes(
                extra = null,
                options = OverlayRules.graceOptionsMinutes(),
                defaultMinutes = OverlayRules.defaultGraceMinutes()
            )
        )
    }
}
