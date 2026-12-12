import Foundation
import FamilyControls
import ManagedSettings

/// 形态 2 · 软拦截内容（Kotlin 写 → ShieldConfiguration 扩展读）。
///
/// ★ **内容真源在 Kotlin**（`domain/InterceptionContentPolicy.decide()`）：
///   Android 与 iOS 共用同一套决策，Swift 侧只做渲染，**不许自己拼文案**。
/// ★ 这份内容写进 App Group（`ios.soft.content`），
///   `ShieldConfiguration` 扩展在系统回调 `configuration(shielding:)` 时读它
///   —— Shield 是**系统托管**的，系统要显示时才回调扩展（BRIDGE.md §5.4）。
public struct SoftShieldRequest: Codable, Equatable {

    /// 抬头（Shield 的 title 行）。
    public var title: String
    /// 正文（Shield 的 subtitle 行）。
    public var body: String
    /// 语气档位（"GENTLE" / "FIRM"，规格 §4.2 的 Tone 名）。
    public var tone: String
    /// 用户自己写的目标（非空才有这一行；iOS 的 Shield 只有两行，放进 subtitle）。
    public var goalText: String?
    /// 被管控应用在选择列表里的下标（iOS 的 token 不透明，只能用下标定位）。
    public var appIndex: Int?
    /// 内容生成时刻（Unix 毫秒）。
    public var preparedAtMs: Int?

    public init(
        title: String,
        body: String,
        tone: String,
        goalText: String?,
        appIndex: Int?,
        preparedAtMs: Int?
    ) {
        self.title = title
        self.body = body
        self.tone = tone
        self.goalText = goalText
        self.appIndex = appIndex
        self.preparedAtMs = preparedAtMs
    }
}

/// 形态 2 · 判定快照（Kotlin 写 → ActivityMonitorExtension 读）。
///
/// ★ 为什么需要它：扩展里**没有 Kotlin 运行时**，
///   跑不了 `InterceptionContentPolicy.shouldShow()` → 由 Kotlin 预先算好写在这里，
///   扩展只读不做判断（**判定与文案的真源仍然在 Kotlin 侧**）。
public struct SoftDecision: Codable, Equatable {

    /// 总开关（关了就不上盾）。
    public var enabled: Bool
    /// 当前是否有进行中的计划（规格 §4.2 的 hasActivePlan）。
    public var hasActivePlan: Bool
    /// 连续划走多少次就不再打扰（规格 §4.2 的 DISMISSAL_LIMIT = 3）。
    public var limit: Int
    /// 冷却期时长（毫秒；Kotlin 的 `SoftDecisionRules.COOLDOWN_MS` = 600_000 = 10 分钟）。
    ///
    /// ★ **2026-12-12 新增**：判定快照里带的是**时长**，Swift 只做「时间戳 vs 截止时刻」的比较，
    ///   **不在 Swift 里重写规则语义**（规则真源仍在 Kotlin 的 `SoftDecisionRules`）。
    ///
    /// ★★ **决策 2（2026-12-12 root 拍板）**：**冷却期在 iOS 上不参与屏蔽判定** →
    ///   本字段在 iOS 侧**只是纯数据**（供分析），**任何判定都不得读它**
    ///   （见 `SoftArming.isBlockedNow(index:)`）。字段保留只为解旧快照 + 与 Kotlin 侧对齐。
    public var cooldownMs: Int
    /// 划走静默期时长（毫秒；Kotlin 的 `SoftDecisionRules.DISMISSAL_SILENCE_MS` = 1_800_000 = 30 分钟）。
    ///
    /// ★ **2026-12-12 新增**：达上限后安静 30 分钟，**到期自动恢复**（惩罚为零，不是永久静默）。
    public var dismissalSilenceMs: Int
    /// 「进入次数」阈值（Kotlin 的 `SoftDecisionRules.ENTRY_INDEX_THRESHOLD` = 2）。
    ///
    /// ★ **已废弃**：进入次数**不再参与**「弹不弹」的判定（Android 侧已废除；
    ///   旧规则「第二次进入且无计划就不弹」让形态 2 退化成一次性提示，与研究假设矛盾）。
    ///   字段保留**只为能解旧快照**，任何判定都不得读它。
    public var entryIndexThreshold: Int
    /// **Kotlin 的判定结果**：下标 → 「现在不该再弹了」（true = 该撤盾）。
    ///
    /// ★ 这是「该由 Kotlin 判定、Swift 只执行」的那条通道：
    ///   键是应用在选择列表里的下标（`ios.app.<下标>` 的数字部分）；
    ///   值为 true = 该 App 已经不该再打扰 → Swift 把它的盾撤掉。
    public var blocked: [String: Bool]
    /// 快照生成时刻（Unix 毫秒）。
    public var preparedAtMs: Int

