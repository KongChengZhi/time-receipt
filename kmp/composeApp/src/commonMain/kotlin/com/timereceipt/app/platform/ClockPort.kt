package com.timereceipt.app.platform

/**
 * 平台时钟（K5 平台抽象接缝）。
 *
 * 平台无关：commonMain 零 android.* / java.* import。
 *
 * - Android actual：`System.currentTimeMillis()` + `TimeZone.getDefault()`。
 * - iOS actual：`NSDate` + `NSTimeZone.localTimeZone`。
 *
 * ★ 为什么必须有 `utcOffsetMinutes`：
 * commonMain 没有 `java.time`，K4a 的 `ui/receipt/LocalTime.kt` 改成
 * 「UTC 偏移分钟」注入（东八区 = 480）。平台层在启动时把偏移写进去，
 * 单据号 / 时钟 / 票尾落款三处文本才与 Android 版逐字一致（否则显示 UTC）。
 *
 * 用法：`PlatformInit.initialize()`（见 PlatformInit.kt）。
 */
interface ClockPort {

    /** 当前时刻（Unix 毫秒）。 */
    fun nowMs(): Long

    /**
     * 本地时区相对 UTC 的偏移（分钟；东八区 = 480）。
     *
     * 语义与 `LocalTime.utcOffsetMinutes` 一致：`+480` 表示本地时间 = UTC + 8 小时。
     * 注意取值是**当前**偏移（夏令时地区会变），调用方按需取值，不要缓存成常量。
     */
    fun utcOffsetMinutes(): Int
}
