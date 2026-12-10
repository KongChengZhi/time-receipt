import Foundation
import ComposeApp

/// Swift ↔ Kotlin 桥接的**唯一收口**。
///
/// ★ 契约详见 `kmp/iosApp/BRIDGE.md`（本文件严格按该契约实现）。
///   若 K7 的导出符号与契约不一致，**只改本文件**，其余 Swift 文件不用动。
///
/// ── 方向一 · Swift → Kotlin（事件上报；Kotlin 侧实现并转成 actuals 的调用）
///   全部是「一个 JSON 字符串参数」的 ObjC 方法（选择器恒为 `name:`）：
///   - `onUsageThreshold(json: String)`
///   - `onSelectionChanged(json: String)`
///   - `onCreditDecision(json: String)`
///   - `onRefundDecision(json: String)`
///   - `openCreditPage(json: String)`
///   - `onSoftEvent(json: String)`                  ← 形态 2 补
///
/// ── 方向二 · Kotlin → Swift（能力请求；Swift 实现 ObjC 协议 `ComposeAppHost`）
///   - `showShield(json: String) -> Bool`
///   - `postNotification(json: String) -> Bool`
///   - `presentPicker()`
///   - `requestAuthorization()`
///   - `removeShield()`
///   - `openCreditPage(json: String)`
///   - `cancelNotification(json: String) -> Bool`   ← K8 补
///   - `requestNotificationAuthorization()`          ← K8 补
///   - `openSettings(json: String) -> Bool`          ← K8 补
///   - `showSoftShield(json: String) -> Bool`        ← 形态 2 补
///
/// ★ 共 **10 个方法**，与 Kotlin 侧 `ComposeAppHost` 接口**逐个对应**
///   （K8 补了 3 个：撤通知 / 请求通知授权 / 跳系统设置页；
///    形态 2 补了 1 个：软拦截上盾）。
///   多一个少一个 → `ComposeAppHost` 协议不满足 → **编译失败**。
public final class KotlinBridge {

    public static let shared = KotlinBridge()

    /// Kotlin 侧注入的能力宿主（主 App 启动时注册）。
    public var host: ComposeAppHost?

    private init() {}

    // MARK: - 方向一：Swift → Kotlin

    /// 到线事件（锚点 + 相对时长 + **到线源**）。
    ///
    /// ★ K8 补：`trigger` 是**到线源的权威信息**（"DAILY_LIMIT" / "SESSION_LIMIT"）。
    ///   iOS 上「今日额度」与「单笔限额」被近似成「当日累计达到该值」，两个阈值可能**同时**到达；
    ///   不带上它，Kotlin 侧只能靠 Policy 的判定顺序猜 → 会把 DAILY_LIMIT 误判成 SESSION_LIMIT。
    public func sendUsageThreshold(
        appId: String?,
        anchorMs: Int,
        elapsedMs: Int,
        trigger: String? = nil,
        appLabel: String? = nil
    ) {
        ComposeAppBridge.shared.onUsageThreshold(
            json: BridgePayloads.usageThreshold(
                appId: appId,
                anchorMs: anchorMs,
                elapsedMs: elapsedMs,
                trigger: trigger,
                appLabel: appLabel
            )
        )
    }

    /// 选择变更（token 不可读 → 只报占位标识）。
    public func sendSelectionChanged(appIds: [String]) {
        ComposeAppBridge.shared.onSelectionChanged(
            json: BridgePayloads.selectionChanged(appIds: appIds)
        )
    }

    /// 撕票决策（备注已在撕票页写好）。
    public func sendCreditDecision(note: String, graceMinutes: Int) {
        ComposeAppBridge.shared.onCreditDecision(
            json: BridgePayloads.creditDecision(note: note, graceMinutes: graceMinutes)
        )
    }

    /// 退货决策。
    public func sendRefundDecision(appId: String?) {
        ComposeAppBridge.shared.onRefundDecision(
            json: BridgePayloads.refundDecision(appId: appId)
        )
    }

    /// 去撕票页写备注（导航请求 → Kotlin 侧切页）。
    ///
    /// ★ 注意：Kotlin 侧实现本方法时**不得**再回调 host 的 `openCreditPage`（会自激）。
    public func sendOpenCreditPage(appId: String?, trigger: String?, graceMinutes: Int) {
        ComposeAppBridge.shared.openCreditPage(
            json: BridgePayloads.creditPage(appId: appId, trigger: trigger, graceMinutes: graceMinutes)
        )
    }

    /// **形态 2** · 软拦截事件（用户在 Shield 上按了按钮 → Kotlin）。
    public func sendSoftEvent(_ event: SoftEvent) {
        ComposeAppBridge.shared.onSoftEvent(
            json: BridgePayloads.softEvent(event)
        )
    }

    // MARK: - 方向二：Kotlin → Swift 的实现（协议 ComposeAppHost）

    /// 把 Kotlin 的请求接到 Swift 能力上。
    public func installHost() {
        if host == nil {
            host = TimeReceiptHost()
        }
        ComposeAppBridge.shared.host = host
    }
}

