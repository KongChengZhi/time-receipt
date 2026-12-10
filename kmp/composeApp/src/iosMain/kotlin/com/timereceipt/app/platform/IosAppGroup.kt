package com.timereceipt.app.platform

import platform.Foundation.NSUserDefaults

/**
 * App Group（group.com.timereceipt.soft.ios）的读写层（iosMain）。
 *
 * ★ 键位真源在 Swift 侧的 kmp/iosApp/Shared/AppGroupState.swift（TimeReceiptGroup），
 *   本文件**镜像**其中与 Kotlin 侧有关的键；
 *   Kotlin 侧自有键（data 层的 Settings / PlanStore / InterventionLog）由
 *   com.timereceipt.app.data.AppGroupStore 负责。
 *
 * ★ 为什么单独一层：
 *   - AppGroupStore 是 KeyValueStore（面向账本 / 设置 / 引导状态）；
 *   - 这里读的是 **Swift 侧写的平台状态**（授权位、软拦截内容、判定快照…），语义不同；
 *   - 两边的键分层：Kotlin 自有键不加前缀，iOS 平台层自有键一律 ios. 前缀。
 *
 * ★ 形态 2 新增（软拦截）：
 *   - [KEY_SOFT_CONTENT]：Kotlin 算好的软拦截内容（title / body / tone / goalText）；
 *     **ShieldConfiguration 扩展读它**渲染系统卡片（见 BRIDGE.md §5.4）。
 *   - [KEY_SOFT_DECISION]：Kotlin 算好的判定快照（总开关 / 有无进行中的计划 / 划走上限）；
 *     **ActivityMonitorExtension 读它**决定要不要上盾（扩展里没有 Kotlin 运行时）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
internal object IosAppGroup {

    /** App Group id（与 4 份 entitlements、Swift 的 TimeReceiptGroup.identifier 一致）。 */
    const val SUITE_NAME: String = "group.com.timereceipt.soft.ios"

    // ---- K6 写、Kotlin 读的键（键名与 AppGroupState.swift 逐字一致）----

    /** Screen Time 授权状态："approved" / "denied" / "notDetermined" / "unknown"。 */
    const val KEY_AUTHORIZATION: String = "ios.authorization"

    /** 通知授权缓存："granted" / "denied"（K6 的 NotificationBridge 写入）。 */
    const val KEY_NOTIFICATION_PERMISSION: String = "ios.notification_permission"

    /** 监控区间锚点 T0（毫秒；扩展写）。 */
    const val KEY_ANCHOR_T0: String = "ios.anchor_t0"

    /** 最近一次到线事件时刻（毫秒；扩展写）→ Kotlin 侧当「心跳」用。 */
    const val KEY_LAST_THRESHOLD_AT: String = "ios.last_threshold_at"

    /** 赊账宽限截止时刻（毫秒；Swift 的 enforceGrace 读它来解除拦截）。 */
    const val KEY_GRACE_UNTIL: String = "ios.grace_until"

    /** 通知被永久拒绝标记（Kotlin 侧自己写）。 */
    const val KEY_NOTIFICATION_DENIED: String = "ios.notification_denied"

    // ---- 形态 2 · 软拦截（Kotlin 写、Swift 扩展读）----

    /**
     * 软拦截内容（JSON）。
     *
     * ★ 这是**形态 2 在 iOS 上的内容真源**：Kotlin 侧用
     *   domain/InterceptionContentPolicy.decide() 算好 title / body / tone / goalText，
     *   写进这里；ShieldConfiguration 扩展在系统回调 configuration(shielding:) 时读它。
     */
    const val KEY_SOFT_CONTENT: String = "ios.soft.content"

    /**
     * 某 App 已弹卡次数的键（与 Swift 的 `TimeReceiptGroup.softEntriesKey(index:)` 逐字一致）。
     *
     * ★ iOS 上「进入次数」只能由扩展数（系统每次进入被 shield 的 App 都回调它），
     *   所以 Kotlin 侧要**读**这个键来算判定，而不是只信自己的计数。
     */
    fun softEntriesKey(index: Int): String = "ios.soft.entries." + index

    /**
     * 某 App 连续划走次数的键（与 Swift 的 `TimeReceiptGroup.softDismissalsKey(index:)` 逐字一致）。
     */
    fun softDismissalsKey(index: Int): String = "ios.soft.dismissals." + index

    /**
     * 软拦截判定快照（JSON）：
     * { enabled, hasActivePlan, limit, entryIndexThreshold, blocked: { "<下标>": true }, preparedAtMs }。
     *
     * ★ 扩展（ActivityMonitorExtension）里**没有 Kotlin 运行时**，
     *   无法自己跑 InterceptionContentPolicy.shouldShow → 由 Kotlin 预先算好写在这里，
     *   扩展只读不做判断（文案与判定的真源仍然在 Kotlin 侧）。
     */
    const val KEY_SOFT_DECISION: String = "ios.soft.decision"

    private val defaults: NSUserDefaults by lazy {
        NSUserDefaults(suiteName = SUITE_NAME) ?: NSUserDefaults.standardUserDefaults
    }

    /** 读字符串；缺失返回 null。 */
    fun string(key: String): String? = defaults.stringForKey(key)

    /** 读整数；缺失返回 0。 */
    fun int(key: String): Int = defaults.integerForKey(key).toInt()

    /** 读长整数（毫秒时间戳必须用它，Int 装不下）。缺失返回 0。 */
    fun long(key: String): Long = defaults.integerForKey(key)

    /** 读布尔；缺失返回 false。 */
    fun bool(key: String): Boolean = defaults.boolForKey(key)

    /** 写字符串。 */
    fun putString(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }

    /** 写长整数。 */
    fun putLong(key: String, value: Long) {
        defaults.setObject(value, forKey = key)
    }

    /** 写布尔。 */
    fun putBool(key: String, value: Boolean) {
        defaults.setObject(value, forKey = key)
    }

    /** 删除键。 */
    fun remove(key: String) {
        defaults.removeObjectForKey(key)
    }

    /**
     * 立刻把内存里的默认值刷到磁盘（跨进程可见）。
     *
     * ★ 为什么需要：软拦截内容是**跨进程**读的（主 App 写 → ShieldConfiguration 扩展读），
     *   而 NSUserDefaults 的跨进程传播是异步的；不强制刷新的话，
     *   系统回调 Shield 配置时可能读到旧内容。
     */
    fun synchronize() {
        defaults.synchronize()
    }
}
