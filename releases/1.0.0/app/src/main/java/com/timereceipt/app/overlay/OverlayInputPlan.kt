package com.timereceipt.app.overlay

/**
 * 备注输入路径的**纯判定**（波次 3 · W14）—— **历史遗留，运行时已不再调用**。
 *
 * ★ 波次 3 · W15（路线 D，2026-12-07 真机 P0）：真机已证伪浮窗内的输入通路
 * （无障碍悬浮窗拿不到 IME 输入），浮窗改为**只做决策**：
 * 「撕票」= 撤窗 → 前台撕票页写备注（主路径，见
 * [com.timereceipt.app.service.OverlayServiceRules.tearToNotePageSteps]）。
 * 于是「键盘能不能用 → 走哪条路径」这条判定**在运行时已下线**，本文件**没有
 * 任何生产调用点**，仅作为历史实现留档。
 *
 * 为什么还留着（而不是删掉）：既有单测（OverlayInputPlanTest）锁着这里的每个
 * 枚举与顺序，删文件会连带改动既有期望（AGENTS 要求既有用例期望一条未改）。
 *
 * 零 Android / 零 Compose 依赖（只 import kotlin.* 与同包的 OverlayRules）。
 */
object OverlayInputPlan {

    /** 备注输入路径。 */
    enum class Path {
        /** 浮窗内直接输入（历史路径，浮窗已无输入控件）。 */
        INLINE,

        /** 降级：转完整撕票页（CreditActivity）写备注。 */
        FALLBACK_NOTE_PAGE
    }

    /**
     * 键盘是否可用 → 输入路径。
     *
     * @param imeVisible 此刻输入法是否可见（窗口 insets 的 ime 可见性 / IMM isActive）
     */
    fun choosePath(imeVisible: Boolean): Path =
        if (imeVisible) Path.INLINE else Path.FALLBACK_NOTE_PAGE

    /**
     * 是否展示「键盘没出来」的告警入口。
     *
     * 口径与 [OverlayRules.shouldShowImeFallback] 完全一致（单一真源），
     * 这里只是给「输入路径」一个可单测的入口。
     */
    fun shouldOfferFallback(focused: Boolean, waitedMs: Long, imeVisible: Boolean): Boolean =
        OverlayRules.shouldShowImeFallback(focused, waitedMs, imeVisible)

    /**
     * 兜底链的**顺序**：先发通知、再撤窗、最后拉起完整撕票页。
     *
     * 为什么通知必须最先发（波次 2 复核 P1-2）：部分 ROM（MIUI / HyperOS 的
     * 「后台弹出界面」MIUIOP 10021）会**静默**拦截后台 Activity 启动 ——
     * 若先撤窗再拉 Activity 且被拦截，用户就彻底没有路可走。
     *
     * 服务侧的执行真源是 [com.timereceipt.app.service.OverlayServiceRules.imeFallbackSteps]，
     * 本函数是同一顺序的**同包镜像**，只用于输入路径这一层的可读性与单测。
     */
    fun fallbackStepOrder(): List<FallbackStep> = listOf(
        FallbackStep.POST_NOTIFICATION,
        FallbackStep.REMOVE_OVERLAY,
        FallbackStep.OPEN_CREDIT_ACTIVITY
    )

    /** 兜底链步骤（与 OverlayServiceRules.ImeFallbackStep 一一对应）。 */
    enum class FallbackStep {
        /** 第 1 步：补发一条提醒通知（用户一定有一条能点开的路）。 */
        POST_NOTIFICATION,

        /** 第 2 步：撤掉悬浮窗。 */
        REMOVE_OVERLAY,

        /** 第 3 步：尝试拉起完整撕票页（CreditActivity）写备注。 */
        OPEN_CREDIT_ACTIVITY
    }
}
