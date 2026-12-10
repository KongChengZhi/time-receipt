package com.timereceipt.app.platform

/**
 * 权限状态与系统授权页跳转（平台接缝 · K4c）。
 *
 * commonMain 只描述「界面需要知道什么」，不碰任何 android.* / UIKit API：
 * - Android actual：读 Settings.Secure / checkSelfPermission，构造 Intent 跳系统页；
 * - iOS actual：读 Screen Time 授权状态，暂不支持跳转（stub，留 K6）。
 *
 * ★ 运行时的通知授权弹框**不在这里**：弹框需要 Activity / UIViewController，
 *   由宿主（MainActivity）用 ActivityResultLauncher 实现，再回调给 ViewModel。
 *   本端口只负责「读状态」与「跳系统设置页」。
 */
interface PermissionPort {

    /** 读一次权限快照（界面每 5 秒刷新一次，跟着一起读）。 */
    fun snapshot(): PermissionSnapshot

    /**
     * 跳系统授权 / 设置页。
     *
     * @return true = 已成功拉起；false = 目标页不存在（调用方决定降级文案）。
     */
    fun openSettings(target: PermissionTarget): Boolean

    /**
     * 记录通知授权结果（宿主拿到弹框回调后调用）。
     *
     * @param granted 是否授予。
     * @param canAskAgain 系统是否还愿意再弹一次授权框；false = 永久拒绝（只能去设置页）。
     */
    fun recordNotificationPermissionResult(granted: Boolean, canAskAgain: Boolean)
}

/**
 * 权限快照（纯数据）。
 *
 * @param accessibilityEnabledInSystem 系统设置里**已经勾选过**（用户开过没有）。
 * @param accessibilityReady 服务当前**确实连着**（就绪 = 勾选过且连着）。
 * @param notificationsGranted 通知权限已授予。
 * @param notificationPermanentlyDenied 通知权限被永久拒绝（系统不再弹框）。
 */
data class PermissionSnapshot(
    val accessibilityEnabledInSystem: Boolean = false,
    val accessibilityReady: Boolean = false,
    val notificationsGranted: Boolean = false,
    val notificationPermanentlyDenied: Boolean = false
)

/**
 * 可跳转的系统设置目标。
 *
 * 平台无关：Android actual 映射到具体的 Intent，iOS actual 暂不支持（返回 false）。
 */
enum class PermissionTarget {
    /** 无障碍（Android）/ 屏幕使用时间（iOS）的设置页。 */
    ACCESSIBILITY_SETTINGS,

    /** 本应用的通知设置页（永久拒绝后只能来这里开）。 */
    NOTIFICATION_SETTINGS,

    /** 本应用详情页（省电策略等厂商项在这里改）。 */
    APP_DETAILS,

    /** 厂商自启动管理页；打不开时退到本应用详情页。 */
    AUTOSTART_OR_DETAILS,

    /** 系统的「忽略电池优化」白名单列表页。 */
    BATTERY_OPTIMIZATION_SETTINGS
}
