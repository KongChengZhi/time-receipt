package com.timereceipt.app.overlay

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 自回声护栏单测（2026-12-12 真机 P0：浮窗挂上后约 170ms 就被自己的窗口事件撤掉）。
 *
 * 背景见 [SoftOverlaySpec.SELF_ECHO_GUARD_MS]：
 * 浮窗本身是本应用的一个窗口 → 系统派发一条 packageName = 本应用包名 的窗口事件 →
 * 服务侧当成「用户离开了被管控 App」→ 撤窗 → 小票用户看不见。
 */
class SoftOverlaySelfEchoTest {

    @Test
    fun 浮窗刚挂上就来的撤窗请求算自回声() {
        // 真机实测：overlay added 之后 155ms 就收到自己窗口的事件。
        assertTrue(SoftOverlaySpec.isSelfEchoRemoval(0L))
        assertTrue(SoftOverlaySpec.isSelfEchoRemoval(155L))
        assertTrue(SoftOverlaySpec.isSelfEchoRemoval(SoftOverlaySpec.SELF_ECHO_GUARD_MS - 1L))
    }

    @Test
    fun 护栏窗口之外的撤窗请求照常执行() {
        assertFalse(SoftOverlaySpec.isSelfEchoRemoval(SoftOverlaySpec.SELF_ECHO_GUARD_MS))
        assertFalse(SoftOverlaySpec.isSelfEchoRemoval(5_000L))
    }

    @Test
    fun 还没挂过浮窗就不算自回声() {
        // 负数 = 没挂过（elapsedSinceShowMs 的哨兵值）。
        assertFalse(SoftOverlaySpec.isSelfEchoRemoval(-1L))
    }

    @Test
    fun 护栏窗口是一秒半() {
        assertTrue(SoftOverlaySpec.SELF_ECHO_GUARD_MS in 1_000L..2_000L)
    }
}
