package com.timereceipt.app.data

/**
 * 「本地时区」相关换算的平台抽象（KMP 移植版）。
 *
 * 正式版用的是 `java.time.Instant.atZone(ZoneId.systemDefault())`——
 * 「今天是哪一天」本质上是**平台本地时区**的概念，commonMain 里没有时区数据，
 * 所以拆成 expect/actual：
 * - Android：`java.time` + `ZoneId.systemDefault()`（与正式版逐字等价）
 * - iOS：`NSTimeZone.localTimeZone`
 */
internal expect fun localDateOfEpochMillis(millis: Long): PlainDate

/** 本地时区里某一天的 00:00 对应的 epoch 毫秒（等价于 `LocalDate.atStartOfDay(ZoneId.systemDefault())`）。 */
internal expect fun localStartOfDayMillis(date: PlainDate): Long
