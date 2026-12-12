import Foundation
import SwiftUI
import Combine
import DeviceActivity
import FamilyControls
import ManagedSettings
import ManagedSettingsUI
import UserNotifications

/// iOS 平台层的总协调器（Screen Time 授权 / 选择 / 监控 / 拦截 / 通知 / 深链）。
///
/// ★ 与 Android 的能力落差（统筹方案 §3）都落在这里：
/// - **没有前台检测** → 只有阈值回调（锚点 T0 + 相对时长）；
/// - **拦截用 ManagedSettings + Shield**，只有文字票面、最多两枚按钮、无输入框；
/// - **退货没有「回桌面」等价** → 语义是「解除拦截 / 放弃本次」。
public final class ScreenTimeCoordinator: NSObject, ObservableObject {

    public static let shared = ScreenTimeCoordinator()

    /// 监控用的 `DeviceActivityName`（形态 1 的阈值监控名；形态 2 改用 [SoftSlots] 的整点槽位）。
    public static let activityName = DeviceActivityName("com.timereceipt.soft.ios.monitor")

    /// 系统应用选择器是否呈现中。
    @Published public var showPicker = false
    /// 当前选择（FamilyActivitySelection）。
    @Published public var selection = FamilyActivitySelection()
    /// Screen Time 授权状态。
    @Published public var authorizationStatus: AuthorizationStatus = .notDetermined

    private let store = ManagedSettingsStore()
    private var started = false
    /// 选择变化的订阅（用 Combine 而不是 `onChange(of:)`：
    /// 后者要求值类型 `Equatable`，而 `FamilyActivitySelection` 不保证满足）。
    private var selectionCancellable: AnyCancellable?

    private override init() {
        super.init()
    }

    // MARK: - 启动

    /// 主 App 启动流程。
    public func start() {
        guard !started else { return }
        started = true

        NotificationBridge.shared.start()
        KotlinBridge.shared.installHost()

        loadSelection()
        observeDarwinNotifications()
        observeSelection()

        authorizationStatus = AuthorizationCenter.shared.authorizationStatus
        SharedState.shared.setString(
            ScreenTimeCoordinator.authorizationKey(for: authorizationStatus),
            forKey: TimeReceiptGroup.authorizationKey
        )

        requestScreenTimeAuthorization()
        drainPendingEvents()
        drainSoftEvents()
        consumePendingDecision()
        // ★ 形态 2：扩展写下的待打开深链（扩展里没有 extensionContext → 由主 App 代劳）。
        consumePendingDeepLink()
        // ★ 形态 2：按 Kotlin 写下的决定装盾（被管控应用 → 盾常驻）。
        SoftArming.apply()
    }

    /// Scene 回到前台时调用（收事件 / 处理待办决策 / 清理过期宽限）。
    public func becameActive() {
        drainPendingEvents()
        drainSoftEvents()
        consumePendingDecision()
        consumePendingDeepLink()
        enforceGrace()
        // ★ 形态 2：回到前台时按 Kotlin 的决定维护盾牌集合（盾常驻 / 该撤的撤）。
        SoftArming.apply()
    }

    // MARK: - 授权

    /// 请求 Screen Time 授权（**自我管理** `.individual`，不是 `.child` 家长管控）。
    public func requestScreenTimeAuthorization() {
        Task {
            do {
                try await AuthorizationCenter.shared.requestAuthorization(for: .individual)
            } catch {
                // 请求失败不假装成功：状态留给 Kotlin 侧显示「未授权」。
            }
            authorizationStatus = AuthorizationCenter.shared.authorizationStatus
            SharedState.shared.setString(
                ScreenTimeCoordinator.authorizationKey(for: authorizationStatus),
                forKey: TimeReceiptGroup.authorizationKey
            )
            if authorizationStatus == .approved {
                startMonitoring()
            }
        }
    }

    // MARK: - 选择（FamilyActivityPicker）

    /// 呈现系统应用选择器。
    public func presentPicker() {
        DispatchQueue.main.async {
            self.showPicker = true
        }
    }

    /// 选择变化 → 落盘 + 重排监控 + 通知 Kotlin。
    public func selectionDidChange() {
        saveSelection()
        startMonitoring()
        let ids = applicationTokens.indices.map { "ios.app.\($0)" }
        KotlinBridge.shared.sendSelectionChanged(appIds: ids)
        // ★ 形态 2：换了被管控应用 → 立刻按新清单装盾（盾常驻）。
        SoftArming.apply()
    }

