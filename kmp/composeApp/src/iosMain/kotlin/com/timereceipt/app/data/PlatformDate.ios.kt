package com.timereceipt.app.data

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone

/**
 * iOS 侧「本地时区」换算：用 `NSTimeZone.localTimeZone` 的 UTC 偏移。
 *
 * 等价于 Android 侧的 `ZoneId.systemDefault()`。
 *
 * ⚠️ 本文件在 Windows 上**不会被编译**（iOS target 由 `hostIsMac` 守卫），
 * 需在 macOS 上跑一次构建才算验证过。
 */
internal actual fun localDateOfEpochMillis(millis: Long): PlainDate {
    val date = NSDate.dateWithTimeIntervalSince1970(millis / 1000.0)
    val offsetSeconds = NSTimeZone.localTimeZone.secondsFromGMTForDate(date)
    val localMillis = millis + offsetSeconds * 1000L
    return PlainDate.fromEpochDay(floorDiv(localMillis, 86_400_000L))
}

internal actual fun localStartOfDayMillis(date: PlainDate): Long {
    val offsetSeconds = NSTimeZone.localTimeZone
        .secondsFromGMTForDate(NSDate.dateWithTimeIntervalSince1970(0.0))
    return date.toEpochDay() * 86_400_000L - offsetSeconds * 1000L
}
