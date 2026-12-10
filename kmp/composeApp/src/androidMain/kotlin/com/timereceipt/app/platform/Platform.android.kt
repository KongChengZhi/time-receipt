package com.timereceipt.app.platform

/**
 * Android 平台实现提供者（K5 androidMain · actual）。
 *
 * 组成：
 * - 时钟 → [AndroidClockPort]（真实）
 * - 应用目录 → [AndroidAppCatalogPort]（真实，PackageManager）
 * - 通知 → [AndroidNotificationPort]（基础真实实现）
 * - 消费追踪 → [AndroidUsageTrackerPort]（**桩 / 手动驱动**）
 * - 硬拦截 → [AndroidInterceptionPresenter]（**桩**：KMP 宿主无无障碍悬浮窗宿主）
 *
 * ★ 依赖 Context 的部件（应用目录 / 通知）用 `by lazy` 延迟到真正被访问时才取 Context，
 *   这样 `PlatformInit.initialize()`（只用到时钟）不必先初始化 Context。
 */
private val androidServices: PlatformServices by lazy {
    val context = AndroidPlatformContext
    object : PlatformServices {
        override val clock: ClockPort = AndroidClockPort()

        override val appCatalog: AppCatalogPort by lazy {
            AndroidAppCatalogPort(context.requireContext())
        }

        override val usageTracker: UsageTrackerPort = AndroidUsageTrackerPort()

        override val notifications: NotificationPort by lazy {
            AndroidNotificationPort(context.requireContext())
        }

        override val interception: InterceptionPresenter = AndroidInterceptionPresenter()
    }
}

actual fun platformServices(): PlatformServices = androidServices
