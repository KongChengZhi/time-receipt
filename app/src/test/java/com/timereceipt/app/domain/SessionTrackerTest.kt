package com.timereceipt.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 前台会话追踪：进入/离开/切换/断开，以及计时累加的秒数取整。 */
class SessionTrackerTest {

    private val base = 1_000_000L
    private val managed = setOf("com.demo.shop", "com.demo.video")
    private val shop = "com.demo.shop"
    private val video = "com.demo.video"

    @Test
    fun `进入被管控App则开始新会话`() {
        val prev = TrackerState()
        val next = SessionTracker.onForeground(prev, shop, base, managed)

        assertTrue(next.isManaged)
        assertEquals(shop, next.currentPkg)
        assertEquals(0L, next.sessionSeconds)
        assertEquals(base, next.sessionStartMs)
        assertEquals(0L, next.awaySinceMs)
        assertTrue(SessionTracker.isNewSession(prev, next))
    }

    @Test
    fun `在被管控App内间隔五秒tick两次第二次增量五秒`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterFirst, firstDelta) = SessionTracker.tick(entered, base)
        val (afterSecond, secondDelta) = SessionTracker.tick(afterFirst, base + 5_000L)

        assertEquals(0L, firstDelta)
        assertEquals(5L, secondDelta)
        assertEquals(5L, afterSecond.sessionSeconds)
    }

    @Test
    fun `不足一秒的余数保留到下一次tick累计`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterFirst, firstDelta) = SessionTracker.tick(entered, base)
        val (afterSecond, secondDelta) = SessionTracker.tick(afterFirst, base + 3_700L)
        val (afterThird, thirdDelta) = SessionTracker.tick(afterSecond, base + 4_400L)

        assertEquals(0L, firstDelta)
        assertEquals(3L, secondDelta)
        assertEquals(1L, thirdDelta)
        assertEquals(4L, afterThird.sessionSeconds)
    }

    @Test
    fun `切到非被管控App则离开会话并记录离开时间`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)
        val left = SessionTracker.onForeground(ticked, "com.other.app", base + 6_000L, managed)

        assertFalse(left.isManaged)
        assertEquals("com.other.app", left.currentPkg)
        assertEquals(base + 6_000L, left.awaySinceMs)
        assertEquals(5L, left.sessionSeconds) // 会话尚未断开，消费秒数保留

        val (afterAway, awayDelta) = SessionTracker.tick(left, base + 11_000L)
        assertEquals(0L, awayDelta)
        assertEquals(5L, afterAway.sessionSeconds)
    }

    @Test
    fun `离开满三分钟后tick则会话清零`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)
        val left = SessionTracker.onForeground(ticked, null, base + 6_000L, managed)

        val (afterBreak, breakDelta) = SessionTracker.tick(left, base + 6_000L + Policy.BREAK_MS)

        assertEquals(0L, breakDelta)
        assertEquals(0L, afterBreak.sessionSeconds)
        assertEquals(0L, afterBreak.sessionStartMs)
        assertEquals(0L, afterBreak.awaySinceMs)
    }

    @Test
    fun `离开未满三分钟重新进入同一被管控App则会话延续`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)
        val left = SessionTracker.onForeground(ticked, "com.other.app", base + 6_000L, managed)

        val back = SessionTracker.onForeground(left, shop, base + 6_000L + 120_000L, managed)

        assertTrue(back.isManaged)
        assertEquals(5L, back.sessionSeconds) // 消费秒数不清零
        assertEquals(base, back.sessionStartMs)
        assertEquals(0L, back.awaySinceMs)
        assertFalse(SessionTracker.isNewSession(left, back))
    }

    @Test
    fun `切到另一个被管控App视为新会话`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)

        val switched = SessionTracker.onForeground(ticked, video, base + 6_000L, managed)

        assertTrue(switched.isManaged)
        assertEquals(video, switched.currentPkg)
        // ★ 波次 3 · W21（2026-12-09 真机 P0 ②）：切到**另一个**被管控 App
        //   = 进入新的商品（规格 §2「刚进入某个被管控 App（新的前台会话）」）
        //   → 重新计时（新 sessionStartMs）+ 消费秒数归零 + 重新触发「打开商品」提醒。
        //   （这一条与旧期望「视为同一会话延续」冲突，按 root 拍板改写。）
        assertEquals(base + 6_000L, switched.sessionStartMs)
        assertEquals(0L, switched.sessionSeconds)
        assertTrue(SessionTracker.isNewSession(ticked, switched))
    }

    @Test
    fun `离开未满三分钟切到另一个被管控App也算新会话`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)
        val left = SessionTracker.onForeground(ticked, "com.other.app", base + 6_000L, managed)

        val switched = SessionTracker.onForeground(left, video, base + 6_000L + 120_000L, managed)

        assertTrue(switched.isManaged)
        assertEquals(video, switched.currentPkg)
        assertEquals(base + 6_000L + 120_000L, switched.sessionStartMs)
        assertEquals(0L, switched.sessionSeconds)
        assertTrue(SessionTracker.isNewSession(left, switched))
    }

    @Test
    fun `在两个被管控App之间来回切每次都是新会话`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val switched = SessionTracker.onForeground(entered, video, base + 1_000L, managed)
        val back = SessionTracker.onForeground(switched, shop, base + 2_000L, managed)

        assertTrue(SessionTracker.isNewSession(switched, back))
        assertEquals(base + 2_000L, back.sessionStartMs)
        assertEquals(0L, back.sessionSeconds)
    }

    @Test
    fun `离开期间会话归属的包名保留`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val left = SessionTracker.onForeground(entered, "com.other.app", base + 1_000L, managed)

        assertEquals("com.other.app", left.currentPkg)
        assertEquals(shop, left.sessionPkg) // 会话还归属原来的商品（3 分钟规则）
    }

    @Test
    fun `离开满三分钟会话断开后归属包名清空`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val left = SessionTracker.onForeground(entered, "com.other.app", base + 1_000L, managed)

        val (broken, _) = SessionTracker.tick(left, base + 1_000L + Policy.BREAK_MS)

        assertNull(broken.sessionPkg)
    }

    @Test
    fun `onForeground传入null包名不崩溃`() {
        val empty = SessionTracker.onForeground(TrackerState(), null, base, managed)
        assertNull(empty.currentPkg)
        assertFalse(empty.isManaged)
        assertEquals(0L, empty.awaySinceMs)

        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val left = SessionTracker.onForeground(entered, null, base + 1_000L, managed)
        assertFalse(left.isManaged)
        assertEquals(base + 1_000L, left.awaySinceMs)
    }

    @Test
    fun `断开满三分钟后重新进入则算新会话`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val left = SessionTracker.onForeground(entered, "com.other.app", base + 1_000L, managed)
        val (broken, _) = SessionTracker.tick(left, base + 1_000L + Policy.BREAK_MS)

        val back = SessionTracker.onForeground(broken, shop, base + 1_000L + Policy.BREAK_MS, managed)

        assertTrue(back.isManaged)
        assertEquals(0L, back.sessionSeconds)
        assertTrue(SessionTracker.isNewSession(broken, back))
    }

    @Test
    fun `离开未满三分钟时tick不会清零会话`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (ticked, _) = SessionTracker.tick(entered, base + 5_000L)
        val left = SessionTracker.onForeground(ticked, "com.other.app", base + 6_000L, managed)

        val (afterShortAway, delta) = SessionTracker.tick(left, base + 6_000L + 100_000L)

        assertEquals(0L, delta)
        assertEquals(5L, afterShortAway.sessionSeconds)
        assertEquals(base, afterShortAway.sessionStartMs)
        assertEquals(base + 6_000L, afterShortAway.awaySinceMs)
    }
}
