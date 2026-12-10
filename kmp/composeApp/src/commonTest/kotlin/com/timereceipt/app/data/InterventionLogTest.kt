package com.timereceipt.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 形态 2 · 干预事件表单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖规格 §6：stats 计数、dismissRate、shownCount=0 取 0f、recent 倒序与截断。
 */
class InterventionLogTest {

    private fun event(
        id: String,
        timestampMs: Long,
        appId: String = "com.a",
        appLabel: String = "应用 A",
        shown: Boolean = true,
        dismissed: Boolean = false,
        reentered: Boolean = false,
        tone: String = "GENTLE"
    ) = InterventionEvent(
        id = id,
        timestampMs = timestampMs,
        appId = appId,
        appLabel = appLabel,
        shown = shown,
        dismissed = dismissed,
        reenteredWithin30s = reentered,
        tone = tone
    )

    @Test
    fun 空表时统计全为零() {
        val log = InterventionLog(InMemoryStore())

        val stats = log.stats()

        assertEquals(0, stats.shownCount)
        assertEquals(0, stats.dismissedCount)
        assertEquals(0, stats.reenteredCount)
        assertEquals(0f, stats.dismissRate, "空表划走率为 0")
    }

    @Test
    fun 统计计数正确() {
        val log = InterventionLog(InMemoryStore())

        log.record(event("e1", 1_000L))
        log.record(event("e2", 2_000L, dismissed = true))
        log.record(event("e3", 3_000L, reentered = true))
        log.record(event("e4", 4_000L, shown = false, dismissed = false))

        val stats = log.stats()

        assertEquals(3, stats.shownCount, "只有 shown 为真的算弹出")
        assertEquals(1, stats.dismissedCount, "划走计数")
        assertEquals(1, stats.reenteredCount, "30 秒内再进入计数")
    }

    @Test
    fun 划走率等于划走次数除以弹出次数() {
        val log = InterventionLog(InMemoryStore())

        log.record(event("e1", 1_000L, dismissed = true))
        log.record(event("e2", 2_000L, dismissed = true))
        log.record(event("e3", 3_000L))
        log.record(event("e4", 4_000L))

        val stats = log.stats()

        assertEquals(4, stats.shownCount)
        assertEquals(2, stats.dismissedCount)
        assertEquals(0.5f, stats.dismissRate, "2/4 = 0.5")
    }

    @Test
    fun 没有弹出时划走率为零不除零() {
        val log = InterventionLog(InMemoryStore())

        log.record(event("e1", 1_000L, shown = false))

        val stats = log.stats()

        assertEquals(0, stats.shownCount)
        assertEquals(0f, stats.dismissRate, "shownCount == 0 时划走率取 0f，不抛异常")
    }

    @Test
    fun recent按时间倒序返回() {
        val log = InterventionLog(InMemoryStore())

        log.record(event("e1", 1_000L))
        log.record(event("e3", 3_000L))
        log.record(event("e2", 2_000L))

        assertEquals(
            listOf("e3", "e2", "e1"),
            log.recent(10).map { it.id },
            "最新在前"
        )
    }

    @Test
    fun recent按limit截断() {
        val log = InterventionLog(InMemoryStore())

        log.record(event("e1", 1_000L))
        log.record(event("e2", 2_000L))
        log.record(event("e3", 3_000L))

        assertEquals(2, log.recent(2).size, "截断到 limit 条")
        assertEquals("e3", log.recent(2).first().id, "取的是最新的两条")
        assertEquals(3, log.recent(10).size, "limit 大于总数时返回全部")
    }

    @Test
    fun recent的limit非正时返回空列表() {
        val log = InterventionLog(InMemoryStore())
        log.record(event("e1", 1_000L))

        assertEquals(0, log.recent(0).size)
        assertEquals(0, log.recent(-5).size)
    }

    @Test
    fun 落盘后重新构造log仍能读出() {
        val kv = InMemoryStore()
        InterventionLog(kv).record(event("e1", 1_000L, dismissed = true))

        val stats = InterventionLog(kv).stats()

        assertEquals(1, stats.shownCount)
        assertEquals(1, stats.dismissedCount)
        assertEquals(1f, stats.dismissRate)
    }

    @Test
    fun 落盘格式是标准json() {
        val kv = InMemoryStore()
        InterventionLog(kv).record(event("e1", 1_000L, tone = "FIRM"))

        val raw = kv.getString("soft_interventions_v1")

        assertTrue(raw != null && raw.startsWith("{"), "落盘是 JSON 对象")
        assertTrue(raw.contains("\"tone\":\"FIRM\""), "含语气字段")
    }

    @Test
    fun 落盘数据损坏时降级为空列表不抛异常() {
        val kv = InMemoryStore()
        kv.putString("soft_interventions_v1", "]]] 不是 JSON")

        val log = InterventionLog(kv)

        assertEquals(0, log.stats().shownCount, "解析失败降级为空")
        assertEquals(0, log.recent(10).size)
    }

    @Test
    fun 超过上限时丢弃最旧的() {
        val kv = InMemoryStore()
        val log = InterventionLog(kv)

        for (i in 0 until (InterventionLog.MAX_EVENTS + 20)) {
            log.record(event("e" + i, i.toLong()))
        }

        assertEquals(
            InterventionLog.MAX_EVENTS,
            log.stats().shownCount,
            "只保留最近 " + InterventionLog.MAX_EVENTS + " 条"
        )
        assertEquals(
            "e" + (InterventionLog.MAX_EVENTS + 19),
            log.recent(1).first().id,
            "最新的一条还在"
        )
    }
}
