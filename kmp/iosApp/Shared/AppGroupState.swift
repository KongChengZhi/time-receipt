import Foundation

/// 时间小票 · iOS 端跨进程共享状态（App Group）。
///
/// ★ 与 K3（`com.timereceipt.app.data.AppGroupStore`）的约定：
/// - 同一个 App Group id：`group.com.timereceipt.soft.ios`（形态 2 新 id）；
/// - 同一个底层存储：`UserDefaults(suiteName:)`；
/// - 键位分层：**Kotlin 侧自有键**（`enabled` / `managed_packages` / `grace_until_*` …，K3 定义）
///   与 **iOS 平台层自有键**（一律以 `ios.` 前缀）互不覆盖。
///
/// 本文件被 4 个 target 各自编译一份（不抽公共 framework，见 project.yml 备注），
/// 因此**不得**引用任何只有主 App 才有的类型。
///
/// ⚠️ 本文件在 Windows 上不会被编译（需 Mac + Xcode）。
public enum TimeReceiptGroup {

    /// App Group id（与四个 target 的 entitlements 一致）。
    ///
    /// ★ 形态 2 改名：`group.com.timereceipt.soft.ios`（形态 1 的旧 id 已作废）。
    public static let identifier = "group.com.timereceipt.soft.ios"

    // MARK: - iOS 平台层自有键（统一 `ios.` 前缀，避免与 K3 的键撞车）

    /// 被选中的 App / 类别（`FamilyActivitySelection` 的 JSON 编码）。
    public static let selectionKey = "ios.selection"
    /// 选择变更时刻（Unix 毫秒）。
    public static let selectionUpdatedAtKey = "ios.selection_updated_at"

    /// 赊账宽限截止时刻（Unix 毫秒）；0 = 无宽限。
    public static let graceUntilKey = "ios.grace_until"
    /// 计时锚点 T0（Unix 毫秒）：本次 elapsed 的起点。
    public static let anchorT0Key = "ios.anchor_t0"
    /// 最近一次阈值回调时刻（Unix 毫秒）。
    public static let lastThresholdAtKey = "ios.last_threshold_at"

    /// 待处理的用户决策（`PendingDecision` 的 JSON 编码）。
    public static let pendingDecisionKey = "ios.pending_decision"
    /// 待处理决策的写入时刻（Unix 毫秒）。
    public static let pendingDecisionAtKey = "ios.pending_decision_at"

    /// 票面内容（`TicketPayload` 的 JSON 编码）—— Shield / 通知共用。
    public static let ticketKey = "ios.ticket"

    /// 当前被 Shield 拦截的应用 token 集合（`[String]` 的 JSON 编码，存 token 的描述串）。
    public static let shieldedAppsKey = "ios.shielded_apps"

    /// 待回传给 Kotlin 的事件队列（`[PendingEvent]` 的 JSON 编码）。
    public static let eventQueueKey = "ios.event_queue"

    /// Screen Time 授权状态（"unknown" / "approved" / "denied"）。
    public static let authorizationKey = "ios.authorization"

    /// 通知授权缓存（"granted" / "denied"）：Swift 写、Kotlin 读。
    ///
    /// ★ K8 补：Kotlin 侧的「去授权」是**异步**的（UN 授权框要等用户回答），
    ///   Swift 把结果写回这里，Kotlin 靠轮询读到（BRIDGE.md §5.2）。
    public static let notificationPermissionKey = "ios.notification_permission"

    /// 监控计划（`MonitorPlan` 的 JSON 编码）：事件名 → token 下标。
    ///
    /// ★ 为什么需要它：`FamilyActivitySelection.applicationTokens` 是 `Set`，
    ///   **跨进程的迭代顺序不稳定**（Swift 哈希种子每进程随机），
    ///   所以「下标」不能直接取自 Set 的枚举顺序 —— 必须由排监控的一方
    ///   把当时的 token 列表**连同下标一起落盘**，扩展只按落盘的下标取。
    public static let monitorPlanKey = "ios.monitor_plan"

    /// 待打开的深链（URL 字符串）—— **扩展写、主 App 消费**。
    ///
    /// ★ 为什么需要它：Screen Time 的 ShieldAction 扩展继承 `ShieldActionDelegate`
    ///   （NSObject），**拿不到 `extensionContext`** → 扩展里没法 `open(url)`。
    ///   → 扩展把「要打开的深链」写进 App Group，主 App 回到前台时取走并打开（功能等价）。
    public static let pendingDeepLinkKey = "ios.pending_deeplink"

