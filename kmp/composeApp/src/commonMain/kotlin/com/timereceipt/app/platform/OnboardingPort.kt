package com.timereceipt.app.platform

/**
 * 首次启动引导（平台接缝 · K4c）。
 *
 * 引导项清单**按平台可配置**：
 * - Android：无障碍 + 通知 + 厂商手动项（小米三项 / 其它品牌一项）；
 * - iOS：Screen Time（individual 授权）+ 通知（留 K6 填内容）。
 *
 * 界面只渲染本端口给出的抽象清单，不自己判断平台。
 */
interface OnboardingPort {

    /** 引导项清单（顺序即展示顺序）。 */
    fun items(): List<OnboardingItem>

    /** 引导是否已被用户收起（「以后再说」/「收起」）。 */
    fun guideCompleted(): Boolean

    /** 写「引导已完成」。 */
    fun setGuideCompleted(value: Boolean)

    /** 已经手动确认过的项（键 = [OnboardingItem.key]）。 */
    fun confirmedKeys(): Set<String>

    /** 确认一项（用户点「我已完成」）。 */
    fun confirm(key: String)

    /** 全部完成时的一句总结（各平台措辞不同，界面不自己拼）。 */
    fun completedSummary(): String
}

/**
 * 一个引导检查项。
 *
 * @param key 持久化用的键（手动确认项按此键记住）。
 * @param title 标题。
 * @param hint 提示文案。
 * @param kind 项的类型（决定界面给什么动作）。
 * @param required 是否**必做项**（必做项在界面里更醒目，并写明后果）。
 */
data class OnboardingItem(
    val key: String,
    val title: String,
    val hint: String,
    val kind: OnboardingItemKind,
    val required: Boolean = true
) {
    /** 是否需要用户手动确认（自动检测项返回 false）。 */
    val manual: Boolean get() = kind.isManual
}

/**
 * 引导项类型。
 *
 * 平台差异体现在这里：Android 有 ACCESSIBILITY + 厂商手动项，iOS 有 SCREEN_TIME。
 */
enum class OnboardingItemKind(val isManual: Boolean) {
    /** Android：无障碍服务。 */
    ACCESSIBILITY(false),

    /** iOS：Screen Time（.individual）授权。 */
    SCREEN_TIME(false),

    /** 通知权限（两端都有）。 */
    NOTIFICATION(false),

    /** 厂商自启动（Android 小米等）。 */
    MANUAL_AUTOSTART(true),

    /** 电池优化 / 省电白名单。 */
    MANUAL_BATTERY(true),

    /** 厂商「后台弹出界面」。 */
    MANUAL_BACKGROUND(true)
}
