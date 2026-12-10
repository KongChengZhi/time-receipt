package com.timereceipt.app.platform

import com.timereceipt.app.data.AppGroupStore

/**
 * iOS 引导端口（K7 · iosMain actual）。
 *
 * ★ 引导项按 iOS 的真实能力给两项：
 *   - 屏幕使用时间（Screen Time，.individual 自我管理授权）；
 *   - 通知权限。
 *
 * ★ 完成状态与手动确认项**落盘**（App Group），不再用内存态占位：
 *   键名带 ios. 前缀，与 K3 的键不冲突（键位分层见 AppGroupState.swift 的说明）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosOnboardingPort : OnboardingPort {

    private val store = AppGroupStore()

    override fun items(): List<OnboardingItem> = listOf(
        OnboardingItem(
            key = KEY_SCREEN_TIME,
            title = "屏幕使用时间",
            hint = "用于统计你用了多久、到点提醒；只读取使用时长，不读屏幕内容。",
            kind = OnboardingItemKind.SCREEN_TIME,
            required = true
        ),
        OnboardingItem(
            key = KEY_NOTIFICATION,
            title = "通知权限",
            hint = "用于把小票提醒与打印催缴送到通知栏。",
            kind = OnboardingItemKind.NOTIFICATION,
            required = true
        )
    )

    override fun guideCompleted(): Boolean = store.getBoolean(KEY_GUIDE_COMPLETED, false)

    override fun setGuideCompleted(value: Boolean) {
        store.putBoolean(KEY_GUIDE_COMPLETED, value)
    }

    /**
     * 已经手动确认过的项。
     *
     * ★ 用**单个字符串**存（分隔符 \u001F），不用集合：
     *   AppGroupStore 的集合通道在 NSUserDefaults 上是 NSArray，
     *   集合语义在两端对不齐（已列入交付报告的已知问题），字符串最省事也最稳。
     */
    override fun confirmedKeys(): Set<String> {
        val raw = store.getString(KEY_CONFIRMED).orEmpty()
        if (raw.isEmpty()) return emptySet()
        return raw.split(SEPARATOR).filter { it.isNotBlank() }.toSet()
    }

    override fun confirm(key: String) {
        if (key.isBlank()) return
        val next = LinkedHashSet(confirmedKeys())
        next += key
        store.putString(KEY_CONFIRMED, next.joinToString(SEPARATOR))
    }

    override fun completedSummary(): String = "屏幕使用时间与通知都确认过了。"

    companion object {
        /** 引导项键：屏幕使用时间。 */
        const val KEY_SCREEN_TIME: String = "screen_time"

        /** 引导项键：通知权限。 */
        const val KEY_NOTIFICATION: String = "notification"

        /** 落盘键：引导是否已收起。 */
        const val KEY_GUIDE_COMPLETED: String = "ios.onboarding.guide_completed"

        /** 落盘键：已手动确认的项。 */
        const val KEY_CONFIRMED: String = "ios.onboarding.confirmed"

        /** 已确认项之间的分隔符（ASCII 单元分隔符，不会出现在键名里）。 */
        const val SEPARATOR: String = "\u001F"
    }
}
