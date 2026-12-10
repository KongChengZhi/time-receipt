package com.timereceipt.app.platform

/**
 * 平台服务的统一入口（K5 平台抽象接缝）。
 *
 * 把 5 个端口聚成一个门面，UI（K4c）与 iOS 桥接（K7）只需依赖这一个对象，
 * 不必到处找实现。
 *
 * - commonMain：本文件 + 5 个端口接口（零 android.* import）。
 * - androidMain：`actual fun platformServices()` → 真实现（PackageManager / NotificationManager）+ 桩。
 * - iosMain：`actual fun platformServices()` → 骨架桩（K6/K7 接 Screen Time）。
 */
interface PlatformServices {

    /** 时钟（本地时区偏移来源）。 */
    val clock: ClockPort

    /** 被管控应用目录（Android = PackageManager；iOS = 不透明 token）。 */
    val appCatalog: AppCatalogPort

    /** 消费时长 / 会话事件追踪。 */
    val usageTracker: UsageTrackerPort

    /** 小票通知（轻 / 强 + 撕票 / 退货）。 */
    val notifications: NotificationPort

    /** 硬拦截呈现（Android 悬浮窗 / iOS Shield）。 */
    val interception: InterceptionPresenter
}

/**
 * 平台实现提供者（expect / actual）。
 *
 * ★ 这里用**顶层 expect 函数**而不是 `expect object`：
 *   `expect object` / `expect class` 在 Kotlin 里仍是 Beta 特性，
 *   编译器会每次构建都刷一条警告；顶层 expect 函数没有这个问题，
 *   也不需要改构建文件加 `-Xexpect-actual-classes`。
 *
 * - Android：需要先由宿主调 `AndroidPlatformContext.init(context)`。
 * - iOS：直接返回骨架实现（K6/K7 替换内部实现即可）。
 */
expect fun platformServices(): PlatformServices

/**
 * 平台门面（调用方入口）。
 *
 * 用法：`Platform.services().clock`。
 */
object Platform {
    /** 取当前平台的实现集合。 */
    fun services(): PlatformServices = platformServices()
}