/// Kotlin 侧能力的 Swift 实现（对应 Kotlin 导出的 ObjC 协议 `ComposeAppHost`）。
///
/// ★ 协议由 K7 在 Kotlin 侧定义并导出（见 BRIDGE.md）；本类按契约实现。
///   协议方法**只有一个 String 参数** → ObjC 选择器恒为 `name:`
///   → Swift 侧恒为 `name(_ json: String)`，两侧不会漂。
final class TimeReceiptHost: NSObject, ComposeAppHost {

    /// 应用拦截（ManagedSettingsStore + Shield）。
    func showShield(json: String) -> Bool {
        ScreenTimeCoordinator.shared.applyShieldFromTicketJson(json)
    }

    /// 发一条小票通知。
    func postNotification(json: String) -> Bool {
        guard let data = json.data(using: .utf8),
              let request = try? JSONDecoder().decode(
                BridgePayloads.NotificationRequest.self,
                from: data
              )
        else { return false }
        return NotificationBridge.shared.post(
            title: request.title,
            body: request.body,
            subText: request.subText,
            graceMinutes: request.graceMinutes,
            creditLabel: request.creditLabel,
            refundLabel: request.refundLabel
        )
    }

    /// 呈现系统应用选择器。
    func presentPicker() {
        ScreenTimeCoordinator.shared.presentPicker()
    }

    /// 请求 Screen Time 授权（自我管理 .individual）。
    func requestAuthorization() {
        ScreenTimeCoordinator.shared.requestScreenTimeAuthorization()
    }

    /// 解除拦截（ManagedSettingsStore 的 shield 清空）。
    ///
    /// ★ K7 的 `InterceptionPresenter.remove(reason)` 必须调它：
    ///   iOS 的 Shield 就是「拦截」本身，不清空 = 用户一直被拦在门外。
    func removeShield() {
        ScreenTimeCoordinator.shared.removeShield()
    }

    /// 去撕票页写备注（转交 Kotlin 导航）。
    func openCreditPage(json: String) {
        guard let data = json.data(using: .utf8),
              let request = try? JSONDecoder().decode(
                BridgePayloads.CreditPageRequest.self,
                from: data
              )
        else { return }
        ScreenTimeCoordinator.shared.openCreditPage(
            appId: request.appId,
            trigger: request.trigger,
            graceMinutes: request.graceMinutes
        )
    }

    /// 撤掉一条已发出的通知（撕票 / 退货之后）。
    ///
    /// ★ K8 补：commonMain 的 ReminderCoordinator 在撕票 / 退货两条路径上都会调
    ///   `notifications.cancel(notificationId)`，iOS 侧以前是**空实现** →
    ///   那条小票提醒会一直留在通知中心（用户得自己划掉）。
    ///
    /// - Parameter json: `{"notificationId": 2001}`。
    /// - Returns: true = 已撤；false = 载荷非法或 id 不认识（**不假装撤成功**）。
    func cancelNotification(json: String) -> Bool {
        guard let data = json.data(using: .utf8),
              let request = try? JSONDecoder().decode(
                BridgePayloads.NotificationCancelRequest.self,
                from: data
              )
        else { return false }
        return NotificationBridge.shared.cancel(notificationId: request.notificationId)
    }

    /// 请求通知授权（UN 授权框）。
    ///
    /// ★ K8 补：iOS 的通知授权框只能由**宿主**发起（后台不能弹框），
    ///   所以 Kotlin 侧界面的「去授权」按钮经本方法绕一圈。
    ///   授权是异步的 → Swift 把结果写回 App Group，Kotlin 侧轮询读取。
    func requestNotificationAuthorization() {
        NotificationBridge.shared.requestAuthorization()
    }

    /// 跳系统设置页。
    ///
    /// ★ K8 补：iOS 上「屏幕使用时间」没有公开的跳转 URL → 该目标返回 false，
    ///   界面按契约显示降级文案；通知设置走 openNotificationSettingsURLString（iOS 16+）。
    ///
    /// - Parameter json: `{"target": "NOTIFICATION_SETTINGS"}`。
    func openSettings(json: String) -> Bool {
        guard let data = json.data(using: .utf8),
              let request = try? JSONDecoder().decode(
                BridgePayloads.OpenSettingsRequest.self,
                from: data
              )
        else { return false }
        return AppSettingsOpener.open(target: request.target)
    }

    /// **形态 2** · 软拦截（Screen Time Shield）。
    ///
    /// ★ 载荷：`{"title": "…", "body": "…", "tone": "GENTLE", "goalText": "…", "appIndex": 3}`
    ///   —— title / body 是 **Kotlin 算好的**（commonMain 的 InterceptionContentPolicy），
    ///   Swift 侧不拼文案。
    /// ★ 实现内部**先写 App Group 再上盾**（Shield 由系统托管，回调配置时才读内容）。
    func showSoftShield(json: String) -> Bool {
        ScreenTimeCoordinator.shared.applySoftShield(json)
    }
}
