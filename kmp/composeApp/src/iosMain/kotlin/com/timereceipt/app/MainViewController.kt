package com.timereceipt.app

import androidx.compose.ui.window.ComposeUIViewController
import com.timereceipt.app.platform.IosHostRuntime
import com.timereceipt.app.platform.IosSoftRuntime
import com.timereceipt.app.platform.PlatformInit
import com.timereceipt.app.ui.ReceiptApp
import com.timereceipt.app.ui.ReceiptThemeRoot
import platform.UIKit.UIViewController

/**
 * iOS 宿主入口（K7 · iosMain）。
 *
 * ★ 导出名：顶层函数 MainViewController() 落在 MainViewController.kt 里 →
 *   Kotlin/Native 导出的 ObjC 类名是 **MainViewControllerKt**，
 *   所以 Swift 侧写 MainViewControllerKt.MainViewController()
 *   （K6 的 kmp/iosApp/TimeReceipt/ComposeRootView.swift 已按这个写，符号对得上）。
 *
 * ★ 装配顺序（与 Android 的 MainActivity 一致）：
 *   1. PlatformInit.initialize()：注入本地时区偏移（单据号 / 时钟 / 票尾落款要用），
 *      必须在建视图控制器之前；
 *   2. IosHostRuntime.shared：组装数据层 + 平台接缝 + ViewModel + 提醒协调器；
 *   3. ComposeUIViewController { ReceiptThemeRoot { ReceiptApp(...) } }。
 *
 * ⚠️ 本文件在 Windows 上不会被编译（iOS target 由 hostIsMac 守卫），未验证。
 */
fun MainViewController(): UIViewController {
    // 1) 本地时区（东八区 = 480）
    PlatformInit.initialize()

    // 2) 宿主装配（幂等：多次调用复用同一个 ViewModel）
    val runtime = IosHostRuntime.shared

    // 2.1) 形态 2 · 软拦截运行时：把 Kotlin 算好的内容写进 App Group，
    //      并接上 Swift 回流的软拦截事件（用户在 Shield 上按了按钮）。
    IosSoftRuntime.shared.start()

    // 3) Compose 根界面
    return ComposeUIViewController {
        ReceiptThemeRoot {
            ReceiptApp(
                vm = runtime.viewModel,
                onRequestNotification = { runtime.requestNotificationAuthorization() }
            )
        }
    }
}
