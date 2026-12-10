package com.timereceipt.app.ui.receipt

import com.timereceipt.app.domain.Pricing
import kotlin.math.roundToInt

/**
 * 额度行的文字。纯函数，不依赖 Compose，方便 JVM 单测。
 *
 * 边界口径与 [isOverQuota]、domain/Policy 的提醒触发、QuotaProgressBar 的变红口径一致：
 * **用到额度上限即为「已用尽」**（>= limit），只有超过上限才额外给出「超额 X」。
 *
 * - 额度 <= 0（规则关闭）：「额度 未设置」
 * - 未到线：「额度 N 分钟 · 已用 P%」，P 四舍五入后夹在 0..100
 * - 恰好到线（用满）：「额度 N 分钟 · 已用尽」
 * - 超额：「额度 N 分钟 · 已用尽 · 超额 {时长}」
 */
internal fun quotaLineText(totalSeconds: Long, limitMinutes: Int): String {
    if (limitMinutes <= 0) return "额度 未设置"
    val limitSeconds = limitMinutes * 60L
    val over = totalSeconds - limitSeconds
    return when {
        // 超额：已用尽 + 超额时长
        over > 0L ->
            "额度 $limitMinutes 分钟 · 已用尽 · 超额 ${Pricing.formatDuration(over)}"
        // 恰好用满：已用尽，但没有超额段（不显示「超额 0 秒」）
        over == 0L ->
            "额度 $limitMinutes 分钟 · 已用尽"
        // 未到线：百分比
        else -> {
            val percent = (totalSeconds.toDouble() / limitSeconds.toDouble() * 100.0)
                .roundToInt()
                .coerceIn(0, 100)
            "额度 $limitMinutes 分钟 · 已用 $percent%"
        }
    }
}

/**
 * 是否已用到（或超过）额度上限；用于把额度行染成应付红。
 *
 * 口径：totalSeconds >= limitMinutes * 60 即为真（恰好到线即为真），
 * 与 domain/Policy 的提醒触发（>= limit）和 QuotaProgressBar 的变红（>= limit）保持一致。
 * limitMinutes <= 0（规则关闭）时恒为 false。
 */
internal fun isOverQuota(totalSeconds: Long, limitMinutes: Int): Boolean =
    limitMinutes > 0 && totalSeconds >= limitMinutes * 60L
