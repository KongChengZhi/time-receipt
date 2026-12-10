import Foundation
import UIKit

/// 跳系统设置页（K8 新增 · **只编进主 App target**）。
///
/// ★ 为什么单独一个文件、且放在 `TimeReceipt/` 而不是 `Shared/`：
///   `UIApplication.shared` 在 app extension 里是 **unavailable**（编译器直接报错），
///   而 `Shared/` 是被 4 个 target 一起编译的 —— 放进去扩展就编不过。
///
/// ★ 能力边界（BRIDGE.md §6）：
///   - **屏幕使用时间（Screen Time）没有公开的跳转 URL**
///     （`App-prefs:` 是私有 API，审核会拒）→ 这一项只能如实返回 false；
///   - 通知授权在**本应用的设置页**里，iOS 16 起可以用
///     `UIApplication.openNotificationSettingsURLString` 直达通知那一栏；
///   - 其他目标落到本应用设置页 `UIApplication.openSettingsURLString`。
///
/// ⚠️ 未验证：以下全部在 Windows 上完成，**未在真机 / 模拟器上跑过**。
enum AppSettingsOpener {

    /// 目标名（与 Kotlin 侧 `PermissionTarget` 的枚举名逐字一致）。
    enum Target: String {
        /// 屏幕使用时间（iOS 上打不开 → 返回 false）。
        case accessibilitySettings = "ACCESSIBILITY_SETTINGS"
        /// 本应用的通知设置页（iOS 16+）。
        case notificationSettings = "NOTIFICATION_SETTINGS"
        /// 本应用详情页。
        case appDetails = "APP_DETAILS"
        /// 厂商自启动管理页（Android 专有；iOS 上退到本应用详情页）。
        case autostartOrDetails = "AUTOSTART_OR_DETAILS"
        /// 「忽略电池优化」白名单（Android 专有；iOS 上没有这个概念 → 打不开）。
        case batteryOptimizationSettings = "BATTERY_OPTIMIZATION_SETTINGS"
    }

    /// 按目标名打开系统设置页。
    ///
    /// - Parameter target: 目标名（"ACCESSIBILITY_SETTINGS" / "NOTIFICATION_SETTINGS" / "APP_DETAILS"）。
    /// - Returns: true = **已发起跳转**（不代表用户已到那一页）；false = 打不开。
    @discardableResult
    static func open(target: String) -> Bool {
        switch Target(rawValue: target) {
        case .accessibilitySettings:
            // Screen Time 无公开跳转 URL → 如实返回 false（界面按契约显示降级文案）。
            return false
        case .notificationSettings:
            if #available(iOS 16.0, *) {
                return open(UIApplication.openNotificationSettingsURLString)
            }
            return open(UIApplication.openSettingsURLString)
        case .appDetails:
            return open(UIApplication.openSettingsURLString)
        case .autostartOrDetails:
            // iOS 没有「自启动管理」→ 按 commonMain 的约定退到本应用详情页。
            return open(UIApplication.openSettingsURLString)
        case .batteryOptimizationSettings:
            // iOS 没有「忽略电池优化」这个概念 → 如实返回 false。
            return false
        case .none:
            // 认不出来的目标 → 落到本应用设置页（总比什么都不做好）。
            return open(UIApplication.openSettingsURLString)
        }
    }

    /// 用一个 URL 字符串发起跳转。
    ///
    /// ★ 线程：宿主可能被后台线程调用（BRIDGE.md §2.4「碰 UI 的必须切主线程」）→
    ///   非主线程时切主线程发起，返回 true 表示「已排队发起跳转」。
    private static func open(_ urlString: String) -> Bool {
        guard let url = URL(string: urlString) else { return false }
        guard Thread.isMainThread else {
            DispatchQueue.main.async {
                guard UIApplication.shared.canOpenURL(url) else { return }
                UIApplication.shared.open(url, options: [:], completionHandler: nil)
            }
            return true
        }
        guard UIApplication.shared.canOpenURL(url) else { return false }
        UIApplication.shared.open(url, options: [:], completionHandler: nil)
        return true
    }
}
