package com.timereceipt.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 服务健康状态判定（[ServiceHealth]）的验证。
 *
 * 波次 3 · W18「保活可见化」：真机上小米冻结本应用 → 无障碍服务被解绑 →
 * 既不统计也不提醒，用户完全无感。这里锁住「什么时候该说失联」的口径，
 * 以及文案**如实**（不夸大、不承诺做不到的事）。
 *
 * K4c 移植说明：断言从 org.junit 换成 kotlin.test，**期望值一条未改**。
 */
class ServiceHealthTest {

    private val now = 1_000_000_000L

    @Test
    fun `连着且心跳新鲜_判定为正常`() {
        assertEquals(
            ServiceHealthStatus.CONNECTED,
            ServiceHealth.evaluate(lastHeartbeatMs = now - 3_000L, nowMs = now, serviceConnected = true)
        )
    }

    @Test
    fun `刚连上还没写过心跳_判定为正常`() {
        assertEquals(
            ServiceHealthStatus.CONNECTED,
            ServiceHealth.evaluate(lastHeartbeatMs = 0L, nowMs = now, serviceConnected = true)
        )
    }

    @Test
    fun `没连上且心跳陈旧_判定为已断开`() {
        assertEquals(
            ServiceHealthStatus.DISCONNECTED,
            ServiceHealth.evaluate(
                lastHeartbeatMs = now - 5 * 60_000L,
                nowMs = now,
                serviceConnected = false
            )
        )
    }

    @Test
    fun `没连上但心跳刚断_也判定为已断开`() {
        // 断开瞬间也不能报「正常」——此刻用户已经收不到提醒了
        assertEquals(
            ServiceHealthStatus.DISCONNECTED,
            ServiceHealth.evaluate(lastHeartbeatMs = now - 1_000L, nowMs = now, serviceConnected = false)
        )
    }

    @Test
    fun `连着但心跳停了_判定为已冻结`() {
        assertEquals(
            ServiceHealthStatus.FROZEN,
            ServiceHealth.evaluate(
                lastHeartbeatMs = now - 8 * 60_000L,
                nowMs = now,
                serviceConnected = true
            )
        )
    }

    @Test
    fun `心跳为0且没连上_判定为从未连接`() {
        assertEquals(
            ServiceHealthStatus.NEVER_CONNECTED,
            ServiceHealth.evaluate(lastHeartbeatMs = 0L, nowMs = now, serviceConnected = false)
        )
    }

    @Test
    fun `时钟回拨_心跳比现在新视为正常`() {
        assertEquals(
            ServiceHealthStatus.CONNECTED,
            ServiceHealth.evaluate(
                lastHeartbeatMs = now + 60_000L,
                nowMs = now,
                serviceConnected = false
            )
        )
    }

    @Test
    fun `心跳陈旧阈值可覆盖`() {
        // 阈值以内的陈旧心跳仍算正常（息屏/doze 会把 tick 间隔拉长）
        assertEquals(
            ServiceHealthStatus.CONNECTED,
            ServiceHealth.evaluate(
                lastHeartbeatMs = now - 30_000L,
                nowMs = now,
                serviceConnected = true,
                staleThresholdMs = 60_000L
            )
        )
        assertEquals(
            ServiceHealthStatus.FROZEN,
            ServiceHealth.evaluate(
                lastHeartbeatMs = now - 30_000L,
                nowMs = now,
                serviceConnected = true,
                staleThresholdMs = 10_000L
            )
        )
    }

    @Test
    fun `心跳多久之前_按秒分时天`() {
        assertEquals("刚刚", ServiceHealth.heartbeatAgoText(now - 100L, now))
        assertEquals("3 秒前", ServiceHealth.heartbeatAgoText(now - 3_000L, now))
        assertEquals("12 分钟前", ServiceHealth.heartbeatAgoText(now - 12 * 60_000L, now))
        assertEquals("2 小时前", ServiceHealth.heartbeatAgoText(now - 2 * 3_600_000L, now))
        assertEquals("3 天前", ServiceHealth.heartbeatAgoText(now - 3 * 86_400_000L, now))
        assertEquals("从未", ServiceHealth.heartbeatAgoText(0L, now))
    }

