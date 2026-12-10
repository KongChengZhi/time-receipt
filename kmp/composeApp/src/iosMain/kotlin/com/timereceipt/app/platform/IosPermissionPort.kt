package com.timereceipt.app.platform

/**
 * iOS 权限端口（K7 · iosMain actual）。
 *
 * ★ iOS 没有「无障碍服务」这回事：commonMain 的
 *   PermissionSnapshot.accessibilityEnabledInSystem / accessibilityReady 在 iOS 上
 *   **用 Screen Time 授权状态代理**：
 *   - accessibilityEnabledInSystem = 授权状态已知（不是 notDetermined）→ 用户开过；
 *   - accessibilityReady = 已批准 **且** Swift 宿主在位（宿主不在 = 事件没人转交）。
 *
 * ★ 通知授权状态读 App Group 缓存（K6 的 NotificationBridge 写 ios.notification_permission）。
 *
 * ★ 跳系统设置页（K8 改走宿主）：
 *   优先调 Swift 宿主的 `ComposeAppHost.openSettings(json)`（BRIDGE.md §3.1）——
 *   Swift 侧才能落到 iOS 16+ 的 `openNotificationSettingsURLString`（通知设置直达）。
 *   iOS 没有「跳到屏幕使用时间设置页」的公开 URL（App-prefs: 是私有 API，不能用），
 *   Screen Time 那一项返回 false = 打不开，界面按契约显示降级文案，不假装跳成功。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosPermissionPort : PermissionPort {

    override fun snapshot(): PermissionSnapshot {
        val authorization = IosAppGroup.string(IosAppGroup.KEY_AUTHORIZATION)
        val approved = authorization == "approved"
        return PermissionSnapshot(
            accessibilityEnabledInSystem = !authorization.isNullOrBlank() &&
                !authorization.equals("notDetermined", ignoreCase = true),
            accessibilityReady = approved && ComposeAppBridge.host != null,
            notificationsGranted = IosAppGroup.string(IosAppGroup.KEY_NOTIFICATION_PERMISSION) == "granted",
            notificationPermanentlyDenied = IosAppGroup.bool(IosAppGroup.KEY_NOTIFICATION_DENIED)
        )
    }

    override fun openSettings(target: PermissionTarget): Boolean {
        // ★ K8 补：优先走 Swift 宿主（ComposeAppHost.openSettings，BRIDGE.md §3.1）。
        //   只有 Swift 侧知道「通知设置」在 iOS 16+ 有直达 URL（openNotificationSettingsURLString），
        //   也知道「屏幕使用时间」/「忽略电池优化」没有公开跳转 URL（那里如实返回 false）。
        val host = ComposeAppBridge.host
        if (host != null) {
            return host.openSettings(IosPayloads.openSettings(target))
        }
        // 宿主还没装上（Swift 侧未 installHost）→ 降级：
        //   屏幕使用时间没有公开的跳转 URL → 打不开就如实返回 false；
        //   其余目标（通知设置 / 应用详情）落到「本应用的设置页」（见 IosAppSettings）。
        if (target == PermissionTarget.ACCESSIBILITY_SETTINGS) return false
        if (target == PermissionTarget.BATTERY_OPTIMIZATION_SETTINGS) return false
        return IosAppSettings.openAppSettings()
    }

    override fun recordNotificationPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        IosAppGroup.putBool(IosAppGroup.KEY_NOTIFICATION_DENIED, !granted && !canAskAgain)
    }
}