    public init(
        enabled: Bool,
        hasActivePlan: Bool,
        limit: Int,
        cooldownMs: Int = SoftDecision.defaultCooldownMs,
        dismissalSilenceMs: Int = SoftDecision.defaultDismissalSilenceMs,
        entryIndexThreshold: Int,
        blocked: [String: Bool],
        preparedAtMs: Int
    ) {
        self.enabled = enabled
        self.hasActivePlan = hasActivePlan
        self.limit = limit
        self.cooldownMs = cooldownMs
        self.dismissalSilenceMs = dismissalSilenceMs
        self.entryIndexThreshold = entryIndexThreshold
        self.blocked = blocked
        self.preparedAtMs = preparedAtMs
    }

    private enum CodingKeys: String, CodingKey {
        case enabled, hasActivePlan, limit, cooldownMs, dismissalSilenceMs, entryIndexThreshold, blocked, preparedAtMs
    }

    /// 默认冷却期（毫秒）= 10 分钟（与 Kotlin 的 `SoftDecisionRules.COOLDOWN_MS` 一致）。
    public static let defaultCooldownMs = 600_000

    /// 默认划走静默期（毫秒）= 30 分钟（与 Kotlin 的 `SoftDecisionRules.DISMISSAL_SILENCE_MS` 一致）。
    public static let defaultDismissalSilenceMs = 1_800_000

    /// 容忍缺字段（旧版本 App Group 里的快照也要能读）。
    ///
    /// ★ `cooldownMs` / `dismissalSilenceMs` 用 `decodeIfPresent ?? 默认值`：
    ///   旧快照里没有这两个字段 → 用与 Kotlin 侧常量相同的默认值，
    ///   不能因为字段缺失就退化成「永不冷却 / 永不静默」。
    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        enabled = try c.decodeIfPresent(Bool.self, forKey: .enabled) ?? false
        hasActivePlan = try c.decodeIfPresent(Bool.self, forKey: .hasActivePlan) ?? false
        limit = try c.decodeIfPresent(Int.self, forKey: .limit) ?? 0
        cooldownMs = try c.decodeIfPresent(Int.self, forKey: .cooldownMs) ?? SoftDecision.defaultCooldownMs
        dismissalSilenceMs = try c.decodeIfPresent(Int.self, forKey: .dismissalSilenceMs) ?? SoftDecision.defaultDismissalSilenceMs
        entryIndexThreshold = try c.decodeIfPresent(Int.self, forKey: .entryIndexThreshold) ?? 2
        blocked = try c.decodeIfPresent([String: Bool].self, forKey: .blocked) ?? [:]
        preparedAtMs = try c.decodeIfPresent(Int.self, forKey: .preparedAtMs) ?? 0
    }
}

/// 形态 2 · 一次软拦截事件（扩展写 → 主 App drain → Kotlin）。
public struct SoftEvent: Codable, Equatable {

    /// 事件种类。
    public enum Kind: String, Codable {
        /// 用户点「继续」= 划走（本次拦截结束）。
        case dismissed
        /// 用户点「先记一下」= 想认真对待这次进入。
        case recordPlan
    }

    public var kind: Kind
    /// 被管控应用标识（"ios.app.<下标>"）。
    public var appId: String?
    /// 应用显示名（可能为 nil → 兜底「被管控 App」）。
    public var appLabel: String?
    /// 事件时刻（Unix 毫秒）。
    public var atMs: Int
    /// 当时的语气档位（"GENTLE" / "FIRM"）。
    public var tone: String?

    public init(
        kind: Kind,
        appId: String?,
        appLabel: String?,
        atMs: Int,
        tone: String?
    ) {
        self.kind = kind
        self.appId = appId
        self.appLabel = appLabel
        self.atMs = atMs
        self.tone = tone
    }
}

/// 形态 2 · 文案兜底（**Swift 侧的 L1 镜像**）。
///
/// ★ 真源是 Kotlin 的 `InterceptionContentPolicy.timeSlotText()`；
///   本枚举只在「Kotlin 还没写过内容」（App 装完还没跑过）时兜底，
///   避免系统卡片显示空白。真源改了这里也要跟着改（BRIDGE.md §5.4）。
public enum SoftCopy {

