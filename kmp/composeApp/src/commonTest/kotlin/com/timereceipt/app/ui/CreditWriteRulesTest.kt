package com.timereceipt.app.ui

import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.platform.InterceptionRemovalReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 写单口径与撕票页规则的验证（[CreditWriteRules]，纯 Kotlin，零 Compose 依赖）。
 *
 * 覆盖正式版 CreditActivity / RefundReceiver 的保真口径：
 * - **备注必填** ≥ 4 字（去掉首尾空格后计字），行内提示三态；
 * - **赊账时长三选一** 5 / 10 / 30，非法值回落第一档；
 * - **写单口径**：撕票 = `minutes = 赊账时长`、`dueUnits = dueUnits(minutes * 60)`；
 *   退货 = `minutes = 0`、`dueUnits = 0`、`note = ""`；
 * - **账本闸门**：只有 TORN / REFUNDED 写账本（出口判定，调用方只负责带 reason）。
 */
class CreditWriteRulesTest {

    // ---- 备注门槛 ----

    @Test
    fun `备注不足四个字不达标`() {
        assertFalse(CreditWriteRules.isNoteValid(""))
        assertFalse(CreditWriteRules.isNoteValid("abc"))
        assertTrue(CreditWriteRules.isNoteValid("abcd"))
    }

    @Test
    fun `备注按去掉首尾空格后的长度计字`() {
        assertTrue(CreditWriteRules.isNoteValid("  abcd  "))
        assertFalse(CreditWriteRules.isNoteValid("  abc  "))
        assertEquals(0, CreditWriteRules.noteMissing("abcd"))
        assertEquals(1, CreditWriteRules.noteMissing("abc"))
    }

    @Test
    fun `行内提示三态与正式版逐字一致`() {
        assertEquals("至少 4 个字", CreditWriteRules.noteHint(""))
        assertEquals("还差 1 个字", CreditWriteRules.noteHint("abc"))
        assertEquals("还差 2 个字", CreditWriteRules.noteHint("ab"))
        assertEquals("已达标 · 4 字", CreditWriteRules.noteHint("abcd"))
        assertEquals("已达标 · 6 字", CreditWriteRules.noteHint("  abcdxy "))
    }

    // ---- 赊账时长三选一 ----

    @Test
    fun `赊账时长三档是五十三十`() {
        assertEquals(listOf(5, 10, 30), CreditWriteRules.graceOptions())
    }

    @Test
    fun `非法时长回落默认档合法值保留`() {
        assertEquals(10, CreditWriteRules.resolveGraceMinutes(10))
        assertEquals(30, CreditWriteRules.resolveGraceMinutes(30))
        assertEquals(5, CreditWriteRules.resolveGraceMinutes(7))
        assertEquals(5, CreditWriteRules.resolveGraceMinutes(0))
    }

    // ---- 写单口径 ----

    @Test
    fun `撕票按赊账时长写分钟数与应付`() {
        val write = assertNotNull(
            CreditWriteRules.writeFor(
                reason = InterceptionRemovalReason.TORN,
                kind = ReceiptKind.CREDIT,
                graceMinutes = 10,
                unitsPerHour = 100,
                note = "  又刷了十分钟  "
            )
        )
        assertEquals(10, write.minutes)
        // 10 分钟 × 100 个/小时 = 16.67 → 四舍五入 17（Pricing.dueUnits 口径）
        assertEquals(17, write.dueUnits)
        assertEquals("又刷了十分钟", write.note)
    }

    @Test
    fun `撕票应付与票面口径一致都按赊账时长算`() {
        val write = assertNotNull(
            CreditWriteRules.writeFor(
                reason = InterceptionRemovalReason.TORN,
                kind = ReceiptKind.CREDIT,
                graceMinutes = 30,
                unitsPerHour = 100,
                note = "写一句理由"
            )
        )
        // 30 分钟 × 100 个/小时 = 50
        assertEquals(50, write.dueUnits)
        assertEquals(30, write.minutes)
    }

    @Test
    fun `退货单分钟数与应付都置零且备注为空`() {
        val write = assertNotNull(
            CreditWriteRules.writeFor(
                reason = InterceptionRemovalReason.REFUNDED,
                kind = ReceiptKind.REFUND,
                graceMinutes = 10,
                unitsPerHour = 100,
                note = ""
            )
        )
        assertEquals(0, write.minutes)
        assertEquals(0, write.dueUnits)
        assertEquals("", write.note)
    }

    @Test
    fun `不写账本的移除原因不产生写单`() {
        val mustNotWrite = listOf(
            InterceptionRemovalReason.LEFT_MANAGED_APP,
            InterceptionRemovalReason.SCREEN_OFF,
            InterceptionRemovalReason.SERVICE_DISCONNECTED,
            InterceptionRemovalReason.TORN_TO_NOTE_PAGE,
            InterceptionRemovalReason.HOME,
            InterceptionRemovalReason.REPLACED,
            InterceptionRemovalReason.MASTER_OFF
        )
        for (reason in mustNotWrite) {
            assertNull(
                CreditWriteRules.writeFor(
                    reason = reason,
                    kind = ReceiptKind.CREDIT,
                    graceMinutes = 5,
                    unitsPerHour = 100,
                    note = "写一句理由"
                ),
                reason.name + " 不该写账本"
            )
        }
    }

    @Test
    fun `撕票备注不足四个字不写单`() {
        assertNull(
            CreditWriteRules.writeFor(
                reason = InterceptionRemovalReason.TORN,
                kind = ReceiptKind.CREDIT,
                graceMinutes = 5,
                unitsPerHour = 100,
                note = "abc"
            )
        )
    }
}
