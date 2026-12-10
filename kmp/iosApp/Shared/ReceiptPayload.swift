import Foundation

/// 票面内容（Shield / 通知共用）。
///
/// ★ 文案单一真源在 Kotlin（`domain/ReminderTitles` + 规格 §5 模板）：
/// **主 App 每次运行时都会用 Kotlin 算好的文案覆盖本结构**，
/// Swift 侧的 `fallbackPayload` 只在「主 App 从没跑过 / 票面还没准备好」时兜底，
/// 避免与 Kotlin 漂移。
public struct TicketPayload: Codable, Equatable {

    /// 触发源（与 Kotlin 的 `TriggerType` 同名：OPEN_APP / SESSION_LIMIT / DAILY_LIMIT）。
    public var trigger: String
    /// 应用显示名；nil = 拿不到（兜底「被管控 App」）。
    public var appLabel: String?
    /// 应付单位名（如「个单词」）。
    public var unitName: String
    /// 科目名（如「背单词」）。
    public var subjectName: String
    /// 每小时折算单位数。
    public var unitsPerHour: Int
    /// 今日额度（分钟）。
    public var dailyLimitMinutes: Int
    /// 单笔限额（分钟）。
    public var sessionLimitMinutes: Int
    /// 赊账时长选项（分钟），如 [5, 10, 30]。
    public var graceOptionsMinutes: [Int]
    /// 抬头（规格 §5 的标题位）。
    public var title: String
    /// 正文（承载商品 / 应付 / 赊账）。
    public var subtitle: String
    /// 票面生成时刻（Unix 毫秒）。
    public var preparedAtMs: Int

    public init(
        trigger: String,
        appLabel: String?,
        unitName: String,
        subjectName: String,
        unitsPerHour: Int,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int,
        graceOptionsMinutes: [Int],
        title: String,
        subtitle: String,
        preparedAtMs: Int
    ) {
        self.trigger = trigger
        self.appLabel = appLabel
        self.unitName = unitName
        self.subjectName = subjectName
        self.unitsPerHour = unitsPerHour
        self.dailyLimitMinutes = dailyLimitMinutes
        self.sessionLimitMinutes = sessionLimitMinutes
        self.graceOptionsMinutes = graceOptionsMinutes
        self.title = title
        self.subtitle = subtitle
        self.preparedAtMs = preparedAtMs
    }

    /// 兜底票面（Kotlin 还没跑过时用）。
    ///
    /// ★ 只保证「不编造数据」：商品位写「被管控 App」，不猜 App 名。
    public static func fallbackPayload(
        trigger: String,
        subjectName: String,
        unitName: String,
        unitsPerHour: Int,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int,
        graceOptionsMinutes: [Int],
        atMs: Int
    ) -> TicketPayload {
        let graceText = graceOptionsMinutes.isEmpty
            ? "5"
            : graceOptionsMinutes.map(String.init).joined(separator: " / ")
        return TicketPayload(
            trigger: trigger,
            appLabel: nil,
            unitName: unitName,
            subjectName: subjectName,
            unitsPerHour: unitsPerHour,
            dailyLimitMinutes: dailyLimitMinutes,
            sessionLimitMinutes: sessionLimitMinutes,
            graceOptionsMinutes: graceOptionsMinutes,
            title: fallbackTitle(trigger: trigger, dailyLimitMinutes: dailyLimitMinutes),
            subtitle: "商品：被管控 App\n撕票可赊账 " + graceText + " 分钟；退货则回去" + subjectName + "。",
            preparedAtMs: atMs
        )
    }

    /// 兜底标题（规格 §5 三套口径的简化版）。
    private static func fallbackTitle(trigger: String, dailyLimitMinutes: Int) -> String {
        switch trigger {
        case "SESSION_LIMIT":
            return "单笔已满 · 被管控 App"
        case "DAILY_LIMIT":
            return "今日额度已用尽（" + String(dailyLimitMinutes) + " 分钟）"
        default:
            return "被管控 App 已到额度"
        }
    }
}

/// Kotlin → Swift 的拦截请求（`showShield(ticketJson:)` 的载荷）。
///
/// ★ 格式与 BRIDGE.md 一致：JSON 编码的 `{ "payload": …, "appIndex": … }`。
/// - `appIndex`：被拦截应用在选择列表中的下标（iOS 拿不到包名，只能用下标定位）；
///   nil = 拦截全部被选中的应用。
public struct ShieldRequest: Codable, Equatable {

    public var payload: TicketPayload
    public var appIndex: Int?

    public init(payload: TicketPayload, appIndex: Int? = nil) {
        self.payload = payload
        self.appIndex = appIndex
    }
}

/// 票面文案拼装（Swift 侧只做**兜底**与**格式化**）。
public enum ReceiptCopy {