    /// 时段短语（与 Kotlin 的表逐字一致）。
    public static func timeSlotText(hourOfDay: Int) -> String {
        switch hourOfDay {
        case 0...5: return "夜深了"
        case 6...11: return "早上好"
        case 12...13: return "中午了"
        case 14...17: return "下午了"
        case 18...22: return "晚上好"
        default: return "夜深了"
        }
    }

    /// 兜底内容（Kotlin 还没写过内容时用）。
    public static func fallbackContent(hourOfDay: Int) -> SoftShieldRequest {
        let slot = timeSlotText(hourOfDay: hourOfDay)
        return SoftShieldRequest(
            title: slot,
            body: slot,
            tone: "GENTLE",
            goalText: nil,
            appIndex: nil,
            preparedAtMs: nil
        )
    }
}

/// 形态 2 · 每 App 的计数（扩展写；主 App 与扩展都读）。
///
/// ★ 「进入次数」在 iOS 上只能数到「**弹了几次**」——
///   系统不告诉扩展「用户进过几次」，只知道「这次要显示卡片」（BRIDGE.md §6）。
public enum SoftCounters {

    /// 已弹卡次数。
    public static func entries(index: Int) -> Int {
        SharedState.shared.int(forKey: TimeReceiptGroup.softEntriesKey(index: index), default: 0)
    }

    /// 已弹卡次数 +1，返回新值。
    @discardableResult
    public static func bumpEntries(index: Int) -> Int {
        let next = entries(index: index) + 1
        SharedState.shared.setInt(next, forKey: TimeReceiptGroup.softEntriesKey(index: index))
        return next
    }

    /// 连续划走次数。
    public static func dismissals(index: Int) -> Int {
        SharedState.shared.int(forKey: TimeReceiptGroup.softDismissalsKey(index: index), default: 0)
    }

    /// 连续划走次数 +1，返回新值。
    ///
    /// ★ **惩罚为零**（2026-12-12）：静默期已过 → 计数**归零重来**。
    ///   本计数是**累加**的（此前永远不清零）→ 若不清零，达上限后每次划走都
    ///   会立刻重新触发 30 分钟静默，而 Android 侧是会归零重来的 → 两端口径不一致。
    ///   归零条件用的时长来自 **Kotlin 写的判定快照**（`dismissalSilenceMs` / `limit`），
    ///   Swift 侧不自己定义规则。
    @discardableResult
    public static func bumpDismissals(index: Int) -> Int {
        let base = dismissalsAfterSilenceExpiry(index: index)
        let next = base + 1
        SharedState.shared.setInt(next, forKey: TimeReceiptGroup.softDismissalsKey(index: index))
        return next
    }

    /// 静默期已过时的「归零后」计数（未过期则原样返回）。
    private static func dismissalsAfterSilenceExpiry(index: Int) -> Int {
        let current = dismissals(index: index)
        guard current > 0 else { return current }
        guard let decision = SoftArming.decision() else { return current }
        guard decision.limit > 0, current >= decision.limit else { return current }
        guard decision.dismissalSilenceMs > 0 else { return current }
        let last = dismissedAt(index: index)
        // 没有划走时间戳（旧版遗留计数）→ 不继承旧惩罚，不归零也不清惩罚。
        guard last > 0 else { return current }
        let now = Int(Date().timeIntervalSince1970 * 1000)
        guard now - last >= decision.dismissalSilenceMs else { return current }
        return 0
    }

    /// 最近一次划走的时刻（Unix 毫秒；0 = 从没划过）。
    ///
    /// ★ **静默期的起点**（2026-12-12 起参与判定）：
    ///   连续划走达上限后，安静 [SoftDecision.dismissalSilenceMs] 毫秒 → 到期自动恢复。
    ///   ★ 形态 2 的研究假设仍是「每次进入都停一下」——
    ///   静默期只是**连续划走达上限后**的一段可恢复冷静期，不是永久封死。
    ///   ★ 没有时间戳（0）= 旧版本遗留计数 → **不继承惩罚**（判为没有静默期）。
    public static func dismissedAt(index: Int) -> Int {
        SharedState.shared.int(forKey: TimeReceiptGroup.softDismissedAtKey(index: index), default: 0)
    }

    /// 记下「刚刚划走」（数据留存 + 供 Kotlin 侧读）。
    public static func markDismissed(index: Int, atMs: Int) {
        SharedState.shared.setInt(atMs, forKey: TimeReceiptGroup.softDismissedAtKey(index: index))
    }

