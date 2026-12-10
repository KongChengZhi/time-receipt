package com.timereceipt.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 形态 2 · 拦截状态计数单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖：进入次数累加、连续划走累加、reset、会话超时归零、封顶。
 */
class InterceptionStateTest {

    private val sessionBreakMs = 180_000L // 3 分钟

    @Test
    fun 从未进过时进入次数为零() {
        val state = InterceptionState(InMemoryStore())

        assertEquals(0, state.entryIndex("com.a"), "从未进过返回 0")
        assertEquals(0, state.consecutiveDismissals("com.a"), "从未划走过返回 0")
    }

    @Test
    fun 进入次数累加() {
        val state = InterceptionState(InMemoryStore())

        assertEquals(1, state.bumpEntryIndex("com.a"), "第一次进入 → 1")
        assertEquals(2, state.bumpEntryIndex("com.a"), "第二次进入 → 2")
        assertEquals(3, state.bumpEntryIndex("com.a"), "第三次进入 → 3")
        assertEquals(3, state.entryIndex("com.a"), "可读回")
    }

    @Test
    fun 不同app的进入次数互不干扰() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.bumpEntryIndex("com.a")
        state.bumpEntryIndex("com.b")

        assertEquals(2, state.entryIndex("com.a"))
        assertEquals(1, state.entryIndex("com.b"))
    }

    @Test
    fun 连续划走次数累加() {
        val state = InterceptionState(InMemoryStore())

        state.recordDismissal("com.a")
        assertEquals(1, state.consecutiveDismissals("com.a"))

        state.recordDismissal("com.a")
        assertEquals(2, state.consecutiveDismissals("com.a"))
    }

    @Test
    fun 连续划走只增不减到上限即停() {
        val state = InterceptionState(InMemoryStore())

        repeat(10) { state.recordDismissal("com.a") }

        assertEquals(
            InterceptionState.MAX_DISMISSALS,
            state.consecutiveDismissals("com.a"),
            "到上限即停，不再增长（惩罚为零）"
        )
    }

    @Test
    fun 重置连续划走计数() {
        val state = InterceptionState(InMemoryStore())

        state.recordDismissal("com.a")
        state.recordDismissal("com.a")
        state.resetDismissals("com.a")

        assertEquals(0, state.consecutiveDismissals("com.a"), "重置后归零")
    }

    @Test
    fun 会话未超时则进入次数不清零() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.bumpEntryIndex("com.a")
        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)

        assertEquals(2, state.entryIndex("com.a"), "会话内不归零")
    }

    @Test
    fun 会话超时后进入次数归零() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.bumpEntryIndex("com.a")
        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)

        // 离开 3 分钟（严格大于断点）后再触发
        state.breakSessionIfStale("com.a", 100_000L + sessionBreakMs + 1L, sessionBreakMs)

        assertEquals(0, state.entryIndex("com.a"), "超时后进入次数归零")
        assertEquals(1, state.bumpEntryIndex("com.a"), "归零后第一次进入 = 1")
    }

    @Test
    fun 会话超时归零不影响连续划走计数() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.recordDismissal("com.a")
        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)
        state.breakSessionIfStale("com.a", 100_000L + sessionBreakMs + 1L, sessionBreakMs)

        assertEquals(1, state.consecutiveDismissals("com.a"), "划走计数只由 resetDismissals 清零")
    }

    @Test
    fun 首次出现不算会话超时() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)

        assertEquals(1, state.entryIndex("com.a"), "从未出现过的 app 不因超时被清零")
    }

    @Test
    fun 最后出现时间可读回() {
        val state = InterceptionState(InMemoryStore())

        assertEquals(0L, state.lastSeenAt("com.a"), "从未出现返回 0")

        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)
        assertEquals(100_000L, state.lastSeenAt("com.a"), "可读回")
    }

    @Test
    fun 超时后按正确调用顺序进入次数为一起() {
        val state = InterceptionState(InMemoryStore())

        state.bumpEntryIndex("com.a")
        state.bumpEntryIndex("com.a")
        state.breakSessionIfStale("com.a", 100_000L, sessionBreakMs)

        // 正确顺序：先判超时归零，再自增
        state.breakSessionIfStale("com.a", 100_000L + sessionBreakMs + 1L, sessionBreakMs)
        assertEquals(1, state.bumpEntryIndex("com.a"), "超时后的第一次进入 = 1")
    }

    @Test
    fun 落盘后重新构造state仍能读出() {
        val kv = InMemoryStore()
        val first = InterceptionState(kv)
        first.bumpEntryIndex("com.a")
        first.recordDismissal("com.a")

        val second = InterceptionState(kv)

        assertEquals(1, second.entryIndex("com.a"))
        assertEquals(1, second.consecutiveDismissals("com.a"))
    }

    @Test
    fun 划走上限与规格的弹窗上限一致() {
        assertEquals(
            3,
            InterceptionState.MAX_DISMISSALS,
            "与 InterceptionContentPolicy.DISMISSAL_LIMIT 同为 3"
        )
        assertTrue(
            InterceptionState.MAX_DISMISSALS == com.timereceipt.app.domain.InterceptionContentPolicy.DISMISSAL_LIMIT,
            "两处上限必须一致，否则跨层语义会漂"
        )
    }
}
