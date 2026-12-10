package com.timereceipt.app.ui

import com.timereceipt.app.data.Settings

/**
 * 「提醒方式」的纯函数（零 Compose 依赖；无 Android API 调用）。
 *
 * 参照 ui/receipt/QuotaLine.kt、ui/PermissionParse.kt 的做法：
 * 需要 JVM 单测的判定与文案一律放这里，不放进带 Compose 依赖的界面文件。
 *
 * 波次 2（docs/波次2-悬浮窗实施工单.md §三）：
 * - [OVERLAY] = 拦截页：到点弹无障碍悬浮窗硬拦截页，先处理（赊账 / 退货）才放行。
 * - [NOTIFY]  = 仅通知：保持 v1 行为，只发一条通知，不打断。
 * - 默认是 [OVERLAY]。
 *
 * **取值唯一来源是 data/Settings 的常量**：[OVERLAY] / [NOTIFY] 直接引用
 * [Settings.DELIVERY_OVERLAY] / [Settings.DELIVERY_NOTIFY]，不重复写字面量，
 * 两边不会漂移。
 *
 * 为什么引用 data 包还不影响 JVM 单测：
 * Kotlin 的 `const val` 是**编译期常量**，跨文件引用会被内联进调用方字节码，
 * 运行时**不会加载 Settings 类**，因此本文件仍然可以在纯 JVM 单测里加载。
 */
internal object ReminderDelivery {

    /** 拦截页（硬拦截）：默认。等于 [Settings.DELIVERY_OVERLAY]。 */
    const val OVERLAY = Settings.DELIVERY_OVERLAY

    /** 仅通知（v1 行为）。等于 [Settings.DELIVERY_NOTIFY]。 */
    const val NOTIFY = Settings.DELIVERY_NOTIFY

    /** 默认取值：拦截页。 */
    const val DEFAULT = OVERLAY

    /** 界面展示顺序：先默认项，后备选项。 */
    val OPTIONS: List<String> = listOf(OVERLAY, NOTIFY)

    /**
     * 归一化一个落盘值：只有 [NOTIFY] 保留，其余（空 / 未知 / 未来新增的坏值）
     * 一律落到默认 [OVERLAY]。
     */
    fun normalize(value: String?): String = if (value == NOTIFY) NOTIFY else OVERLAY

    /** 该取值是不是默认项（界面要提示「默认」）。 */
    fun isDefault(value: String?): Boolean = normalize(value) == DEFAULT

    /** 选项标题（不含「默认」标记，由界面单独排）。 */
    fun title(value: String?): String = when (normalize(value)) {
        NOTIFY -> "仅通知 · 不打断"
        else -> "小票拦截 · 直接挡住你"
    }

    /** 选项说明：如实说清后果，不夸大也不承诺做不到的事。 */
    fun description(value: String?): String = when (normalize(value)) {
        NOTIFY -> "到点只发一条通知，留在通知栏等你处理，不打断你正在做的事。"
        else -> "到点会直接弹出一张小票挡住你，要你选赊账（写备注）或退货，先处理完才放行。"
    }

    /**
     * 提醒方式的**执行计划**（对齐正式版 `OverlayRules.DeliveryPlan`）。
     */
    enum class Plan {
        /** 弹拦截页（硬拦截）：默认。 */
        OVERLAY,

        /** 只发通知，不弹拦截页。 */
        NOTIFY,

        /** 用户选了「仅通知」但通知不可用 → 降级弹拦截页（绝不静默）。 */
        OVERLAY_FALLBACK_FROM_NOTIFY
    }

    /**
     * 提醒方式 → 执行计划（纯判定，零 Android / iOS 依赖）。
     *
     * 对齐正式版 `OverlayRules.deliveryPlan(raw, notificationsEnabled)`：
     * - 「仅通知」+ 通知可用 → [Plan.NOTIFY]（只发通知，不弹拦截页）；
     * - 「仅通知」+ 通知不可用 → [Plan.OVERLAY_FALLBACK_FROM_NOTIFY]
     *   （降级弹拦截页，否则用户彻底失联）；
     * - 其余（拦截页 / 坏值）→ [Plan.OVERLAY]。
     *
     * @param raw 设置里的原始值（"overlay" / "notify" / null / 脏数据）。
     * @param notificationsEnabled 此刻系统通知是否可用。
     */
    fun planOf(raw: String?, notificationsEnabled: Boolean): Plan {
        val delivery = normalize(raw)
        return when {
            delivery == NOTIFY && !notificationsEnabled -> Plan.OVERLAY_FALLBACK_FROM_NOTIFY
            delivery == NOTIFY -> Plan.NOTIFY
            else -> Plan.OVERLAY
        }
    }

