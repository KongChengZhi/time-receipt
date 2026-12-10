package com.timereceipt.app.ui

import com.timereceipt.app.data.Settings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「提醒方式」纯函数（[ReminderDelivery]）的验证。
 *
 * 波次 2（docs/波次2-悬浮窗实施工单.md §三）：
 * 默认必须是拦截页硬拦截；文案必须如实说明两种方式的后果；
 * 落盘坏值必须归一化到默认，不能让界面与实际行为不一致。
 */
class ReminderDeliveryTest {

    @Test
    fun `默认值是拦截页`() {
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.DEFAULT)
        assertEquals(Settings.DELIVERY_OVERLAY, ReminderDelivery.OVERLAY)
        assertEquals(Settings.DELIVERY_NOTIFY, ReminderDelivery.NOTIFY)
    }

    /**
     * 取值唯一来源是 Settings 的常量（root 2026-12-06 拍板）：
     * 本文件的 OVERLAY / NOTIFY 直接引用 Settings.DELIVERY_*，
     * 这里断言两者确实相等，防止将来有人改回字面量导致两边漂移。
     */
    @Test
    fun `取值与Settings常量一致_不会漂移`() {
        assertEquals(Settings.DELIVERY_OVERLAY, ReminderDelivery.OVERLAY)
        assertEquals(Settings.DELIVERY_NOTIFY, ReminderDelivery.NOTIFY)
        assertEquals(Settings.DELIVERY_OVERLAY, ReminderDelivery.DEFAULT)
    }

    @Test
    fun `归一化_只有notify保留其余落默认`() {
        assertEquals(ReminderDelivery.NOTIFY, ReminderDelivery.normalize(ReminderDelivery.NOTIFY))
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.normalize(ReminderDelivery.OVERLAY))
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.normalize(null))
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.normalize(""))
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.normalize("Overlay"))
        assertEquals(ReminderDelivery.OVERLAY, ReminderDelivery.normalize("unknown"))
    }

    @Test
    fun `默认项标记`() {
        assertTrue(ReminderDelivery.isDefault(ReminderDelivery.OVERLAY))
        assertFalse(ReminderDelivery.isDefault(ReminderDelivery.NOTIFY))
        assertTrue(ReminderDelivery.isDefault(null))
        assertEquals("默认", ReminderDelivery.defaultBadge(ReminderDelivery.OVERLAY))
        assertNull(ReminderDelivery.defaultBadge(ReminderDelivery.NOTIFY))
    }

    @Test
    fun `标题区分两种方式`() {
        assertEquals("小票拦截 · 直接挡住你", ReminderDelivery.title(ReminderDelivery.OVERLAY))
        assertEquals("仅通知 · 不打断", ReminderDelivery.title(ReminderDelivery.NOTIFY))
    }

    @Test
    fun `描述如实说明后果`() {
        val overlay = ReminderDelivery.description(ReminderDelivery.OVERLAY)
        // 1.0.0 正式版：不再用「拦截页 / 硬拦截」这类内部术语
        assertTrue(overlay.contains("小票"))
        assertTrue(overlay.contains("赊账"))
        assertTrue(overlay.contains("退货"))

        val notify = ReminderDelivery.description(ReminderDelivery.NOTIFY)
        assertTrue(notify.contains("通知"))
        assertTrue(notify.contains("不打断"))
    }

    @Test
    fun `描述对坏值按默认项给`() {
        assertEquals(
            ReminderDelivery.description(ReminderDelivery.OVERLAY),
            ReminderDelivery.description("garbage")
        )
    }

    @Test
    fun `引导说明_默认态说清默认是什么`() {
        val hint = ReminderDelivery.onboardingHint(ReminderDelivery.OVERLAY)
        assertTrue(hint.contains("默认"))
        assertTrue(hint.contains("小票拦截"))
        assertTrue(hint.contains("商品 Tab"))
    }

    @Test
    fun `引导说明_仅通知态说明当前实际方式`() {
        val hint = ReminderDelivery.onboardingHint(ReminderDelivery.NOTIFY)
        assertTrue(hint.contains("仅通知"))
        assertTrue(hint.contains("小票拦截"))
    }

    @Test
    fun `仅通知模式提示文案`() {
        assertTrue(ReminderDelivery.notifyModeTitle().contains("仅通知"))
        assertTrue(ReminderDelivery.notifyModeNotice().contains("小票"))
    }

    @Test
    fun `选项顺序_默认项在前`() {
        assertEquals(
            listOf(ReminderDelivery.OVERLAY, ReminderDelivery.NOTIFY),
            ReminderDelivery.OPTIONS
        )
    }

    // ---- 通知权限提示（波次 2 补齐）----

    /**
     * 只有「选了仅通知」且「没给通知权限」时才提示。
     * 拦截页不依赖通知权限，已授权也不需要再啰嗦。
     */
    @Test
    fun `仅通知且未授权时才需要提示`() {
        assertTrue(
            ReminderDelivery.needsNotificationPermission(
                ReminderDelivery.NOTIFY,
                notificationsGranted = false
            )
        )
        assertFalse(
            ReminderDelivery.needsNotificationPermission(
                ReminderDelivery.NOTIFY,
                notificationsGranted = true
            )
        )
        assertFalse(
            ReminderDelivery.needsNotificationPermission(
                ReminderDelivery.OVERLAY,
                notificationsGranted = false
            )
        )
        assertFalse(
            ReminderDelivery.needsNotificationPermission(
                ReminderDelivery.OVERLAY,
                notificationsGranted = true
            )
        )
    }

    /** 坏值落回默认（拦截页），不该误报需要授权。 */
    @Test
    fun `坏值不误报需要通知权限`() {
        assertFalse(ReminderDelivery.needsNotificationPermission(null, notificationsGranted = false))
        assertFalse(ReminderDelivery.needsNotificationPermission("", notificationsGranted = false))
        assertFalse(ReminderDelivery.needsNotificationPermission("garbage", notificationsGranted = false))
    }

    /** 未授权：文案要点明「需要通知权限」+ 后果 + 动作指引。 */
    @Test
    fun `未授权时提示文案说清依赖与后果`() {
        val hint = ReminderDelivery.notificationPermissionHint(notificationsGranted = false)
        assertNotNull(hint)
        assertTrue(hint!!.contains("通知权限"))
        assertTrue(hint.contains("仅通知"))
        assertTrue(hint.contains("收不到"))
        // 关键动作指引：让用户知道下一步做什么
        assertTrue(hint.contains("授权"))
    }

    /** 已授权：返回 null，界面不画这一行。 */
    @Test
    fun `已授权时提示为null`() {
        assertNull(ReminderDelivery.notificationPermissionHint(notificationsGranted = true))
    }

    @Test
    fun `提示动作标签`() {
        assertEquals("去授权", ReminderDelivery.notificationPermissionAction())
    }

    /**
     * 没给通知权限时，「仅通知」模式说明不能承诺「到点会有一条通知留在通知栏」
     *（根本发不出来）；但仍要说清「不弹小票打断你」。
     */
    @Test
    fun `仅通知模式说明_未授权时不承诺送达`() {
        val granted = ReminderDelivery.notifyModeNotice(notificationsGranted = true)
        assertTrue(granted.contains("通知栏"))
        val notGranted = ReminderDelivery.notifyModeNotice(notificationsGranted = false)
        assertFalse(notGranted.contains("留在通知栏"))
        assertTrue(notGranted.contains("通知"))
        // 两态都保留「不打断」这个关键事实
        assertTrue(notGranted.contains("不弹小票打断你"))
    }

    /** 默认参数 = 已授权态，文案与改动前完全一致（既有期望不变）。 */
    @Test
    fun `仅通知模式说明_默认即已授权态`() {
        assertEquals(
            ReminderDelivery.notifyModeNotice(notificationsGranted = true),
            ReminderDelivery.notifyModeNotice()
        )
    }

    /** 今日 Tab 横幅：仅通知模式的文案要跟通用横幅区分开。 */
    @Test
    fun `横幅文案_仅通知模式点明依赖通知权限`() {
        val text = ReminderDelivery.notificationBannerText(
            delivery = ReminderDelivery.NOTIFY,
            notificationsGranted = false,
            permanentlyDenied = false
        )
        assertNotNull(text)
        assertTrue(text!!.contains("仅通知"))
        assertTrue(text.contains("通知权限"))
        // 与通用横幅文案不同，避免用户以为说的是同一件事
        assertFalse(text == "通知权限未开启，收不到小票提醒")
    }

    @Test
    fun `横幅文案_拦截页模式沿用通用口径`() {
        assertEquals(
            "通知权限未开启，收不到小票提醒",
            ReminderDelivery.notificationBannerText(
                delivery = ReminderDelivery.OVERLAY,
                notificationsGranted = false,
                permanentlyDenied = false
            )
        )
    }

    @Test
    fun `横幅文案_永久拒绝指向系统设置`() {
        val notify = ReminderDelivery.notificationBannerText(
            delivery = ReminderDelivery.NOTIFY,
            notificationsGranted = false,
            permanentlyDenied = true
        )
        assertTrue(notify!!.contains("系统设置"))
        val overlay = ReminderDelivery.notificationBannerText(
            delivery = ReminderDelivery.OVERLAY,
            notificationsGranted = false,
            permanentlyDenied = true
        )
        assertTrue(overlay!!.contains("永久拒绝"))
    }

    @Test
    fun `横幅文案_已授权返回null`() {
        assertNull(
            ReminderDelivery.notificationBannerText(
                delivery = ReminderDelivery.NOTIFY,
                notificationsGranted = true,
                permanentlyDenied = false
            )
        )
    }
}