    /// 事件队列上限（防止扩展疯狂写事件把 App Group 撑爆）。
    public static let eventQueueLimit = 64

    // MARK: - 形态 2 · 软拦截

    /// 软拦截内容（`SoftShieldRequest` 的 JSON 编码）—— **Kotlin 写，Shield 扩展读**。
    ///
    /// ★ 这是 iOS 上「内容可变」的落点：Kotlin 用
    ///   `domain/InterceptionContentPolicy.decide()` 算好 title / body / tone / goalText 写这里，
    ///   `ShieldConfiguration` 扩展在系统回调配置时读它。
    public static let softContentKey = "ios.soft.content"

    /// 软拦截判定快照（`SoftDecision` 的 JSON 编码）—— Kotlin 写，扩展读。
    ///
    /// ★ 扩展里没有 Kotlin 运行时 → 「该不该弹」由 Kotlin 预先算好写在这里。
    public static let softDecisionKey = "ios.soft.decision"

    /// 软拦截事件队列（`[SoftEvent]` 的 JSON 编码）—— 扩展写，主 App drain。
    public static let softEventsKey = "ios.soft.events"

    /// 某 App 已弹卡次数的键（每 App 一个）。
    public static func softEntriesKey(index: Int) -> String {
        "ios.soft.entries.\(index)"
    }

    /// 某 App 连续划走次数的键（每 App 一个）。
    public static func softDismissalsKey(index: Int) -> String {
        "ios.soft.dismissals.\(index)"
    }

    /// 某 App 最近一次划走的时刻（Unix 毫秒；每 App 一个）。
    public static func softDismissedAtKey(index: Int) -> String {
        "ios.soft.dismissed_at.\(index)"
    }

    /// 某 App 最近一次**弹出**小票的时刻（Unix 毫秒；每 App 一个）。
    ///
    /// ★ **2026-12-12 新增**（形态 2 两端判定对齐）：
    ///   小票是系统托管的 Shield 卡片 → 由 `ShieldConfiguration` 扩展在弹卡时写这里。
    ///   ★ **只作数据留存，不参与屏蔽判定**（决策 2：iOS 上「不弹卡」只有撤盾一条路，
    ///   而盾只能整点槽位重装 → 10 分钟冷却在 iOS 上无法实现 → 冷却期降级为纯数据）。
    ///   键名与 Kotlin 侧的 `IosAppGroup.softShownAtKey(index:)` **逐字一致**。
    public static func softShownAtKey(index: Int) -> String {
        "ios.soft.shown_at.\(index)"
    }

    /// 软拦截事件队列上限。
    public static let softEventLimit = 64
}

/// 一个「待回传给 Kotlin」的事件。
///
/// 扩展（ActivityMonitorExtension / ShieldAction）无法直接调用 Kotlin
/// （扩展里没有 ComposeApp.framework），只能写 App Group，主 App 再转交。
public struct PendingEvent: Codable, Equatable {

    /// 事件种类。
    public enum Kind: String, Codable {
        /// 到达阈值（到线即提醒）。
        case usageThreshold
        /// 用户在 Shield 上做了决定（撕票去写备注 / 退货）。
        case shieldDecision
    }

    public var kind: Kind
    /// 被管控应用标识（iOS 恒为 nil：token 不透明，拿不到包名）。
    public var appId: String?
    /// 应用显示名（可能为 nil → 兜底「被管控 App」）。
    public var appLabel: String?
    /// 触发源（"OPEN_APP" / "SESSION_LIMIT" / "DAILY_LIMIT"）。
    public var trigger: String?
    /// 本次结算的锚点时刻（Unix 毫秒）。
    public var anchorMs: Int
    /// 自锚点起累计的毫秒数。
    public var elapsedMs: Int
    /// 赊账时长（分钟）；仅 shieldDecision 有意义。
    public var graceMinutes: Int?
    /// 事件发生时刻（Unix 毫秒）。
    public var atMs: Int

