package com.timereceipt.app.domain

/**
 * 触发规则判定（设计规格 §2）。
 *
 * 纯函数、无副作用、不依赖 Android，可在 JVM 单元测试里直接验证。
 *
 * 判定顺序固定，命中即返回：
 * 1. 宽限期内（nowMs < graceUntilMs）→ 不提醒
 * 2. 冷却期内（距上次提醒 < COOLDOWN_MS）→ 不提醒
 * 3. 今日额度用尽 → [TriggerType.DAILY_LIMIT]
 * 4. 单笔限额到达 → [TriggerType.SESSION_LIMIT]
 * 5. 刚打开商品（新会话）→ [TriggerType.OPEN_APP]
 * 6. 都不满足 → null
 *
 * 参数 `pkg` 用于调用方区分「同一包名的冷却/宽限」状态，本函数只做规则判定，
 * 具体状态由调用方（服务层）按包名分别维护。
 */
object Policy {

    /** 同一包名的提醒冷却期：60 秒内不重复提醒。 */
    const val COOLDOWN_MS = 60_000L

    /** 离开所有被管控 App 连续满 3 分钟算会话断开。 */
    const val BREAK_MS = 180_000L

    /** 撕票后可选的赊账宽限时长（分钟）。 */
    val GRACE_OPTIONS_MINUTES = intArrayOf(5, 10, 30)

    @Suppress("UNUSED_PARAMETER")
    fun evaluate(
        pkg: String,
        nowMs: Long,
        isNewSession: Boolean,
        todaySeconds: Long,
        sessionSeconds: Long,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int,
        lastRemindedAtMs: Long,
        graceUntilMs: Long
    ): TriggerType? {
        // 1 + 2. 宽限期 / 冷却期：免打扰判定的**单一真源**是 domain/ReminderGate
        //（波次 2 复核 P2-3：以前这里、overlay/OverlayRules.isSuppressed 两处各写一遍）
        if (ReminderGate.isSuppressed(nowMs, graceUntilMs, lastRemindedAtMs, COOLDOWN_MS)) return null

        // 3. 今日额度用尽（dailyLimitMinutes <= 0 表示关闭该规则）
        if (dailyLimitMinutes > 0 && todaySeconds >= dailyLimitMinutes * 60L) {
            return TriggerType.DAILY_LIMIT
        }

        // 4. 单笔限额到达（sessionLimitMinutes <= 0 表示关闭该规则）
        if (sessionLimitMinutes > 0 && sessionSeconds >= sessionLimitMinutes * 60L) {
            return TriggerType.SESSION_LIMIT
        }

        // 5. 刚打开商品
        if (isNewSession) return TriggerType.OPEN_APP

        // 6. 不提醒
        return null
    }
}
