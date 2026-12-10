package com.timereceipt.app.platform

import com.timereceipt.app.domain.TriggerType

/**
 * iOS 的**触发源判定**（K8 · iosMain 纯函数，零 Compose / 零 Android 依赖）。
 *
 * ★ 为什么需要它（BRIDGE.md §6 + §5.3）：
 *   commonMain 的 `domain/Policy.evaluate` 的判定顺序是固定的：
 *   宽限/冷却 → DAILY_LIMIT → SESSION_LIMIT → OPEN_APP。
 *   在 Android 上这没问题（单笔限额 = 本次会话时长，与今日额度不同量纲）；
 *   但在 iOS 上，「单笔限额」被**近似成**「当日累计达到该值」（见 `ScreenTimeCoordinator`），
 *   两个阈值可能**同时到达** → 只看 Policy 的结果会把 DAILY_LIMIT 误判成 SESSION_LIMIT。
 *
 * ★ 所以 iOS 以 **Swift 上报的 trigger** 为权威（Swift 侧排的是两个独立事件，
 *   到了哪个就是哪个）；Swift 没带 trigger 时才退回 Policy 的判定结果。
 *
 * ★ 免打扰（宽限 / 冷却）**不**由本文件决定：
 *   那层判定由 `domain/ReminderGate` 单独先做（见 `IosHostRuntime.evaluateReminder`），
 *   Swift 的到线源**不能**覆盖它（用户刚撕过票就不该再被提醒）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译（iOS target 由 `hostIsMac` 守卫），未验证。
 */
internal object IosReminderTrigger {

    /**
     * Swift 上报的到线源名 → [TriggerType]（认不出来的名字 → null，**不猜**）。
     *
     * 取值与 Swift 侧 `ActivityMonitorExtension` 写进 `PendingEvent.trigger` 的字面量一致：
     * `"DAILY_LIMIT"` / `"SESSION_LIMIT"`。
     */
    fun fromName(name: String?): TriggerType? {
        if (name.isNullOrBlank()) return null
        return when (name) {
            "DAILY_LIMIT" -> TriggerType.DAILY_LIMIT
            "SESSION_LIMIT" -> TriggerType.SESSION_LIMIT
            "OPEN_APP" -> TriggerType.OPEN_APP
            else -> null
        }
    }

    /**
     * 合并 Swift 的到线源与 Policy 的判定结果。
     *
     * - Swift 的到线源存在 → **用它**（权威）；
     * - Swift 没带（或名字不认识）→ 用 Policy 的结果；
     * - 两个都没有 → null（不提醒）。
     *
     * ★ 调用方必须**先**做免打扰判定（`ReminderGate.isSuppressed`）：
     *   本函数只管「是哪个额度到线」，不管「现在该不该打扰」。
     */
    fun resolve(swiftTrigger: String?, policyTrigger: TriggerType?): TriggerType? {
        return fromName(swiftTrigger) ?: policyTrigger
    }
}
