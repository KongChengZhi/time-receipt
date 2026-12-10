import Foundation

/// 跨进程读取 Kotlin 侧设置（K3 的 `data/Settings.kt`）。
///
/// ★ 键位与 K3 **完全一致**（`kmp/composeApp/src/commonMain/.../data/Settings.kt`）：
/// `enabled` / `daily_limit_minutes` / `session_limit_minutes` / `subject_name` /
/// `unit_name` / `units_per_hour` / `reminder_delivery`。
/// 扩展（ActivityMonitorExtension）没有 Kotlin 运行时，只能这样读。
public enum SharedSettings {

    public static let enabledKey = "enabled"
    public static let dailyLimitMinutesKey = "daily_limit_minutes"
    public static let sessionLimitMinutesKey = "session_limit_minutes"
    public static let subjectNameKey = "subject_name"
    public static let unitNameKey = "unit_name"
    public static let unitsPerHourKey = "units_per_hour"
    public static let reminderDeliveryKey = "reminder_delivery"

    /// 赊账时长选项（与 Kotlin 的 `Policy.GRACE_OPTIONS_MINUTES` 同口径：5 / 10 / 30）。
    public static let graceOptionsMinutes = [5, 10, 30]

    /// 总开关。
    public static var enabled: Bool {
        SharedState.shared.int(forKey: enabledKey, default: 0) != 0
    }

    /// 今日额度（分钟）。
    public static var dailyLimitMinutes: Int {
        let value = SharedState.shared.int(forKey: dailyLimitMinutesKey, default: 0)
        return value > 0 ? value : 90
    }

    /// 单笔限额（分钟）。
    public static var sessionLimitMinutes: Int {
        let value = SharedState.shared.int(forKey: sessionLimitMinutesKey, default: 0)
        return value > 0 ? value : 20
    }

    /// 科目名（默认「背单词」）。
    public static var subjectName: String {
        SharedState.shared.string(forKey: subjectNameKey) ?? "背单词"
    }

    /// 单位名（默认「个单词」）。
    public static var unitName: String {
        SharedState.shared.string(forKey: unitNameKey) ?? "个单词"
    }

    /// 每小时折算单位数（默认 40）。
    public static var unitsPerHour: Int {
        let value = SharedState.shared.int(forKey: unitsPerHourKey, default: 0)
        return value > 0 ? value : 40
    }
}
