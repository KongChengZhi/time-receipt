import Foundation
import UserNotifications

/// 小票通知（iOS actual 的 Swift 侧实现）。
///
/// 与 Android 等价（统筹方案 §3）：
/// - 通知类别 `receipt`，两枚按钮：**撕票** / **退货**（文案由 Kotlin 算好传进来）；
/// - 通知 id 固定 `2001`（与 Kotlin 的 `NotificationPort.DEFAULT_NOTIFICATION_ID` 一致），
///   同一时刻只有一条待处理提醒；
/// - 强提醒在 iOS 后台**不可循环重发** → 一次性（与 Android 的 30 秒重发有差异，见 BRIDGE.md）。
///
/// ★ 按钮点击的处理：
/// - 撕票 → 记下「去撕票页」的决策（App Group）→ **iOS 上后台通知 action 无法拉起前台 UI**，
///   因此用户点通知**正文**回到主 App 时才进撕票页（Android 是直接拉起 Activity，差异见 BRIDGE.md）；
/// - 退货 → 记下退货决策 → 主 App 转交 Kotlin 写退货单。
public final class NotificationBridge: NSObject, UNUserNotificationCenterDelegate {

    public static let shared = NotificationBridge()

    /// 通知类别 id（撕票 / 退货 两枚按钮）。
    public static let categoryIdentifier = "com.timereceipt.app.RECEIPT"
    /// 撕票按钮 action id（与 Kotlin 侧约定）。
    public static let creditActionIdentifier = "com.timereceipt.app.ACTION_CREDIT"
    /// 退货按钮 action id。
    public static let refundActionIdentifier = "com.timereceipt.app.ACTION_REFUND"
    /// 通知 request id（= NotificationPort.DEFAULT_NOTIFICATION_ID = 2001）。
    public static let notificationIdentifier = "2001"

    /// Kotlin 侧注入的按钮点击回调（由 KotlinBridge 设置）。
    public var onCredit: (() -> Void)?
    public var onRefund: (() -> Void)?

    /// 通知权限是否已授予（缓存值；`getNotificationSettings` 是异步的）。
    private var authorized = false

    private override init() {
        super.init()
    }

    /// 启动：注册类别 + 设为通知中心 delegate + 请求通知权限。
    public func start() {
        let center = UNUserNotificationCenter.current()
        center.delegate = self
        registerCategories(creditLabel: "撕票", refundLabel: "退货")
        requestAuthorization()
        refreshAuthorization()
    }

    /// 请求通知授权（UN 授权框）。
    ///
    /// ★ K8 补：Kotlin 侧界面的「去授权」按钮会经 ComposeAppHost.requestNotificationAuthorization()
    ///   调到这里（BRIDGE.md §3.1）。
    ///
    /// ★ 授权是**异步**的：用户在系统弹框里回答后，结果写回 App Group
    ///   （ios.notification_permission = "granted" / "denied"），
    ///   Kotlin 侧靠轮询读到（BRIDGE.md §5.2）——**不假装弹完就已有结果**。
    /// ★ iOS 只在**第一次**弹框；用户拒过之后 requestAuthorization 立刻回调 false，
    ///   要改只能去系统设置页（这与 Android 的「永久拒绝」语义一致）。
    public func requestAuthorization() {
        UNUserNotificationCenter.current().requestAuthorization(
            options: [.alert, .sound, .badge]
        ) { [weak self] granted, _ in
            // 权限结果只影响「能不能发」，不改变拦截页能力（对齐 Android：拦截页不依赖通知权限）。
            guard let self else { return }
            self.authorized = granted
            SharedState.shared.setString(
                granted ? "granted" : "denied",
                forKey: TimeReceiptGroup.notificationPermissionKey
            )
        }
    }

    /// 刷新通知权限缓存。
    ///
    /// ★ K8 补：把**已决定**的状态同步回 App Group（Kotlin 侧靠它显示「已授权 / 已拒绝」）。
    ///   .notDetermined（还没问过）**不写** —— 否则会和 requestAuthorization 的回调抢写，
    ///   把用户刚同意的结果覆盖成「未决定」。
    public func refreshAuthorization() {
        UNUserNotificationCenter.current().getNotificationSettings { [weak self] settings in
            let status = settings.authorizationStatus
            let ok = status == .authorized || status == .provisional || status == .ephemeral
            self?.authorized = ok
            switch status {
            case .authorized, .provisional, .ephemeral:
                SharedState.shared.setString(
                    "granted",
                    forKey: TimeReceiptGroup.notificationPermissionKey
                )
            case .denied:
                SharedState.shared.setString(
                    "denied",
                    forKey: TimeReceiptGroup.notificationPermissionKey
                )
            default:
                break
            }
        }
    }

    /// 注册通知类别（两枚按钮）。
    public func registerCategories(creditLabel: String, refundLabel: String) {
        let credit = UNNotificationAction(
            identifier: NotificationBridge.creditActionIdentifier,
            title: creditLabel,
            options: []
        )
        let refund = UNNotificationAction(
            identifier: NotificationBridge.refundActionIdentifier,
            title: refundLabel,
            options: []
        )
        let category = UNNotificationCategory(
            identifier: NotificationBridge.categoryIdentifier,
            actions: [credit, refund],
            intentIdentifiers: [],
            options: []
        )
        UNUserNotificationCenter.current().setNotificationCategories([category])
    }

