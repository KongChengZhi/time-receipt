package com.timereceipt.app.platform

import com.timereceipt.app.ui.receipt.LocalTime

/**
 * 平台层启动初始化（K5）。
 *
 * ★ 目的：把**本地时区偏移**注入 `ui/receipt/LocalTime`（K4a 遗留缺口）。
 *
 * commonMain 没有 `java.time`，K4a 把 `LocalTime` 改成「UTC 偏移分钟」注入模型
 * （未注入时按 UTC 渲染，默认 0）。不注入的话，单据号 / 时钟 / 票尾落款三处文本
 * 会显示成 UTC 时间（东八区差 8 小时）。
 *
 * 调用时机：**宿主 `onCreate` 里、`setContent` 之前**（Android：
 * `MainActivity.onCreate`；iOS：由 Swift 侧在 `ComposeAppViewController` 构造前调一次）。
 */
object PlatformInit {

    /**
     * 注入本地时区偏移。
     *
     * 幂等：可重复调用（每次按当前时钟重新取值）。
     */
    fun initialize() {
        LocalTime.utcOffsetMinutes = Platform.services().clock.utcOffsetMinutes()
    }
}
