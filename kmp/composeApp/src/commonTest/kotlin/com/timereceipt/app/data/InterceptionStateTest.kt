package com.timereceipt.app.data

import com.timereceipt.app.domain.SoftDecisionRules
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * 形态 2 · 拦截状态计数单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖：进入次数累加、连续划走累加、reset、会话超时归零、封顶，
 * 以及 2026-12-12 新增的**时间维度**状态（冷却期起点 / 静默期起点 / 静默期自动恢复）。
 */
class InterceptionStateTest {

    private val sessionBreakMs = 180_000L // 3 分钟
    private val now = 1_700_000_000_000L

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

    // ---- 2026-12-12 新增：时间维度状态（冷却期 / 静默期） ----

    @Test
    fun 弹出时刻可记可读() {
        val state = InterceptionState(InMemoryStore())

        assertEquals(0L, state.lastShownAt("com.a"), "从未弹过返回 0")

        state.markShown("com.a", now)
        assertEquals(now, state.lastShownAt("com.a"), "冷却期起点可读回")
    }

    @Test
    fun 不同app的弹出时刻互不干扰() {
        val state = InterceptionState(InMemoryStore())

        state.markShown("com.a", now)

        assertEquals(now, state.lastShownAt("com.a"))
        assertEquals(0L, state.lastShownAt("com.b"), "每个 app 各记各的")
    }

    @Test
    fun 划走时记下划走时刻() {
        val state = InterceptionState(InMemoryStore())

        assertEquals(0L, state.lastDismissedAt("com.a"), "从未划过返回 0")

        state.recordDismissal("com.a", now)
        assertEquals(now, state.lastDismissedAt("com.a"), "静默期起点可读回")
    }

    @Test
    fun 静默期内划走计数不归零() {
        val state = InterceptionState(InMemoryStore())

        repeat(3) { state.recordDismissal("com.a", now) }

        assertEquals(
            InterceptionState.MAX_DISMISSALS,
            state.consecutiveDismissals("com.a", now + 60_000L),
            "静默期内仍是满额（不弹）"
        )
    }

    @Test
    fun 静默期过后划走计数自动归零() {
        val state = InterceptionState(InMemoryStore())

        repeat(3) { state.recordDismissal("com.a", now) }

        val after = now + SoftDecisionRules.DISMISSAL_SILENCE_MS
        assertEquals(
            0,
            state.consecutiveDismissals("com.a", after),
            "静默期过期 → 自动恢复（惩罚为零，不永久封死）"
        )
        assertEquals(
            0,
            state.consecutiveDismissals("com.a"),
            "归零已经落盘，读回仍是 0"
        )
    }

    @Test
    fun 拿不到时间信息时不自动恢复() {
        val state = InterceptionState(InMemoryStore())

        repeat(3) { state.recordDismissal("com.a", now) }

        assertEquals(
            InterceptionState.MAX_DISMISSALS,
            state.consecutiveDismissals("com.a"),
            "兼容路径（不传 now）→ 保持原样，等用户重新写计划"
        )
    }

    @Test
    fun 旧版本遗留的划走计数会被归零() {
        // 旧版本没有时间戳语义：达上限但没有划走时刻 → 不继承旧惩罚，归零重来。
        val state = InterceptionState(InMemoryStore())
        repeat(3) { state.recordDismissal("com.a") }

        assertEquals(
            0,
            state.consecutiveDismissals("com.a", now),
            "没有划走时间戳 → 不静默，计数归零（惩罚为零）"
        )
    }

    @Test
    fun 重置划走计数同时清掉划走时刻() {
        val state = InterceptionState(InMemoryStore())

        state.recordDismissal("com.a", now)
        state.resetDismissals("com.a")

        assertEquals(0, state.consecutiveDismissals("com.a", now), "重置后归零")
        assertEquals(0L, state.lastDismissedAt("com.a"), "划走时刻一并清掉")
    }
}
