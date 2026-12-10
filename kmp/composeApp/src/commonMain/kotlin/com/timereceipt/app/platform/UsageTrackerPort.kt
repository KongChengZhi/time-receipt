package com.timereceipt.app.platform

/**
 * 消费时长 / 会话事件的追踪端口（K5 平台抽象接缝）。
 *
 * ★ 建模取向：**按 iOS 的事件驱动语义建模**（docs/iOS移植-统筹方案.md §3）：
 * 「iOS 扩展只在事件时被唤醒，改为『阈值回调锚点 T0 + 相对时间 now−T0』」。
 * 因此本端口**不要求**平台维持一个常驻 5 秒 tick —— 端口只负责
 * 「什么时候有一个事件发生、这次事件推进了多久」，剩下的换算在 commonMain。
 *
 * 两种平台都能实现：
 * - Android：无障碍窗口事件 → `onForegroundChanged`；后台 5 秒 tick → `onUsageTick`。
 * - iOS：DeviceActivityMonitor 阈值回调 → `onUsageTick`（elapsedMs = 距上次锚点的时长）；
 *   **没有前台检测** → `onForegroundChanged` 永不触发，`appId` 恒为 null。
 *
 * 事件 → commonMain 的消费方式：
 * - `onForegroundChanged` → `domain/SessionTracker.onForeground`（会话开始 / 延续 / 离开）。
 * - `onUsageTick` → `domain/SessionTracker.tick` 的等价输入（elapsedMs 累加进账本）。
 */
interface UsageTrackerPort {

    /** 平台能力（界面据此决定要不要显示「哪个 App 在前台」之类的信息）。 */
    val capabilities: UsageTrackerCapabilities

    /**
     * 开始追踪。
     *
     * @param sink 事件接收器；平台每次有事件就回调它。
     * @return true = 已开始；false = 平台不可用（如用户未授权 Screen Time / 无障碍未开）。
     */
    fun start(sink: UsageEventSink): Boolean

    /** 停止追踪（幂等）。 */
    fun stop()
}

/**
 * 平台能力标记。
 *
 * @property supportsForegroundDetection 能否报告「前台是哪个 App」。
 *   Android = true（无障碍窗口事件）；iOS = false（平台性缺失，规格 §3 已列）。
 * @property supportsLiveElapsed 能否给出「实时推进的已消费时长」。
 *   Android = true（tick 累加）；iOS = false（只能靠阈值回调的锚点相对量）。
 */
data class UsageTrackerCapabilities(
    val supportsForegroundDetection: Boolean,
    val supportsLiveElapsed: Boolean
)

/**
 * 事件接收器（commonMain 实现，平台只负责「报事件」）。
 *
 * 实现方（K4c / K6 / K7）负责把事件翻译成 `domain/SessionTracker` 的调用。
 */
interface UsageEventSink {

    /**
     * 前台应用发生变化（Android 无障碍窗口事件；iOS 永不触发）。
     *
     * @param appId 前台应用标识（Android = 包名）；null = 离开所有被管控 App / 未知。
     * @param atMs 事件发生时刻（Unix 毫秒）。
     */
    fun onForegroundChanged(appId: String?, atMs: Long)

    /**
     * 消费时长推进了一次。
     *
     * @param tick 本次推进的明细。
     */
    fun onUsageTick(tick: UsageTick)
}

/**
 * 一次「消费时长推进」事件。
 *
 * @property appId 归属的被管控应用标识（Android = 包名）；null = 无前台概念（iOS）。
 * @property elapsedMs 自上次锚点起算的累计消费毫秒（>= 0）。
 *   - Android：后台 tick 结算出的增量（5 秒 tick → 5000）。
 *   - iOS：阈值回调时刻与上次阈值回调时刻之间的相对时长（锚点 T0 + now−T0）。
 * @property anchorMs 本次结算的锚点时刻（Unix 毫秒）：本次 elapsedMs 的起点。
 * @property atMs 事件发生时刻（Unix 毫秒）。
 */
data class UsageTick(
    val appId: String?,
    val elapsedMs: Long,
    val anchorMs: Long,
    val atMs: Long
)
