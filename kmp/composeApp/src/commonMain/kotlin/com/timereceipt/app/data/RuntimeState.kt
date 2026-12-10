package com.timereceipt.app.data

/**
 * 运行时状态（数据层，2026-12-07 波次 3 · W18「保活可见化」）。
 *
 * **为什么单独一个类，不塞进 [Settings]**：
 * - [Settings] 是**用户配置**（额度、提醒方式、商品清单……），用户主动改的；
 * - 这里是**运行时状态**（服务最后一次心跳的时间戳），由服务自己写、界面自己读。
 * 两者混在一起的话，「用户改了什么」与「系统现在怎么样」就分不清了。
 *
 * **为什么需要它**（2026-12-07 13:34 真机实测）：
 * 小米会把本应用进程冻结（logcat：`PolicyMaker: reason=freeze_able` →
 * `ActionExecute: freezeUid SUCCESS`），AccessibilityManagerService 随即解绑无障碍
 * 服务 → 之后没有任何窗口事件 → **既不统计也不提醒，完全静默**。
 * 用户唯一能看到的现象是「刚加的 App 进去没弹窗」，完全猜不到原因。
 * 把「最后一次心跳」落盘，界面才能把这种静默失联变成**看得见**的状态。
 */
class RuntimeState(private val store: KeyValueStore) {

    /**
     * **KMP 移植说明**：正式版的 `RuntimeState(context: Context)` 便利构造函数依赖
     * `android.content.Context`，不能放在 commonMain；它已移到 `androidMain`
     * （工厂函数 `runtimeStateOf(context)`）。
     */
    /**
     * 服务最后一次心跳时间戳（毫秒）。
     *
     * 0 = 从未写过心跳（服务从来没连上过）。
     *
     * 注意：**断开时不归零**——归零就看不出「最后一次心跳是什么时候」了，
     * 而「X 分钟前」正是用户判断严重程度的依据。
     */
    var lastHeartbeatMs: Long
        get() = store.getLong(KEY_LAST_HEARTBEAT, 0L)
        set(value) = store.putLong(KEY_LAST_HEARTBEAT, value)

    /**
     * 记录一次心跳；按 [HEARTBEAT_WRITE_INTERVAL_MS] 节流。
     *
     * **节流理由**：服务每 5 秒 tick 一次，心跳跟着 tick 走就是每 5 秒写一次盘。
     * 写入走的是 apply 通道（不 fsync），但仍会频繁触发 SharedPreferences 的
     * 内存提交与异步落盘队列。节流到 15 秒一次，对「多久没心跳」的判断毫无影响
     * （界面只关心到分钟级），却把写盘频率降到 1/3。
     *
     * @return true = 本次真的写了盘；false = 被节流跳过（时间戳没变）。
     */
    fun recordHeartbeat(nowMs: Long): Boolean {
        if (!shouldWriteHeartbeat(lastHeartbeatMs, nowMs)) return false
        store.putLong(KEY_LAST_HEARTBEAT, nowMs)
        return true
    }

    companion object {
        /**
         * 心跳写盘节流间隔：15 秒（tick 间隔是 5 秒）。
         *
         * 选 15 秒而不是更长：断连后用户尽快能在界面上看到「最后心跳 X 分钟前」；
         * 又不至于每个 tick 都写盘。
         */
        const val HEARTBEAT_WRITE_INTERVAL_MS = 15_000L

        private const val KEY_LAST_HEARTBEAT = "last_heartbeat_ms"

        /**
         * 是否该写这一次心跳（纯函数，可单测）。
         *
         * - 从没写过（[lastHeartbeatMs] <= 0）→ 写；
         * - 距上次已满 [intervalMs] → 写；
         * - 距上次不足 [intervalMs] → 不写（节流）；
         * - **时钟回拨**（[nowMs] < [lastHeartbeatMs]）→ 写。
         *   墙钟被用户改小的时候不能让节流把心跳一直卡住，否则界面永远停在
         *   「心跳停在未来」的死状态（虽然界面把这种心跳判为正常，但写盘要继续走）。
         */
        fun shouldWriteHeartbeat(
            lastHeartbeatMs: Long,
            nowMs: Long,
            intervalMs: Long = HEARTBEAT_WRITE_INTERVAL_MS
        ): Boolean {
            if (lastHeartbeatMs <= 0L) return true
            if (nowMs < lastHeartbeatMs) return true
            return nowMs - lastHeartbeatMs >= intervalMs
        }
    }
}
