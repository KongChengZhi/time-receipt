package com.timereceipt.app.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 数字输入归一化（[NumberInput]）的验证。
 *
 * 核心不变式：**界面显示文本 ≡ 生效值 ≡ 已落盘值**；提示文案必须说清实际生效的那个值。
 *
 * K4c 移植说明：断言从 org.junit 换成 kotlin.test，**期望值一条未改**。
 * 唯一改写：JUnit 的三参 assertEquals(message, expected, actual)
 * 在 kotlin.test 里是 assertEquals(expected, actual, message)，参数顺序已调整。
 */
class NumberInputTest {

    // ---- 归一化 ----

    @Test
    fun `归一化_去前导零`() {
        assertEquals("123", NumberInput.normalize("0123"))
        assertEquals("12", NumberInput.normalize("0012"))
        assertEquals("0", NumberInput.normalize("000"))
        assertEquals("0", NumberInput.normalize(""))
    }

    // ---- 正常输入 ----

    @Test
    fun `正常输入_值不变且无提示`() {
        val r = NumberInput.resolve("123", 1..999)
        assertEquals(123, r.value)
        assertEquals("123", r.text)
        assertNull(r.hint)
    }

    @Test
    fun `三位上限_999_能输满`() {
        val r = NumberInput.resolve("999", 1..999)
        assertEquals(999, r.value)
        assertEquals("999", r.text)
        assertNull(r.hint)
    }

    @Test
    fun `三位上限_600_能输满`() {
        val r = NumberInput.resolve("600", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNull(r.hint)
    }

    @Test
    fun `三位上限_240_能输满`() {
        val r = NumberInput.resolve("240", 0..240)
        assertEquals(240, r.value)
        assertEquals("240", r.text)
        assertNull(r.hint)
    }

    @Test
    fun `前导零_去掉后取有效值`() {
        val r = NumberInput.resolve("0123", 1..999)
        assertEquals(123, r.value)
        assertEquals("123", r.text)
    }

    // ---- 超范围：先夹到 range ----

    @Test
    fun `额度输1000_夹到上限600并提示`() {
        val r = NumberInput.resolve("1000", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("600"))
    }

    @Test
    fun `数量输1234_夹到上限999并提示`() {
        val r = NumberInput.resolve("1234", 1..999)
        assertEquals(999, r.value)
        assertEquals("999", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("999"))
    }

    @Test
    fun `数量输0_夹到下限1并提示`() {
        val r = NumberInput.resolve("0", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("1"))
    }

    @Test
    fun `额度输0_保留零不提示`() {
        // 额度 0 = 关闭该规则，既有语义不变
        val r = NumberInput.resolve("0", 0..600)
        assertEquals(0, r.value)
        assertEquals("0", r.text)
        assertNull(r.hint)
    }

    @Test
    fun `四位输入_夹到上限并提示`() {
        val r = NumberInput.resolve("1234", 1..999)
        assertEquals(999, r.value)
        assertEquals("999", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("999"))
    }

    @Test
    fun `超范围_夹到上限并提示`() {
        val r = NumberInput.resolve("700", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("600"))
    }

    @Test
    fun `超范围且超位_直接夹到上限`() {
        val r = NumberInput.resolve("9999", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
    }

    @Test
    fun `全零_等同于下限处理`() {
        val r = NumberInput.resolve("000", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
    }

    @Test
    fun `输入0_下限为1时夹到下限并提示`() {
        val r = NumberInput.resolve("0", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("1"))
    }

    @Test
    fun `输入0_下限为0时保留零`() {
        val r = NumberInput.resolve("0", 0..600)
        assertEquals(0, r.value)
        assertEquals("0", r.text)
        assertNull(r.hint)
    }

    // ---- 超长粘贴（溢出保护）----

    @Test
    fun `超长粘贴_超出Long上限时夹到上限`() {
        // 50 位 9：超出 Long 可解析范围 → 视为远大于上限 → 夹到上限
        val r = NumberInput.resolve("9".repeat(50), 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
    }

    @Test
    fun `超长粘贴_带前导零仍夹到上限`() {
        val r = NumberInput.resolve("0".repeat(20) + "1234", 1..999)
        assertEquals(999, r.value)
        assertEquals("999", r.text)
        assertNotNull(r.hint)
    }

    @Test
    fun `超长粘贴_Long可解析的极值也夹到上限`() {
        // 18 位 9：Long 仍能解析，但远大于上限 → 照样夹到上限
        val r = NumberInput.resolve("9".repeat(18), 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
    }

    @Test
    fun `超长粘贴_超长且全零按下限处理`() {
        val r = NumberInput.resolve("0".repeat(60), 0..600)
        assertEquals(0, r.value)
        assertEquals("0", r.text)
        assertNull(r.hint)
    }

    // ---- 清空 / 非法输入 ----

    @Test
    fun `清空_下限为0时按零处理并说明`() {
        val r = NumberInput.resolve("", 0..600)
        assertEquals(0, r.value)
        assertEquals("0", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("清空"))
    }

    @Test
    fun `清空_下限为1时夹到下限并提示`() {
        val r = NumberInput.resolve("", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
        assertTrue(assertNotNull(r.hint).contains("1"))
    }

    @Test
    fun `负号_被丢弃`() {
        val r = NumberInput.resolve("-12", 1..999)
        assertEquals(12, r.value)
        assertEquals("12", r.text)
    }

    @Test
    fun `小数点_被丢弃`() {
        val r = NumberInput.resolve("1.5", 1..999)
        assertEquals(15, r.value)
        assertEquals("15", r.text)
    }

    @Test
    fun `非数字_按零处理并说明`() {
        val r = NumberInput.resolve("abc", 0..600)
        assertEquals(0, r.value)
        assertEquals("0", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains("数字"))
    }

    // ---- 不变式 ----

    @Test
    fun `提示文案里的值_与生效值一致`() {
        val r = NumberInput.resolve("700", 0..600)
        assertNotNull(r.hint)
        assertTrue(r.hint.contains(r.value.toString()))
    }

    @Test
    fun `显示文本恒等于生效值`() {
        val ranges = listOf(0..600, 0..240, 1..999, 0..0)
        val inputs = listOf(
            "", "0", "1", "12", "0123", "1234", "600", "700", "9999",
            "-5", "1.5", "abc", "0000", "9".repeat(50)
        )
        for (range in ranges) {
            for (input in inputs) {
                val r = NumberInput.resolve(input, range)
                assertEquals(
                    r.value.toString(),
                    r.text,
                    "range=${range} input=${input}"
                )
            }
        }
    }
}
