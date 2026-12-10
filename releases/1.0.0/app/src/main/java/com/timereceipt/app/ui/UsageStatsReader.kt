package com.timereceipt.app.ui

import android.app.usage.UsageStatsManager
import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/**
 * 全机今日前台总时长（可选功能，依赖 PACKAGE_USAGE_STATS）。
 *
 * 未授权时返回 null，界面据此把这一行整个隐藏，不做任何权限请求。
 *
 * 实现用 `queryUsageStats(INTERVAL_DAILY)`：该桶按本地时间 0 点对齐，
 * `totalTimeInForeground` 就是今天的前台总时长。
 */
object UsageStatsReader {

    /** 今日（本地时间 0 点至今）全机前台应用总时长秒数；未授权或读取失败返回 null。 */
    fun todayForegroundSeconds(context: Context): Long? {
        if (!PermissionSupport.usageStatsAllowed(context)) return null
        val manager = context.getSystemService(UsageStatsManager::class.java) ?: return null
        val start = startOfTodayMillis()
        val now = System.currentTimeMillis()
        if (now <= start) return 0L

        return runCatching {
            val stats = manager.queryUsageStats(
                UsageStatsManager.INTERVAL_DAILY,
                start,
                now
            )
            var total = 0L
            stats.forEach { info ->
                // 桶按 0 点对齐，允许一点对齐误差；昨天的桶会被排除在外。
                if (info.firstTimeStamp >= start - TOLERANCE_MS) {
                    // 注意：UsageStats.getTotalTimeInForeground() 的单位是**毫秒**。
                    total += (info.totalTimeInForeground / 1000L).coerceAtLeast(0L)
                }
            }
            total
        }.getOrNull()
    }

    /** 对齐容差：1 分钟。 */
    private const val TOLERANCE_MS = 60_000L

    private fun startOfTodayMillis(): Long = LocalDate.now()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
}
