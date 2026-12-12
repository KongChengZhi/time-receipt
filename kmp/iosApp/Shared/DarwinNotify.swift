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
    ///
    /// ★ 真机 SDK 踩过的两个坑（模拟器 SDK 没暴露出来）：
    ///   ① `CFNotificationCenterAddObserver` 的 name 参数在 Swift 里是 **`CFString`**
    ///      （不是 `CFNotificationName`）→ 只能传 `name as CFString`；
    ///      只有 `CFNotificationCenterPostNotification` 收 `CFNotificationName`。
    ///      （Swift 的 CoreFoundation overlay：post 走 Swift 化的 `CFNotificationName`，
    ///        addObserver 走 C 原型 `CFNotificationName` = `CFStringRef` → Swift 侧即 `CFString`。）
    ///   ② 回调是 **C 函数指针**（`@convention(c)`）→ **只能由无捕获闭包构造**；
    ///      直接在闭包里捕获 `handler` 会编译失败
    ///      （"a C function pointer may only be created from a closure with no captures"）
    ///      → 改成「保活盒 + 无捕获 trampoline」转发。
    public static func observe(_ name: String, handler: @escaping () -> Void) {
        let center = CFNotificationCenterGetDarwinNotifyCenter()
        let box = ObserverBox(handler)
        ObserverRegistry.shared.retain(box)
        // ★ observer 必须给非空指针：回调里靠它找回 box（nil observer 拿不到 handler）。
        let observer = Unmanaged.passUnretained(box).toOpaque()
        // ★ trampoline 必须是**无捕获**闭包 → 写成局部常量（不用 static 存储，避免并发检查噪音）。
        let callback: CFNotificationCallback = { _, observer, _, _, _ in
            guard let observer = observer else { return }
            let box = Unmanaged<ObserverBox>.fromOpaque(observer).takeUnretainedValue()
            box.handler()
        }
        CFNotificationCenterAddObserver(
            center,
            observer,
            callback,
            name as CFString,
            nil,
            .deliverImmediately
        )
    }

    // MARK: - 内部：C 回调转发

    /// 观察者盒子：持有 handler，并被 `ObserverRegistry` 保活
    /// （box 被释放后，回调里 `takeUnretainedValue()` 就是野指针）。
    private final class ObserverBox {
        let handler: () -> Void
        init(_ handler: @escaping () -> Void) {
            self.handler = handler
        }
    }

    /// 保活登记（进程内单例；扩展与主 App 各有一份，互不影响）。
    private final class ObserverRegistry {
        static let shared = ObserverRegistry()
        private let lock = NSLock()
        private var boxes: [ObserverBox] = []
        func retain(_ box: ObserverBox) {
            lock.lock(); defer { lock.unlock() }
            boxes.append(box)
        }
    }
}
