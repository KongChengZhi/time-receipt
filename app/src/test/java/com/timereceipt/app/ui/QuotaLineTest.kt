package com.timereceipt.app.ui

import com.timereceipt.app.ui.receipt.isOverQuota
import com.timereceipt.app.ui.receipt.quotaLineText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 额度行文案（quotaLineText）与额度状态（isOverQuota）的边界验证。
 *
 * B13 修复后的统一口径：**用到上限即为「已用尽」**（>= limit），
 * 与 domain/Policy 的提醒触发、QuotaProgressBar 的变红一致；
 * 只有超过上限才出现「超额 X」段。
 */
class QuotaLineTest {

    @Test
    fun `额度为零_显示未设置且不算超额`() {
        assertEquals("额度 未设置", quotaLineText(7200L, 0))
        assertFalse(isOverQuota(7200L, 0))
    }

    @Test
    fun `额度为负_仍显示未设置且不算超额`() {
        assertEquals("额度 未设置", quotaLineText(7200L, -5))
        assertFalse(isOverQuota(7200L, -5))
    }

    @Test
    fun `零消费_已用零百分比`() {
        assertEquals("额度 90 分钟 · 已用 0%", quotaLineText(0L, 90))
    }

    @Test
    fun `中途_四舍五入到整数百分比`() {
        assertEquals("额度 90 分钟 · 已用 22%", quotaLineText(1200L, 90))
    }

    @Test
    fun `四舍五入_1214秒为22_1216秒为23`() {
        assertEquals("额度 90 分钟 · 已用 22%", quotaLineText(1214L, 90))
        assertEquals("额度 90 分钟 · 已用 23%", quotaLineText(1216L, 90))
    }

    @Test
    fun `四舍五入边界_1215秒为23`() {
        // 1215 / 5400 * 100 = 22.5，roundToInt 对 .5 进位 → 23
        assertEquals("额度 90 分钟 · 已用 23%", quotaLineText(1215L, 90))
    }

    @Test
    fun `恰好到线_显示已用尽且算超额_无超额段`() {
        // B13：恰好用满 90 分钟 = 5400 秒 → 已用尽（>= limit），但不显示「超额 0 秒」
        assertEquals("额度 90 分钟 · 已用尽", quotaLineText(5400L, 90))
        assertTrue(isOverQuota(5400L, 90))
    }

    @Test
    fun `恰好到线_小额度也显示已用尽`() {
        assertEquals("额度 1 分钟 · 已用尽", quotaLineText(60L, 1))
        assertTrue(isOverQuota(60L, 1))
    }

    @Test
    fun `差一秒到线_显示百分之百且不算超额`() {
        assertEquals("额度 90 分钟 · 已用 100%", quotaLineText(5399L, 90))
        assertFalse(isOverQuota(5399L, 90))
    }

    @Test
    fun `超额_显示已用尽与超额分钟`() {
        assertEquals("额度 90 分钟 · 已用尽 · 超额 30 分钟", quotaLineText(7200L, 90))
        assertTrue(isOverQuota(7200L, 90))
    }

    @Test
    fun `超额不足一分钟_按秒显示`() {
        assertEquals("额度 1 分钟 · 已用尽 · 超额 1 秒", quotaLineText(61L, 1))
    }

    @Test
    fun `超额跨小时_按小时与分显示`() {
        assertEquals("额度 90 分钟 · 已用尽 · 超额 1 小时 12 分", quotaLineText(9720L, 90))
    }
}
