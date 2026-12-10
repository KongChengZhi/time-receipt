package com.timereceipt.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 设置项单元测试（纯 JVM，不依赖 Android 运行时）。
 *
 * KMP 移植说明：`org.junit.Assert.assertEquals(message, expected, actual)` 的参数顺序与
 * `kotlin.test.assertEquals(expected, actual, message)` **相反**，移植时已按 kotlin.test 的顺序翻转；
 * 断言的**期望值一条未改**。
 */
class SettingsTest {

    @Test
    fun 默认值全部正确() {
        val settings = Settings(InMemoryStore())

        assertFalse(settings.enabled, "总开关默认关闭")
        assertEquals(emptySet<String>(), settings.managedPackages, "被管控包名默认空集")
        assertEquals(90, settings.dailyLimitMinutes, "今日额度默认 90 分钟")
        assertEquals(20, settings.sessionLimitMinutes, "单笔限额默认 20 分钟")
        assertEquals(ReminderLevel.LIGHT, settings.reminderLevel, "提醒强度默认轻")
        assertEquals("背单词", settings.subjectName, "科目名默认背单词")
        assertEquals("个单词", settings.unitName, "单位名默认个单词")
        assertEquals(40, settings.unitsPerHour, "每小时单位数默认 40")
    }

    @Test
    fun 每个属性写入后都能读回() {
        val settings = Settings(InMemoryStore())

        settings.enabled = true
        settings.managedPackages = setOf("com.tencent.mm", "com.ss.android.ugc.aweme")
        settings.dailyLimitMinutes = 45
        settings.sessionLimitMinutes = 0
        settings.reminderLevel = ReminderLevel.STRONG
        settings.subjectName = "看书"
        settings.unitName = "页"
        settings.unitsPerHour = 20

        assertTrue(settings.enabled)
        assertEquals(setOf("com.tencent.mm", "com.ss.android.ugc.aweme"), settings.managedPackages)
        assertEquals(45, settings.dailyLimitMinutes)
        assertEquals(0, settings.sessionLimitMinutes)
        assertEquals(ReminderLevel.STRONG, settings.reminderLevel)
        assertEquals("看书", settings.subjectName)
        assertEquals("页", settings.unitName)
        assertEquals(20, settings.unitsPerHour)
    }

    @Test
    fun 宽限与冷却时间按包名互不干扰且未设置时为零() {
        val settings = Settings(InMemoryStore())

        assertEquals(0L, settings.graceUntil("com.a"), "未设置的宽限应为 0")
        assertEquals(0L, settings.lastRemindedAt("com.a"), "未设置的提醒时间应为 0")

        settings.setGrace("com.a", 1_000L)
        settings.setLastRemindedAt("com.a", 2_000L)
        settings.setGrace("com.b", 3_000L)
        settings.setLastRemindedAt("com.b", 4_000L)

        assertEquals(1_000L, settings.graceUntil("com.a"))
        assertEquals(2_000L, settings.lastRemindedAt("com.a"))
        assertEquals(3_000L, settings.graceUntil("com.b"))
        assertEquals(4_000L, settings.lastRemindedAt("com.b"))

        settings.setGrace("com.a", 9_000L)
        assertEquals(9_000L, settings.graceUntil("com.a"))
        assertEquals(3_000L, settings.graceUntil("com.b"), "改写 com.a 不应影响 com.b")
    }

    @Test
    fun 同一个存储的新实例能读到旧实例写入的值() {
        val store = InMemoryStore()
        val first = Settings(store)

        first.enabled = true
        first.managedPackages = setOf("com.tencent.mm")
        first.dailyLimitMinutes = 120
        first.sessionLimitMinutes = 15
        first.reminderLevel = ReminderLevel.STRONG
        first.subjectName = "刷题"
        first.unitName = "题"
        first.unitsPerHour = 15
        first.setGrace("com.tencent.mm", 8_000L)
        first.setLastRemindedAt("com.tencent.mm", 7_000L)

        val second = Settings(store)

        assertTrue(second.enabled)
        assertEquals(setOf("com.tencent.mm"), second.managedPackages)
        assertEquals(120, second.dailyLimitMinutes)
        assertEquals(15, second.sessionLimitMinutes)
        assertEquals(ReminderLevel.STRONG, second.reminderLevel)
        assertEquals("刷题", second.subjectName)
        assertEquals("题", second.unitName)
        assertEquals(15, second.unitsPerHour)
        assertEquals(8_000L, second.graceUntil("com.tencent.mm"))
        assertEquals(7_000L, second.lastRemindedAt("com.tencent.mm"))
    }

    // ---- 修复波次 1：B4 提交通道 ----

    @Test
    fun 宽限走提交通道而冷却时间仍走异步通道() {
        val store = RecordingStore()
        val settings = Settings(store)

        settings.setGrace("com.a", 1_000L)

        assertTrue(store.committed.contains("grace_until_com.a"), "宽限必须走 commit 通道")
        assertEquals(1_000L, settings.graceUntil("com.a"), "宽限值正确")

        settings.setLastRemindedAt("com.a", 2_000L)

        assertFalse(store.committed.contains("last_reminded_at_com.a"), "冷却时间不强制 commit")
        assertTrue(store.applied.contains("last_reminded_at_com.a"), "冷却时间走 apply 通道")
    }
}
