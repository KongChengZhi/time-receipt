package com.timereceipt.app.platform

import platform.Foundation.NSURL
import platform.UIKit.UIApplication

/**
 * 跳「本应用设置页」（K7 · iosMain · **唯一一处碰 UIKit 的文件**）。
 *
 * ★ 为什么单独一个文件：UIKit 的调用在 Windows 上无法编译验证，
 *   把它隔离出来，真机上一旦编译不过，改动面只有这一处。
 *
 * ★ 能力边界：
 *   - iOS **没有**公开的「跳到屏幕使用时间设置页」的 URL（App-prefs: 是私有 API，不能用），
 *     所以 Screen Time 那一项只能返回 false；
 *   - 能做的只有跳本应用的设置页（通知授权在这里）。
 *
 * ★ 为什么不用 `UIApplication.openSettingsURLString`：
 *   这个成员在 **ObjC 头文件里根本不存在** —— 它只是 Swift 侧给全局常量
 *   `UIApplicationOpenSettingsURLString`（UIApplication.h:527，`NSString *const`）
 *   套的一层壳。Kotlin/Native 只认 ObjC 头文件 → run #10 报
 *   "Unresolved reference 'openSettingsURLString'"。
 *   该常量的值恒为 "app-settings:"，这里直接用字面值。
 */
internal object IosAppSettings {

    /** 与 ObjC 常量 `UIApplicationOpenSettingsURLString` 同值（"app-settings:"）。 */
    private const val SETTINGS_URL = "app-settings:"

    /**
     * 打开本应用的设置页。
     *
     * @return true = 已发起跳转（不代表用户到了那一页）；false = 打不开。
     */
    fun openAppSettings(): Boolean {
        val url = NSURL.URLWithString(SETTINGS_URL) ?: return false
        // options 的类型是 `Map<Any?, *>`（ObjC: NSDictionary<UIApplicationOpenExternalURLOptionsKey, id> *；
        // Kotlin/Native 不保留 ObjC 轻量泛型，键退化成 Any?），值类型是星投影
        // → 空 map 必须显式给出 K/V，否则报
        // "Cannot infer type for type parameter 'V'"（run #10 实测）。
        UIApplication.sharedApplication.openURL(
            url,
            options = emptyMap<Any?, Any>(),
            completionHandler = null
        )
        return true
    }
}
