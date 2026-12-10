package com.timereceipt.app.ui

/**
 * 数字输入框的归一化纯函数（零 Compose、零 Android import）。
 *
 * 参照 ui/PermissionParse.kt / ui/receipt/QuotaLine.kt 的做法：
 * 需要 JVM 单测的判定逻辑一律放独立文件，不放进带 Compose 依赖的界面文件。
 *
 * P3-a 的原问题（ui/GoodsTab.kt 的 MinuteInputField）：
 * - 位数写死 `take(4)`，位数与范围上限脱节；
 * - 输 "0" 被 `trimStart('0')` 变成空串，再归一成 "0"，与范围下限的关系说不清；
 * - 界面显示的文本与真正落盘的值可能对不上。
 *
 * 语义（root 2026-12-06 拍板「先夹后截」）：
 * **超范围先夹到 range，再显示**。用户给上限 600 的额度框输 1000，期望看到 600，
 * 不是被截成 100（差 10 倍，会让人以为额度是 100）。
 * 不变的原则：**界面显示文本 ≡ 生效值 ≡ 已落盘值**，三者恒等；
 * 提示文案一律说清实际生效的那个值。
 *
 * 因此这里没有「最大有效位数」这回事：位数一旦按上限推导，
 * 任何超过位数的输入都必然大于范围上限，夹取与截断就会给出两个不同的答案。
 * 夹取（clamp）一条规则就够，超长输入由 toLongOrNull 的溢出保护兜住。
 */
internal object NumberInput {

    /**
     * 归一化一段输入：只保留数字 → 去前导零 → 空串（全零）按 "0"。
     *
     * 不做任何截断：超范围的交给 [resolve] 夹取。
     */
    fun normalize(raw: String): String {
        val digits = raw.filter { it.isDigit() }
        val stripped = digits.trimStart('0')
        return if (stripped.isEmpty()) "0" else stripped
    }

    /**
     * 完整解析一次输入。
     *
     * 步骤：取全部数字 → 去前导零 → 解析（溢出保护）→ **夹到 range**。
     *
     * @return 显示文本（永远等于生效值的十进制写法）、生效值（已夹进范围）、行内提示（无异常时为 null）。
     */
    fun resolve(raw: String, range: IntRange): NumberInputResult {
        val digits = raw.filter { it.isDigit() }
        val stripped = digits.trimStart('0')
        val candidate = if (stripped.isEmpty()) "0" else stripped

        // 溢出保护：位数太长的输入解析不出来，一律当作「远大于上限」。
        val parsed = candidate.toLongOrNull() ?: Long.MAX_VALUE
        val low = minOf(range.first, range.last).toLong()
        val high = maxOf(range.first, range.last).toLong()
        val clamped = parsed.coerceIn(low, high)
        val value = clamped.toInt()

        val hint = when {
            // 被夹过：提示说清实际生效的值
            parsed != clamped -> "已按范围调整到 $value（范围 ${range.first}-${range.last}）"
            // 一位数字都没有：空输入与非法输入分别说明
            digits.isEmpty() && raw.isNotBlank() -> "只认数字，已按 $value 处理"
            digits.isEmpty() -> "清空后按 $value 处理"
            else -> null
        }
        return NumberInputResult(
            text = value.toString(),
            value = value,
            hint = hint
        )
    }
}

/**
 * 一次数字输入的解析结果。
 *
 * [text] 是界面上要显示的文本，[value] 是要落盘的值：两者恒等（界面显示 = 已保存值）。
 */
internal data class NumberInputResult(
    val text: String,
    val value: Int,
    val hint: String?
)
