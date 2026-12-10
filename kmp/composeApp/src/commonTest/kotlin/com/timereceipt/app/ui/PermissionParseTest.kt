package com.timereceipt.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 无障碍服务解析（[PermissionParse]）与厂商判断的验证。
 *
 * A1：系统设置里的「已启用的无障碍服务」字符串各家写法不一
 * （完整类名 / 短类名 .service.X / 只存简单类名），解析不能漏。
 *
 * K4c 移植说明：断言从 org.junit 换成 kotlin.test，**期望值一条未改**。
 */
class PermissionParseTest {

    private val pkg = "com.timereceipt.app"
    private val cls = "com.timereceipt.app.service.ReceiptAccessibilityService"

    @Test
    fun `完整类名_识别为已开启`() {
        assertTrue(
            PermissionParse.serviceEnabledInList(
                "$pkg/$cls",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `短类名_识别为已开启`() {
        // 部分 OEM 存 com.timereceipt.app/.service.ReceiptAccessibilityService
        assertTrue(
            PermissionParse.serviceEnabledInList(
                "$pkg/.service.ReceiptAccessibilityService",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `只存简单类名_识别为已开启`() {
        assertTrue(
            PermissionParse.serviceEnabledInList(
                ".service.ReceiptAccessibilityService",
                pkg,
                cls
            )
        )
        assertTrue(
            PermissionParse.serviceEnabledInList(
                "ReceiptAccessibilityService",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `大小写不敏感`() {
        assertTrue(
            PermissionParse.serviceEnabledInList(
                "$pkg/.SERVICE.receiptaccessibilityservice",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `两端空白_仍能识别`() {
        assertTrue(
            PermissionParse.serviceEnabledInList(
                "  $pkg/$cls  ",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `列表里含其它服务_仍能识别本服务`() {
        val raw = "com.other.app/.service.OtherService:$pkg/$cls"
        assertTrue(PermissionParse.serviceEnabledInList(raw, pkg, cls))
    }

    @Test
    fun `别人的服务_不误判`() {
        assertFalse(
            PermissionParse.serviceEnabledInList(
                "com.other.app/.service.OtherService",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `空值与空串_视为未开启`() {
        assertFalse(PermissionParse.serviceEnabledInList(null, pkg, cls))
        assertFalse(PermissionParse.serviceEnabledInList("", pkg, cls))
        assertFalse(PermissionParse.serviceEnabledInList("   ", pkg, cls))
        assertFalse(PermissionParse.serviceEnabledInList(":", pkg, cls))
    }

    @Test
    fun `同包名不同类名_不误判`() {
        assertFalse(
            PermissionParse.serviceEnabledInList(
                "$pkg/.service.OtherService",
                pkg,
                cls
            )
        )
    }

    @Test
    fun `简单名_取最后一个点之后`() {
        assertEquals(
            "ReceiptAccessibilityService",
            PermissionParse.simpleName(cls)
        )
        assertEquals("X", PermissionParse.simpleName(".service.X"))
        assertEquals("X", PermissionParse.simpleName("X"))
    }

    @Test
    fun `小米家族_识别`() {
        assertTrue(PermissionParse.isXiaomiFamily("Xiaomi"))
        assertTrue(PermissionParse.isXiaomiFamily("xiaomi"))
        assertTrue(PermissionParse.isXiaomiFamily("Redmi"))
        assertTrue(PermissionParse.isXiaomiFamily("POCO"))
        assertTrue(PermissionParse.isXiaomiFamily("  xiaomi  "))
    }

    @Test
    fun `非小米_不识别`() {
        assertFalse(PermissionParse.isXiaomiFamily("Huawei"))
        assertFalse(PermissionParse.isXiaomiFamily("samsung"))
        assertFalse(PermissionParse.isXiaomiFamily("Google"))
        assertFalse(PermissionParse.isXiaomiFamily(null))
        assertFalse(PermissionParse.isXiaomiFamily(""))
    }

    @Test
    fun `小米手动项_三项`() {
        val items = PermissionParse.manualGuideItems(true)
        assertEquals(3, items.size)
        assertEquals(
            listOf("autostart", "battery", "bg_popup"),
            items.map { it.key }
        )
    }

    @Test
    fun `非小米手动项_只有电池白名单`() {
        val items = PermissionParse.manualGuideItems(false)
        assertEquals(1, items.size)
        assertEquals("battery", items[0].key)
        assertEquals("电池优化白名单", items[0].title)
    }
}
