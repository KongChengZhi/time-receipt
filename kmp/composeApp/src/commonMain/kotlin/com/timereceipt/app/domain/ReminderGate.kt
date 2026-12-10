package com.timereceipt.app.domain

/**
 * 提醒的**免打扰判定**单一真源（波次 2 复核 P2-3 / P2-5）。
 *
 * 背景：免打扰有两条规则（宽限期 + 冷却期），原先散落三处：
 * - [Policy.evaluate] 的前两条 if；
 * - overlay/OverlayRules.isSuppressed 的副本；
 * - 服务侧读宽限/冷却的分支。
 *
 * 现在三处都走本文件，判定只有一份实现，JVM 单测直接覆盖。
 *
 * 纯 Kotlin、零 Android / 零 Compose 依赖。
 */
object ReminderGate {

    /**
     * 现在是否处于「不该打扰」的状态。
     *
     * - 宽限期内（[nowMs] < [graceUntilMs]）：用户刚撕过票；
     * - 冷却期内（距上次提醒不足 [cooldownMs]）：同一包名 60 秒内不重复提醒。
     *
     * @param nowMs 当前时刻
     * @param graceUntilMs 宽限截止时刻（0 = 无宽限）
     * @param lastRemindedAtMs 上次提醒时刻（0 = 从未提醒，不冷却）
     * @param cooldownMs 冷却时长，默认 [Policy.COOLDOWN_MS]（60 秒）
     */
    fun isSuppressed(
        nowMs: Long,
        graceUntilMs: Long,
        lastRemindedAtMs: Long,
        cooldownMs: Long = Policy.COOLDOWN_MS
    ): Boolean {
        if (nowMs < graceUntilMs) return true
        if (lastRemindedAtMs > 0L && nowMs - lastRemindedAtMs < cooldownMs) return true
        return false
    }
}
