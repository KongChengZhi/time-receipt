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
 * ⚠️ 未验证：Kotlin/Native 的 UIApplication 签名（openURL / openSettingsURLString）
 *   在本机无法编译核对，需在 Mac 上过一遍。
 */
internal object IosAppSettings {

    /**
     * 打开本应用的设置页。
     *
     * @return true = 已发起跳转（不代表用户到了那一页）；false = 打不开。
     */
    fun openAppSettings(): Boolean {
        val url = NSURL.URLWithString(UIApplication.openSettingsURLString) ?: return false
        UIApplication.sharedApplication.openURL(url, options = emptyMap(), completionHandler = null)
        return true
    }
}
