import SwiftUI
// ★ 2026-12-12 修：`ComposeUIViewController` 是 Compose Multiplatform 的
//   **Kotlin 侧 API 名**（androidx.compose.ui.window.ComposeUIViewController），
//   **不是 Swift 可 import 的模块** → 真机 SDK 直接报 "no such module 'ComposeUIViewController'"。
//   本文件只用到本 target 内的 `ComposeRootView()`（SwiftUI View），
//   真正需要 Kotlin 符号的是 `ComposeRootView.swift`，它 import 的是 `ComposeApp`（framework baseName）。
//   K8 当年改了 ComposeRootView.swift，漏了这个文件。
import FamilyControls

/// 时间小票 · iOS 主 App 入口。
///
/// 职责分工：
/// - **Swift**：Screen Time 授权、系统选择器、监控排程、Shield 拦截、通知、深链路由；
/// - **Kotlin/Compose**（commonMain）：全部界面与业务判定（账本、额度、换算、文案）。
///
/// ⚠️ iOS 编译 / 签名 / 真机行为**均未验证**（需 Mac + family-controls entitlement）。
@main
struct TimeReceiptApp: App {

    @StateObject private var coordinator = ScreenTimeCoordinator.shared
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            ComposeRootView()
                .ignoresSafeArea(.keyboard)
                // 系统应用选择器（SwiftUI 版；官方 familyActivityPicker 修饰符）。
                .familyActivityPicker(
                    isPresented: $coordinator.showPicker,
                    selection: $coordinator.selection
                )
                .onAppear {
                    // 启动序列（授权 / 通知 / 观察扩展事件 / drain）。
                    coordinator.start()
                }
                .onOpenURL { url in
                    coordinator.handleDeepLink(url)
                }
        }
        .onChange(of: scenePhase) { phase in
            switch phase {
            case .active:
                coordinator.becameActive()
            default:
                break
            }
        }
    }
}
