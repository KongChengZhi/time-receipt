package com.timereceipt.app.platform

import platform.Foundation.*
import kotlin.math.floor

/**
 * iOS 时钟实现（K5 iosMain · 骨架）。
 *
 * - `nowMs()`：`NSDate` 的 Unix 时间戳 × 1000。
 * - `utcOffsetMinutes()`：`NSTimeZone.localTimeZone` 的 UTC 偏移秒数 ÷ 60
 *   （东八区 = 480）。
 *
 * ★ 星号导入的原因同 `data/PlatformDate.ios.kt`：Kotlin/Native 把 ObjC 分类成员
 *   导入成 Kotlin 扩展，必须显式导入才在作用域内。
 *   - `NSDate.timeIntervalSince1970` → 分类 `NSExtendedDate`（NSDate.h）
 *   - `NSTimeZone.localTimeZone`   → 分类 `NSExtendedTimeZone`（NSTimeZone.h）
 *   （`NSTimeZone.secondsFromGMTForDate(_:)` 在主接口里，不需要额外导入。）
 *
 * ⚠️ iOS 未验证（Windows 上 iosMain 不编译）。
 */
class IosClockPort : ClockPort {

    override fun nowMs(): Long {
        val seconds = NSDate().timeIntervalSince1970
        return floor(seconds * 1000.0).toLong()
    }

    override fun utcOffsetMinutes(): Int =
        (NSTimeZone.localTimeZone.secondsFromGMTForDate(NSDate()) / 60L).toInt()
}
