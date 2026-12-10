package com.timereceipt.app.platform

/**
 * 全机今日前台总时长（平台接缝 · K4c）。
 *
 * 这是**可选功能**：未授权 / 平台不支持时返回 null，界面据此把这一行整个隐藏，
 * 不做任何权限请求。
 */
interface UsageStatsPort {

    /** 今日（本地时间 0 点至今）全机前台应用总时长（秒）；取不到返回 null。 */
    fun todayForegroundSeconds(): Long?
}
