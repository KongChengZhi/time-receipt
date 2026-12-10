package com.timereceipt.app.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Android 侧「本地时区」换算：直接用 `java.time`，与正式版逐字等价。
 *
 * 正式版：
 * ```kotlin
 * Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
 * date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
 * ```
 */
internal actual fun localDateOfEpochMillis(millis: Long): PlainDate {
    val date = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate()
    return PlainDate(date.year, date.monthValue, date.dayOfMonth)
}

internal actual fun localStartOfDayMillis(date: PlainDate): Long =
    LocalDate.of(date.year, date.month, date.day)
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
