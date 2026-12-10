package com.timereceipt.app.platform

/**
 * iOS 消费追踪实现（K7 · iosMain actual）。
 *
 * ★ iOS 的事件模型（BRIDGE.md §4 / §6）：
 *   iOS 没有「前台检测」，也没有「5 秒 tick」，只有 Screen Time 的**阈值回调**。
 *   扩展（ActivityMonitorExtension）到线后把事件写进 App Group，
 *   主 App 起来时 drain 出来 → KotlinBridge.sendUsageThreshold →
 *   ComposeAppBridge.onUsageThreshold(json) → 本端口登记的 sink。
 *
 * 所以本端口只做三件事：
 * 1. 登记 sink（Swift 侧的事件最终落到这里）；
 * 2. 发起 Screen Time 授权请求（host.requestAuthorization()，Swift 侧异步完成）；
 * 3. 报告平台是否可用（宿主在位 + 授权没有被拒绝）。
 *
 * ★ 能力标记按 iOS 平台真值填：supportsForegroundDetection = false（没有前台检测），
 *   supportsLiveElapsed = false（拿不到实时推进的时长，只有锚点相对量）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译（iOS target 由 hostIsMac 守卫），未验证。
 */
class IosUsageTrackerPort : UsageTrackerPort {

    override val capabilities: UsageTrackerCapabilities = UsageTrackerCapabilities(
        supportsForegroundDetection = false,
        supportsLiveElapsed = false
    )

    override fun start(sink: UsageEventSink): Boolean {
        IosBridgeBus.usageSink = sink
        val host = ComposeAppBridge.host ?: return false
        // 授权是异步的（Swift 侧 AuthorizationCenter.requestAuthorization(for: .individual)），
        // 完成后由 Swift 写回 ios.authorization。
        host.requestAuthorization()
        val authorization = IosAppGroup.string(IosAppGroup.KEY_AUTHORIZATION)
        // unknown / notDetermined 都算「可用但还没批」（请求刚发出）；
        // 只有明确 denied 才算不可用。
        return !authorization.equals("denied", ignoreCase = true)
    }

    override fun stop() {
        IosBridgeBus.usageSink = null
    }
}
