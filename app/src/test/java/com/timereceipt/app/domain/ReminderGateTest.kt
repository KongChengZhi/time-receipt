package com.timereceipt.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 免打扰判定单一真源的单测（波次 2 复核 P2-3）。
 *
 * [ReminderGate] 零 Android / 零 Compose 依赖，可直接 JVM 单测。
 */
class ReminderGateTest {

    @Test
    fun `宽限期内被抑制`() {
        assertTrue(ReminderGate.isSuppressed(nowMs = 1_000L, graceUntilMs = 5_000L, lastRemindedAtMs = 0L))
    }

    @Test
    fun `宽限期已过不抑制`() {
        assertFalse(ReminderGate.isSuppressed(nowMs = 5_000L, graceUntilMs = 5_000L, lastRemindedAtMs = 0L))
    }

    @Test
    fun `冷却期内被抑制`() {
        assertTrue(
            ReminderGate.isSuppressed(
                nowMs = 10_000L,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L
            )
        )
    }

    @Test
    fun `冷却期已过不抑制`() {
        assertFalse(
            ReminderGate.isSuppressed(
                nowMs = 9_000L + Policy.COOLDOWN_MS,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L
            )
        )
    }

    @Test
    fun `从未提醒过不冷却`() {
        assertFalse(ReminderGate.isSuppressed(nowMs = 1_000L, graceUntilMs = 0L, lastRemindedAtMs = 0L))
    }

    @Test
    fun `冷却时长可自定义`() {
        assertTrue(
            ReminderGate.isSuppressed(
                nowMs = 10_000L,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L,
                cooldownMs = 2_000L
            )
        )
        assertFalse(
            ReminderGate.isSuppressed(
                nowMs = 10_000L,
                graceUntilMs = 0L,
                lastRemindedAtMs = 9_000L,
                cooldownMs = 500L
            )
        )
    }

    @Test
    fun `宽限期优先于冷却期`() {
        // 两条同时成立时仍然抑制（与 Policy.evaluate 旧实现的判定顺序一致）
        assertTrue(
            ReminderGate.isSuppressed(
                nowMs = 1_000L,
                graceUntilMs = 5_000L,
                lastRemindedAtMs = 1_000L
            )
        )
    }

    @Test
    fun `Policy 判定与 ReminderGate 同口径一宽限内不提醒`() {
        assertNull(
            Policy.evaluate(
                pkg = "com.example.app",
                nowMs = 1_000L,
                isNewSession = true,
                todaySeconds = 0L,
                sessionSeconds = 0L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20,
                lastRemindedAtMs = 0L,
                graceUntilMs = 5_000L
            )
        )
    }

    @Test
    fun `Policy 判定与 ReminderGate 同口径一冷却期内不提醒`() {
        assertNull(
            Policy.evaluate(
                pkg = "com.example.app",
                nowMs = 10_000L,
                isNewSession = true,
                todaySeconds = 0L,
                sessionSeconds = 0L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20,
                lastRemindedAtMs = 9_000L,
                graceUntilMs = 0L
            )
        )
    }

    @Test
    fun `Policy 判定与 ReminderGate 同口径一不在抑制期时照常提醒`() {
        assertEquals(
            TriggerType.OPEN_APP,
            Policy.evaluate(
                pkg = "com.example.app",
                nowMs = 10_000L,
                isNewSession = true,
                todaySeconds = 0L,
                sessionSeconds = 0L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20,
                lastRemindedAtMs = 0L,
                graceUntilMs = 0L
            )
        )
    }
}
