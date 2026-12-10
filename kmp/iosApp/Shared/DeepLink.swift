import Foundation

/// 深链（主 App ↔ 扩展）。
///
/// 格式：`timereceiptsoft://<route>?<k>=<v>&…`
/// - `timereceiptsoft://credit?app=<id>&trigger=<trigger>&grace=<minutes>` → 去撕票页写备注
///   （对应 Kotlin 的 `InterceptionEvents.onTearToNotePage` 语义）；
/// - `timereceiptsoft://refund?app=<id>` → 退货（对应 `onRefunded`）；
/// - `timereceiptsoft://plan` → **形态 2**：用户点了 Shield 上的「先记一下」→
///   回到主 App 去写计划（Shield 没有输入框，只能回主 App）。
///
/// ★ scheme 改名（形态 2 是新 App，与形态 1 的 `timereceipt` 区分，避免两个 App 抢同一个 scheme）。
public enum DeepLink {

    /// URL scheme（需与 TimeReceipt/Info.plist 的 CFBundleURLTypes 一致）。
    public static let scheme = "timereceiptsoft"

    /// 路由：撕票页。
    public static let routeCredit = "credit"
    /// 路由：退货。
    public static let routeRefund = "refund"
    /// 路由：**形态 2** · 写计划页。
    public static let routePlan = "plan"

    /// 构造撕票深链。
    public static func creditURL(
        appId: String?,
        trigger: String?,
        graceMinutes: Int
    ) -> URL? {
        var items = [URLQueryItem(name: "grace", value: String(graceMinutes))]
        if let appId { items.append(URLQueryItem(name: "app", value: appId)) }
        if let trigger { items.append(URLQueryItem(name: "trigger", value: trigger)) }
        return makeURL(route: routeCredit, items: items)
    }

    /// 构造退货深链。
    public static func refundURL(appId: String?) -> URL? {
        var items: [URLQueryItem] = []
        if let appId { items.append(URLQueryItem(name: "app", value: appId)) }
        return makeURL(route: routeRefund, items: items)
    }

    /// 构造「写计划」深链（**形态 2**）。
    public static func planURL(appId: String?) -> URL? {
        var items: [URLQueryItem] = []
        if let appId { items.append(URLQueryItem(name: "app", value: appId)) }
        return makeURL(route: routePlan, items: items)
    }

    private static func makeURL(route: String, items: [URLQueryItem]) -> URL? {
        var components = URLComponents()
        components.scheme = scheme
        components.host = route
        components.queryItems = items.isEmpty ? nil : items
        return components.url
    }

    /// 解析深链。
    public struct Payload: Equatable {
        public var route: String
        public var appId: String?
        public var trigger: String?
        public var graceMinutes: Int?

        public init(route: String, appId: String?, trigger: String?, graceMinutes: Int?) {
            self.route = route
            self.appId = appId
            self.trigger = trigger
            self.graceMinutes = graceMinutes
        }
    }

    /// 解析 URL；不是本 App 的深链时返回 nil。
    public static func parse(_ url: URL) -> Payload? {
        guard let components = URLComponents(url: url, resolvingAgainstBaseURL: false) else { return nil }
        guard components.scheme?.lowercased() == scheme else { return nil }
        guard let route = components.host?.lowercased() else { return nil }
        let items = components.queryItems ?? []
        func value(_ name: String) -> String? {
            items.first(where: { $0.name == name })?.value
        }
        let grace = value("grace").flatMap { Int($0) }
        return Payload(
            route: route,
            appId: value("app"),
            trigger: value("trigger"),
            graceMinutes: grace
        )
    }
}