    /// 发一条小票通知。
    ///
    /// - Parameters:
    ///   - title: 标题（Kotlin 的 `domain/ReminderTitles` 算好）。
    ///   - body: 正文（规格 §5 模板）。
    ///   - subText: 折叠态补充提示（可空）。
    ///   - graceMinutes: 撕票的赊账时长（带到撕票页）。
    ///   - creditLabel / refundLabel: 两枚按钮文案。
    /// - Returns: true = 已提交；false = 平台不可用（**不假装成功**）。
    @discardableResult
    public func post(
        title: String,
        body: String,
        subText: String?,
        graceMinutes: Int,
        creditLabel: String,
        refundLabel: String
    ) -> Bool {
        let center = UNUserNotificationCenter.current()

        let content = UNMutableNotificationContent()
        content.title = title
        content.body = body
        if let subText, !subText.isEmpty {
            content.subtitle = subText
        }
        content.categoryIdentifier = NotificationBridge.categoryIdentifier
        content.userInfo = [
            "grace": graceMinutes,
            "notificationId": NotificationBridge.notificationIdentifier
        ]
        // 立即投递（nil trigger = 立刻）。
        let request = UNNotificationRequest(
            identifier: NotificationBridge.notificationIdentifier,
            content: content,
            trigger: nil
        )

        let submit = {
            self.registerCategories(creditLabel: creditLabel, refundLabel: refundLabel)
            center.add(request) { error in
                if let error {
                    NSLog("[TimeReceipt] 通知提交失败：\(error.localizedDescription)")
                }
            }
        }

        // ★ 权限判定是异步的（`getNotificationSettings`），所以：
        //   - 缓存里已知「已授权」→ 直接发，返回 true；
        //   - 缓存里未知 / 未授权 → 先异步查一次，**查到已授权照样发**
        //     （绝不因为一次异步判定就把用户的提醒静默丢掉），
        //     但此刻返回值给「false / 未确认」（不假装成功）。
        if authorized {
            submit()
            return true
        }
        center.getNotificationSettings { [weak self] settings in
            let status = settings.authorizationStatus
            let ok = status == .authorized || status == .provisional || status == .ephemeral
            self?.authorized = ok
            if ok {
                submit()
            }
        }
        return false
    }

    /// 取消通知（撕票 / 退货后撤通知）。
    public func cancel(notificationId: String = NotificationBridge.notificationIdentifier) {
        let center = UNUserNotificationCenter.current()
        center.removePendingNotificationRequests(withIdentifiers: [notificationId])
        center.removeDeliveredNotifications(withIdentifiers: [notificationId])
    }

    /// 取消通知（**数字** id 版本；Kotlin 侧的通知 id 是 Int）。
    ///
    /// ★ UN 的通知标识是字符串，本 App 固定用 "2001"（= Kotlin 的
    ///   NotificationPort.DEFAULT_NOTIFICATION_ID = 2001）→ String(2001) == "2001"，
    ///   两端对得上。
    /// ★ 传了不认识的 id → 撤不掉（UN 不报错）→ 返回 false，**不假装撤成功**。
    @discardableResult
    public func cancel(notificationId: Int) -> Bool {
        let identifier = String(notificationId)
        guard identifier == NotificationBridge.notificationIdentifier else { return false }
        cancel(notificationId: identifier)
        return true
    }

    // MARK: - UNUserNotificationCenterDelegate

    public func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        willPresent notification: UNNotification,
        withCompletionHandler completionHandler: @escaping (UNNotificationPresentationOptions) -> Void
    ) {
        // App 在前台时也把提醒显示出来（Android 同口径：不切屏、不抢焦点，只出横幅）。
        completionHandler([.banner, .sound, .list])
    }

    public func userNotificationCenter(
        _ center: UNUserNotificationCenter,
        didReceive response: UNNotificationResponse,
        withCompletionHandler completionHandler: @escaping () -> Void
    ) {
        defer { completionHandler() }
        switch response.actionIdentifier {
        case NotificationBridge.creditActionIdentifier:
            // iOS 限制：后台 action 不能拉起前台 UI → 记下决策，等用户回到主 App 再进撕票页。
            let grace = (response.notification.request.content.userInfo["grace"] as? Int) ?? 5
            SharedState.shared.putPendingDecision(
                PendingDecision(
                    kind: .tearToNotePage,
                    graceMinutes: grace,
                    atMs: Int(Date().timeIntervalSince1970 * 1000)
                )
            )
            DarwinNotify.post(DarwinNotify.shieldDecision)
            onCredit?()
        case NotificationBridge.refundActionIdentifier:
            SharedState.shared.putPendingDecision(
                PendingDecision(
                    kind: .refund,
                    graceMinutes: 0,
                    atMs: Int(Date().timeIntervalSince1970 * 1000)
                )
            )
            DarwinNotify.post(DarwinNotify.shieldDecision)
            onRefund?()
        default:
            // 点正文（默认 action）→ 不做特殊处理；主 App 起来后按 pendingDecision 路由。
            break
        }
    }
}
