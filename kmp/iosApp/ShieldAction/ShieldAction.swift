import ManagedSettings
import FamilyControls
import Foundation

/// 屏蔽动作扩展（ShieldActionDelegate）—— **形态 2：继续 / 先记一下**。
///
/// ★★ **软拦截的生命周期（本文件是核心）**：
/// ```
/// 盾常驻（用户勾选应用时安装）
///   → 用户进入被管控 App → 系统弹卡片（ShieldConfiguration 渲染）
///   → 用户点「继续」/「先记一下」
///        · 只放行**这一次**（completionHandler(.close) = 系统关闭被管控 App）
///        · **盾保留** → 下次进入**还会弹**（这正是形态 2 的研究假设）
///   → 只有「不该再打扰」时（Kotlin 的 shouldShow 判定）才**撤盾**
/// ```
/// ★★ **红线（形态 1 的旧实现踩过）**：
///   划走时**绝不能**把 token 从 `store.shield.applications` 里拿掉 ——
///   拿掉之后系统**根本不会再弹卡片**，用户就变成了「每小时第一次进入时停一下，
///   之后随便进」→ 「弹了多少次 / 划走率」这两个主指标被系统性稀释。
/// ★ 撤盾只发生在「不该再打扰」时：`SoftArming.unshield(token:)`。
/// ★ `.close` 的官方语义是「关闭触发屏蔽的那个 App」= iOS 上唯一能做到的
///   「这一次放行」（系统没有「穿透到下面」的选项）。
/// ★ 事件不直接给 Kotlin：扩展里没有 ComposeApp.framework → 写 App Group 队列 +
///   Darwin 通知 → 主 App drain → KotlinBridge → ComposeAppBridge.onSoftEvent。
final class ShieldAction: ShieldActionDelegate {

    override func handle(
        action: ManagedSettings.ShieldAction,
        for application: ApplicationToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        handleAction(action, token: application, completionHandler: completionHandler)
    }

    override func handle(
        action: ManagedSettings.ShieldAction,
        for webDomain: WebDomainToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        // 网站 / 类别被管控：拿不到单个 App token → 整体放行这一次（盾保留）。
        handleAction(action, token: nil, completionHandler: completionHandler)
    }

    override func handle(
        action: ManagedSettings.ShieldAction,
        for category: ActivityCategoryToken,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        handleAction(action, token: nil, completionHandler: completionHandler)
    }

    // MARK: - 动作分派

    private func handleAction(
        _ action: ManagedSettings.ShieldAction,
        token: ApplicationToken?,
        completionHandler: @escaping (ShieldActionResponse) -> Void
    ) {
        switch action {
        case .primaryButtonPressed:
            // 「继续」= 划走：放行**这一次**，**盾保留**。
            record(kind: .dismissed, token: token)
            unshieldIfBlocked(token: token)
            // `.close`：系统关闭被管控 App = 这一次放行；盾不动 → 下次进入还会弹。
            completionHandler(.close)
        case .secondaryButtonPressed:
            // 「先记一下」：同样只放行这一次（盾保留），记事件 + 回主 App 写计划。
            record(kind: .recordPlan, token: token)
            unshieldIfBlocked(token: token)
            completionHandler(.close)
            // ★ **这里不能 open(url)**：`ShieldActionDelegate` 继承 `NSObject`，
            //   不是 `NSExtensionContextProvider` → 扩展里**没有 `extensionContext`**
            //   （真机 SDK 直接报 "cannot find 'extensionContext' in scope"）。
            //   ★ 等价做法：把「要打开的深链」写进 App Group → 主 App 回到前台时取走并打开
            //   （见 ScreenTimeCoordinator.consumePendingDeepLink）；
            //   事件本身仍由 record() 写入队列 + Darwin 通知 → 主 App 转交 Kotlin。
            if let url = DeepLink.planURL(appId: appIdOf(token)) {
                SharedState.shared.setPendingDeepLink(url)
            }
        default:
            // 次级菜单项（官方还有 submenu 相关 action）→ 系统不需要额外动作。
            completionHandler(.none)
        }
    }

    // MARK: - 撤盾（只在「不该再打扰」时）

    /// 按 **Kotlin 写下的规则参数 + 本地真值计数** 复查一次：
    /// 现在该不该把这个 App 撤盾（不再打扰）。
    ///
    /// ★ 划走**本身不撤盾**；只有规则命中（连续划走达上限 / 无计划且进入次数达标）才撤。
    private func unshieldIfBlocked(token: ApplicationToken?) {
        guard let token = token else { return }
        guard let index = MonitorPlan.load()?.index(ofToken: token) else { return }
        guard SoftArming.isBlockedNow(index: index) else { return }
        SoftArming.unshield(token: token)
    }

    // MARK: - 记事件

    /// 记一次软拦截事件（扩展 → App Group 队列 → 主 App → Kotlin）。
    private func record(kind: SoftEvent.Kind, token: ApplicationToken?) {
        let now = Int(Date().timeIntervalSince1970 * 1000)
        var index: Int?
        var appLabel: String?
        if let token = token {
            index = MonitorPlan.load()?.index(ofToken: token)
            appLabel = Application(token: token).localizedDisplayName
        }
        if let index = index, kind == .dismissed {
            // 连续划走 +1（达到 Kotlin 写的 limit 就撤盾）。
            SoftCounters.bumpDismissals(index: index)
            SoftCounters.markDismissed(index: index, atMs: now)
        }
        let tone = SharedState.shared.readCodable(
            SoftShieldRequest.self,
            forKey: TimeReceiptGroup.softContentKey
        )?.tone
        SoftEventQueue.enqueue(
            SoftEvent(
                kind: kind,
                appId: appIdOf(token),
                appLabel: appLabel,
                atMs: now,
                tone: tone
            )
        )
        DarwinNotify.post(DarwinNotify.softEvent)
    }

    /// token → 占位应用 id（"ios.app.<下标>"；与 Kotlin 侧的 managedPackages 同口径）。
    private func appIdOf(_ token: ApplicationToken?) -> String? {
        guard let token = token, let index = MonitorPlan.load()?.index(ofToken: token) else { return nil }
        return "ios.app.\(index)"
    }
}
