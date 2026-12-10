package com.timereceipt.app.platform

/**
 * iOS 平台实现集合（K7 · iosMain）。
 *
 * ★ 用一个 internal object 持有**单例**实现：
 *   - 平台端口之间要互相看得到同一份状态
 *     （例如 IosInterceptionPresenter 要读 ComposeAppBridge 上的事件回调）；
 *   - 宿主装配（IosHostRuntime）也要拿到同一批实例来接线。
 *
 * ★ 这个 object 是 internal，不进 ObjC 导出面（导出面只有 ComposeAppBridge /
 *   ComposeAppHost / MainViewController，BRIDGE.md §2.1）。
 */
internal object IosPlatform {

    val clock: IosClockPort = IosClockPort()
    val appCatalog: IosAppCatalogPort = IosAppCatalogPort()
    val usageTracker: IosUsageTrackerPort = IosUsageTrackerPort()
    val notifications: IosNotificationPort = IosNotificationPort()
    val interception: IosInterceptionPresenter = IosInterceptionPresenter()
    val permissions: IosPermissionPort = IosPermissionPort()
    /** 形态 2 · 软拦截运行时（内容真源 + 干预事件落库）。 */
    val softRuntime: IosSoftRuntime = IosSoftRuntime.shared
    /** 形态 2 · 软拦截呈现端口（Screen Time Shield）。 */
    val softInterception: IosSoftInterceptionPort get() = softRuntime.port
    val onboarding: IosOnboardingPort = IosOnboardingPort()
    val serviceHealth: IosServiceHealthPort = IosServiceHealthPort()
    val usageStats: IosUsageStatsPort = IosUsageStatsPort()
    val icons: IosIconPort = IosIconPort()
}

/**
 * iOS 平台实现提供者（K5 iosMain · actual）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译（composeApp/build.gradle.kts 的 iOS targets
 *   被 org.jetbrains.kotlin.konan.target.HostManager.hostIsMac 守卫跳过），
 *   因此 iOS 侧**未验证**（需 Mac + Xcode，见统筹方案 §6 门禁 A）。
 */
private val iosServices: PlatformServices by lazy {
    object : PlatformServices {
        override val clock: ClockPort = IosPlatform.clock
        override val appCatalog: AppCatalogPort = IosPlatform.appCatalog
        override val usageTracker: UsageTrackerPort = IosPlatform.usageTracker
        override val notifications: NotificationPort = IosPlatform.notifications
        override val interception: InterceptionPresenter = IosPlatform.interception
    }
}

actual fun platformServices(): PlatformServices = iosServices