    public init(
        kind: Kind,
        appId: String? = nil,
        appLabel: String? = nil,
        trigger: String? = nil,
        anchorMs: Int,
        elapsedMs: Int,
        graceMinutes: Int? = nil,
        atMs: Int
    ) {
        self.kind = kind
        self.appId = appId
        self.appLabel = appLabel
        self.trigger = trigger
        self.anchorMs = anchorMs
        self.elapsedMs = elapsedMs
        self.graceMinutes = graceMinutes
        self.atMs = atMs
    }
}

/// 一个「待处理的用户决策」（写在 App Group 里，主 App 起来后取走）。
public struct PendingDecision: Codable, Equatable {

    /// 决策种类。
    public enum Kind: String, Codable {
        /// 点「撕票」→ 回主 App 写备注（对应 Kotlin 的 `onTearToNotePage`）。
        case tearToNotePage
        /// 点「退货」→ 写退货单（对应 Kotlin 的 `onRefunded`）。
        case refund
    }

    public var kind: Kind
    public var appId: String?
    public var appLabel: String?
    public var trigger: String?
    /// 赊账时长（分钟）；撕票路径带到撕票页。
    public var graceMinutes: Int
    /// 决策发生时刻（Unix 毫秒）。
    public var atMs: Int

    public init(
        kind: Kind,
        appId: String? = nil,
        appLabel: String? = nil,
        trigger: String? = nil,
        graceMinutes: Int,
        atMs: Int
    ) {
        self.kind = kind
        self.appId = appId
        self.appLabel = appLabel
        self.trigger = trigger
        self.graceMinutes = graceMinutes
        self.atMs = atMs
    }
}

/// 跨进程共享状态的读写门面。
///
/// 线程模型：`UserDefaults` 本身线程安全；**复合读改写**（事件队列、待处理决策）
/// 用一把进程内的串行锁保护，跨进程靠「先读后写 + 单一写者」约定
/// （扩展写事件，主 App 消费后清空）。
public final class SharedState {

    /// 全局单例（4 个 target 各自一份，指向同一个 App Group）。
    public static let shared = SharedState()

    /// ★ Swift 5 起 `NSUserDefaults` 已重命名为 `UserDefaults`
    ///   （真机 SDK 直接报 "'NSUserDefaults' has been renamed to 'UserDefaults'"）。
    private let defaults: UserDefaults
    private let lock = NSLock()
    /// App Group 是否真的拿到了（false = entitlement / 签名没配好）。
    public let isGroupAvailable: Bool

    public init(suiteName: String = TimeReceiptGroup.identifier) {
        // App Group 不可用时（entitlement 没配好）退回标准库：
        // 此时跨进程不通，但本进程内功能仍可跑，**不假装成功**。
        if let suite = UserDefaults(suiteName: suiteName) {
            self.defaults = suite
            self.isGroupAvailable = true
        } else {
            self.defaults = .standard
            self.isGroupAvailable = false
        }
    }

    // MARK: - 基础读写

    public func setInt(_ value: Int, forKey key: String) {
        lock.lock(); defer { lock.unlock() }
        defaults.set(value, forKey: key)
    }

    public func int(forKey key: String, default fallback: Int = 0) -> Int {
        lock.lock(); defer { lock.unlock() }
        guard defaults.object(forKey: key) != nil else { return fallback }
        return defaults.integer(forKey: key)
    }

    public func setString(_ value: String, forKey key: String) {
        lock.lock(); defer { lock.unlock() }
        defaults.set(value, forKey: key)
    }

    public func string(forKey key: String) -> String? {
        lock.lock(); defer { lock.unlock() }
        return defaults.string(forKey: key)
    }

    public func removeObject(forKey key: String) {
        lock.lock(); defer { lock.unlock() }
        defaults.removeObject(forKey: key)
    }

    // MARK: - 编码工具

    private static let encoder: JSONEncoder = {
        let e = JSONEncoder()
        e.outputFormatting = [.sortedKeys]
        return e
    }()

    private static let decoder = JSONDecoder()

    /// 写一个 Codable 值（JSON 编码）。
    public func writeCodable<T: Codable>(_ value: T, forKey key: String) {
        guard let data = try? SharedState.encoder.encode(value) else { return }
        lock.lock(); defer { lock.unlock() }
        defaults.set(data, forKey: key)
    }

