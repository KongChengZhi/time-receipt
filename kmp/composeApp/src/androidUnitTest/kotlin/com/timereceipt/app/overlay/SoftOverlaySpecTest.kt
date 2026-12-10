package com.timereceipt.app.overlay

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 浮窗窗口参数单测（规格 §3 的硬指标）。
 */
class SoftOverlaySpecTest {

    @Test
    fun 尺寸是包裹内容而不是全屏() {
        assertEquals(-2, SoftOverlaySpec.WRAP_CONTENT)
    }

    @Test
    fun 窗口类型是无障碍悬浮窗() {
        // ★ 2032 = WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        //   （= FIRST_SYSTEM_WINDOW + 32）。
        //   2038 是 TYPE_APPLICATION_OVERLAY（FIRST_SYSTEM_WINDOW + 38），
        //   属 alert window → 系统要求 SYSTEM_ALERT_WINDOW 权限 → 真机被拒
        //   （2026-12-10 真机 P0）。
        assertEquals(2032, SoftOverlaySpec.TYPE_ACCESSIBILITY_OVERLAY)
    }

    @Test
    fun 卡外点击标志位是framework的真实值() {
        // 0x40 是 FLAG_TOUCHABLE_WHEN_WAKING，真正的 FLAG_WATCH_OUTSIDE_TOUCH 是 0x40000。
        // 写错就收不到 ACTION_OUTSIDE → 「点卡外 → 划走」永远判不出来。
        assertEquals(0x00040000, SoftOverlaySpec.FLAG_WATCH_OUTSIDE_TOUCH)
    }

    @Test
    fun 布局标志位是framework的真实值() {
        // 0x10000000 是 FLAG_LOCAL_FOCUS_MODE，真正的 FLAG_LAYOUT_IN_SCREEN 是 0x100。
        assertEquals(0x00000100, SoftOverlaySpec.FLAG_LAYOUT_IN_SCREEN)
    }

    @Test
    fun 卡外点击穿透到下面的应用() {
        assertTrue(SoftOverlaySpec.isTouchThroughModal(SoftOverlaySpec.FLAGS))
    }

    @Test
    fun 卡外点击本窗口也收到() {
        assertTrue(SoftOverlaySpec.watchesOutsideTouch(SoftOverlaySpec.FLAGS))
    }

    @Test
    fun 窗口可聚焦以便显示按钮() {
        assertTrue(SoftOverlaySpec.isFocusable(SoftOverlaySpec.FLAGS))
    }

    @Test
    fun 标志位组合正确() {
        assertEquals(
            SoftOverlaySpec.FLAG_NOT_TOUCH_MODAL or
                SoftOverlaySpec.FLAG_WATCH_OUTSIDE_TOUCH or
                SoftOverlaySpec.FLAG_LAYOUT_IN_SCREEN,
            SoftOverlaySpec.FLAGS
        )
    }

    @Test
    fun 卡片高度不超过屏幕四成() {
        // 800dp 高的屏 → 上限 320dp
        assertEquals(320, SoftOverlaySpec.maxCardHeightDp(800))
        assertTrue(SoftOverlaySpec.maxCardHeightDp(1000) <= 400)
    }

    @Test
    fun 卡片高度至少一像素() {
        assertEquals(1, SoftOverlaySpec.maxCardHeightDp(0))
        assertEquals(1, SoftOverlaySpec.maxCardHeightDp(1))
    }
}
