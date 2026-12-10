package com.timereceipt.app.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 系统 UI 判定与「延迟确认离开」的**纯逻辑**单测（波次 3 · W21，2026-12-09 真机 P0 ①）。
 *
 * 本文件只依赖纯 Kotlin（service/SystemUiWindows.kt），不需要 Android 运行时。
 */
class SystemUiWindowsTest {

    // ---- 精确清单命中 ----

    @Test
    fun `AOSP系统UI算系统窗口`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.systemui"))
        assertTrue(SystemUiWindows.isSystemUiPackage("android"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.permissioncontroller"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.shell"))
    }

    @Test
    fun `MIUI系统窗口算系统窗口`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.home"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.systemui.plugin"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.securitycenter"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.permcenter"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.screenshot"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.screenrecorder"))
    }

    @Test
    fun `输入法窗口算系统窗口`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.inputmethod.latin"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.google.android.inputmethod.latin"))
    }

    @Test
    fun `自身包名算系统窗口`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.timereceipt.app"))
        // 运行时传入的自身包名同样算系统窗口
        assertTrue(SystemUiWindows.isSystemUiPackage("com.example.myapp", "com.example.myapp"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.example.myapp", "com.example.other"))
    }

    // ---- 有限前缀命中 ----

    @Test
    fun `系统组件前缀命中`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.systemui.plugin.globalactions"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.providers.media"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.inputmethod.latin.extra"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.google.android.inputmethod.latin.ime"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.systemui.plugin"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.permcenter.sub"))
    }

    // ---- 普通 App 不命中（取舍：不用 com.miui / com.xiaomi 整体前缀）----

    @Test
    fun `普通App不算系统窗口`() {
        assertFalse(SystemUiWindows.isSystemUiPackage("com.tencent.mobileqq"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.tencent.mm"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.example.shop"))
    }

    @Test
    fun `小米自家App不算系统窗口`() {
        // 用整体前缀会把这些普通 App 也当成系统 UI → 浮窗会挂在别人 App 上
        assertFalse(SystemUiWindows.isSystemUiPackage("com.xiaomi.market"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.video"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.gallery"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.notes"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.bugreport"))
    }

    @Test
    fun `空串不算系统窗口`() {
        assertFalse(SystemUiWindows.isSystemUiPackage(""))
    }

    // ---- 窗口事件分派 ----

    @Test
    fun `系统UI窗口直接忽略`() {
        assertEquals(
            SystemUiWindows.WindowDecision.IGNORE,
            SystemUiWindows.resolveWindowEvent(isSystemUi = true, isManagedPkg = false)
        )
    }

    @Test
    fun `系统UI优先于被管控判定`() {
        assertEquals(
            SystemUiWindows.WindowDecision.IGNORE,
            SystemUiWindows.resolveWindowEvent(isSystemUi = true, isManagedPkg = true)
        )
    }

    @Test
    fun `被管控App立即处理`() {
        assertEquals(
            SystemUiWindows.WindowDecision.PROCESS_MANAGED,
            SystemUiWindows.resolveWindowEvent(isSystemUi = false, isManagedPkg = true)
        )
    }

    @Test
    fun `未知包名走延迟确认`() {
        assertEquals(
            SystemUiWindows.WindowDecision.DEFER_LEAVE,
            SystemUiWindows.resolveWindowEvent(isSystemUi = false, isManagedPkg = false)
        )
    }

    @Test
    fun `延迟窗口内收到被管控事件则这次离开作废`() {
        assertEquals(
            SystemUiWindows.WindowDecision.IGNORE,
            SystemUiWindows.resolveWindowEvent(
                isSystemUi = false,
                isManagedPkg = false,
                managedEventDuringDelay = true
            )
        )
    }

    // ---- 延迟确认的最终判定 ----

    @Test
    fun `延迟窗口内没有回到被管控App则确认真的离开`() {
        assertTrue(SystemUiWindows.confirmDeferredLeave(managedEventDuringDelay = false))
    }

    @Test
    fun `延迟窗口内回到过被管控App则不确认离开`() {
        assertFalse(SystemUiWindows.confirmDeferredLeave(managedEventDuringDelay = true))
    }

    @Test
    fun `延迟确认窗口在一秒二左右`() {
        assertTrue(SystemUiWindows.LEAVE_CONFIRM_DELAY_MS in 800L..2_000L)
    }

    // ---- 2026-12-10 真机 P0 ② 补漏：负一屏 / 搜索框 / 语音助手 ----

    /**
     * 真机复现（2026-12-09）：多任务 / 负一屏 / 搜索框抢焦点时，
     * 窗口事件里的包名是 personalassistant / quicksearchbox，
     * 原清单没列 → 1.2 秒延迟确认后被判成「真离开」→ 浮窗被误撤。
     *
     * 真机日志：
     *   leave confirmed after 1200ms pkg=com.miui.personalassistant
     *   overlay dismissed: LEFT_MANAGED_APP
     */
    @Test
    fun `负一屏与搜索框算系统窗口不触发撤窗`() {
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.personalassistant"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.android.quicksearchbox"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.search"))
        assertTrue(SystemUiWindows.isSystemUiPackage("com.miui.voiceassist"))
    }

    @Test
    fun `负一屏窗口事件被判为忽略而不是延迟确认`() {
        assertEquals(
            SystemUiWindows.WindowDecision.IGNORE,
            SystemUiWindows.resolveWindowEvent(
                isSystemUi = SystemUiWindows.isSystemUiPackage("com.miui.personalassistant"),
                isManagedPkg = false
            )
        )
        assertEquals(
            SystemUiWindows.WindowDecision.IGNORE,
            SystemUiWindows.resolveWindowEvent(
                isSystemUi = SystemUiWindows.isSystemUiPackage("com.android.quicksearchbox"),
                isManagedPkg = false
            )
        )
    }

    /**
     * 补漏不能矫枉过正：负一屏 / 搜索框是系统 UI，
     * 但小米自家普通 App 仍然**不是**系统 UI（否则浮窗会挂在别人 App 上）。
     */
    @Test
    fun `补漏不影响小米自家普通App的判定`() {
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.video"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.miui.gallery"))
        assertFalse(SystemUiWindows.isSystemUiPackage("com.xiaomi.market"))
    }
}
