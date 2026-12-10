package com.timereceipt.app.platform

import com.timereceipt.app.domain.TriggerType

/**
 * 硬拦截（拦截页）呈现端口（K5 平台抽象接缝）。
 *
 * 对应规格 §14「硬拦截」与波次 2 悬浮窗实施工单：
 * - Android actual：无障碍悬浮窗（`TYPE_ACCESSIBILITY_OVERLAY`），可自绘票面、可带输入框。
 * - iOS actual：`ManagedSettingsStore` + Shield —— **只能文字票面**（title/subtitle），
 *   最多两枚按钮、无自定义视图、无输入框 → 撕票必须走「回主 App 写备注」（deep link）。
 *
 * 两端的差异全部落在**实现**里；本接口与事件语义保持一致，
 * 让 commonMain 的判定（谁写单、谁不放行）只有一份。
 */
interface InterceptionPresenter {

    /** 当前是否正在显示拦截页（决定返回键是否被消费）。 */
    val isShowing: Boolean

    /**
     * 显示拦截页。
     *
     * @return true = 已显示；false = **宿主不可用**（调用方必须降级发通知，
     *   否则用户会静默失联，见工单 §三）。
     */
    fun show(request: InterceptionRequest, events: InterceptionEvents): Boolean

    /**
     * 移除拦截页（幂等；未显示时必须是空操作）。
     *
     * @param reason 移除原因（决定要不要写账本，见 [InterceptionRemovalReason.writesLedger]）。
     */
    fun remove(reason: InterceptionRemovalReason)
}

/**
 * 拦截页移除原因（平台无关化后的口径，来源：规格 §14 + 正式版 `overlay/OverlayRules.RemovalReason`）。
 *
 * ★ 平台差异的取舍：
 * - Android 能自己产生 SCREEN_OFF / SCREEN_INACTIVE / HOME / SERVICE_DISCONNECTED；
 * - iOS 的 Shield 由系统托管，这些原因基本不会由平台侧产生，
 *   但**枚举值保留**（两端同一套判定，不因平台少几个分支就改语义）。
 * - 正式版里的 `NOTE_FALLBACK` 是历史值（运行时不再触发），本层**不再收录**。
 */
enum class InterceptionRemovalReason {
    /** 离开了被管控 App。 */
    LEFT_MANAGED_APP,

    /** 息屏。 */
    SCREEN_OFF,

    /** 锁屏 / 息屏导致窗口不再可用（tick 侧兜底）。 */
    SCREEN_INACTIVE,

    /** 追踪服务被关闭 / 断开（防残留）。 */
    SERVICE_DISCONNECTED,

    /** 用户撕票（**由撕票页写单并设宽限**）。 */
    TORN,

    /** 用户点「撕票 · 写备注赊账」：撤拦截页，去撕票页写备注。此刻**不写单**。 */
    TORN_TO_NOTE_PAGE,

    /** 用户退货（含返回键）。 */
    REFUNDED,

    /** 用户按了 HOME：撤拦截页，HOME 语义交给系统。 */
    HOME,

    /** 被新的提醒替换。 */
    REPLACED,

    /** 总开关被关掉：撤拦截页，不写单、不放行。 */
    MASTER_OFF;

    /**
     * 该原因是否产生账本副作用。
     *
     * 只有 [TORN] 与 [REFUNDED] 写账本（写单 + 设宽限 / 写退货单 + 断会话），
     * 其余一律**不写单、不放行**（规格 §14）。
     */
    val writesLedger: Boolean
        get() = this == TORN || this == REFUNDED
}

/**
 * 一次「要弹拦截页」的请求（平台无关）。
 *
 * 字段与正式版 `overlay/OverlayContract.OverlayRequest` 一一对应，
 * 便于把现有 Android 悬浮窗的票面内容原样搬到 iOS 的 Shield 文字票面。
 *
 * @property appId 被管控应用标识（Android = 包名；iOS 可能为 null）。
 * @property appLabel 应用显示名（iOS 可能拿不到 → null）。
 * @property trigger 触发源。
 * @property sessionSeconds 本次会话已消费秒数。
 * @property appTodaySeconds 该应用今日累计秒数。
 * @property dailyLimitMinutes 今日额度（分钟）。
 * @property sessionLimitMinutes 单笔限额（分钟）。
 * @property unitsPerHour 每小时折算单位数。
 * @property unitName 应付单位名（如「个单词」）。
 * @property subjectName 科目名（如「背单词」）。
 */
data class InterceptionRequest(
    val appId: String?,
    val appLabel: String?,
    val trigger: TriggerType,
    val sessionSeconds: Long,
    val appTodaySeconds: Long,
    val dailyLimitMinutes: Int,
    val sessionLimitMinutes: Int,
    val unitsPerHour: Int,
    val unitName: String,
    val subjectName: String
)

/**
 * 拦截页上的用户动作回调（commonMain 实现，平台只负责「报动作」）。
 *
 * 两条撕票路径都留着，差别由平台能力决定：
 * - Android（IME 可用时）：[onTorn] 一步到位（浮窗内写完备注直接写单）。
 * - Android（HyperOS 等 IME 不可用）/ iOS Shield（无输入框）：[onTearToNotePage]
 *   → 撤拦截页 → 去撕票页写备注，**此刻不写单**。
 */
interface InterceptionEvents {

    /**
     * 用户在拦截页内写完备注并撕票。
     *
     * @param note 用户写的备注（已 trim，>= 4 字）。
     * @param graceMinutes 赊账时长（5 / 10 / 30）。
     */
    fun onTorn(request: InterceptionRequest, note: String, graceMinutes: Int)

    /**
     * 用户点「撕票 · 写备注赊账」：去撕票页写备注（此刻不写单）。
     *
     * @param graceMinutes 赊账时长（5 / 10 / 30），带到撕票页。
     */
    fun onTearToNotePage(request: InterceptionRequest, graceMinutes: Int)

    /** 用户退货（点按钮或按返回键）。 */
    fun onRefunded(request: InterceptionRequest)

    /** 拦截页被移除但**没有**写单（离开 App / 息屏 / 服务断开 / 被替换等）。 */
    fun onDismissed(reason: InterceptionRemovalReason)
}
