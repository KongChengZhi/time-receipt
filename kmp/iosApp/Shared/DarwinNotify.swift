import Foundation

/// 跨进程通知（Darwin Notification Center）。
///
/// 用途：扩展（ActivityMonitorExtension / ShieldAction）写完 App Group 后，
/// 用一条轻量通知把主 App「叫醒」，避免主 App 只能等下次冷启动才看到数据。
///
/// ★ 只传「有变化了」这一个比特，**载荷一律走 App Group**
/// （Darwin 通知的 userInfo 不可靠）。
public enum DarwinNotify {

    /// 阈值回调（扩展 → 主 App）。
    public static let usageThreshold = "com.timereceipt.soft.ios.usageThreshold"
    /// Shield 决策（扩展 → 主 App）。
    public static let shieldDecision = "com.timereceipt.soft.ios.shieldDecision"
    /// 选择变更（主 App 自用；预留）。
    public static let selectionChanged = "com.timereceipt.soft.ios.selectionChanged"
    /// **形态 2** · 软拦截事件（ShieldAction 扩展 → 主 App）。
    public static let softEvent = "com.timereceipt.soft.ios.softEvent"

    /// 发一条通知（跨进程可见）。
    public static func post(_ name: String) {
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        CFNotificationCenterPostNotification(
            center,
            CFNotificationName(rawValue: name as CFString),
            nil,
            nil,
            true
        )
    }

    /// 监听一条通知（回调在任意线程，主 App 侧需自行切主线程）。
    public static func observe(_ name: String, handler: @escaping () -> Void) {
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        CFNotificationCenterAddObserver(
            center,
            nil,
            { _, _, _, _, _ in
                handler()
            },
            CFNotificationName(rawValue: name as CFString),
            nil,
            .deliverImmediately
        )
    }
}