    @Test
    fun `状态文案包含心跳时间`() {
        // 1.0.0 正式版：状态串只说「统计状态：X」，「最后更新」的时间移到详情行。
        val normal = ServiceHealth.statusText(
            ServiceHealthStatus.CONNECTED,
            now - 3_000L,
            now
        )
        assertTrue(normal.contains("统计状态"))
        assertTrue(normal.contains("正常"))
        assertFalse(normal.contains("心跳"))
        // 时间信息仍在详情行里（不丢信息，只是不再用内部术语）
        val normalDetail = ServiceHealth.detail(
            ServiceHealthStatus.CONNECTED,
            now - 3_000L,
            now
        )
        assertTrue(normalDetail.contains("3 秒前"))

        val broken = ServiceHealth.statusText(
            ServiceHealthStatus.DISCONNECTED,
            now - 12 * 60_000L,
            now
        )
        assertTrue(broken.contains("已断开"))
        assertFalse(broken.contains("心跳"))
        val brokenDetail = ServiceHealth.detail(
            ServiceHealthStatus.DISCONNECTED,
            now - 12 * 60_000L,
            now
        )
        assertTrue(brokenDetail.contains("12 分钟前"))
    }

    @Test
    fun `从未连接与已冻结各有各的说法`() {
        val never = ServiceHealth.statusText(ServiceHealthStatus.NEVER_CONNECTED, 0L, now)
        assertTrue(never.contains("从未连接"))
        assertFalse(never.contains("心跳"))
        val neverDetail = ServiceHealth.detail(ServiceHealthStatus.NEVER_CONNECTED, 0L, now)
        assertTrue(neverDetail.contains("从来没有启动过"))

        val frozen = ServiceHealth.statusText(
            ServiceHealthStatus.FROZEN,
            now - 8 * 60_000L,
            now
        )
        assertTrue(frozen.contains("已冻结"))
        val frozenDetail = ServiceHealth.detail(
            ServiceHealthStatus.FROZEN,
            now - 8 * 60_000L,
            now
        )
        assertTrue(frozenDetail.contains("8 分钟前"))
    }

    @Test
    fun `失联文案如实说明后果`() {
        val detail = ServiceHealth.detail(
            ServiceHealthStatus.DISCONNECTED,
            now - 12 * 60_000L,
            now
        )
        assertTrue(detail.contains("都停了"))
        // 不夸大：只说「可能」，不说「一定被冻结」
        val hint = ServiceHealth.recoveryHint(ServiceHealthStatus.FROZEN)
        assertTrue(hint.contains("可能"))
        assertFalse(hint.contains("一定"))
    }

    @Test
    fun `正常状态不刷屏不给恢复动作`() {
        assertFalse(ServiceHealth.needsRecovery(ServiceHealthStatus.CONNECTED))
        assertTrue(ServiceHealth.needsRecovery(ServiceHealthStatus.DISCONNECTED))
        assertTrue(ServiceHealth.needsRecovery(ServiceHealthStatus.NEVER_CONNECTED))
        assertTrue(ServiceHealth.needsRecovery(ServiceHealthStatus.FROZEN))
    }

    @Test
    fun `恢复动作_小米给两个其它给一个`() {
        assertEquals(
            listOf(
                ServiceHealth.RecoveryAction.RESTART_ACCESSIBILITY,
                ServiceHealth.RecoveryAction.XIAOMI_AUTOSTART
            ),
            ServiceHealth.recoveryActions(isXiaomiDevice = true)
        )
        assertEquals(
            listOf(ServiceHealth.RecoveryAction.RESTART_ACCESSIBILITY),
            ServiceHealth.recoveryActions(isXiaomiDevice = false)
        )
    }

    @Test
    fun `恢复动作文案`() {
        assertEquals(
            "关一次再开",
            ServiceHealth.actionLabel(ServiceHealth.RecoveryAction.RESTART_ACCESSIBILITY)
        )
        assertEquals(
            "小米自启动",
            ServiceHealth.actionLabel(ServiceHealth.RecoveryAction.XIAOMI_AUTOSTART)
        )
    }
}
