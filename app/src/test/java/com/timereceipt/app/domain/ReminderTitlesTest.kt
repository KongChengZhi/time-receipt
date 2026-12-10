package com.timereceipt.app.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 提醒标题单一真源的单测（波次 2 复核 P2-5）。
 *
 * [ReminderTitles] 零 Android / 零 Compose 依赖，可直接 JVM 单测。
 */
class ReminderTitlesTest {

    @Test
    fun `刚打开时用刚开始消费文案`() {
        assertEquals(
            "你在 抖音 刚开始消费",
            ReminderTitles.title(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = 0L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    @Test
    fun `今日累计为零与负数都按刚开始消费`() {
        assertEquals(
            "你在 抖音 刚开始消费",
            ReminderTitles.title(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = -1L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    @Test
    fun `已消费时用累计分钟数`() {
        assertEquals(
            "你在 抖音 已消费 12 分钟",
            ReminderTitles.title(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = 12 * 60L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    @Test
    fun `不足一分钟按零分钟算`() {
        assertEquals(
            "你在 抖音 已消费 0 分钟",
            ReminderTitles.title(
                trigger = TriggerType.OPEN_APP,
                appLabel = "抖音",
                appTodaySeconds = 30L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    @Test
    fun `单笔限额标题带应用名`() {
        assertEquals(
            "单笔已满 20 分钟 · 抖音",
            ReminderTitles.title(
                trigger = TriggerType.SESSION_LIMIT,
                appLabel = "抖音",
                appTodaySeconds = 600L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }

    @Test
    fun `今日额度标题带额度分钟数`() {
        assertEquals(
            "今日额度已用尽（90 分钟）",
            ReminderTitles.title(
                trigger = TriggerType.DAILY_LIMIT,
                appLabel = "抖音",
                appTodaySeconds = 5400L,
                dailyLimitMinutes = 90,
                sessionLimitMinutes = 20
            )
        )
    }
}