    /// 最近一次**弹出**小票的时刻（Unix 毫秒；0 = 从没弹过）。
    ///
    /// ★ **只作数据留存，不参与屏蔽判定**（决策 2，2026-12-12）：
    ///   iOS 上没有「弹卡冷却」（见 `SoftArming.isBlockedNow(index:)`）→
    ///   本时间戳只留作后续分析（与 Android 侧「上次成功弹出的时刻」同义，便于跨端比对）。
    ///   键名与 Kotlin 侧的 `IosAppGroup.softShownAtKey(index:)` **逐字一致**。
    public static func shownAt(index: Int) -> Int {
        SharedState.shared.int(forKey: TimeReceiptGroup.softShownAtKey(index: index), default: 0)
    }

    /// 记下「刚刚弹出」（**只作数据留存**，不参与屏蔽判定 —— 决策 2）。
    ///
    /// ★ 由 `ShieldConfiguration` 扩展在弹卡时调用 —— 卡片真正弹出来的那一刻。
    ///   iOS 上没有「弹卡冷却」，所以这个时刻**不参与任何判定**，
    ///   只作为分析数据留存（Android 侧则用它当冷却期起点）。
    public static func markShown(index: Int, atMs: Int) {
        SharedState.shared.setInt(atMs, forKey: TimeReceiptGroup.softShownAtKey(index: index))
    }
}

/// 形态 2 · 软拦截事件队列（扩展写 → 主 App drain → Kotlin）。
public enum SoftEventQueue {

    /// 追加一个事件。
    public static func enqueue(_ event: SoftEvent) {
        var queue = SharedState.shared.readCodable([SoftEvent].self, forKey: TimeReceiptGroup.softEventsKey) ?? []
        queue.append(event)
        if queue.count > TimeReceiptGroup.softEventLimit {
            queue.removeFirst(queue.count - TimeReceiptGroup.softEventLimit)
        }
        SharedState.shared.writeCodable(queue, forKey: TimeReceiptGroup.softEventsKey)
    }

    /// 取走并清空（主 App drain）。
    public static func drain() -> [SoftEvent] {
        let queue = SharedState.shared.readCodable([SoftEvent].self, forKey: TimeReceiptGroup.softEventsKey) ?? []
        SharedState.shared.removeObject(forKey: TimeReceiptGroup.softEventsKey)
        return queue
    }
}

/// 形态 2 · 上盾（arming）。
///
/// ★ iOS 的拦截载体是 ManagedSettings 的 shield：**系统托管**，一旦设上就一直生效，
///   直到显式清除 → 所以「进入被管控应用 → 弹一次」的时序是：
///   - 整点槽位（DeviceActivity 的 intervalDidStart）或主 App 启动时**上盾**；
///   - 用户点「继续」→ ShieldAction 扩展**撤掉这个 App 的盾**（放行，用户不被困住）；
///   - 下一个槽位再上盾 → 下次进入又会被拦一次。
/// ★ 上不上盾的**判定数据全部由 Kotlin 写**（`ios.soft.decision`），
///   本文件只做搬运与计数（BRIDGE.md §4.3）。
public enum SoftArming {

    // MARK: - 判定（读 Kotlin 写进 App Group 的决定）

    /// Kotlin 写的判定快照（`ios.soft.decision`）。
    public static func decision() -> SoftDecision? {
        SharedState.shared.readCodable(SoftDecision.self, forKey: TimeReceiptGroup.softDecisionKey)
    }

    /// 按 **Kotlin 的判定**：这个下标的应用现在该不该再弹。
    ///
    /// ★ 判定结果在快照的 `blocked` 里（键 = 应用下标，值 = true = 不该再弹）。
    public static func isBlocked(index: Int, decision: SoftDecision) -> Bool {
        decision.blocked["\(index)"] == true
    }

