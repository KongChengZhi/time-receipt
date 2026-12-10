package com.timereceipt.app.service

import com.timereceipt.app.domain.SessionTracker
import com.timereceipt.app.domain.TrackerState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 服务编排纯逻辑单测（审计 B1 / B2 / B5 / B10 的判定部分）。
 *
 * 本文件只依赖纯 Kotlin（service/ServiceRules.kt + domain 包），
 * 不需要 Android 运行时。
 */
class ServiceRulesTest {

    private val base = 1_000_000L
    private val managed = setOf("com.demo.shop")
    private val shop = "com.demo.shop"

    // ---- 息屏 / 锁屏不算消费（B2）----

    @Test
    fun `屏幕点亮且未锁屏时才算消费`() {
        assertTrue(ServiceRules.shouldAccumulate(screenInteractive = true, keyguardLocked = false))
    }

    @Test
    fun `息屏时不算消费`() {
        assertFalse(ServiceRules.shouldAccumulate(screenInteractive = false, keyguardLocked = false))
    }

    @Test
    fun `锁屏时不算消费`() {
        assertFalse(ServiceRules.shouldAccumulate(screenInteractive = true, keyguardLocked = true))
    }

    @Test
    fun `息屏加锁屏都不算消费`() {
        assertFalse(ServiceRules.shouldAccumulate(screenInteractive = false, keyguardLocked = true))
    }

    // ---- 离开即结算（B1）----

    @Test
    fun `离开被管控App时结算最后不足五秒的消费`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = SessionTracker.tick(entered, base + 5_000L)

        // 离开事件发生在 5 秒之后、下一次 tick 之前：这 3 秒必须入账
        val (settled, increment) = ServiceRules.settleOnLeave(afterTick, base + 8_000L)

