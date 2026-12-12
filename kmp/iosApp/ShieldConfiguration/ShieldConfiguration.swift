import ManagedSettings
import ManagedSettingsUI
import UIKit
import Foundation

/// 屏蔽配置扩展（ShieldConfigurationDataSource）—— **形态 2 的系统卡片**。
///
/// ★ Shield 官方字段固定（官方文档）：
/// `init(backgroundBlurStyle:backgroundColor:icon:title:subtitle:primaryButtonLabel:primaryButtonBackgroundColor:secondaryButtonLabel:)`
/// - **最多两枚按钮**、**无自定义视图**、**无输入框** →
///   形态 2 在 iOS 上能表达的就是「两行字 + 两枚按钮」：
///   title = 目标或时段短语，subtitle = 时段短语（+ 目标提示），按钮 = 继续 / 先记一下；
/// - 文案**真源在 Kotlin**（commonMain 的 `InterceptionContentPolicy.decide()`）→
///   主 App 把算好的内容写进 App Group（`ios.soft.content`），本扩展**只渲染，不拼文案**。
///
/// ★ 本回调本身就是 iOS 上的「**进入被管控应用**」信号：
///   系统只在用户**试图打开被 shield 的应用**时才回调 `configuration(shielding:)`
///   → 这里也是「弹了几次」计数的落点（iOS 上数不到「用户进过几次」，只能数弹卡次数）。
///
/// ★ 注意：本类名 `ShieldConfiguration` 与 ManagedSettingsUI 的结构体 **同名**，
///   所以返回类型与 Label 必须写成限定名 `ManagedSettingsUI.ShieldConfiguration`。
final class ShieldConfiguration: ShieldConfigurationDataSource {

    override func configuration(shielding application: Application) -> ManagedSettingsUI.ShieldConfiguration {
        // ★ `application.token` 是 **optional**（Application 可以只按 bundle id 构造 → 没有 token），
        //   必须先拆包再用（与 ShieldAction 的写法一致）。
        //   真机 SDK 编译错误：value of optional type 'ApplicationToken?' must be unwrapped。
        guard let token = application.token else {
            return makeConfiguration(appLabel: application.localizedDisplayName)
        }
        // 「进入被管控应用」计数（每 App 一个）。
        // ★ 系统**每次**进入被 shield 的 App 都会回调这里 → 这就是 iOS 上的「进入次数」。
        if let index = MonitorPlan.load()?.index(ofToken: token) {
            SoftCounters.bumpEntries(index: index)
            // ★ 弹卡时刻（2026-12-12 新增）：**只作数据留存，不参与屏蔽判定**
            //   （决策 2：iOS 上没有「弹卡冷却」——只有撤盾一条路，而盾只能整点槽位重装）。
            //   与 Android 侧「上次成功弹出小票的时刻」同义 → 便于跨端比对同一时刻。
            SoftCounters.markShown(index: index, atMs: Int(Date().timeIntervalSince1970 * 1000))
            // 若 Kotlin 写的规则说「已经不该再打扰」（划走达上限且仍在静默期内）
            // → **撤盾**：这一次卡片已经要显示了，但**下一次进入就不会再弹**。
            if SoftArming.isBlockedNow(index: index) {
                SoftArming.unshield(token: token)
            }
        }
        return makeConfiguration(appLabel: application.localizedDisplayName)
    }

    override func configuration(shielding webDomain: WebDomain) -> ManagedSettingsUI.ShieldConfiguration {
        // 网站被管控时走同一套内容（iOS 上网站选择也用同一套 token 机制）。
        return makeConfiguration(appLabel: nil)
    }

    // MARK: - 渲染

    /// 用 App Group 里的最新内容拼出系统卡片。
    private func makeConfiguration(appLabel: String?) -> ManagedSettingsUI.ShieldConfiguration {
        let content = SharedState.shared.readCodable(
            SoftShieldRequest.self,
            forKey: TimeReceiptGroup.softContentKey
        )
        // Kotlin 还没写过内容（App 装完没跑过）→ 用 Swift 侧的 L1 镜像兜底，别显示空卡。
        let fallback = SoftCopy.fallbackContent(hourOfDay: ShieldConfiguration.hourOfDay())
        let title = content?.title ?? fallback.title
        var subtitle = content?.body ?? fallback.body
        if content == nil, let appLabel = appLabel, !appLabel.isEmpty {
            // 兜底时把应用名带上（Kotlin 的内容里没有应用名这一层）。
            subtitle = subtitle + "\n" + appLabel
        }

        return ManagedSettingsUI.ShieldConfiguration(
            backgroundBlurStyle: .systemMaterial,
            backgroundColor: ShieldPalette.paper,
            icon: nil,
            title: ManagedSettingsUI.ShieldConfiguration.Label(text: title, color: ShieldPalette.ink),
            subtitle: ManagedSettingsUI.ShieldConfiguration.Label(text: subtitle, color: ShieldPalette.inkMuted),
            // 主按钮 = 「继续」（划走）→ 墨色底；形态 2 没有「欠账」语义，
            //   所以**不用** accent 红（红只留给额度/欠账语义）。
            primaryButtonLabel: ManagedSettingsUI.ShieldConfiguration.Label(text: "继续", color: ShieldPalette.paper),
            primaryButtonBackgroundColor: ShieldPalette.ink,
            secondaryButtonLabel: ManagedSettingsUI.ShieldConfiguration.Label(text: "先记一下", color: ShieldPalette.ink)
        )
    }

    /// 当前本地小时（兜底文案要用）。
    private static func hourOfDay() -> Int {
        var calendar = Calendar(identifier: .gregorian)
        calendar.timeZone = TimeZone.current
        return calendar.component(.hour, from: Date())
    }
}

/// Shield 用的颜色（对齐 Kotlin 侧 `ReceiptPalette` 的**浅色**值）。
///
/// ★ 说明：Shield 无法可靠得知系统深浅色，这里统一用浅色票面；
///   深色模式下的观感未验证（真机再定）。
enum ShieldPalette {
    /// 纸色 `#FAF7F0`（与 Kotlin `ReceiptPalette.paper` 浅色值一致）。
    static let paper = UIColor(
        red: 0xFA / 255.0,
        green: 0xF7 / 255.0,
        blue: 0xF0 / 255.0,
        alpha: 1.0
    )
    /// 墨色 `#211F1C`。
    static let ink = UIColor(
        red: 0x21 / 255.0,
        green: 0x1F / 255.0,
        blue: 0x1C / 255.0,
        alpha: 1.0
    )
    /// 淡墨 `#6B655C`。
    static let inkMuted = UIColor(
        red: 0x6B / 255.0,
        green: 0x65 / 255.0,
        blue: 0x5C / 255.0,
        alpha: 1.0
    )
    /// 欠账红 `#9B2F25`（**形态 2 不用**：红色只留给「额度 / 欠账」语义）。
    static let accent = UIColor(
        red: 0x9B / 255.0,
        green: 0x2F / 255.0,
        blue: 0x25 / 255.0,
        alpha: 1.0
    )
}
