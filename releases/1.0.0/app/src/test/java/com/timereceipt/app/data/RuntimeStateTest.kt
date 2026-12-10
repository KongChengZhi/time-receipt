package com.timereceipt.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 运行时状态（[RuntimeState]）的验证。
 *
 * 波次 3 · W18「保活可见化」：心跳时间戳是「服务还活着没有」的唯一落盘证据，
 * 写盘频率与通道必须守住（高频写盘伤性能；用 commit 会 fsync）。
 */
class RuntimeStateTest {

    @Test
    fun `初始没有心跳记录`() {
        val state = RuntimeState(InMemoryStore())
        assertEquals(0L, state.lastHeartbeatMs)
    }

    @Test
    fun `记录心跳后可读回`() {
        val state = RuntimeState(InMemoryStore())
        assertTrue(state.recordHeartbeat(1_000_000L))
        assertEquals(1_000_000L, state.lastHeartbeatMs)
    }

    @Test
    fun `节流窗口内的第二次记录不落盘`() {
        val store = RecordingStore()
        val state = RuntimeState(store)
        state.recordHeartbeat(1_000_000L)
        val writes = store.applied.size
        // 5 秒后（tick 间隔）再记一次：被节流挡掉
        assertFalse(state.recordHeartbeat(1_005_000L))
        assertEquals(writes, store.applied.size)
        assertEquals(1_000_000L, state.lastHeartbeatMs)
    }

    @Test
    fun `超过节流窗口会再写一次`() {
        val store = RecordingStore()
        val state = RuntimeState(store)
        state.recordHeartbeat(1_000_000L)
        assertTrue(state.recordHeartbeat(1_015_000L))
        assertEquals(1_015_000L, state.lastHeartbeatMs)
    }

    @Test
    fun `心跳走apply通道不fsync`() {
        val store = RecordingStore()
        RuntimeState(store).recordHeartbeat(1_000L)
        assertEquals(1, store.applied.size)
        assertTrue(store.committed.isEmpty())
    }

    @Test
    fun `时钟回拨时仍然写盘`() {
        val state = RuntimeState(InMemoryStore())
        state.recordHeartbeat(1_000_000L)
        // 墙钟被用户改小：不能被节流卡住，否则心跳永远停在未来
        assertTrue(state.recordHeartbeat(900_000L))
        assertEquals(900_000L, state.lastHeartbeatMs)
    }

    @Test
    fun `节流判定是纯函数`() {
        // 从没写过 → 写
        assertTrue(RuntimeState.shouldWriteHeartbeat(0L, 1L))
        // 不足 15 秒 → 不写
        assertFalse(RuntimeState.shouldWriteHeartbeat(1_000_000L, 1_014_999L))
        // 刚好满 15 秒 → 写
        assertTrue(RuntimeState.shouldWriteHeartbeat(1_000_000L, 1_015_000L))
        // 时钟回拨 → 写
        assertTrue(RuntimeState.shouldWriteHeartbeat(1_000_000L, 999_999L))
    }

    @Test
    fun `断开时不归零心跳`() {
        val state = RuntimeState(InMemoryStore())
        state.recordHeartbeat(1_000_000L)
        // 归零就看不出「最后一次心跳是什么时候」了，界面要靠它说「X 分钟前」
        assertEquals(1_000_000L, state.lastHeartbeatMs)
    }
}
