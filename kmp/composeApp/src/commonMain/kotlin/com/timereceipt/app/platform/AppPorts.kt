package com.timereceipt.app.platform

/**
 * K4c 引入的平台接缝集合（commonMain）。
 *
 * 与 K5 的 [PlatformServices] **并列**，不改动 K5 的任何既有接口：
 * K5 负责「怎么跟踪 / 怎么通知 / 怎么拦截」，本文件负责「界面要显示的那些系统事实」。
 *
 * 由宿主（Android MainActivity / iOS 宿主）组装后注入
 * [com.timereceipt.app.ui.MainViewModel]，因此 commonMain 不需要任何全局单例。
 */
class AppPorts(
    /** 权限状态与系统设置页跳转。 */
    val permissions: PermissionPort,

    /** 首次启动引导（清单 + 完成标记 + 手动确认）。 */
    val onboarding: OnboardingPort,

    /** 服务健康读数。 */
    val serviceHealth: ServiceHealthPort,

    /** 全机今日前台总时长。 */
    val usageStats: UsageStatsPort,

    /** 应用图标。 */
    val icons: IconPort,

    /**
     * 系统「减少动态效果」开关。
     *
     * - Android：Settings.Global.ANIMATOR_DURATION_SCALE（= 0 表示关闭动效）；
     * - iOS：UIAccessibility.isReduceMotionEnabled（K6 接）。
     */
    val systemMotionEnabled: () -> Boolean
)
