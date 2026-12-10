package com.timereceipt.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * 回桌面决策与通道的单测（审计 A4.4 / E 段）。
 *
 * [HomeRules] 与 [HomeAction] 都是零 Android import 的纯 Kotlin，可直接 JVM 单测：
 * - HomeRules：路由决策（服务通道 / 回退 Intent / 只记日志）
 * - HomeAction：通道注册与实例归属（令牌不匹配时不误注销新实例）
 */
class HomeRulesTest {

    /**
     * 每个用例前把单例通道清空（[HomeAction] 是 object，状态跨用例共享）。
     * 先注册再注销 = 无条件清空：不依赖上一轮残留的是哪个令牌。
     */
    @Before
    fun resetChannel() {
        HomeAction.register(token) { false }
        HomeAction.unregister(token)
    }

    // ---- 决策一：是否需要回桌面 ----

    @Test
    fun `退货单写入成功才回桌面`() {
        assertTrue(HomeRules.shouldGoHome(refundWritten = true))
    }

    @Test
    fun `退货单没写成就不回桌面`() {
        assertFalse(HomeRules.shouldGoHome(refundWritten = false))
    }

    // ---- 决策二：首步路由 ----

    @Test
    fun `服务已连接时首选服务通道`() {
        assertEquals(HomeRules.Route.VIA_SERVICE, HomeRules.initialRoute(serviceAvailable = true))
    }

    @Test
    fun `服务未连接时走回退路径`() {
        assertEquals(
            HomeRules.Route.VIA_BACKGROUND_INTENT,
            HomeRules.initialRoute(serviceAvailable = false)
        )
    }

    // ---- 决策三：服务通道结果 -> 后续路由 ----

    @Test
    fun `服务通道成功即完成不再回退`() {
        assertEquals(
            HomeRules.Route.VIA_SERVICE,
            HomeRules.afterService(HomeRules.ServiceOutcome.SUCCEEDED)
        )
    }

    @Test
    fun `服务通道被拒绝时降级到回退路径`() {
        assertEquals(
            HomeRules.Route.VIA_BACKGROUND_INTENT,
            HomeRules.afterService(HomeRules.ServiceOutcome.REJECTED)
        )
    }

    @Test
    fun `服务通道抛异常时降级到回退路径`() {
        assertEquals(
            HomeRules.Route.VIA_BACKGROUND_INTENT,
            HomeRules.afterService(HomeRules.ServiceOutcome.ERROR)
        )
    }

    @Test
    fun `服务不可用时降级到回退路径`() {
        assertEquals(
            HomeRules.Route.VIA_BACKGROUND_INTENT,
            HomeRules.afterService(HomeRules.ServiceOutcome.UNAVAILABLE)
        )
    }

    // ---- 决策四：回退路径结果 ----

    @Test
    fun `回退Intent成功即收工`() {
        assertEquals(
            HomeRules.Route.VIA_BACKGROUND_INTENT,
            HomeRules.afterBackgroundIntent(started = true)
        )
    }

    @Test
    fun `回退Intent也失败时只记日志不再重试`() {
        assertEquals(
            HomeRules.Route.LOG_ONLY,
            HomeRules.afterBackgroundIntent(started = false)
        )
    }

    // ---- 通道：注册 / 注销 / 请求 ----

    @Test
    fun `未注册时通道不可用且请求失败`() {
        HomeAction.unregister(token)
        assertFalse(HomeAction.isAvailable())
        assertFalse(HomeAction.request())
    }

    @Test
    fun `注册后通道可用且请求返回回调结果`() {
        HomeAction.register(token) { true }
        assertTrue(HomeAction.isAvailable())
        assertTrue(HomeAction.request())
    }

    @Test
    fun `请求会收到回调的失败结果`() {
        HomeAction.register(token) { false }
        assertTrue(HomeAction.isAvailable())
        assertFalse(HomeAction.request())
    }

    @Test
    fun `注销后通道不可用`() {
        HomeAction.register(token) { true }
        HomeAction.unregister(token)
        assertFalse(HomeAction.isAvailable())
    }

    @Test
    fun `旧实例注销不会抹掉新实例的回调`() {
        val newToken = Any()
        HomeAction.register(newToken) { true }
        // 旧实例令牌不匹配：注销应被忽略
        HomeAction.unregister(token)
        assertTrue(HomeAction.isAvailable())
        assertTrue(HomeAction.request())
    }

    @Test
    fun `回调抛异常时异常向上抛由调用方降级`() {
        HomeAction.register(token) { throw IllegalStateException("boom") }
        val thrown = runCatching { HomeAction.request() }.exceptionOrNull()
        assertTrue(thrown is IllegalStateException)
    }

    companion object {
        /** 本测试类专用的实例令牌（每个测试用例共用同一个对象即可）。 */
        private val token = Any()
    }
}
