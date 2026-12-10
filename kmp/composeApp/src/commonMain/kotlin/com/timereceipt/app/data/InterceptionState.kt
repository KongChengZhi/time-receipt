package com.timereceipt.app.data

/**
 * 形态 2 · 每 App 的拦截状态计数（契约壳 · 签名已由 root 钉死，实现由 W-A 负责）。
 *
 * 用途：支撑「本次进入的第几次」与「连续划走次数」两个判定输入（规格 §4.3）。
 * 注意：**连续划走只增不减到上限即停**（惩罚为零）；
 * 「进入次数」在一个会话内累计，离开该 App 超过 3 分钟才归零。
 *
 * ### 语义（**本实现的拍板，写进了单测**）
 *
 * - 每个 App 一份状态，键名前缀隔离，互不干扰。
 * - [entryIndex] 是**本会话内**该 App 的进入次数（1 起，从未进过返回 0）。
 * - [bumpEntryIndex] 加一并返回新值。
 * - [consecutiveDismissals] 是该 App 的连续划走次数（0 起）。
 * - [recordDismissal] 连续计数 +1，**上限封顶在 [MAX_DISMISSALS]**
 *   （= 规格的 `DISMISSAL_LIMIT` 3）：到上限即停，**不再增长**，
 *   免得一个死循环把计数推到天上。封顶不影响判定（>= 3 与 > 3 都不弹）。
 * - [resetDismissals] 清零（用户重新写计划时调用）。
 * - [breakSessionIfStale] 离开该 App 超过 [sessionBreakMs] 后归零**进入次数**
 *   （并把最后出现时间刷新为 [nowMs]）。
 *   - 判定用「上次出现时间 → 现在」的间隔 **>** [sessionBreakMs]（严格大于；
 *     正好等于断点时视为仍在会话内）。
 *   - **归零后本次调用不再自增** —— 进入次数由 [bumpEntryIndex] 负责加，
 *     所以「超时后第一次进入」= 0 + 1 = 1，符合「本次是新的第一次」。
 *   - 只归零进入次数，**不归零连续划走次数**（划走上限是「不再打扰」的开关，
 *     只由 [resetDismissals] 显式清零）。
 * - 所有写入走 [KeyValueStore] 的普通通道（计数类数据，不要求同步落盘）。
 */
class InterceptionState(private val kv: KeyValueStore) {

    /** 该 App 本会话内的进入次数（1 起；从未进过返回 0）。 */
    fun entryIndex(appId: String): Int = kv.getInt(entryKey(appId), 0)

    /** 进入次数加一并返回新值。 */
    fun bumpEntryIndex(appId: String): Int {
        val next = entryIndex(appId) + 1
        kv.putInt(entryKey(appId), next)
        return next
    }

    /** 该 App 的连续划走次数。 */
    fun consecutiveDismissals(appId: String): Int = kv.getInt(dismissKey(appId), 0)

    /** 记一次划走（连续计数 +1，到上限即停）。 */
    fun recordDismissal(appId: String) {
        val current = consecutiveDismissals(appId)
        if (current >= MAX_DISMISSALS) return
        kv.putInt(dismissKey(appId), current + 1)
    }

    /** 清零连续划走计数（用户重新写计划时调用）。 */
    fun resetDismissals(appId: String) {
        kv.putInt(dismissKey(appId), 0)
    }

    /**
     * 会话超时（离开超过 [sessionBreakMs]）后归零进入次数。
     *
     * 归零与否取决于「上次出现时间」与 [nowMs] 的间隔：
     * 间隔严格大于 [sessionBreakMs] 时视为离开过久 → 进入次数归零。
     * 无论是否归零，最后出现时间都会刷新为 [nowMs]。
     *
     * ★ **调用顺序**：必须**先调本方法、再调 [bumpEntryIndex]**。
     *   正确顺序下「超时后第一次进入」= 归零(0) + 自增(1) = 1；
     *   反过来先自增再归零会把刚加上的那次抹掉，进入次数恒为 0。
     *
     * @param appId App 标识。
     * @param nowMs 当前时间戳（毫秒）。
     * @param sessionBreakMs 会话断点（毫秒），例如 3 分钟 = 180000。
     */
    fun breakSessionIfStale(appId: String, nowMs: Long, sessionBreakMs: Long) {
        val lastSeen = kv.getLong(lastSeenKey(appId), 0L)
        // 从未出现过（lastSeen == 0）时不算超时：那是「第一次」，不是「离开很久」。
        val stale = lastSeen > 0L && (nowMs - lastSeen) > sessionBreakMs
        if (stale) {
            kv.putInt(entryKey(appId), 0)
        }
        kv.putLong(lastSeenKey(appId), nowMs)
    }

    /** 该 App 上次出现的时间戳（毫秒）；从未出现返回 0。 */
    fun lastSeenAt(appId: String): Long = kv.getLong(lastSeenKey(appId), 0L)

    private fun entryKey(appId: String) = KEY_PREFIX + appId + ".entry"

    private fun dismissKey(appId: String) = KEY_PREFIX + appId + ".dismiss"

    private fun lastSeenKey(appId: String) = KEY_PREFIX + appId + ".last_seen"

    companion object {
        /**
         * 连续划走次数上限（封顶值）。
         *
         * 与规格 §4.2 的 `InterceptionContentPolicy.DISMISSAL_LIMIT` 同为 3；
         * 这里独立定义常量，避免 data 层反向依赖 domain 层的策略对象。
         */
        const val MAX_DISMISSALS = 3

        private const val KEY_PREFIX = "soft_interception_state."
    }
}
