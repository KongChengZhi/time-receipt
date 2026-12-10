package com.timereceipt.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 触发规则优先级：宽限 → 冷却 → 今日额度 → 单笔限额 → 打开商品。 */
class PolicyTest {

    private val pkg = "com.demo.shop"

    private fun evaluate(
        nowMs: Long = 1_000_000L,
        isNewSession: Boolean = false,
        todaySeconds: Long = 0L,
        sessionSeconds: Long = 0L,
        dailyLimitMinutes: Int = 0,
        sessionLimitMinutes: Int = 0,
        lastRemindedAtMs: Long = 0L,
        graceUntilMs: Long = 0L
    ): TriggerType? = Policy.evaluate(
        pkg = pkg,
        nowMs = nowMs,
        isNewSession = isNewSession,
        todaySeconds = todaySeconds,
        sessionSeconds = sessionSeconds,
        dailyLimitMinutes = dailyLimitMinutes,
        sessionLimitMinutes = sessionLimitMinutes,
        lastRemindedAtMs = lastRemindedAtMs,
        graceUntilMs = graceUntilMs
    )

    @Test
    fun `宽限期内即使额度用尽也不提醒`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 600L,
            dailyLimitMinutes = 1,
            sessionLimitMinutes = 1,
            sessionSeconds = 600L,
            graceUntilMs = 1_500_000L
        )
        assertNull(result)
    }

    @Test
    fun `冷却期内三十秒不提醒`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 600L,
            dailyLimitMinutes = 1,
            lastRemindedAtMs = 970_000L
        )
        assertNull(result)
    }

    @Test
    fun `距上次提醒刚好满六十秒不再冷却`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 600L,
            dailyLimitMinutes = 1,
            lastRemindedAtMs = 940_000L
        )
        assertEquals(TriggerType.DAILY_LIMIT, result)
    }

    @Test
    fun `从未提醒过不触发冷却`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            lastRemindedAtMs = 0L
        )
        assertEquals(TriggerType.OPEN_APP, result)
    }

    @Test
    fun `今日额度用尽优先于单笔限额与打开商品`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 90L * 60L,
            sessionSeconds = 20L * 60L,
            dailyLimitMinutes = 90,
            sessionLimitMinutes = 20
        )
        assertEquals(TriggerType.DAILY_LIMIT, result)
    }

    @Test
    fun `单笔限额优先于打开商品`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 10L,
            sessionSeconds = 20L * 60L,
            dailyLimitMinutes = 90,
            sessionLimitMinutes = 20
        )
        assertEquals(TriggerType.SESSION_LIMIT, result)
    }

    @Test
    fun `只打开商品且未到任何限额时触发打开商品`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = true,
            todaySeconds = 10L,
            sessionSeconds = 5L,
            dailyLimitMinutes = 90,
            sessionLimitMinutes = 20
        )
        assertEquals(TriggerType.OPEN_APP, result)
    }

    @Test
    fun `非新会话且未到限额不提醒`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = false,
            todaySeconds = 10L,
            sessionSeconds = 5L,
            dailyLimitMinutes = 90,
            sessionLimitMinutes = 20
        )
        assertNull(result)
    }

    @Test
    fun `单笔限额为零时关闭单笔规则`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = false,
            todaySeconds = 10L,
            sessionSeconds = 20L * 60L,
            dailyLimitMinutes = 90,
            sessionLimitMinutes = 0
        )
        assertNull(result)
    }

    @Test
    fun `今日额度为零时关闭额度规则`() {
        val result = evaluate(
            nowMs = 1_000_000L,
            isNewSession = false,
            todaySeconds = 600L,
            sessionSeconds = 5L,
            dailyLimitMinutes = 0,
            sessionLimitMinutes = 20
        )
        assertNull(result)
    }

    @Test
    fun `常量为规格值`() {
        assertEquals(60_000L, Policy.COOLDOWN_MS)
        assertEquals(180_000L, Policy.BREAK_MS)
        assertEquals(3, Policy.GRACE_OPTIONS_MINUTES.size)
        assertEquals(5, Policy.GRACE_OPTIONS_MINUTES[0])
        assertEquals(10, Policy.GRACE_OPTIONS_MINUTES[1])
        assertEquals(30, Policy.GRACE_OPTIONS_MINUTES[2])
    }
}
