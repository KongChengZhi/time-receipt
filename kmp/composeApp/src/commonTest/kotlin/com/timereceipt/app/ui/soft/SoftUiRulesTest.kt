package com.timereceipt.app.ui.soft

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 形态 2 · 界面纯规则的单测。
 *
 * 覆盖：计划文本合法性、划走率展示格式、时段（含跨零点）判定、
 * 本地时间换算、计划状态映射、语气与结果文案。
 */
class SoftUiRulesTest {

    // ── 计划文本 ──────────────────────────────────────────────

    @Test
    fun `计划文本为空_不合法`() {
        assertNotNull(SoftUiRules.planTextError(""))
        assertFalse(SoftUiRules.isPlanTextValid(""))
    }

    @Test
    fun `计划文本只有空白_不合法`() {
        assertNotNull(SoftUiRules.planTextError("   "))
        assertFalse(SoftUiRules.isPlanTextValid("  \t "))
    }

    @Test
    fun `计划文本正常_合法`() {
        assertNull(SoftUiRules.planTextError("先把这页做完"))
        assertTrue(SoftUiRules.isPlanTextValid("先把这页做完"))
    }

    @Test
    fun `计划文本首尾空格_算合法`() {
        assertNull(SoftUiRules.planTextError("  背单词  "))
    }

    @Test
    fun `计划文本正好四十字_合法`() {
        val text = "字".repeat(40)
        assertEquals(40, text.length)
        assertNull(SoftUiRules.planTextError(text))
    }

    @Test
    fun `计划文本超过四十字_不合法`() {
        val text = "字".repeat(41)
        assertNotNull(SoftUiRules.planTextError(text))
    }

    // ── 划走率 ────────────────────────────────────────────────

    @Test
    fun `划走率为零_显示零百分比`() {
        assertEquals("0%", SoftUiRules.dismissRateText(0f))
    }

    @Test
    fun `划走率四舍五入到整数百分比`() {
        assertEquals("42%", SoftUiRules.dismissRateText(0.42f))
        assertEquals("43%", SoftUiRules.dismissRateText(0.426f))
        assertEquals("100%", SoftUiRules.dismissRateText(1f))
    }

    @Test
    fun `划走率越界_夹到零到一`() {
        assertEquals("0%", SoftUiRules.dismissRateText(-0.3f))
        assertEquals("100%", SoftUiRules.dismissRateText(1.8f))
    }

    // ── 时段 ──────────────────────────────────────────────────

    @Test
    fun `小时格式补零`() {
        assertEquals("00:00", SoftUiRules.hourText(0))
        assertEquals("09:00", SoftUiRules.hourText(9))
        assertEquals("23:00", SoftUiRules.hourText(23))
    }

    @Test
    fun `小时越界_按二十四小时环绕`() {
        assertEquals("01:00", SoftUiRules.hourText(25))
        assertEquals("23:00", SoftUiRules.hourText(-1))
    }

    @Test
    fun `普通时段不标跨夜`() {
        assertEquals("09:00–18:00", SoftUiRules.hourRangeText(9, 18))
        assertFalse(SoftUiRules.crossesMidnight(9, 18))
    }

    @Test
    fun `跨零点时段标跨夜`() {
        assertEquals("22:00–03:00（跨夜）", SoftUiRules.hourRangeText(22, 3))
        assertTrue(SoftUiRules.crossesMidnight(22, 3))
    }

    @Test
    fun `普通时段落在闭区间内`() {
        assertTrue(SoftUiRules.isHourInPlan(9, 12, 9))
        assertTrue(SoftUiRules.isHourInPlan(9, 12, 12))
        assertFalse(SoftUiRules.isHourInPlan(9, 12, 8))
        assertFalse(SoftUiRules.isHourInPlan(9, 12, 13))
    }

    @Test
    fun `跨零点时段覆盖头尾`() {
        assertTrue(SoftUiRules.isHourInPlan(22, 3, 23))
        assertTrue(SoftUiRules.isHourInPlan(22, 3, 0))
        assertTrue(SoftUiRules.isHourInPlan(22, 3, 3))
        assertFalse(SoftUiRules.isHourInPlan(22, 3, 12))
    }

    @Test
    fun `起止相同_只命中这一个小时`() {
        assertTrue(SoftUiRules.isHourInPlan(10, 10, 10))
        assertFalse(SoftUiRules.isHourInPlan(10, 10, 11))
    }

    // ── 时间换算 ──────────────────────────────────────────────

    @Test
    fun `当前小时按本地偏移算`() {
        // 1970-01-01 00:00 UTC；东八区 = +480 分钟 = 08:00
        assertEquals(8, SoftUiRules.currentHour(0L, 480))
        assertEquals(0, SoftUiRules.currentHour(0L, 0))
    }

    @Test
    fun `事件时刻格式`() {
        assertEquals("08:00", SoftUiRules.clockText(0L, 480))
        assertEquals("00:00", SoftUiRules.clockText(0L, 0))
    }

    @Test
    fun `事件日期格式`() {
        assertEquals("1970.01.01", SoftUiRules.dateText(0L, 0))
        assertEquals("1970.01.01", SoftUiRules.dateText(0L, 480))
    }

    // ── 状态与文案 ────────────────────────────────────────────

    @Test
    fun `计划状态三态映射`() {
        assertEquals(PlanActiveState.NONE, SoftUiRules.planActiveState(false, false))
        assertEquals(PlanActiveState.ACTIVE, SoftUiRules.planActiveState(true, true))
        assertEquals(PlanActiveState.OUT_OF_WINDOW, SoftUiRules.planActiveState(true, false))
    }

    @Test
    fun `语气档位只有两档`() {
        assertEquals("直接", SoftUiRules.toneLabel("FIRM"))
        assertEquals("温和", SoftUiRules.toneLabel("GENTLE"))
        assertEquals("温和", SoftUiRules.toneLabel("未知"))
    }

    @Test
    fun `干预结果文案`() {
        assertEquals("没弹出", SoftUiRules.eventResultLabel(shown = false, dismissed = false))
        assertEquals("划走", SoftUiRules.eventResultLabel(shown = true, dismissed = true))
        assertEquals("没划走", SoftUiRules.eventResultLabel(shown = true, dismissed = false))
    }
}
