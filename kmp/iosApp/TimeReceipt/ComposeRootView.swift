import SwiftUI
// ★ K8 修：模块名是 **ComposeApp**（composeApp/build.gradle.kts 的 framework baseName）；
//   `ComposeUIViewController` 是 Compose Multiplatform 的 **Kotlin 侧 API 名**，
//   不是 Swift 可 import 的模块 → 原来这行会让 Mac 上直接编译失败。
import ComposeApp

/// 把 Kotlin/Compose 的根界面包成 SwiftUI 可用的 View。
///
/// ★ 依赖 K7 在 `kmp/composeApp/src/iosMain/kotlin/com/timereceipt/app/MainViewController.kt`
///   暴露顶层函数 `MainViewController()`：
///   - Kotlin/Native 导出的 ObjC 符号：`MainViewControllerKt.MainViewController()`
///   - Swift 侧需 `import ComposeApp`（framework baseName = ComposeApp，见 composeApp/build.gradle.kts）
///
/// 若 K7 改了函数名 / 文件名，**只改本文件一行**（本文件是刻意留的单点收口）。
struct ComposeRootView: UIViewControllerRepresentable {

    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ uiViewController: UIViewController, context: Context) {
        // 无更新逻辑（Kotlin 侧自己驱动重组）。
    }
}
