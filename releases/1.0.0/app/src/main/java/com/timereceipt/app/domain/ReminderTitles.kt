package com.timereceipt.app.domain

/**
 * 提醒标题的**单一真源**（波次 2 复核 P2-5）。
 *
 * 背景：拦截页票面（overlay/OverlayRules.triggerTitle）与提醒通知
 * （notify/NotificationFactory）各自重建了一遍「三套标题口径」，
 * 两处写法一模一样却是两份代码 —— 将来任一处改动即漂移，
 * 用户切「仅通知」与「拦截页」会看到不同文案。
 *
 * 现在两处都引用本文件，标题只有一个实现。
 *
 * 纯 Kotlin、零 Android / 零 Compose 依赖，可直接 JVM 单测。
 * 只 import 同包的 domain 类型，不引入任何 android.* import。
 */
object ReminderTitles {

    /**
     * 按触发源拼出提醒标题。
     *
     * 三套口径（工单 §五.1「沿用 NotificationFactory 的三套标题口径」）：
     * - OPEN_APP：刚打开（今日累计为 0）/ 已消费 N 分钟；
     * - SESSION_LIMIT：单笔已满 N 分钟 · 应用名；
     * - DAILY_LIMIT：今日额度已用尽（N 分钟）。
     *
     * @param trigger 触发源
     * @param appLabel 应用名
     * @param appTodaySeconds 该包名今日累计消费秒数（OPEN_APP 文案口径）
     * @param dailyLimitMinutes 今日额度（DAILY_LIMIT 文案口径）
     * @param sessionLimitMinutes 单笔限额（SESSION_LIMIT 文案口径）
     */
    fun title(
        trigger: TriggerType,
        appLabel: String,
        appTodaySeconds: Long,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int
    ): String = when (trigger) {
        TriggerType.OPEN_APP ->
            if (appTodaySeconds <= 0L) {
                "你在 " + appLabel + " 刚开始消费"
            } else {
                "你在 " + appLabel + " 已消费 " + (appTodaySeconds / 60L) + " 分钟"
            }

        TriggerType.SESSION_LIMIT -> "单笔已满 " + sessionLimitMinutes + " 分钟 · " + appLabel

        TriggerType.DAILY_LIMIT -> "今日额度已用尽（" + dailyLimitMinutes + " 分钟）"
    }
}
