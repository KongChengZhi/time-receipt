package com.timereceipt.app.ui.receipt

import kotlin.concurrent.Volatile

/**
 * 本地时间换算（commonMain 零依赖版，纯 Kotlin，无 Compose / 无 java.*）。
 *
 * ★ Android → CMP 适配：Android 版用 java.time.LocalDateTime.ofInstant(Instant, ZoneId.systemDefault())，
 * commonMain 没有 java.time，也暂不引入 kotlinx-datetime（新增依赖需 root 代改），
 * 因此改成「UTC 偏移分钟」注入：
 * 平台层（K5）在启动时把当前本地时区偏移写入 [LocalTime.utcOffsetMinutes]（东八区 = 480），
 * 单据号 / 时钟 / 票尾落款日期三处文本即与 Android 版逐字一致。
 *
 * 未注入时按 UTC 渲染（默认 0）：**只影响这三处文本的取值时刻，格式不变**。
 */
object LocalTime {
    /** 当前本地时区相对 UTC 的偏移（分钟；东八区 = 480）。默认 0 = UTC。 */
    @Volatile
    var utcOffsetMinutes: Int = 0
}

/** 公历日期时间（不带时区信息）。 */
data class CivilDateTime(
    val year: Int,
    val month: Int,
    val day: Int,
    val hour: Int,
    val minute: Int
)

/**
 * 毫秒时间戳 → 本地公历日期时间。
 *
 * [utcOffsetMinutes] 默认为 [LocalTime.utcOffsetMinutes]（平台层注入值）。
 * 算法：UTC 毫秒 + 偏移 → 当地分钟 → 当日分钟数 + 天序号 → 公历换算
 * （Howard Hinnant 的 days_from_civil 逆变换，1970-01-01 为第 0 天）。
 */
internal fun civilDateTime(
    timestampMillis: Long,
    utcOffsetMinutes: Int = LocalTime.utcOffsetMinutes
): CivilDateTime {
    val totalMinutes = floorDiv(timestampMillis, 60_000L) + utcOffsetMinutes.toLong()
    val dayIndex = floorDiv(totalMinutes, 1440L)
    val minuteOfDay = floorMod(totalMinutes, 1440L)
    val ymd = civilFromDays(dayIndex)
    return CivilDateTime(
        year = ymd[0],
        month = ymd[1],
        day = ymd[2],
        hour = (minuteOfDay / 60L).toInt(),
        minute = (minuteOfDay % 60L).toInt()
    )
}

/** 天序号（1970-01-01 = 0）→ 公历 [年, 月, 日]。 */
private fun civilFromDays(days: Long): IntArray {
    val z = days + 719468L
    val era = (if (z >= 0L) z else z - 146096L) / 146097L
    val doe = z - era * 146097L
    val yoe = (doe - doe / 1460L + doe / 36524L - doe / 146096L) / 365L
    val y = yoe + era * 400L
    val doy = doe - (365L * yoe + yoe / 4L - yoe / 100L)
    val mp = (5L * doy + 2L) / 153L
    val d = doy - (153L * mp + 2L) / 5L + 1L
    val m = if (mp < 10L) mp + 3L else mp - 9L
    val year = if (m <= 2L) y + 1L else y
    return intArrayOf(year.toInt(), m.toInt(), d.toInt())
}

/** 向下取整除（负数也向下）。 */
private fun floorDiv(a: Long, b: Long): Long {
    val q = a / b
    return if ((a % b != 0L) && ((a xor b) < 0L)) q - 1L else q
}

/** 非负取模（结果恒在 [0, b)）。 */
private fun floorMod(a: Long, b: Long): Long {
    val r = a % b
    return if (r != 0L && ((r xor b) < 0L)) r + b else r
}
