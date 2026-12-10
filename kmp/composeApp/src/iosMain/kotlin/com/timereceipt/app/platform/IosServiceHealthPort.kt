package com.timereceipt.app.platform

/**
 * iOS 服务健康端口（K7 · iosMain actual）。
 *
 * ★ iOS 没有「无障碍服务被系统冻结」这回事，「服务还活着吗」在 iOS 上等价于
 *   「Screen Time 监控还通不通」：
 *   - serviceConnected = 授权已批准 **且** Swift 宿主在位（宿主在位 = 事件有人转交）；
 *   - lastHeartbeatMs = 最近一次**阈值回调**的时刻（K6 的扩展写 ios.last_threshold_at），
 *     它是落盘的，进程死了就不会再更新 —— 与 Android 的心跳语义一致。
 *
 * ★ isXiaomiDevice 恒为 false：iOS 没有厂商自启动那套东西。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosServiceHealthPort : ServiceHealthPort {

    override fun serviceConnected(): Boolean {
        val approved = IosAppGroup.string(IosAppGroup.KEY_AUTHORIZATION) == "approved"
        return approved && ComposeAppBridge.host != null
    }

    override fun lastHeartbeatMs(): Long = IosAppGroup.long(IosAppGroup.KEY_LAST_THRESHOLD_AT)

    override fun isXiaomiDevice(): Boolean = false
}