    /// **即时复查**：用 Kotlin 写下的**规则时长** + 本地真值时间戳，算出现在该不该撤盾。
    ///
    /// ★ 为什么需要它：Kotlin 的 `blocked` 快照只在**主 App 运行时**更新，
    ///   而用户是在被管控 App 里点的按钮（主 App 挂着，不在前台）→
    ///   「连续划走达上限」这条规则不能等下一次快照（最长会等一整个槽位）。
    ///   这里的规则参数（`limit` / `cooldownMs` / `dismissalSilenceMs`）
    ///   **全部来自 Kotlin 的快照**，扩展只提供它自己才知道的真值时间戳
    ///   （刚发生的这次划走 / 这次弹出）。
    ///
    /// ★★ **2026-12-12 修订（两端判定必须一致）**：判定改成**时间维度**，
    ///   与 Android 侧的 `SoftDecisionRules` 同一套语义：
    ///   1. 连续划走达上限 **且** 仍在静默期内（距最近一次划走 < `dismissalSilenceMs`）→ 撤盾；
    ///      静默期**到期自动恢复**（惩罚为零，不是永久静默）。
    ///
    /// ★★ **决策 2（2026-12-12 root 拍板）**：**冷却期不参与 iOS 的屏蔽判定**。
    ///   取舍出处：`docs/形态2-跨端差异与iOS物理限制.md` §三 决策 2 ——
    ///   iOS 上「不弹卡」只有**撤盾**一条路，而盾**只能整点槽位重装**
    ///   → 实现「10 分钟冷却」的实际效果是「每小时最多一张卡」，
    ///   既削弱「每次进入都停一下」这个研究假设，又拿不到 10 分钟粒度。
    ///   所以冷却信息在 iOS 上**只是纯数据**（`ios.soft.shown_at.<i>` 留存供分析），
    ///   **任何判定都不得读它**（`SoftDecision.cooldownMs` 字段保留只为解旧快照 + 纯数据）。
    ///   ★ 因此 iOS 端「弹卡节拍 = 每次进入」（决策 3），
    ///     只有「连续划走达上限且仍在 30 分钟静默期内」才撤盾。
    ///   ★ **进入次数不再参与判定**（`entryIndexThreshold` 字段保留只为解旧快照）。
    ///   ★ Swift 侧**只做时间戳比较**，不再重写规则语义（时长由 Kotlin 写进快照）。
    public static func isBlockedNow(index: Int) -> Bool {
        guard let decision = decision() else { return false }
        let now = Int(Date().timeIntervalSince1970 * 1000)
        let dismissals = SoftCounters.dismissals(index: index)
        let lastDismissed = SoftCounters.dismissedAt(index: index)
        // 唯一一条规则：连续划走达上限 且 仍在静默期内 → 撤盾。
        //   ★ 必须有划走时间戳（lastDismissed > 0）：旧版遗留计数没有时间语义 → 不继承惩罚。
        //   ★ 刻意**不读** cooldownMs / shownAt（决策 2：冷却期不参与 iOS 屏蔽判定）。
        if decision.limit > 0, dismissals >= decision.limit,
           lastDismissed > 0, now - lastDismissed < decision.dismissalSilenceMs {
            return true
        }
        return false
    }

    // MARK: - 执行（Swift 只执行 Kotlin 的决定）

    /// 按 Kotlin 的决定维护盾牌集合。
    ///
    /// ★ **盾常驻**：被管控的应用一旦装上盾，**每次进入都会弹一次卡片**
    ///   （系统的 shield 机制决定的，不是我们决定的）→ 这正是形态 2 的研究假设：
    ///   「每次进入时给一个稍作停顿」。
    /// ★ **撤盾只发生在两种情况**：
    ///   1. Kotlin 的 `blocked` 里标了它（不该再打扰：总开关关 / 划走达上限且仍在静默期内）；
    ///   2. 用户在主 App 里取消了勾选（不再出现在 MonitorPlan 里）。
    /// ★ 划走（点「继续」）**不撤盾** —— 撤了就再也弹不出来了（形态 1 的旧实现犯过这个错）。
    ///
    /// - Returns: true = 已应用；false = 没有判定快照 / 没有选择（**不假装成功**）。
    @discardableResult
    public static func apply() -> Bool {
        guard let decision = decision() else { return false }
        guard let plan = MonitorPlan.load(), !plan.tokens.isEmpty else { return false }

        var tokens: Set<ApplicationToken> = []
        for (index, token) in plan.tokens.enumerated() {
            if isBlocked(index: index, decision: decision) { continue }
            tokens.insert(token)
        }

        let store = ManagedSettingsStore()
        if tokens.isEmpty {
            store.shield.applications = nil
        } else {
            store.shield.applications = tokens
        }
        SharedState.shared.writeCodable(
            tokens.map { String(describing: $0) },
            forKey: TimeReceiptGroup.shieldedAppsKey
        )
        return true
    }

    /// 把某个 token 从盾牌集合里摘掉（**撤盾 = 该 App 从此不再弹卡**）。
    ///
    /// ★ 只在「不该再打扰」时调用；划走时**不调用**。
    public static func unshield(token: ApplicationToken) {
        let store = ManagedSettingsStore()
        var current = store.shield.applications ?? []
        current.remove(token)
        if current.isEmpty {
            store.shield.applications = nil
        } else {
            store.shield.applications = current
        }
        SharedState.shared.writeCodable(
            current.map { String(describing: $0) },
            forKey: TimeReceiptGroup.shieldedAppsKey
        )
    }
}