        assertEquals(3L, increment)
        assertEquals(8L, settled.sessionSeconds)
        assertEquals(8_000L, settled.lastTickMs - base)
    }

    @Test
    fun `离开时结算不会把会话清零`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = SessionTracker.tick(entered, base + 5_000L)
        val (settled, _) = ServiceRules.settleOnLeave(afterTick, base + 6_000L)

        assertEquals(base, settled.sessionStartMs)
        assertEquals(6L, settled.sessionSeconds)
        assertTrue(settled.isManaged)
    }

    @Test
    fun `不在被管控App时离开不产生结算`() {
        val left = SessionTracker.onForeground(TrackerState(), "com.other.app", base, managed)
        val (settled, increment) = ServiceRules.settleOnLeave(left, base + 5_000L)

        assertEquals(0L, increment)
        assertEquals(0L, settled.sessionSeconds)
    }

    @Test
    fun `结算后切换包名会话延续不会重复计费`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = SessionTracker.tick(entered, base + 5_000L)
        val (settled, increment) = ServiceRules.settleOnLeave(afterTick, base + 7_000L)

        // 切到非管控包名：消费秒数保留（会话未断开），但不再累加
        val left = SessionTracker.onForeground(settled, "com.other.app", base + 7_000L, managed)
        assertEquals(7L, left.sessionSeconds)
        assertFalse(left.isManaged)

        val (_, afterLeave) = ServiceRules.settleOnLeave(left, base + 12_000L)
        assertEquals(0L, afterLeave)
    }

    // ---- 长间隔丢弃规则（三条结算路径共用，复核 P2-b）----

    @Test
    fun `冻结两小时后离开的增量被丢弃`() {
        // 进入被管控 App，基准停在 base
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        // 进程被 OEM 冻结 2 小时后才收到一次窗口事件（离开）
        val (settled, increment) = ServiceRules.settle(entered, base + 7_200_000L)

        assertEquals(0L, increment)
        assertEquals(0L, settled.sessionSeconds)
        // 计时基准推进到当前时刻，避免下一个 tick 再撞一次同一条守卫
        assertEquals(base + 7_200_000L, settled.lastTickMs)
    }

    @Test
    fun `冻结十秒后离开仍然正常结算十秒`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (settled, increment) = ServiceRules.settle(entered, base + 10_000L)

        assertEquals(10L, increment)
        assertEquals(10L, settled.sessionSeconds)
    }

    @Test
    fun `间隔恰好等于上限时正常结算`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (settled, increment) = ServiceRules.settle(entered, base + ServiceRules.MAX_GAP_MS)

        assertEquals(ServiceRules.MAX_GAP_MS / 1000L, increment)
        assertEquals(ServiceRules.MAX_GAP_MS / 1000L, settled.sessionSeconds)
    }

    @Test
    fun `间隔超过上限一毫秒时丢弃`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (settled, increment) = ServiceRules.settle(entered, base + ServiceRules.MAX_GAP_MS + 1L)

        assertEquals(0L, increment)
        assertEquals(0L, settled.sessionSeconds)
    }

    @Test
    fun `息屏结算与离开结算使用同一条规则`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val frozen = base + 7_200_000L

        // 离开路径
        val (leaveSettled, leaveIncrement) = ServiceRules.settle(entered, frozen)
        // 息屏路径（同一份规则，只是调用点不同）
        val (screenSettled, screenIncrement) = ServiceRules.settle(entered, frozen)

        assertEquals(leaveIncrement, screenIncrement)
        assertEquals(leaveSettled, screenSettled)
        assertEquals(0L, screenIncrement)
    }

    @Test
    fun `计时驱动路径同样丢弃长间隔`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, firstIncrement) = ServiceRules.settle(entered, base + 5_000L)
        assertEquals(5L, firstIncrement)

        // 停摆 20 秒后的 tick：整段丢弃，基准推进到当前时刻
        val (next, increment) = ServiceRules.settle(afterTick, base + 25_000L)

        assertEquals(0L, increment)
        assertEquals(5L, next.sessionSeconds)
        assertEquals(base + 25_000L, next.lastTickMs)
    }

    @Test
    fun `结算之后接一次tick不会重复计费`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = ServiceRules.settle(entered, base + 5_000L)
        // 离开时结算 3 秒
        val (settled, increment) = ServiceRules.settle(afterTick, base + 8_000L)
        assertEquals(3L, increment)

        // 之后再来一次 tick（+5 秒）：只应再加 5 秒，不重复算离开时那 3 秒
        val (next, tickIncrement) = ServiceRules.settle(settled, base + 13_000L)

        assertEquals(5L, tickIncrement)
        assertEquals(13L, next.sessionSeconds)
    }

    @Test
    fun `结算保留不足一秒的余数`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = ServiceRules.settle(entered, base + 5_000L)

        // 离开发生在 +8.3 秒：整秒增量 3 秒，300 毫秒余数留在基准里
        val (settled, increment) = ServiceRules.settle(afterTick, base + 8_300L)

        assertEquals(3L, increment)
        assertEquals(base + 8_000L, settled.lastTickMs)
    }

    @Test
    fun `没有计时基准时不产生无上限累加`() {
        // lastTickMs == 0：还没有基准，无从判断经过多久 → 丢弃，基准从当前时刻起算
        val fresh = TrackerState(currentPkg = shop, isManaged = true)
        val (settled, increment) = ServiceRules.settle(fresh, base + 7_200_000L)

        assertEquals(0L, increment)
        assertEquals(base + 7_200_000L, settled.lastTickMs)
    }

    @Test
    fun `停止判定只认超过上限的间隔`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)

        assertFalse(ServiceRules.shouldDiscardGap(entered, base + ServiceRules.MAX_GAP_MS))
        assertTrue(ServiceRules.shouldDiscardGap(entered, base + ServiceRules.MAX_GAP_MS + 1L))
        // 没有计时基准 → 一律按丢弃处理
        assertTrue(ServiceRules.shouldDiscardGap(TrackerState(), base + 7_200_000L))
    }

    // ---- 结算该不该入账 ----

    @Test
    fun `被管控中且总开关打开时结算入账`() {
        assertEquals(3L, ServiceRules.billableSeconds(true, 3L, true))
    }

    @Test
    fun `总开关关闭时结算不入账`() {
        assertEquals(0L, ServiceRules.billableSeconds(true, 3L, false))
    }

    @Test
    fun `本来不在被管控App里时结算不入账`() {
        assertEquals(0L, ServiceRules.billableSeconds(false, 3L, true))
    }

    @Test
    fun `没有正增量时结算不入账`() {
        assertEquals(0L, ServiceRules.billableSeconds(true, 0L, true))
    }

    // ---- 跨日（B5）----

    @Test
    fun `还没有日期记录时不算跨日`() {
        assertFalse(ServiceRules.isDayRolled(null, "20261206"))
    }

    @Test
    fun `日期与今天相同不算跨日`() {
        assertFalse(ServiceRules.isDayRolled("20261206", "20261206"))
    }

    @Test
    fun `日期变了算跨日`() {
        assertTrue(ServiceRules.isDayRolled("20261205", "20261206"))
    }

    // ---- 冷却顺序（B10）----

    @Test
    fun `通知可用时才写冷却时间戳`() {
        assertTrue(ServiceRules.shouldWriteCooldown(notificationsEnabled = true))
    }

    @Test
    fun `通知被禁用时不写冷却时间戳`() {
        assertFalse(ServiceRules.shouldWriteCooldown(notificationsEnabled = false))
    }

    // ---- 亮屏重置计时基准（B2）----

    @Test
    fun `重置基准只推进计时基准不动其它字段`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = SessionTracker.tick(entered, base + 5_000L)

        val reset = ServiceRules.resetBaseline(afterTick, base + 60_000L)

        assertEquals(base + 60_000L, reset.lastTickMs)
        assertEquals(5L, reset.sessionSeconds)
        assertEquals(base, reset.sessionStartMs)
        assertEquals(shop, reset.currentPkg)
        assertTrue(reset.isManaged)
    }

    @Test
    fun `重置基准后第一个tick不产生巨额增量`() {
        val entered = SessionTracker.onForeground(TrackerState(), shop, base, managed)
        val (afterTick, _) = SessionTracker.tick(entered, base + 5_000L)
        val reset = ServiceRules.resetBaseline(afterTick, base + 60_000L)

        val (next, increment) = SessionTracker.tick(reset, base + 65_000L)

        assertEquals(5L, increment)
        assertEquals(10L, next.sessionSeconds)
    }
}
