package com.timereceipt.app.data

/**
 * 纯 Kotlin 的公历日期（**不带时区**），用来替代 `java.time.LocalDate`。
 *
 * 为什么不直接用 `java.time`：它只存在于 JVM，KMP 的 commonMain 用不了；
 * 而本项目**不允许引入第三方依赖**（规格 §7：不引入 Room / kotlinx.serialization / org.json，
 * 也就不可能引入 kotlinx-datetime），所以这里手写一份最小实现。
 *
 * 公历 ↔ epochDay 的换算用 Howard Hinnant 的 `days_from_civil` / `civil_from_days` 算法，
 * 对 0000-03-01 之后的日期完全等价于 `LocalDate.toEpochDay()`。
 *
 * 时区相关的换算（毫秒时间戳 ↔ 本地日期）放在 [PlatformDate] 的 expect/actual 里，
 * 因为「本地时区」本身是平台概念。
 */
internal data class PlainDate(val year: Int, val month: Int, val day: Int) : Comparable<PlainDate> {

    /** 转成「从 1970-01-01 起的天数」（epochDay）。 */
    fun toEpochDay(): Long {
        val y = year.toLong() - if (month <= 2) 1L else 0L
        val era = floorDiv(y, 400L)
        val yoe = y - era * 400                                  // [0, 399]
        val mp = month.toLong() + if (month > 2) -3L else 9L
        val doy = (153 * mp + 2) / 5 + day - 1L                 // [0, 365]
        val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy         // [0, 146096]
        return era * 146097 + doe - 719468
    }

    /** 往前推 n 天。 */
    fun minusDays(days: Long): PlainDate = fromEpochDay(toEpochDay() - days)

    /**
     * `yyyyMMdd`（与 `DateTimeFormatter.BASIC_ISO_DATE` 输出完全一致）。
     */
    fun formatBasic(): String {
        val sb = StringBuilder(8)
        sb.append(year.toString().padStart(4, '0'))
        sb.append(month.toString().padStart(2, '0'))
        sb.append(day.toString().padStart(2, '0'))
        return sb.toString()
    }

    override fun compareTo(other: PlainDate): Int = toEpochDay().compareTo(other.toEpochDay())

    companion object {

        /** epochDay → 公历日期（`civil_from_days`）。 */
        fun fromEpochDay(epochDay: Long): PlainDate {
            val z = epochDay + 719468L
            val era = floorDiv(z, 146097L)
            val doe = z - era * 146097                           // [0, 146096]
            val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365   // [0, 399]
            val y = yoe + era * 400
            val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)     // [0, 365]
            val mp = (5 * doy + 2) / 153                          // [0, 11]
            val d = doy - (153 * mp + 2) / 5 + 1                  // [1, 31]
            val m = mp + if (mp < 10) 3 else -9                  // [1, 12]
            return PlainDate((y + if (m <= 2) 1 else 0).toInt(), m.toInt(), d.toInt())
        }

        /**
         * 解析 `yyyyMMdd`；格式不对返回 null。
         *
         * 对应正式版 `LocalDate.parse(raw, BASIC_ISO_DATE)` 抛异常的场景：
         * 调用方 [Ledger] 用 `parseDateOrNull` 捕获。
         */
        fun parseBasic(text: String): PlainDate? {
            if (text.length != 8) return null
            for (c in text) if (c !in '0'..'9') return null
            val year = text.substring(0, 4).toInt()
            val month = text.substring(4, 6).toInt()
            val day = text.substring(6, 8).toInt()
            if (month !in 1..12 || day !in 1..31) return null
            val date = PlainDate(year, month, day)
            // 排除「2 月 30 日」这类溢出日期
            if (PlainDate.fromEpochDay(date.toEpochDay()) != date) return null
            return date
        }
    }
}

/** 向下取整除（Kotlin 的 `/` 对负数是向零截断，与 `Math.floorDiv` 不同）。 */
internal fun floorDiv(a: Long, b: Long): Long {
    val q = a / b
    return if ((a % b != 0L) && ((a xor b) < 0L)) q - 1 else q
}
