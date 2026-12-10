package com.timereceipt.app.ui

import com.timereceipt.app.ui.receipt.clockTime
import com.timereceipt.app.ui.receipt.receiptNo
import com.timereceipt.app.ui.receipt.signatureDate
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * 单据号 / 票面时钟 / 票尾落款日期的本地时间换算（KMP commonMain 纯 Kotlin 版）。
 *
 * Android 原实现用 java.time.ZoneId.systemDefault()；commonMain 版改成注入 UTC 偏移分钟
 * （见 ui/receipt/LocalTime.kt），输出格式逐字不变。本测试锁住格式与偏移换算，
 * 避免移植后出现「时区差一小时」这类静默回归。
 *
 * 参考时刻：2026-12-06T00:00:00Z = 1796515200000；00:30Z = 1796517000000；20:31Z = 1796589060000。
 */
class ReceiptTimeTest {

    @Test
    fun `纪元零点_偏移为零_渲染1970年1月1日`() {
        assertEquals("No.19700101-0000", receiptNo(0L, 0))
        assertEquals("00:00", clockTime(0L, 0))
        assertEquals("1970.01.01", signatureDate(0L, 0))
    }

    @Test
    fun `东八区_单据号与时钟按偏移换算`() {
        // 2026-12-06T20:31:00Z + 480 分钟 = 2026-12-07 04:31
        assertEquals("No.20261207-0431", receiptNo(1796589060000L, 480))
        assertEquals("04:31", clockTime(1796589060000L, 480))
        assertEquals("2026.12.07", signatureDate(1796589060000L, 480))
    }

    @Test
    fun `零偏移_按UTC渲染`() {
        assertEquals("No.20261206-2031", receiptNo(1796589060000L, 0))
        assertEquals("20:31", clockTime(1796589060000L, 0))
        assertEquals("2026.12.06", signatureDate(1796589060000L, 0))
    }

    @Test
    fun `负偏移_时刻回退且日期可跨天`() {
        // UTC-5：20:31Z → 15:31 同日
        assertEquals("15:31", clockTime(1796589060000L, -300))
        assertEquals("2026.12.06", signatureDate(1796589060000L, -300))
        // UTC-5：00:30Z → 前一天 19:30
        assertEquals("19:30", clockTime(1796517000000L, -300))
        assertEquals("2026.12.05", signatureDate(1796517000000L, -300))
    }
}
