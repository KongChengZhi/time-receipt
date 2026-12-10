package com.timereceipt.app.platform

import java.util.TimeZone

/**
 * Android 时钟实现（K5 androidMain · 真实实现）。
 *
 * - `nowMs()` = `System.currentTimeMillis()`
 * - `utcOffsetMinutes()` = `TimeZone.getDefault().getOffset(now)` 的分钟数
 *   （东八区 = 480；夏令时地区随当前时间变化，故每次实时取）。
 *
 * ★ 这个值会被 `PlatformInit.initialize()` 写进 `ui/receipt/LocalTime.utcOffsetMinutes`，
 *   单据号 / 时钟 / 票尾落款三处文本据此渲染本地时间。
 */
class AndroidClockPort : ClockPort {

    override fun nowMs(): Long = System.currentTimeMillis()

    override fun utcOffsetMinutes(): Int =
        TimeZone.getDefault().getOffset(System.currentTimeMillis()) / 60_000
}
