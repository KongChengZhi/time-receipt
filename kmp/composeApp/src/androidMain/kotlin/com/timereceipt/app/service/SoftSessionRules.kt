package com.timereceipt.app.service

/**
 * 形态 2 的会话 / 复访判定纯函数（**零 Android 依赖** → 可 JVM 单测）。
 *
 * 两个时间窗：
 * - [SESSION_BREAK_MS] = 3 分钟：离开被管控 App 超过这个时长 → **会话断开**，
 *   「本次进入该 App 的第几次」归零（下一次进入又算第 1 次）。
 *   不到 3 分钟就回来 → **会话延续**，进入次数继续累加（不算新会话）。
 * - [REENTRY_WINDOW_MS] = 30 秒：划走之后 30 秒内又进了同一个 App →
 *   干预事件的 `reenteredWithin30s` 置真（规格 §1 的辅助指标）。
 */
object SoftSessionRules {

    /** 会话断点：离开超过 3 分钟算断开（与形态 1 的 `Policy.BREAK_MS` 同一口径）。 */
    const val SESSION_BREAK_MS: Long = 180_000L

    /** 划走后的复访观测窗：30 秒。 */
    const val REENTRY_WINDOW_MS: Long = 30_000L

    /**
     * **同一 App 内两次窗口变化**的判定窗：5 秒。
     *
     * ★ 2026-12-12 真机 P0：区分「App 内部导航」与「离开后回来」。
     *   - 同一 App 在几秒内变窗口（弹了个对话框 / 切了个页）-> App 内部 -> 不重复判定
     *   - 隔了超过这个时长又回到同一个 App -> 一次**新的进入** -> 要重新判定要不要弹
     *
     * 取 5 秒：比窗口动画短（用户感知不到「同一瞬间」），
     * 又远小于任何真实「离开再回来」的操作耗时（切桌面 + 打开别的 App 至少几秒）。
     */
    const val SAME_APP_WINDOW_GAP_MS: Long = 5_000L

    /**
     * 会话是否已断开（离开超过断点）。
     *
     * - `lastSeenMs <= 0`（从未出现过）→ **不算断开**（那是第一次，不是「离开很久」）。
     * - 间隔 **严格大于** [breakMs] 才算断开（正好等于断点视为仍在会话内）。
     */
    fun isSessionBroken(lastSeenMs: Long, nowMs: Long, breakMs: Long = SESSION_BREAK_MS): Boolean {
        if (lastSeenMs <= 0L) return false
        return (nowMs - lastSeenMs) > breakMs
    }

    /**
     * 划走之后是否在观测窗内又进了同一个 App。
     *
     * - `lastDismissedMs <= 0` → false（没有划走过）。
     * - `nowMs < lastDismissedMs` → false（时钟回拨等异常情况，不猜）。
     * - 间隔 **小于等于** [windowMs] → true。
     */
    fun isReentryWithin(
        lastDismissedMs: Long,
        nowMs: Long,
        windowMs: Long = REENTRY_WINDOW_MS
    ): Boolean {
        if (lastDismissedMs <= 0L) return false
        if (nowMs < lastDismissedMs) return false
        return (nowMs - lastDismissedMs) <= windowMs
    }

    /**
     * 本地小时（0..23）。
     *
     * 用「UTC 偏移分钟」换算，和 `ui/receipt/LocalTime` 同一口径（东八区 = 480）。
     * 越界 / 负值都归一化，不抛异常（服务线程里抛异常会让服务挂掉）。
     */
    fun localHourOfDay(nowMs: Long, utcOffsetMinutes: Int): Int {
        val localMs = nowMs + utcOffsetMinutes * 60_000L
        val hours = Math.floorDiv(localMs, 3_600_000L)
        return (((hours % 24L) + 24L) % 24L).toInt()
    }
}
