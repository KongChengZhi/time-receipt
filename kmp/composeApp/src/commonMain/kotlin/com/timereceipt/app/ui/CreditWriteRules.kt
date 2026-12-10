package com.timereceipt.app.ui

import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.platform.InterceptionRemovalReason

/**
 * 撕票 / 退货的**写单口径与页面规则**（纯 Kotlin，零 Compose 依赖，可 JVM 单测）。
 *
 * 单一真源，正式版对应物：
 * - `CreditActivity.MIN_NOTE_CHARS`（备注必填 ≥ 4 字）与三态行内提示；
 * - `CreditActivity.submit()` 的落库字段（`minutes = 赊账时长`、`dueUnits = dueUnits(minutes*60)`）；
 * - `RefundReceiver.handleRefund()` 的退货单字段（`minutes = 0`、`dueUnits = 0`、`note = ""`）；
 * - `Policy.GRACE_OPTIONS_MINUTES`（赊账时长三档 5 / 10 / 30）。
 *
 * ★ **写单闸门**：账本副作用只允许 [InterceptionRemovalReason.TORN] 与
 * [InterceptionRemovalReason.REFUNDED]（单一真源 [CreditFlow.writesLedger]）；
 * 出口拿不到合法 reason 就**不写单、不设宽限**。
 */

/** 备注最少字数（正式版 CreditActivity.MIN_NOTE_CHARS = 4）。 */
const val MIN_NOTE_CHARS: Int = 4

/** 一次写单要落库的字段（不含 id / 时间戳 / 应用信息）。 */
data class ReceiptWrite(
    /** 票面「赊账 N 分钟」里的 N（撕票 = 用户选定的时长；退货恒为 0）。 */
    val minutes: Int,
    /** 票面应付 = 落库应付（规格 §14：两者永远一致）。 */
    val dueUnits: Int,
    /** 落库备注（撕票 = 用户写的；退货恒为空串）。 */
    val note: String
)

/** 撕票 / 退货的写单口径与页面规则。 */
object CreditWriteRules {

    /** 备注是否达标（去掉首尾空格后 ≥ [MIN_NOTE_CHARS] 个字）。 */
    fun isNoteValid(note: String): Boolean = note.trim().length >= MIN_NOTE_CHARS

    /** 还差几个字（已达标时为 0）。 */
    fun noteMissing(note: String): Int =
        (MIN_NOTE_CHARS - note.trim().length).coerceAtLeast(0)

    /**
     * 备注的行内提示（正式版三态）：
     * - 空 → 「至少 4 个字」；
     * - 达标 → 「已达标 · N 字」；
     * - 中间 → 「还差 N 个字」。
     */
    fun noteHint(note: String): String {
        val trimmed = note.trim()
        return when {
            trimmed.isEmpty() -> "至少 " + MIN_NOTE_CHARS + " 个字"
            trimmed.length >= MIN_NOTE_CHARS -> "已达标 · " + trimmed.length + " 字"
            else -> "还差 " + noteMissing(note).coerceAtLeast(1) + " 个字"
        }
    }

    /** 赊账时长三档（5 / 10 / 30；domain 的 [Policy.GRACE_OPTIONS_MINUTES]）。 */
    fun graceOptions(): List<Int> = Policy.GRACE_OPTIONS_MINUTES.toList()

    /**
     * 把外部带来的时长归一到合法档位：非法值回落默认档（正式版 OverlayInlineTear.resolveGraceMinutes）。
     */
    fun resolveGraceMinutes(
        selected: Int,
        options: List<Int> = graceOptions(),
        defaultMinutes: Int = options.first()
    ): Int = if (options.contains(selected)) selected else defaultMinutes

    /**
     * 写单闸门 + 落库字段。
     *
     * @param reason 移除原因；只有 TORN / REFUNDED 写账本（[CreditFlow.writesLedger]）。
     * @param kind 单据类型：CREDIT = 撕票，REFUND = 退货。
     * @param graceMinutes 用户选定的赊账时长（撕票用它算应付与票面口径）。
     * @param unitsPerHour 每小时折算单位数。
     * @param note 用户写的备注。
     * @return 落库字段；**null = 不该写单**（闸门不放行，或撕票备注不足 4 字）。
     */
    fun writeFor(
        reason: InterceptionRemovalReason,
        kind: ReceiptKind,
        graceMinutes: Int,
        unitsPerHour: Int,
        note: String
    ): ReceiptWrite? {
        if (!CreditFlow.writesLedger(reason)) return null
        return when (kind) {
            ReceiptKind.CREDIT -> {
                val trimmed = note.trim()
                if (trimmed.length < MIN_NOTE_CHARS) return null
                ReceiptWrite(
                    minutes = graceMinutes,
                    dueUnits = Pricing.dueUnits(graceMinutes * 60L, unitsPerHour),
                    note = trimmed
                )
            }
            ReceiptKind.REFUND -> ReceiptWrite(minutes = 0, dueUnits = 0, note = "")
        }
    }
}
