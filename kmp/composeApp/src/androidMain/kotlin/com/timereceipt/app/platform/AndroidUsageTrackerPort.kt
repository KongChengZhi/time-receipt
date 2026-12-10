package com.timereceipt.app.platform

/**
 * Android 消费追踪实现（K5 androidMain · **手动 / 桩**）。
 *
 * ★ 为什么是桩：正式版的 Android 前台检测靠 `AccessibilityService`
 *   （`app/src/main/java/com/timereceipt/app/service/ReceiptAccessibilityService.kt`），
 *   那是**正式版工程**的产物，本轮不移植；KMP 宿主里没有无障碍服务，
 *   也没有 manifest 声明（manifest 不在 K5 归属内）。
 *
 * 所以这里给一个**可手动驱动**的实现：
 * - `start(sink)` 记住 sink，宿主/测试可以调 [emitForegroundChanged] / [emitUsageTick]
 *   手动造事件，验证 commonMain 侧的接线（会话判定、计时推进）。
 * - 能力标记按 Android 平台真值填（能报前台、能给实时时长），
 *   但**没有真服务时不会自己产生事件**。
 *
 * 后续接入真无障碍服务时，只需把 [emitForegroundChanged] / [emitUsageTick]
 * 换成服务里的真实回调即可，本文件其余部分不用改。
 */
class AndroidUsageTrackerPort : UsageTrackerPort {

    override val capabilities: UsageTrackerCapabilities = UsageTrackerCapabilities(
        supportsForegroundDetection = true,
        supportsLiveElapsed = true
    )

    private var sink: UsageEventSink? = null

    override fun start(sink: UsageEventSink): Boolean {
        this.sink = sink
        return true
    }

    override fun stop() {
        sink = null
    }

    /** 手动造一次「前台应用变化」事件。 */
    fun emitForegroundChanged(appId: String?, atMs: Long) {
        sink?.onForegroundChanged(appId, atMs)
    }

    /** 手动造一次「消费时长推进」事件。 */
    fun emitUsageTick(tick: UsageTick) {
        sink?.onUsageTick(tick)
    }
}
