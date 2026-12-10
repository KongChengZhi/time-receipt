import Foundation

/// Swift ↔ Kotlin 桥接的载荷（**全部走 JSON 字符串**）。
///
/// ★ 为什么全部用 JSON 字符串，而不是多个具名参数：
///   Kotlin/Native 导出到 ObjC 后，方法选择器由参数名拼成
///   （`foo:bar:` → Swift `foo(_:bar:)`，**第一个参数没有标签**），
///   参数一多就容易与 Swift 侧的调用写法对不上。
///   统一成「一个 String 参数」后，ObjC 选择器恒为 `name:`，
///   Swift 侧恒为 `name(_ json: String)` —— **两侧都不会漂**。
///   代价是两端都要 JSON 编解码（Kotlin 侧用现成的 `data/JsonCodec` 或 kotlinx.serialization）。
public enum BridgePayloads {

    // MARK: - Swift → Kotlin

    /// 到线事件。
    public struct UsageThreshold: Codable {
        public var appId: String?
        public var anchorMs: Int
        public var elapsedMs: Int
        /// 到线源（"DAILY_LIMIT" / "SESSION_LIMIT"）；nil = 未知。
        ///
        /// ★ K8 补：这是**到线源的权威信息**。iOS 上「今日额度」与「单笔限额」
        ///   被近似成「当日累计达到该值」，两个阈值可能**同时**到达；
        ///   缺了它，Kotlin 侧只能靠 Policy 的判定顺序猜 → 会把 DAILY_LIMIT 误判成 SESSION_LIMIT。
        public var trigger: String?
        /// 应用显示名（可能为 nil → 兜底「被管控 App」）。
        public var appLabel: String?
        public init(
            appId: String?,
            anchorMs: Int,
            elapsedMs: Int,
            trigger: String? = nil,
            appLabel: String? = nil
        ) {
            self.appId = appId
            self.anchorMs = anchorMs
            self.elapsedMs = elapsedMs
            self.trigger = trigger
            self.appLabel = appLabel
        }
    }

    /// 选择变更。
    public struct SelectionChanged: Codable {
        public var appIds: [String]
        public init(appIds: [String]) {
            self.appIds = appIds
        }
    }

    /// 撕票决策（备注已写好）。
    public struct CreditDecision: Codable {
        public var note: String
        public var graceMinutes: Int
        public init(note: String, graceMinutes: Int) {
            self.note = note
            self.graceMinutes = graceMinutes
        }
    }

    /// 退货决策。
    public struct RefundDecision: Codable {
        public var appId: String?
        public init(appId: String?) {
            self.appId = appId
        }
    }

    /// 导航请求（去撕票页）。
    public struct CreditPageRequest: Codable {
        public var appId: String?
        public var trigger: String?
        public var graceMinutes: Int
        public init(appId: String?, trigger: String?, graceMinutes: Int) {
            self.appId = appId
            self.trigger = trigger
            self.graceMinutes = graceMinutes
        }
    }

    // MARK: - Kotlin → Swift

    /// 通知请求。
    public struct NotificationRequest: Codable {
        public var title: String
        public var body: String
        public var subText: String?
        public var graceMinutes: Int
        public var creditLabel: String
        public var refundLabel: String
        public init(
            title: String,
            body: String,
            subText: String?,
            graceMinutes: Int,
            creditLabel: String,
            refundLabel: String
        ) {
            self.title = title
            self.body = body
            self.subText = subText
            self.graceMinutes = graceMinutes
            self.creditLabel = creditLabel
            self.refundLabel = refundLabel
        }
    }

    /// 撤通知请求（Kotlin → Swift 的 `cancelNotification`）。
    public struct NotificationCancelRequest: Codable {
        /// 通知 id（= Kotlin 的 `NotificationPort.DEFAULT_NOTIFICATION_ID` = 2001）。
        public var notificationId: Int
        public init(notificationId: Int) {
            self.notificationId = notificationId
        }
    }

    /// 打开系统设置页请求（Kotlin → Swift 的 `openSettings`）。
    public struct OpenSettingsRequest: Codable {
        /// 目标（"ACCESSIBILITY_SETTINGS" / "NOTIFICATION_SETTINGS" / "APP_DETAILS"）。
        public var target: String
        public init(target: String) {
            self.target = target
        }
    }

    // MARK: - 形态 2 · 软拦截

    /// 软拦截请求（Kotlin → Swift 的 `showSoftShield`）。
    ///
    /// ★ 载荷形状与 App Group 里的 `ios.soft.content` **完全一样**
    ///   （Swift 侧用同一个 `SoftShieldRequest` 结构体解），
    ///   所以 Kotlin 侧「先写内容 → 再请求 Shield」两步用的是同一份 JSON。
    public static func softShield(
        title: String,
        body: String,
        tone: String,
        goalText: String?,
        appIndex: Int?,
        preparedAtMs: Int?
    ) -> String {
        encode(
            SoftShieldRequest(
                title: title,
                body: body,
                tone: tone,
                goalText: goalText,
                appIndex: appIndex,
                preparedAtMs: preparedAtMs
            )
        )
    }

    /// 软拦截事件（Swift → Kotlin 的 `onSoftEvent`）。
    ///
    /// ★ `kind` 取值："dismissed"（点「继续」）/ "recordPlan"（点「先记一下」）。
    public static func softEvent(_ event: SoftEvent) -> String {
        encode(event)
    }

    // MARK: - 编码

    /// 编码为 JSON 字符串；失败返回空串（**不编造数据**）。
    public static func encode<T: Encodable>(_ value: T) -> String {
        guard let data = try? JSONEncoder().encode(value),
              let text = String(data: data, encoding: .utf8)
        else { return "" }
        return text
    }

    public static func usageThreshold(
        appId: String?,
        anchorMs: Int,
        elapsedMs: Int,
        trigger: String? = nil,
        appLabel: String? = nil
    ) -> String {
        encode(
            UsageThreshold(
                appId: appId,
                anchorMs: anchorMs,
                elapsedMs: elapsedMs,
                trigger: trigger,
                appLabel: appLabel
            )
        )
    }

    public static func selectionChanged(appIds: [String]) -> String {
        encode(SelectionChanged(appIds: appIds))
    }

    public static func creditDecision(note: String, graceMinutes: Int) -> String {
        encode(CreditDecision(note: note, graceMinutes: graceMinutes))
    }

    public static func refundDecision(appId: String?) -> String {
        encode(RefundDecision(appId: appId))
    }

    public static func creditPage(appId: String?, trigger: String?, graceMinutes: Int) -> String {
        encode(CreditPageRequest(appId: appId, trigger: trigger, graceMinutes: graceMinutes))
    }

    /// 撤通知请求（Kotlin → Swift）。
    public static func notificationCancel(notificationId: Int) -> String {
        encode(NotificationCancelRequest(notificationId: notificationId))
    }

    /// 打开系统设置页请求（Kotlin → Swift）。
    public static func openSettings(target: String) -> String {
        encode(OpenSettingsRequest(target: target))
    }

    public static func notification(
        title: String,
        body: String,
        subText: String?,
        graceMinutes: Int,
        creditLabel: String,
        refundLabel: String
    ) -> String {
        encode(
            NotificationRequest(
                title: title,
                body: body,
                subText: subText,
                graceMinutes: graceMinutes,
                creditLabel: creditLabel,
                refundLabel: refundLabel
            )
        )
    }
}
