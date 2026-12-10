package com.timereceipt.app.overlay

import com.timereceipt.app.domain.TriggerType

/**
 * 悬浮窗硬拦截的**契约层**（root 2026-12-07 代写，供实现方与调用方共享）。
 *
 * 为什么要单独一层：服务（service/）与票面（overlay/）是两个归属，
 * 若各自定义接口会互相污染。root 把接口与数据类定在这里，
 * 两边都只依赖本文件，谁先落地都不会编译阻塞。
 *
 * 规格来源：docs/波次2-悬浮窗实施工单.md。
 */

/**
 * 一次「要弹拦截页」的请求。
 *
 * @param pkg 被管控包名（撕票时用它写宽限、退货时用它写单）。
 * @param appLabel 应用名（票面「商品」行）。
 * @param trigger 触发源（OPEN_APP / SESSION_LIMIT / DAILY_LIMIT）。
 * @param sessionSeconds 本次会话已消费秒数（票面「商品 · 时长」）。
 * @param appTodaySeconds 该包名今日累计秒数（OPEN_APP 文案口径）。
 * @param dailyLimitMinutes 今日额度（DAILY_LIMIT 文案口径）。
 * @param sessionLimitMinutes 单笔限额（SESSION_LIMIT 文案口径）。
 * @param unitsPerHour 每小时折算单位数。
 * @param unitName 应付单位名（如「个单词」）。
 * @param subjectName 科目名（如「背单词」）。
 */
data class OverlayRequest(
    val pkg: String,
    val appLabel: String,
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
 * 宿主 → 服务 的事件回调。
 *
 * 实现方（服务）负责：写账本、设宽限、撤通知、强制断会话、
 * 以及在退货时用 performGlobalAction(GLOBAL_ACTION_HOME) 回桌面。
 */
interface OverlayEvents {

    /**
     * 用户在**浮窗内**写完备注、点「撕票 · 赊账 N 分钟」（波次 3 · W17 的主路径）。
     *
     * 服务侧按固定顺序执行（[com.timereceipt.app.service.OverlayServiceRules.inlineTearSteps]）：
     * 写 CREDIT 单 → 设宽限 → 撤通知 → 撤窗。
     *
     * 用户**留在被管控 App**（不跳任何界面、不回桌面）。
     *
     * @param note 用户写的备注（已 trim，>= [OverlayRules.MIN_NOTE_CHARS] 字）
     * @param minutes 用户在票面上选的赊账时长（5 / 10 / 30）
     */
    fun onTorn(request: OverlayRequest, note: String, minutes: Int)

    /**
     * 用户点「撕票 · 写备注赊账」。
     *
     * ★ 路线 D（2026-12-07 真机 P0 结论，W15）：浮窗**不做输入**
     * （HyperOS 不给无障碍悬浮窗 IME 输入，浮窗里的输入框是假 affordance），
     * 所以「撕票」不再是「在浮窗里写完备注直接写单」，而是
     * **去完整撕票页写备注并赊账**。
     *
     * @param minutes 用户在票面上选的赊账时长（5 / 10 / 30），会带到撕票页。
     */
    fun onTearToNotePage(request: OverlayRequest, minutes: Int)

    /** 用户退货（点按钮或按系统返回键）。 */
    fun onRefunded(request: OverlayRequest)

    /** 窗口被移除但**没有**写单（离开 App / 息屏 / 服务断开 / 被替换）。 */
    fun onDismissed(reason: OverlayRules.RemovalReason)
}

/**
 * 悬浮窗宿主：服务只依赖这个接口，不依赖具体实现。
 */
interface OverlayHost {

    /**
     * 显示拦截页。
     *
     * @return true = 已显示；false = **宿主不可用**（调用方必须降级发通知，
     *   否则用户会静默失联，见工单 §三）。
     */
    fun show(request: OverlayRequest, events: OverlayEvents): Boolean

    /** 移除窗口（幂等；窗口未显示时必须是空操作）。 */
    fun remove(reason: OverlayRules.RemovalReason)

    /** 当前是否正在显示（决定返回键是否被消费）。 */
    val isShowing: Boolean
}
