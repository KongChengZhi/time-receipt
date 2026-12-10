import Foundation
import DeviceActivity

/// 形态 2 · 「整点槽位」（DeviceActivity 监控计划）。
///
/// ★ 为什么需要槽位：iOS 上**没有前台 App 检测**（BRIDGE.md §6），
///   也没有公开的「应用进入前台」事件 → 没法在「用户进入 App 的那一刻」回调。
///   能拿到的是 DeviceActivity 的**区间回调**（`intervalDidStart`），
///   所以用「每小时一个槽位」作为**重新上盾**的节拍：
///   整点上盾 → 用户进入被管控 App 时被系统卡片拦一下 → 划走后撤盾 → 下个整点再上。
/// ★ 代价：拦截**频率上限 = 每小时一次 / 每个 App**（不是「每次进入都拦」）。
///   这是 iOS 平台的硬限制，已写进 BRIDGE.md §6 与 RUNBOOK.md。
public enum SoftSlots {

    /// 槽位名前缀（与 Kotlin 侧的软拦截命名空间同源）。
    public static let prefix = "com.timereceipt.soft.ios.slot."

    /// 某个小时的槽位名。
    public static func name(hour: Int) -> DeviceActivityName {
        DeviceActivityName(prefix + String(format: "%02d", hour % 24))
    }

    /// 全部 24 个槽位名（排监控与停监控都用它）。
    public static var allNames: Set<DeviceActivityName> {
        Set((0..<24).map { name(hour: $0) })
    }

    /// 这个监控名是不是形态 2 的槽位。
    public static func isSoftSlot(_ activity: DeviceActivityName) -> Bool {
        activity.rawValue.hasPrefix(prefix)
    }
}
