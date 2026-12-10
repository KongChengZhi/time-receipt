package com.timereceipt.app.domain

import kotlin.math.roundToInt

/** 换算与时长格式化。T3/T4/T5/T6 都会调用，签名不得改动。 */
object Pricing {

    /**
     * 应付单位数 = 消费秒数按「每小时多少单位」折算，四舍五入。
     * seconds <= 0 或 unitsPerHour <= 0 时返回 0；只要有消费，最少 1 个单位。
     */
    fun dueUnits(seconds: Long, unitsPerHour: Int): Int {
        if (seconds <= 0L || unitsPerHour <= 0) return 0
        val units = (seconds.toDouble() / 3600.0 * unitsPerHour.toDouble()).roundToInt()
        return maxOf(1, units)
    }

    /** "1 小时 12 分" / "2 小时" / "20 分钟" / "45 秒" */
    fun formatDuration(seconds: Long): String {
        val s = seconds.coerceAtLeast(0L)
        val hours = s / 3600
        val minutes = (s % 3600) / 60
        val secs = s % 60
        return when {
            hours > 0 && minutes > 0 -> "$hours 小时 $minutes 分"
            hours > 0 -> "$hours 小时"
            minutes > 0 -> "$minutes 分钟"
            else -> "$secs 秒"
        }
    }
}
