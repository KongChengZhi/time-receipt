package com.timereceipt.app.platform

import android.app.usage.UsageStatsManager
import android.content.Context
import java.time.LocalDate
import java.time.ZoneId

/**
 * Android 用量统计端口实现（K4c androidMain）。
 *
 * 对应正式版 `ui/UsageStatsReader.kt`：queryUsageStats(INTERVAL_DAILY) 的桶按本地时间 0 点对齐，
 * totalTimeInForeground 就是今天的前台总时长（注意单位是**毫秒**）。
 *
 * 未授权（PACKAGE_USAGE_STATS 是 AppOps 权限）时返回 null，
 * 界面据此把这一行整个隐藏，不做任何权限请求。
 */
class AndroidUsageStatsPort(
    private val context: Context
) : UsageStatsPort {

    override fun todayForegroundSeconds(): Long? {
        if (!usageStatsAllowed(context)) return null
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
                    total += (info.totalTimeInForeground / 1000L).coerceAtLeast(0L)
                }
            }
            total
        }.getOrNull()
    }

    /** 对齐容差：1 分钟。 */
    private companion object {
        const val TOLERANCE_MS = 60_000L
    }

    private fun startOfTodayMillis(): Long = LocalDate.now()
        .atStartOfDay(ZoneId.systemDefault())
        .toInstant()
        .toEpochMilli()
}