    /// 拿不到显示名时的兜底称呼（与 Kotlin 的 `ManagedApp.FALLBACK_LABEL` 同口径）。
    public static let fallbackAppLabel = "被管控 App"

    /// 商品行的显示名（空 → 兜底）。
    public static func appLabel(_ label: String?) -> String {
        guard let label, !label.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty else {
            return fallbackAppLabel
        }
        return label
    }

    /// 时长格式化（与 Kotlin 的 `Pricing.formatDuration` 同口径：秒 / 分 / 时）。
    public static func duration(seconds: Int) -> String {
        if seconds < 60 {
            return String(seconds) + " 秒"
        }
        if seconds < 3600 {
            return String(seconds / 60) + " 分钟"
        }
        let h = seconds / 3600
        let m = (seconds % 3600) / 60
        return String(h) + " 小时 " + String(m) + " 分"
    }

    /// 应付单位数（与 Kotlin 的 `Pricing.dueUnits` 同口径：按小时折算，最小 1）。
    public static func dueUnits(seconds: Int, unitsPerHour: Int) -> Int {
        guard seconds > 0, unitsPerHour > 0 else { return 0 }
        let raw = (Double(seconds) / 3600.0) * Double(unitsPerHour)
        let rounded = Int(raw.rounded())
        return max(1, rounded)
    }

    /// 按规格 §5 的模板拼出票面（**Swift 侧的镜像实现**）。
    ///
    /// ★ 文案单一真源是 Kotlin 的 `domain/ReminderTitles` 与规格 §5 表；
    ///   本函数是扩展侧（拿不到 Kotlin 运行时）的镜像，
    ///   **主 App 每次运行都会用 Kotlin 算好的票面覆盖它**（见 ScreenTimeCoordinator）。
    /// - Parameters:
    ///   - trigger: 触发源（OPEN_APP / SESSION_LIMIT / DAILY_LIMIT）。
    ///   - appLabel: 应用显示名（nil → 「被管控 App」）。
    ///   - sessionSeconds: 本次会话时长（秒）。
    ///   - appTodaySeconds: 该应用今日累计（秒）。
    ///   - dailyLimitMinutes / sessionLimitMinutes: 两个额度。
    ///   - unitsPerHour / unitName / subjectName: 换算设置。
    ///   - graceOptionsMinutes: 赊账时长选项。
    public static func composePayload(
        trigger: String,
        appLabel: String?,
        sessionSeconds: Int,
        appTodaySeconds: Int,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int,
        unitsPerHour: Int,
        unitName: String,
        subjectName: String,
        graceOptionsMinutes: [Int],
        atMs: Int
    ) -> TicketPayload {
        let label = ReceiptCopy.appLabel(appLabel)
        let minutes = max(1, sessionSeconds / 60)
        let due = dueUnits(seconds: sessionSeconds, unitsPerHour: unitsPerHour)
        let graceText = graceOptionsMinutes.isEmpty
            ? "5"
            : graceOptionsMinutes.map(String.init).joined(separator: " / ")

        let title: String
        let body: String
        switch trigger {
        case "DAILY_LIMIT":
            title = "今日额度已用尽（" + String(dailyLimitMinutes) + " 分钟）"
            body = "再刷一分钟，账上就多 " + String(due) + " " + unitName + "。"
        case "SESSION_LIMIT":
            title = "单笔已满 " + String(sessionLimitMinutes) + " 分钟 · " + label
            body = "这 " + String(minutes) + " 分钟应付 " + String(due) + " " + unitName + "。"
        default:
            let todayMinutes = max(0, appTodaySeconds / 60)
            title = todayMinutes > 0
                ? "你在 " + label + " 已消费 " + String(todayMinutes) + " 分钟"
                : "你在 " + label + " 刚开始消费"
            body = "应付 " + String(due) + " " + unitName
                + "。撕票需写备注，可赊账 " + graceText + " 分钟；退货则回去" + subjectName + "。"
        }

        // Shield 只有 title / subtitle 两行 → 正文承载「商品 / 应付 / 赊账」。
        let subtitle = "商品：" + label + " · 本次 " + String(minutes) + " 分钟\n"
            + body + "\n赊账可选 " + graceText + " 分钟。"

        return TicketPayload(
            trigger: trigger,
            appLabel: appLabel,
            unitName: unitName,
            subjectName: subjectName,
            unitsPerHour: unitsPerHour,
            dailyLimitMinutes: dailyLimitMinutes,
            sessionLimitMinutes: sessionLimitMinutes,
            graceOptionsMinutes: graceOptionsMinutes,
            title: title,
            subtitle: subtitle,
            preparedAtMs: atMs
        )
    }
}
