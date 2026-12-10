package com.timereceipt.app.platform

/**
 * iOS 的到线事件 → [UsageTick] 的换算（K7 · 纯函数）。
 *
 * ★ 时间口径（BRIDGE.md §4 + §6）：
 *   - Android：5 秒 tick，`elapsedMs` 是**增量**（5000）。
 *   - iOS：没有 tick，只有阈值回调；`anchorMs` = 监控区间起点 T0，
 *     `elapsedMs` = **now − T0 的相对时长**。
 *
 * 所以本换算的规则是：
 * - `anchorMs`：Swift 给了就用（> 0），否则退化为 `now`（拿不到锚点就不谎报锚点）；
 * - `elapsedMs`：**优先用 now − anchorMs**（= 距锚点的时长），
 *   锚点不可用时才退回 Swift 给的 `elapsedMs`（阈值时长）。
 *
 * ⚠️ 这个值是**相对量**，**不能**直接当「消费秒数」累加进账本
 *   （那样会把「距今多少小时」当成「用了多少分钟」）。
 *   真正的用量口径在 iOS 上要靠 DeviceActivityReport 快照（统筹方案 §3 / S2 spike）。
 */
internal object IosUsageTicks {

    /** 到线事件 → [UsageTick]。 */
    fun toTick(
        appId: String?,
        anchorMs: Long,
        elapsedMs: Long,
        nowMs: Long
    ): UsageTick {
        val anchor = if (anchorMs > 0L) anchorMs else nowMs
        val relative = nowMs - anchor
        val effective = when {
            relative > 0L -> relative
            else -> elapsedMs.coerceAtLeast(0L)
        }
        return UsageTick(
            appId = appId,
            elapsedMs = effective,
            anchorMs = anchor,
            atMs = nowMs
        )
    }
}