    /** 这个计划要不要弹拦截页（含「仅通知但通知不可用」的降级）。 */
    fun isOverlayPlan(plan: Plan): Boolean = plan != Plan.NOTIFY

    /** 默认项的角标文案；不是默认项时返回 null（界面不画）。 */
    fun defaultBadge(value: String?): String? = if (isDefault(value)) "默认" else null

    /**
     * 引导卡里的说明：告诉用户现在是哪种方式、另一种在哪里改。
     * 用当前生效值来写，别把默认值说成已经生效。
     */
    fun onboardingHint(value: String?): String = when (normalize(value)) {
        NOTIFY -> "提醒方式现在是「仅通知」：只发通知，不弹小票。想改成直接挡住你，去商品 Tab 的「提醒方式」里选「小票拦截」。"
        else -> "提醒方式默认是「小票拦截」：到点会直接弹出一张小票挡住你，要你选赊账或退货。想只收通知，去商品 Tab 的「提醒方式」里选「仅通知」。"
    }

    /** 仅通知模式在今日 Tab 的补充提示标题。 */
    fun notifyModeTitle(): String = "当前是「仅通知」模式"

    /**
     * 仅通知模式在今日 Tab 的补充提示正文。
     *
     * [notificationsGranted] = false 时换一句**不承诺送达**的写法：
     * 没通知权限就根本发不出通知，说「只发一条通知留在通知栏」是骗人。
     * 默认 true = 保持原文案（既有单测期望不变）。
     */
    fun notifyModeNotice(notificationsGranted: Boolean = true): String =
        if (notificationsGranted) {
            "到点只发一条通知留在通知栏，不会弹出小票打断你。想改成直接挡住你，去商品 Tab 改成「小票拦截」。"
        } else {
            "「仅通知」模式：不弹小票打断你，到点靠通知提醒。想改成直接挡住你，去商品 Tab 改成「小票拦截」。"
        }

    // ---- 通知权限提示（波次 2 补齐：仅通知模式依赖 POST_NOTIFICATIONS）----

    /**
     * 是否需要提示用户去授权通知权限。
     *
     * 只有「选了仅通知」且「还没授予通知权限」时才提示：
     * 拦截页靠无障碍悬浮窗，不依赖通知权限；已授权也没必要再啰嗦。
     */
    fun needsNotificationPermission(delivery: String?, notificationsGranted: Boolean): Boolean =
        normalize(delivery) == NOTIFY && !notificationsGranted

    /**
     * 商品 Tab「提醒方式」面板里的提示文案；已授权返回 null（界面不画这一行）。
     */
    fun notificationPermissionHint(notificationsGranted: Boolean): String? =
        if (notificationsGranted) {
            null
        } else {
            "「仅通知」靠通知权限才能收到通知。现在没授权，到点收不到通知条；去授权后才会送到通知栏。"
        }

    /** 提示里的动作标签（与权限跳转配合使用）。 */
    fun notificationPermissionAction(): String = "去授权"

    /**
     * 今日 Tab 权限横幅区的文案（通知权限横幅）。
     *
     * - 已授权 → 返回 null（不画横幅）。
     * - 永久拒绝 → 说清只能去系统设置里手动开。
     * - 仅通知模式且未授权 → 说清「仅通知」依赖通知权限，否则到点收不到通知条。
     * - 拦截页模式且未授权 → 沿用通用文案（通知用于兜底）。
     */
    fun notificationBannerText(
        delivery: String?,
        notificationsGranted: Boolean,
        permanentlyDenied: Boolean
    ): String? {
        if (notificationsGranted) return null
        val notify = normalize(delivery) == NOTIFY
        if (permanentlyDenied) {
            return if (notify) {
                "通知权限已被永久拒绝，「仅通知」收不到通知条，需要到系统设置里手动开启"
            } else {
                "通知权限已被永久拒绝，需要到系统设置里手动开启"
            }
        }
        // 未授权：仅通知模式说清「依赖通知权限」，与通用横幅区分开。
        // 横幅自带「去授权」按钮，所以这里不再重复动作指引（面板提示才有）。
        return if (notify) {
            "「仅通知」靠通知权限才能收到通知。现在没授权，到点收不到通知条。"
        } else {
            "通知权限未开启，收不到小票提醒"
        }
    }
}
