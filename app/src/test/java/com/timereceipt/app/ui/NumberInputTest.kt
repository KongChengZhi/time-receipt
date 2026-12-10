package com.timereceipt.app.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 数字输入归一化（[NumberInput]）的验证。
 *
 * 核心不变式：**界面显示文本 ≡ 生效值 ≡ 已落盘值**；提示文案必须说清实际生效的那个值。
 *
 * ---- 与上一版期望的差异（root 2026-12-06 22:0x 拍板「先夹后截」）----
 *
 * 上一版按「range 上限推导最大有效位数 → 先截断再夹」实现，root 改判为「先夹后截」：
 * 用户给上限 600 的额度框输 1000，期望看到 600，而不是被截成 100（差 10 倍，
 * 会让人以为额度是 100）。逐条说明：
 *
 * 1. 删除 5 例 [NumberInput.maxDigits] 的用例（上限999_三位 / 上限600_三位 / 上限240_三位 /
 *    上限为0_只留一位 / 上限两位数_两位）：
 *    **maxDigits 函数本身随「先夹后截」一起删除**。理由：位数若按范围上限推导，
 *    任何超过位数的输入必然大于范围上限 → 截断与夹取给出两个不同答案（1234→123 还是 →999），
 *    必须二选一；root 选了夹取，那么位数上限就是死代码。超长输入另有溢出保护兜底（见下）。
 * 2. 删除 1 例「归一化_按位数截断」：**不再有任何截断**，
 *    normalize() 不再接受 maxDigits 参数（只保留「取数字 + 去前导零」）。
 * 3. 改签名 1 例「归一化_去前导零」：normalize(raw) 单参，**期望值不变**
 *    （"0123"→"123"、"0012"→"12"、"000"→"0"、""→"0"）。
 * 4. 改期望值 1 例「四位输入_截断到三位并提示」→ 改名「四位输入_夹到上限并提示」：
 *    旧期望 "1234"（1..999）→ 123 且提示「最多 3 位」；
 *    **新期望 → 999，提示「已按范围调整到 999（范围 1-999）」**。
 * 5. 改名 1 例「超范围且超位_先截断再夹」→ 「超范围且超位_直接夹到上限」：
 *    **期望值不变（"9999" 在 0..600 → 600）**，只是过程从「截断→夹取」变成「一步夹取」。
 * 6. 其余 17 例期望值一律未动。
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

    // ---- 超范围：先夹到 range（root 拍板的「先夹后截」）----

    @Test
    fun `额度输1000_夹到上限600并提示`() {
        val r = NumberInput.resolve("1000", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains("600"))
    }

    @Test
    fun `数量输1234_夹到上限999并提示`() {
        val r = NumberInput.resolve("1234", 1..999)
        assertEquals(999, r.value)
        assertEquals("999", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains("999"))
    }

    @Test
    fun `数量输0_夹到下限1并提示`() {
        val r = NumberInput.resolve("0", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains("1"))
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
        assertTrue(r.hint!!.contains("999"))
    }

    @Test
    fun `超范围_夹到上限并提示`() {
        val r = NumberInput.resolve("700", 0..600)
        assertEquals(600, r.value)
        assertEquals("600", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains("600"))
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
        assertTrue(r.hint!!.contains("1"))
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
        assertTrue(r.hint!!.contains("清空"))
    }

    @Test
    fun `清空_下限为1时夹到下限并提示`() {
        val r = NumberInput.resolve("", 1..999)
        assertEquals(1, r.value)
        assertEquals("1", r.text)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains("1"))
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
        assertTrue(r.hint!!.contains("数字"))
    }

    // ---- 不变式 ----

    @Test
    fun `提示文案里的值_与生效值一致`() {
        val r = NumberInput.resolve("700", 0..600)
        assertNotNull(r.hint)
        assertTrue(r.hint!!.contains(r.value.toString()))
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
                    "range=${range} input=${input}",
                    r.value.toString(),
                    r.text
                )
            }
        }
    }
}