    /// 从 App Group 读回上次的选择。
    public func loadSelection() {
        guard let data = SharedState.shared.selectionData(),
              let loaded = try? JSONDecoder().decode(FamilyActivitySelection.self, from: data)
        else { return }
        selection = loaded
    }

    /// 选择落盘（JSON 编码 → App Group）。
    public func saveSelection() {
        guard let data = try? JSONEncoder().encode(selection) else { return }
        SharedState.shared.setSelectionData(data)
        SharedState.shared.setInt(
            Int(Date().timeIntervalSince1970 * 1000),
            forKey: TimeReceiptGroup.selectionUpdatedAtKey
        )
    }

    /// 当前选中的应用 token（**按监控计划的稳定顺序**）。
    ///
    /// ★ 不能直接用 `Array(selection.applicationTokens)`：
    ///   Set 的跨进程迭代顺序不稳定，主 App 与扩展会对「下标」理解不一致。
    public var applicationTokens: [ApplicationToken] {
        if let plan = MonitorPlan.load(), !plan.tokens.isEmpty {
            return plan.tokens
        }
        return Array(selection.applicationTokens)
    }

    /// 授权状态 → 落盘字符串。
    ///
    /// ★ `AuthorizationStatus` 是普通 enum（官方没有 `rawValue`），只能手写映射。
    private static func authorizationKey(for status: AuthorizationStatus) -> String {
        switch status {
        case .approved:
            return "approved"
        case .denied:
            return "denied"
        case .notDetermined:
            return "notDetermined"
        default:
            // 新版本系统可能有更多状态（如 approvedWithDataAccess）→ 按「已授权」处理。
            return "unknown"
        }
    }

    // MARK: - 监控（DeviceActivityMonitor）

    /// 排监控（**形态 2**：每小时一个槽位，用来「重新上盾」）。
    ///
    /// ★ 形态 1 是「时长到线 → 触发」（阈值事件）；形态 2 是「进入被管控应用 → 触发」，
    ///   而 iOS **没有公开的「应用进入前台」事件**（`DeviceActivityEvent` 只有 threshold
    ///   语义，见 BRIDGE.md §6）→ 只能用 DeviceActivity 的**区间回调**（intervalDidStart）
    ///   做节拍：整点上盾 → 用户进入被管控 App 时被系统卡片拦一下 → 划走后撤盾。
    /// ★ 代价：拦截频率上限 = **每小时一次 / 每个 App**（平台硬限制，已写进 BRIDGE.md §6）。
    /// ★ 形态 1 的阈值监控（今日额度 / 单笔限额）**不再排**（形态 2 不统计时长）。
    public func startMonitoring() {
        let center = DeviceActivityCenter()

        // 先把 token 列表落盘（MonitorPlan）：扩展侧按同一份下标取 token 与每 App 计数，
        //   否则 Set 的跨进程顺序不一致会张冠李戴。
        let tokens = Array(selection.applicationTokens)
        MonitorPlan.save(MonitorPlan(tokens: tokens, events: [:]))

        // 清掉旧槽位（重排 / 换名字时避免残留两套监控）。
        // ★ `stopMonitoring(_:)` 的参数是 **[DeviceActivityName]**（数组），
        //   而 `SoftSlots.allNames` 是 Set → 真机 SDK 直接报
        //   "cannot convert value of type 'Set<DeviceActivityName>' to expected argument type '[DeviceActivityName]'"。
        center.stopMonitoring(Array(SoftSlots.allNames))
        center.stopMonitoring([ScreenTimeCoordinator.activityName])

        for hour in 0..<24 {
            let schedule = DeviceActivitySchedule(
                intervalStart: DateComponents(hour: hour, minute: 0),
                intervalEnd: DateComponents(hour: hour, minute: 59, second: 59),
                repeats: true
            )
            do {
                try center.startMonitoring(SoftSlots.name(hour: hour), during: schedule, events: [:])
            } catch {
                // 排监控失败（未授权 / 无效 schedule）→ 不假装成功，交由 Kotlin 侧显示状态。
            }
        }
    }

    /// 停止监控。
    public func stopMonitoring() {
        DeviceActivityCenter().stopMonitoring([ScreenTimeCoordinator.activityName])
    }

    // MARK: - 拦截（ManagedSettings + Shield）

