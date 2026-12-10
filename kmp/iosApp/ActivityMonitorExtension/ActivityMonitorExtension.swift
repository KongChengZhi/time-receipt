import DeviceActivity
import FamilyControls
import ManagedSettings
import Foundation

/// 设备活动监控扩展（DeviceActivityMonitor）。
///
/// ★ **形态 2** 的职责（形态 1 的阈值路径保留但不再被排程）：
/// 1. `intervalDidStart` 命中**整点槽位**（[SoftSlots]）→ **上盾**
///    （`SoftArming.apply`：判定数据来自 Kotlin 写的 App Group 快照）；
/// 2. 上盾之后，用户进入被管控应用时由系统弹 Shield 卡片
///    （卡片内容 = Kotlin 算好的 `ios.soft.content`）；
/// 3. 用户点按钮 → ShieldAction 扩展撤盾 + 写事件队列 → 主 App 转交 Kotlin。
///
/// ★ 与 Android 的根本差异（BRIDGE.md §6）：
/// - iOS **没有前台检测**（没有公开的「应用进入前台」事件）→ 只能用整点槽位做节拍；
/// - 形态 1 的 `eventDidReachThreshold` **只回调一次**、**不给当前已用秒数** →
///   计时口径改为「锚点 T0 + 相对时间 now−T0」（形态 2 不统计时长，保留键位不破坏旧数据）。
final class ActivityMonitorExtension: DeviceActivityMonitor {

    override func intervalDidStart(for activity: DeviceActivityName) {
        super.intervalDidStart(for: activity)
        // ★ 形态 2：整点槽位开始 → **重新上盾**。
        //   上盾之后，用户一进入被管控应用，系统就会弹那张 Shield 卡片
        //   （ShieldConfiguration 扩展在系统回调配置时渲染内容）。
        //   判定数据（总开关 / 有无计划 / 划走上限）全部由 Kotlin 写进 App Group，
        //   本扩展只读不算（扩展里没有 Kotlin 运行时，见 BRIDGE.md §4.3）。
        if SoftSlots.isSoftSlot(activity) {
            // ★ 兜底重装盾（**不是弹卡节拍**）：盾常驻后，弹卡由系统的 shield 机制
            //   在「每次进入被管控 App」时触发；整点槽位只负责把可能被系统清掉的盾装回来。
            SoftArming.apply()
        }
        // 形态 1 遗留：记锚点 T0（形态 2 不统计时长，但键位保留，不破坏旧数据）。
        SharedState.shared.setInt(Self.nowMs(), forKey: TimeReceiptGroup.anchorT0Key)
    }

    override func intervalDidEnd(for activity: DeviceActivityName) {
        super.intervalDidEnd(for: activity)
        SharedState.shared.setInt(0, forKey: TimeReceiptGroup.anchorT0Key)
    }

    override func eventDidReachThreshold(
        _ event: DeviceActivityEvent.Name,
        activity: DeviceActivityName
    ) {
        super.eventDidReachThreshold(event, activity: activity)
        // ★ **形态 1 遗留路径**（AGENTS 规则 2：不删旧代码）。
        //   形态 2 不统计时长 → 主 App **不排阈值事件** → 这个回调不会触发；
        //   保留它是为了形态 1 的行为不被破坏（若将来恢复阈值监控即可直接用）。
        handleThreshold(event)
    }

    // MARK: - 阈值处理

    private func handleThreshold(_ event: DeviceActivityEvent.Name) {
        let now = Self.nowMs()

        // 总开关关了就不拦（规格 §14：总开关关闭 → 撤拦截、不写单、不放行）。
        guard SharedSettings.enabled else { return }

        // 宽限期内不拦（与 Android 的免打扰同口径）。
        let graceUntil = SharedState.shared.int(forKey: TimeReceiptGroup.graceUntilKey, default: 0)
        if graceUntil > 0, now < graceUntil { return }

        // 事件名形如 "app.<index>.daily" / "app.<index>.session"。
        let parts = event.rawValue.split(separator: ".")
        guard parts.count == 3, parts[0] == "app", let index = Int(parts[1]) else { return }
        let isDaily = parts[2] == "daily"

        // ★ 取 token **必须**用监控计划里的下标（Set 的跨进程顺序不稳定，见 MonitorPlan）。
        guard let plan = MonitorPlan.load(),
              let token = plan.token(at: index)
        else { return }

        let dailyLimit = SharedSettings.dailyLimitMinutes
        let sessionLimit = SharedSettings.sessionLimitMinutes
        let limitMinutes = isDaily ? dailyLimit : sessionLimit
        let trigger = isDaily ? "DAILY_LIMIT" : "SESSION_LIMIT"

        // 应用名：`Application.localizedDisplayName`（官方：`let localizedDisplayName: String?`）
        // —— 这是 iOS 上**唯一**可能拿到真实 App 名的地方（S1 风险的一部分缓解）。
        let appLabel = Application(token: token).localizedDisplayName

        // 锚点：监控区间起点（没有就用「现在 − 阈值时长」推算）。
        var anchorMs = SharedState.shared.int(forKey: TimeReceiptGroup.anchorT0Key, default: 0)
        let elapsedMs = Int64(limitMinutes) * 60_000
        if anchorMs <= 0 {
            anchorMs = now - Int(elapsedMs)
        }

        // 拼票面（规格 §5 模板的 Swift 镜像；主 App 起来后会用 Kotlin 的版本覆盖）。
        let payload = ReceiptCopy.composePayload(
            trigger: trigger,
            appLabel: appLabel,
            sessionSeconds: limitMinutes * 60,
            appTodaySeconds: limitMinutes * 60,
            dailyLimitMinutes: dailyLimit,
            sessionLimitMinutes: sessionLimit,
            unitsPerHour: SharedSettings.unitsPerHour,
            unitName: SharedSettings.unitName,
            subjectName: SharedSettings.subjectName,
            graceOptionsMinutes: SharedSettings.graceOptionsMinutes,
            atMs: now
        )
        SharedState.shared.writeCodable(payload, forKey: TimeReceiptGroup.ticketKey)

        // 直接应用拦截（主 App 不在也能拦；Android 是悬浮窗，iOS 只能是 Shield）。
        let store = ManagedSettingsStore()
        store.shield.applications = [token]
        SharedState.shared.writeCodable(
            [String(describing: token)],
            forKey: TimeReceiptGroup.shieldedAppsKey
        )

        // 记事件（主 App 转交 Kotlin 的 `UsageEventSink.onUsageTick`）。
        SharedState.shared.enqueue(
            PendingEvent(
                kind: .usageThreshold,
                appId: "ios.app.\(index)",
                appLabel: appLabel,
                trigger: trigger,
                anchorMs: anchorMs,
                elapsedMs: Int(elapsedMs),
                atMs: now
            )
        )
        SharedState.shared.setInt(now, forKey: TimeReceiptGroup.lastThresholdAtKey)
        DarwinNotify.post(DarwinNotify.usageThreshold)
    }

    // MARK: - 工具

    private static func nowMs() -> Int {
        Int(Date().timeIntervalSince1970 * 1000)
    }
}
