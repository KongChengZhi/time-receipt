package com.timereceipt.app.data

import platform.Foundation.*

/**
 * iOS 侧「本地时区」换算：用 `NSTimeZone.localTimeZone` 的 UTC 偏移。
 *
 * 等价于 Android 侧的 `ZoneId.systemDefault()`。
 *
 * ★ 为什么是星号导入（`import platform.Foundation.*`）而不是只导入类：
 *   Kotlin/Native 把 **ObjC 分类（category）里的成员导入成 Kotlin 扩展**，
 *   扩展必须被显式导入才在作用域内。
 *   官方文档「Extensions and category members」：
 *   https://kotlinlang.org/docs/native-objc-interop.html#extensions-and-category-members
 *   本文件用到的三个成员**全部**来自 Foundation 的分类（不是主接口）：
 *   - `NSDate.timeIntervalSince1970`        → 分类 `NSExtendedDate`（NSDate.h）
 *   - `NSDate.dateWithTimeIntervalSince1970` → 分类 `NSDateCreation`（NSDate.h）
 *   - `NSTimeZone.localTimeZone`            → 分类 `NSExtendedTimeZone`（NSTimeZone.h）
 *   只写 `import platform.Foundation.NSDate` 时它们不在作用域里，
 *   编译报 "Unresolved reference"（GitHub Actions run #10 实测）。
 *   对照：`NSTimeZone.secondsFromGMTForDate(_:)` 在主接口里，不需要额外导入。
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
