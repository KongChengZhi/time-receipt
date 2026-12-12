import Foundation
import FamilyControls
// ★ `ApplicationToken`（= `Token<Application>`）声明在 **ManagedSettings** 框架，
//   **不是** FamilyControls —— 只 import FamilyControls 时真机 SDK 报
//   「cannot find type 'ApplicationToken' in scope」。
//   官方文档：https://developer.apple.com/documentation/managedsettings/applicationtoken
//   （typealias ApplicationToken = Token<Application>，iOS 15.0+，模块 = Managed Settings）。
import ManagedSettings

/// 监控计划：主 App 排监控时落盘，扩展按它把「阈值事件」映射回「具体哪个应用」。
///
/// ★ 存在的原因：`DeviceActivityEvent.Name` 里带的是**下标**，
///   而 `FamilyActivitySelection.applicationTokens` 是 `Set`，
///   跨进程迭代顺序不稳定（Swift 哈希种子每进程随机）→ 下标必须在排监控时就固定下来。
///
/// ★ 为什么存**数组**而不是整套 selection：
///   selection 内部是 Set，重新解码后顺序又变了 → 存的必须是**排监控那一刻的顺序**。
///   `ApplicationToken` 可编解码（`FamilyActivitySelection` 整体就是 Codable，
///   说明 token 本身 Codable），因此直接存有序数组即可。
public struct MonitorPlan: Codable, Equatable {

    /// 排监控时使用的应用 token 列表（**有序**，下标即事件名里的下标）。
    public var tokens: [ApplicationToken]
    /// 事件名 → token 下标（如 `"app.3.daily" → 3`）。
    public var events: [String: Int]

    public init(tokens: [ApplicationToken], events: [String: Int]) {
        self.tokens = tokens
        self.events = events
    }

    /// 取出下标对应的 token。
    public func token(at index: Int) -> ApplicationToken? {
        guard index >= 0, index < tokens.count else { return nil }
        return tokens[index]
    }

    /// 事件名 → 下标。
    public func index(forEventName eventName: String) -> Int? {
        events[eventName]
    }

    /// token → 下标（形态 2 用：扩展侧只知道 token，要换算成下标才能读写按 App 的计数）。
    ///
    /// ★ `ApplicationToken` 可哈希相等（它就是 token 的包装），所以可以直接比较。
    public func index(ofToken token: ApplicationToken) -> Int? {
        tokens.firstIndex(of: token)
    }

    /// 读计划（App Group）。
    public static func load() -> MonitorPlan? {
        SharedState.shared.readCodable(MonitorPlan.self, forKey: TimeReceiptGroup.monitorPlanKey)
    }

    /// 写计划（App Group）。
    public static func save(_ plan: MonitorPlan) {
        SharedState.shared.writeCodable(plan, forKey: TimeReceiptGroup.monitorPlanKey)
    }
}