    /// 读一个 Codable 值；不存在或解码失败时返回 nil（**不抛异常、不静默造默认值**）。
    public func readCodable<T: Codable>(_ type: T.Type, forKey key: String) -> T? {
        lock.lock()
        let data = defaults.data(forKey: key)
        lock.unlock()
        guard let data else { return nil }
        return try? SharedState.decoder.decode(type, from: data)
    }

    // MARK: - 选择（FamilyActivitySelection）

    /// 选择集合的原始 JSON 数据（由主 App 从 `FamilyActivitySelection` 编码而来）。
    public func selectionData() -> Data? {
        lock.lock(); defer { lock.unlock() }
        return defaults.data(forKey: TimeReceiptGroup.selectionKey)
    }

    public func setSelectionData(_ data: Data?) {
        lock.lock(); defer { lock.unlock() }
        if let data {
            defaults.set(data, forKey: TimeReceiptGroup.selectionKey)
        } else {
            defaults.removeObject(forKey: TimeReceiptGroup.selectionKey)
        }
    }

    // MARK: - 事件队列

    /// 追加一个事件（扩展 → 主 App）。
    public func enqueue(_ event: PendingEvent) {
        lock.lock(); defer { lock.unlock() }
        var queue = (defaults.data(forKey: TimeReceiptGroup.eventQueueKey)).flatMap {
            try? SharedState.decoder.decode([PendingEvent].self, from: $0)
        } ?? []
        queue.append(event)
        if queue.count > TimeReceiptGroup.eventQueueLimit {
            queue.removeFirst(queue.count - TimeReceiptGroup.eventQueueLimit)
        }
        guard let data = try? SharedState.encoder.encode(queue) else { return }
        defaults.set(data, forKey: TimeReceiptGroup.eventQueueKey)
    }

    /// 取走并清空事件队列（主 App → Kotlin）。
    public func drainEvents() -> [PendingEvent] {
        lock.lock(); defer { lock.unlock() }
        let queue = (defaults.data(forKey: TimeReceiptGroup.eventQueueKey)).flatMap {
            try? SharedState.decoder.decode([PendingEvent].self, from: $0)
        } ?? []
        defaults.removeObject(forKey: TimeReceiptGroup.eventQueueKey)
        return queue
    }

    /// 只读事件队列（不消费）。
    public func peekEvents() -> [PendingEvent] {
        lock.lock(); defer { lock.unlock() }
        return (defaults.data(forKey: TimeReceiptGroup.eventQueueKey)).flatMap {
            try? SharedState.decoder.decode([PendingEvent].self, from: $0)
        } ?? []
    }

    // MARK: - 待处理决策

    public func putPendingDecision(_ decision: PendingDecision) {
        writeCodable(decision, forKey: TimeReceiptGroup.pendingDecisionKey)
        setInt(decision.atMs, forKey: TimeReceiptGroup.pendingDecisionAtKey)
    }

    public func pendingDecision() -> PendingDecision? {
        readCodable(PendingDecision.self, forKey: TimeReceiptGroup.pendingDecisionKey)
    }

    public func clearPendingDecision() {
        removeObject(forKey: TimeReceiptGroup.pendingDecisionKey)
        removeObject(forKey: TimeReceiptGroup.pendingDecisionAtKey)
    }

    // MARK: - 待打开深链（扩展 → 主 App）

    /// 写一条待打开的深链（传 nil = 清掉）。
    ///
    /// ★ 存**字符串**而不是 URL：`UserDefaults` 对 URL 的序列化不如字符串稳。
    public func setPendingDeepLink(_ url: URL?) {
        guard let url = url else {
            removeObject(forKey: TimeReceiptGroup.pendingDeepLinkKey)
            return
        }
        setString(url.absoluteString, forKey: TimeReceiptGroup.pendingDeepLinkKey)
    }

    /// 读待打开的深链（消费后应立刻 clearPendingDeepLink，避免重复打开）。
    public func pendingDeepLink() -> URL? {
        guard let raw = string(forKey: TimeReceiptGroup.pendingDeepLinkKey) else { return nil }
        return URL(string: raw)
    }

    /// 清掉待打开的深链。
    public func clearPendingDeepLink() {
        removeObject(forKey: TimeReceiptGroup.pendingDeepLinkKey)
    }
}
