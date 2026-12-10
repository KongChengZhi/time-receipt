package com.timereceipt.app.service

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 系统层窗口包名判定单测。
 *
 * 覆盖 1.0.0 真机 P0 的两条漏判（搜索框 / 负一屏）与一批真实 App 的反例。
 */
class SystemUiPackagesTest {

    @Test
    fun 通知栏是系统层() {
        assertTrue(SystemUiPackages.isSystemUi("com.android.systemui"))
    }

    @Test
    fun 负一屏是系统层() {
        // ★ 1.0.0 P0：原实现漏判，导致浮窗被误撤
        assertTrue(SystemUiPackages.isSystemUi("com.miui.personalassistant"))
    }

    @Test
    fun 搜索框是系统层() {
        // ★ 1.0.0 P0：原实现漏判，导致浮窗被误撤
        assertTrue(SystemUiPackages.isSystemUi("com.android.quicksearchbox"))
    }

    @Test
    fun 桌面是系统层() {
        assertTrue(SystemUiPackages.isSystemUi("com.miui.home"))
        assertTrue(SystemUiPackages.isSystemUi("com.android.launcher3"))
        assertTrue(SystemUiPackages.isSystemUi("com.google.android.apps.nexuslauncher"))
    }

    @Test
    fun 输入法是系统层() {
        assertTrue(SystemUiPackages.isSystemUi("com.android.inputmethod.latin"))
        assertTrue(SystemUiPackages.isSystemUi("com.google.android.inputmethod.latin"))
        assertTrue(SystemUiPackages.isSystemUi("com.miui.inputmethod"))
    }

    @Test
    fun 权限与安装弹窗是系统层() {
        assertTrue(SystemUiPackages.isSystemUi("com.android.permissioncontroller"))
        assertTrue(SystemUiPackages.isSystemUi("com.android.packageinstaller"))
    }

    @Test
    fun 真实应用不是系统层() {
        assertFalse(SystemUiPackages.isSystemUi("com.ss.android.ugc.aweme"))
        assertFalse(SystemUiPackages.isSystemUi("com.tencent.mm"))
        assertFalse(SystemUiPackages.isSystemUi("com.xingin.xhs"))
        assertFalse(SystemUiPackages.isSystemUi("com.timereceipt.soft"))
    }

    @Test
    fun 空包名不是系统层() {
        assertFalse(SystemUiPackages.isSystemUi(null))
        assertFalse(SystemUiPackages.isSystemUi(""))
    }

    @Test
    fun 前缀不会误伤相似包名() {
        // 前缀是「com.android.inputmethod」，不能命中无关包
        assertFalse(SystemUiPackages.isSystemUi("com.android.inputmethodx"))
        assertFalse(SystemUiPackages.isSystemUi("com.miui.inputmethoder"))
    }
}
