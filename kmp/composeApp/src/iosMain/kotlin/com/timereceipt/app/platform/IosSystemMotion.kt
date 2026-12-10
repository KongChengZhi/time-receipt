package com.timereceipt.app.platform

import platform.UIKit.UIAccessibility

/**
 * 系统「减少动态效果」开关（K7 · iosMain）。
 *
 * ★ iOS 对应 Android 的 Settings.Global.ANIMATOR_DURATION_SCALE：
 *   开了「减弱动态效果」就**关掉**本应用的动效（第三轮的动效总开关）。
 *
 * ⚠️ 未验证：UIAccessibility.isReduceMotionEnabled 在 Kotlin/Native 的属性名
 *   需在 Mac 上编译核对（与 IosAppSettings 一样，属于 UIKit 接触面）。
 */
internal object IosSystemMotion {

    /** 动效是否允许播放（系统没有开「减弱动态效果」才播）。 */
    fun motionEnabled(): Boolean = !UIAccessibility.isReduceMotionEnabled
}