    /// 应用拦截（把指定 token 拦下来）。
    @discardableResult
    public func applyShield(tokens: Set<ApplicationToken>) -> Bool {
        guard !tokens.isEmpty else { return false }
        store.shield.applications = tokens
        SharedState.shared.writeCodable(
            tokens.map { String(describing: $0) },
            forKey: TimeReceiptGroup.shieldedAppsKey
        )
        return true
    }

    /// 解除拦截。
    public func removeShield() {
        store.shield.applications = nil
        SharedState.shared.removeObject(forKey: TimeReceiptGroup.shieldedAppsKey)
    }

    /// Kotlin 侧请求「弹拦截页」：把票面写进 App Group 并应用 Shield。
    ///
    /// - Parameter ticketJson: `ShieldRequest` 的 JSON（见 BRIDGE.md）。
    /// - Returns: true = 已应用；false = 宿主不可用（Kotlin 侧必须降级发通知）。
    @discardableResult
    public func applyShieldFromTicketJson(_ ticketJson: String) -> Bool {
        guard let data = ticketJson.data(using: .utf8),
              let request = try? JSONDecoder().decode(ShieldRequest.self, from: data)
        else { return false }

        SharedState.shared.writeCodable(request.payload, forKey: TimeReceiptGroup.ticketKey)

        var tokens: Set<ApplicationToken> = []
        let all = applicationTokens
        if let index = request.appIndex, index >= 0, index < all.count {
            tokens = [all[index]]
        } else {
            tokens = Set(all)
        }
        guard applyShield(tokens: tokens) else { return false }
        return true
    }

    /// **形态 2** · 应用软拦截（写内容 + 上盾）。
    ///
    /// ★ 顺序**不能反**：先写内容进 App Group，再上盾。
    ///   Shield 由**系统托管**：用户在 App 里点开被管控 App 时，系统才回调
    ///   `ShieldConfiguration` 扩展的 `configuration(shielding:)`，
    ///   扩展那时才去读 App Group 里的内容（`ios.soft.content`）。
    ///   先上盾后写内容 → 卡片显示的是上一条内容或空卡。
    ///
    /// - Parameter json: `SoftShieldRequest` 的 JSON（title / body / tone / goalText / appIndex）。
    /// - Returns: true = 已上盾；false = 载荷非法或没有可拦截的应用（**不假装成功**）。
    @discardableResult
    public func applySoftShield(_ json: String) -> Bool {
        guard let data = json.data(using: .utf8),
              let request = try? JSONDecoder().decode(SoftShieldRequest.self, from: data)
        else { return false }

        // ① 先写内容。
        SharedState.shared.writeCodable(request, forKey: TimeReceiptGroup.softContentKey)

        // ② appIndex 为空 = 「按 **Kotlin 写下的决定** 维护盾集合」：
        //    该拦的装上盾（常驻 → 每次进入都弹卡），该撤的（不该再打扰）撤掉。
        guard let index = request.appIndex else {
            return SoftArming.apply()
        }

        // ③ 指定了应用 → 只给它上盾（盾常驻 → 下次进入还会弹卡）。
        let all = applicationTokens
        guard index >= 0, index < all.count else { return false }
        let store = ManagedSettingsStore()
        var current = store.shield.applications ?? []
        current.insert(all[index])
        store.shield.applications = current
        SharedState.shared.writeCodable(
            current.map { String(describing: $0) },
            forKey: TimeReceiptGroup.shieldedAppsKey
        )
        return true
    }

    /// **形态 2** · 软拦截事件 → Kotlin（用户点了 Shield 上的按钮）。
    public func drainSoftEvents() {
        for event in SoftEventQueue.drain() {
            KotlinBridge.shared.sendSoftEvent(event)
        }
    }

    /// 宽限到期 → 解除拦截（防用户被一直拦着）。
    public func enforceGrace() {
        let graceUntil = SharedState.shared.int(forKey: TimeReceiptGroup.graceUntilKey, default: 0)
        guard graceUntil > 0 else { return }
        let now = Int(Date().timeIntervalSince1970 * 1000)
        if now >= graceUntil {
            removeShield()
            SharedState.shared.setInt(0, forKey: TimeReceiptGroup.graceUntilKey)
        }
    }

    // MARK: - 深链

