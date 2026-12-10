package com.timereceipt.app.service

import com.timereceipt.app.overlay.OverlayRules
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「浮窗没下文 → 补弹」的**纯逻辑**单测（波次 3 · W21，2026-12-09 真机 P0 ③）。
 */
class OverlayReofferRulesTest {

    // ---- 撤窗原因 → 是否算「用户已处理」 ----

    @Test
    fun `撕票与退货算用户已处理`() {
        assertTrue(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.TORN))
        assertTrue(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.TORN_TO_NOTE_PAGE))
        assertTrue(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.REFUNDED))
    }

    @Test
    fun `非用户决定的撤窗不算已处理`() {
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.LEFT_MANAGED_APP))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.SCREEN_OFF))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.SCREEN_INACTIVE))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.SERVICE_DISCONNECTED))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.HOME))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.REPLACED))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.NOTE_FALLBACK))
        assertFalse(OverlayReofferRules.isHandledRemoval(OverlayRules.RemovalReason.MASTER_OFF))
    }

    // ---- 补弹判定 ----

    private fun shouldReoffer(
        lastShownPkg: String? = "com.demo.shop",
        lastHandled: Boolean = false,
        currentPkg: String = "com.demo.shop",
        sessionContinues: Boolean = true,
        overlayShowing: Boolean = false,
        alreadyReoffered: Boolean = false
    ): Boolean = OverlayReofferRules.shouldReofferOverlay(
        lastShownPkg = lastShownPkg,
        lastHandled = lastHandled,
        currentPkg = currentPkg,
        sessionContinues = sessionContinues,
        overlayShowing = overlayShowing,
        alreadyReoffered = alreadyReoffered
    )

    @Test
    fun `未处理的浮窗撤掉后回同一App要补弹`() {
        assertTrue(shouldReoffer())
    }

    @Test
    fun `从来没弹过浮窗不补弹`() {
        assertFalse(shouldReoffer(lastShownPkg = null))
    }

    @Test
    fun `上一次浮窗是别的App不补弹`() {
        assertFalse(shouldReoffer(lastShownPkg = "com.demo.video"))
    }

    @Test
    fun `用户已处理过不补弹`() {
        assertFalse(shouldReoffer(lastHandled = true))
    }

    @Test
    fun `会话没有延续不补弹`() {
        assertFalse(shouldReoffer(sessionContinues = false))
    }

    @Test
    fun `浮窗还显示着不补弹`() {
        assertFalse(shouldReoffer(overlayShowing = true))
    }

    @Test
    fun `本次已经补过一次不重复补`() {
        assertFalse(shouldReoffer(alreadyReoffered = true))
    }
}
