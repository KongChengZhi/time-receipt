package com.timereceipt.app.service

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 会话断点 / 复访观测窗 / 本地小时的纯函数单测。
 */
class SoftSessionRulesTest {

    @Test
    fun 三分钟内回来不算会话断开() {
        val now = 1_000_000L
        assertFalse(SoftSessionRules.isSessionBroken(now - 60_000L, now))
        assertFalse(SoftSessionRules.isSessionBroken(now - 179_999L, now))
    }

    @Test
    fun 正好三分钟仍算会话内() {
        val now = 1_000_000L
        assertFalse(SoftSessionRules.isSessionBroken(now - SoftSessionRules.SESSION_BREAK_MS, now))
    }

    @Test
    fun 超过三分钟算会话断开() {
        val now = 1_000_000L
        assertTrue(SoftSessionRules.isSessionBroken(now - SoftSessionRules.SESSION_BREAK_MS - 1L, now))
    }

    @Test
    fun 从未出现过不算断开() {
        assertFalse(SoftSessionRules.isSessionBroken(0L, 1_000_000L))
        assertFalse(SoftSessionRules.isSessionBroken(-1L, 1_000_000L))
    }

    @Test
    fun 三十秒内复访算复访() {
        val now = 1_000_000L
        assertTrue(SoftSessionRules.isReentryWithin(now - 29_999L, now))
        assertTrue(SoftSessionRules.isReentryWithin(now - 30_000L, now))
    }

    @Test
    fun 超过三十秒不算复访() {
        val now = 1_000_000L
        assertFalse(SoftSessionRules.isReentryWithin(now - 30_001L, now))
    }

    @Test
    fun 没有划走过就不算复访() {
        assertFalse(SoftSessionRules.isReentryWithin(0L, 1_000_000L))
    }

    @Test
    fun 时钟回拨不算复访() {
        assertFalse(SoftSessionRules.isReentryWithin(2_000_000L, 1_000_000L))
    }

    @Test
    fun 本地小时按东八区换算() {
        // 2024-01-01T00:00:00Z = 1704067200000
        val utcMidnight = 1_704_067_200_000L
        assertEquals(8, SoftSessionRules.localHourOfDay(utcMidnight, 480))
        assertEquals(0, SoftSessionRules.localHourOfDay(utcMidnight, 0))
        // 2023-12-31T23:00:00Z → 本地 07:00（东八区）/ 23:00（UTC）
        assertEquals(7, SoftSessionRules.localHourOfDay(utcMidnight - 3_600_000L, 480))
        assertEquals(23, SoftSessionRules.localHourOfDay(utcMidnight - 3_600_000L, 0))
    }

    @Test
    fun 本地小时越界不抛异常() {
        // epoch 本身在东八区是 08:00
        assertEquals(8, SoftSessionRules.localHourOfDay(0L, 480))
        // 负时间戳向前一小时 → 23:00（环绕，不抛异常）
        assertEquals(23, SoftSessionRules.localHourOfDay(-1L, 0))
    }
}