    /// 处理深链（撕票页 / 退货）。
    public func handleDeepLink(_ url: URL) {
        guard let payload = DeepLink.parse(url) else { return }
        switch payload.route {
        case DeepLink.routeCredit:
            openCreditPage(
                appId: payload.appId,
                trigger: payload.trigger,
                graceMinutes: payload.graceMinutes ?? SharedSettings.graceOptionsMinutes.first ?? 5
            )
        case DeepLink.routeRefund:
            KotlinBridge.shared.sendRefundDecision(appId: payload.appId)
            removeShield()
        case DeepLink.routePlan:
            // ★ 形态 2：用户点了 Shield 上的「先记一下」→ 回主 App 写计划。
            //   事件本身已经在 App Group 的队列里（这里 drain 一次转给 Kotlin）。
            drainSoftEvents()
        default:
            break
        }
    }

    /// 去撕票页写备注（转交 Kotlin 导航）。
    public func openCreditPage(appId: String?, trigger: String?, graceMinutes: Int) {
        KotlinBridge.shared.sendOpenCreditPage(
            appId: appId,
            trigger: trigger,
            // ★ K8 修：形参是 Int，写成 Int32(...) 会**编译不过**（Swift 不做整型隐式转换）。
            graceMinutes: graceMinutes
        )
    }

    // MARK: - 事件与决策

    /// 把扩展写在 App Group 里的事件转交 Kotlin。
    public func drainPendingEvents() {
        drainSoftEvents()
        let events = SharedState.shared.drainEvents()
        for event in events {
            switch event.kind {
            case .usageThreshold:
                KotlinBridge.shared.sendUsageThreshold(
                    appId: event.appId,
                    // ★ K8 修：形参是 Int，写成 Int64(...) 会**编译不过**（Swift 不做整型隐式转换）。
                    anchorMs: event.anchorMs,
                    elapsedMs: event.elapsedMs,
                    // ★ K8 补：把到线源与显示名一起带上（到线源是权威信息，见 BRIDGE.md §5.3）。
                    trigger: event.trigger,
                    appLabel: event.appLabel
                )
            case .shieldDecision:
                break
            }
        }
    }

    /// 消费「待处理决策」（通知按钮 / Shield 决策写进来的）。
    public func consumePendingDecision() {
        guard let decision = SharedState.shared.pendingDecision() else { return }
        let now = Int(Date().timeIntervalSince1970 * 1000)
        // 超过 30 分钟的旧决策不再回放（避免用户早就离开还被拉回撕票页）。
        // ★ 同时解除拦截：撕票路径回的是 `.defer`（限制保留），
        //   用户若放弃了写备注，不能把他一直拦在门外（红线：不得困住用户）。
        guard now - decision.atMs < 30 * 60 * 1000 else {
            SharedState.shared.clearPendingDecision()
            removeShield()
            return
        }
        SharedState.shared.clearPendingDecision()
        switch decision.kind {
        case .tearToNotePage:
            openCreditPage(
                appId: decision.appId,
                trigger: decision.trigger,
                graceMinutes: decision.graceMinutes
            )
        case .refund:
            KotlinBridge.shared.sendRefundDecision(appId: decision.appId)
            removeShield()
        }
    }

    /// 消费扩展写下的「待打开深链」。
    ///
    /// ★ 为什么需要它：ShieldAction 扩展（`ShieldActionDelegate`，继承 NSObject）
    ///   **拿不到 `extensionContext`** → 没法在扩展里 `open(url)`；
    ///   → 扩展把深链写进 App Group，主 App 回到前台时取走并打开（功能等价）。
    public func consumePendingDeepLink() {
        guard let url = SharedState.shared.pendingDeepLink() else { return }
        SharedState.shared.clearPendingDeepLink()
        handleDeepLink(url)
    }

    // MARK: - Darwin 通知

    /// 监听选择变化（用户改选 → 落盘 + 重排监控 + 通知 Kotlin）。
    private func observeSelection() {
        selectionCancellable = $selection
            .dropFirst()
            .sink { [weak self] _ in
                self?.selectionDidChange()
            }
    }

    private func observeDarwinNotifications() {
        DarwinNotify.observe(DarwinNotify.usageThreshold) {
            DispatchQueue.main.async {
                self.drainPendingEvents()
            }
        }
        DarwinNotify.observe(DarwinNotify.shieldDecision) {
            DispatchQueue.main.async {
                self.consumePendingDecision()
            }
        }
        // ★ 形态 2：软拦截事件（ShieldAction 扩展写队列 + 发通知）。
        DarwinNotify.observe(DarwinNotify.softEvent) {
            DispatchQueue.main.async {
                self.drainSoftEvents()
                self.consumePendingDeepLink()
            }
        }
    }
}
