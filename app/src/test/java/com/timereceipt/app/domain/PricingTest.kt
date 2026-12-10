package com.timereceipt.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/** 换算（dueUnits）与时长格式化（formatDuration）的边界验证。 */
class PricingTest {

    @Test
    fun `dueUnits_零秒返回零`() {
        assertEquals(0, Pricing.dueUnits(0L, 40))
    }

    @Test
    fun `dueUnits_消费一秒最少记一个单位`() {
        assertEquals(1, Pricing.dueUnits(1L, 40))
    }

    @Test
    fun `dueUnits_三十分钟按每小时四十折算为二十`() {
        assertEquals(20, Pricing.dueUnits(1800L, 40))
    }

    @Test
    fun `dueUnits_一小时按每小时四十折算为四十`() {
        assertEquals(40, Pricing.dueUnits(3600L, 40))
    }

    @Test
    fun `dueUnits_每小时数量为零时返回零`() {
        assertEquals(0, Pricing.dueUnits(3600L, 0))
    }

    @Test
    fun `dueUnits_四舍五入边界_1799秒为二十`() {
        assertEquals(20, Pricing.dueUnits(1799L, 40))
    }

    @Test
    fun `formatDuration_零秒显示零秒`() {
        assertEquals("0 秒", Pricing.formatDuration(0L))
    }

    @Test
    fun `formatDuration_四十五秒显示秒`() {
        assertEquals("45 秒", Pricing.formatDuration(45L))
    }

    @Test
    fun `formatDuration_二十分钟显示分钟`() {
        assertEquals("20 分钟", Pricing.formatDuration(1200L))
    }

    @Test
    fun `formatDuration_一小时显示小时`() {
        assertEquals("1 小时", Pricing.formatDuration(3600L))
    }

    @Test
    fun `formatDuration_一小时十二分显示小时与分`() {
        assertEquals("1 小时 12 分", Pricing.formatDuration(4320L))
    }

    @Test
    fun `formatDuration_负数按零处理`() {
        assertEquals("0 秒", Pricing.formatDuration(-500L))
    }
}
