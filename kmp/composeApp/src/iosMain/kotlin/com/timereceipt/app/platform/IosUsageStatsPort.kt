package com.timereceipt.app.platform

/**
 * iOS 用量统计端口（K4c iosMain · **stub**）。
 *
 * iOS 拿不到「全机所有 App 的前台总时长」（Sandbox 限制），
 * 所以这一行在 iOS 上恒为 null → 界面隐藏该行。K6 若有替代口径再补。
 */
class IosUsageStatsPort : UsageStatsPort {

    override fun todayForegroundSeconds(): Long? = null
}
