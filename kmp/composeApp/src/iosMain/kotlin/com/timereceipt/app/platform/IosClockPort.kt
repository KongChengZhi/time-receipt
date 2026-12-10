package com.timereceipt.app.platform

import platform.Foundation.NSDate
import platform.Foundation.NSTimeZone
import kotlin.math.floor

/**
 * iOS 时钟实现（K5 iosMain · 骨架）。
 *
 * - `nowMs()`：`NSDate` 的 Unix 时间戳 × 1000。
 * - `utcOffsetMinutes()`：`NSTimeZone.localTimeZone.secondsFromGMT()` ÷ 60
 *   （东八区 = 480）。
 *
 * ⚠️ iOS 未验证（Windows 上 iosMain 不编译）。
 */
class IosClockPort : ClockPort {

    override fun nowMs(): Long {
        val seconds = NSDate().timeIntervalSince1970
        return floor(seconds * 1000.0).toLong()
    }

    override fun utcOffsetMinutes(): Int =
        NSTimeZone.localTimeZone.secondsFromGMT() / 60
}
