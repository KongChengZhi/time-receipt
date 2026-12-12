package com.timereceipt.app.platform

import platform.UIKit.UIAccessibilityIsReduceMotionEnabled

/**
 * 系统「减少动态效果」开关（K7 · iosMain）。
 *
 * ★ iOS 对应 Android 的 Settings.Global.ANIMATOR_DURATION_SCALE：
 *   开了「减弱动态效果」就**关掉**本应用的动效（第三轮的动效总开关）。
 *
 * ★ 为什么用 C 函数而不是 `UIAccessibility.isReduceMotionEnabled`：
 *   ObjC 侧**没有 `UIAccessibility` 这个类**（它只是 Swift 的一层壳）。
 *   ObjC 头文件（UIAccessibility.h:455）给的是 C 函数：
 *     UIKIT_EXTERN BOOL UIAccessibilityIsReduceMotionEnabled(void) API_AVAILABLE(ios(8.0));
 *   Kotlin/Native 把 C 函数映射成同包下的顶层函数 → 需要显式 import。
 *   run #10 的 "Unresolved reference 'UIAccessibility'" 就是 import 失败。
 */
internal object IosSystemMotion {

    /** 动效是否允许播放（系统没有开「减弱动态效果」才播）。 */
    fun motionEnabled(): Boolean = !UIAccessibilityIsReduceMotionEnabled()
}
