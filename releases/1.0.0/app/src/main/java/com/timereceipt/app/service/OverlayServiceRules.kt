package com.timereceipt.app.service

/**
 * 服务侧「悬浮窗链路」的**纯判定**（波次 2 复核 P1-2 / P2-1 / P2-2 / P3-5）。
 *
 * 参照 service/ServiceRules.kt 的做法：把「弹窗前能不能弹」「写单失败后能不能重试」
 * 「IME 降级链按什么顺序走」「通知发失败要不要回滚冷却」这些判定从 Android 胶水里
 * 抽出来，JVM 单测直接覆盖。
 *
 * 本文件**零 android.* / 零 androidx.compose.* import**，只 import kotlin.*，
 * 否则 JVM 单测会炸在 mockable jar 上。
 *
 * 规格来源：docs/波次2-悬浮窗实施工单.md、docs/波次2-复核报告-20261207.md。
 */
object OverlayServiceRules {

    /**
     * IME 降级链的步骤。
     *
     * 顺序固定（见 [imeFallbackSteps]），服务按这个顺序逐条执行。
     */
    enum class ImeFallbackStep {
        /** 第 1 步：补发一条提醒通知（用户一定有一条能点开的路）。 */
        POST_NOTIFICATION,

        /** 第 2 步：撤掉悬浮窗。 */
        REMOVE_OVERLAY,

        /** 第 3 步：尝试拉起完整撕票页（CreditActivity）写备注。 */
        OPEN_CREDIT_ACTIVITY
    }

    // ------------------------------------------------------------------
    // 波次 3 · W15（2026-12-07 真机 P0 → 路线 D）：撕票 → 前台撕票页
    // ------------------------------------------------------------------

    /**
     * 「浮窗内直接撕票」的步骤（波次 3 · W17，2026-12-07 真机 P0 的正解 → **主路径**）。
     *
     * 顺序固定（见 [inlineTearSteps]）：**先落账、再放行**。
     */
    enum class InlineTearStep {
        /** 第 1 步：写 CREDIT 单（账本副作用）。 */
        WRITE_CREDIT,

        /** 第 2 步：设宽限（now + N 分钟）—— 放行的前提。 */
        SET_GRACE,

        /** 第 3 步：撤掉提醒通知（浮窗与通知不该并存）。 */
        CANCEL_NOTIFICATION,

        /** 第 4 步：撤掉悬浮窗。 */
        REMOVE_OVERLAY
    }

    /**
     * 「浮窗内直接撕票」的固定顺序：写单 → 宽限 → 撤通知 → 撤窗。
     *
     * 为什么写单在最前（规格 §8 / 工单 §八）：**先落账、再放行** ——
     * 放行（撤窗 + 设宽限）必须发生在账本已经有记录之后，否则用户就「白刷了」。
     *
     * 写单失败 → 中止链子并复位动作守卫（允许重试），**窗口不撤**。
     *
     * 与浮窗侧 [com.timereceipt.app.overlay.OverlayInlineTear.steps] 一一对应
     * （单测会比对两侧）。
     */
    fun inlineTearSteps(): List<InlineTearStep> = listOf(
        InlineTearStep.WRITE_CREDIT,
        InlineTearStep.SET_GRACE,
        InlineTearStep.CANCEL_NOTIFICATION,
        InlineTearStep.REMOVE_OVERLAY
    )

    /**
     * 「撕票 → 撕票页」的步骤（路线 D 的**主路径**）。
     *
     * 顺序固定（见 [tearToNotePageSteps]），服务按这个顺序逐条执行。
     */
    enum class TearToNotePageStep {
        /**
         * 第 1 步：补发一条指向撕票页的提醒通知（**通知兜底优先**）。
         *
         * 为什么必须有：撕票页是 Activity，从后台服务拉起它会被
         * MIUI「后台弹出界面」（MIUIOP 10021）**静默拦截** —— 不抛异常、
         * 不给回调，**无法检测**。通知点击是前台用户操作，不受该拦截影响，
         * 所以「一定有一条能走的路」必须先于撤窗交给用户。
         */
        POST_NOTIFICATION,

        /** 第 2 步：撤掉悬浮窗（此刻**不写单**：备注还没写）。 */
        REMOVE_OVERLAY,

        /** 第 3 步：尝试拉起完整撕票页（CreditActivity）写备注并赊账。 */
        OPEN_CREDIT_ACTIVITY
    }

    /**
     * 「撕票 → 撕票页」的固定顺序：**通知兜底优先**。
     *
     * 与旧链 [imeFallbackSteps] 顺序相同，但**触发点与语义不同**：
     * - 旧链：IME 不可用 → 用户点了票面上的兜底入口（**失败分支**）；
     * - 新链：用户点了「撕票 · 写备注赊账」（**主路径**）。
     *
     * 两者都遵守同一条约定：**先把「一定有一条能走的路」交给用户**，
     * 再撤窗，再尝试拉 Activity。
     */
    fun tearToNotePageSteps(): List<TearToNotePageStep> = listOf(
        TearToNotePageStep.POST_NOTIFICATION,
        TearToNotePageStep.REMOVE_OVERLAY,
        TearToNotePageStep.OPEN_CREDIT_ACTIVITY
    )

    /**
     * IME 降级链的固定顺序：**通知兜底优先**。
     *
     * 为什么通知必须最先发（复核 P1-2）：
     * 部分 ROM（MIUI / HyperOS 的「后台弹出界面」，MIUIOP 10021）会**静默**拦截
     * 后台 Activity 启动 —— 不抛异常、不给回调。若顺序是「先撤窗、再拉 Activity」，
     * 一旦被拦截，用户点完「点这里写备注」就**彻底没有路可走**：
     * 窗口没了、Activity 没起来、也没有通知可点。
     * 先发通知 = 先把「一定有一条能走的路」交给用户，再撤窗、再尝试拉 Activity。
     */
    fun imeFallbackSteps(): List<ImeFallbackStep> = listOf(
        ImeFallbackStep.POST_NOTIFICATION,
        ImeFallbackStep.REMOVE_OVERLAY,
        ImeFallbackStep.OPEN_CREDIT_ACTIVITY
    )

    /**
     * worker 线程发起弹窗**之前**的前置复核（复核 P1-1）。
     *
     * 竞态：主线程在 [android.accessibilityservice.AccessibilityService.onDestroy]
     * 里撤窗并把宿主置 null，而 worker 线程可能正拿着旧引用准备弹窗。
     * 这里要求「服务还活着」且「宿主可用」两条同时成立才允许弹。
     *
     * @param hostAvailable 宿主是否可用（非 null）
     * @param serviceAlive 无障碍服务是否仍在运行
     */
    fun mayAttemptOverlay(hostAvailable: Boolean, serviceAlive: Boolean): Boolean =
        hostAvailable && serviceAlive

    /**
     * 写单失败后是否复位「本次已产生动作」守卫（复核 P2-1）。
     *
     * 守卫的作用是「返回键与票面按钮可能同时触发，只写一张单」。
     * 但写单失败时**并没有写单**，若不复位用户就再也点不动了 ——
     * 必须复位，让用户能重试。
     *
     * @param writeSucceeded 写单是否成功
     */
    fun shouldResetActionGuard(writeSucceeded: Boolean): Boolean = !writeSucceeded

    /**
     * 通知发送失败时的**冷却回滚**（复核 P3-5）。
     *
     * 冷却时间戳在判定通过时就已经写入了（规格 §2：同一包名 60 秒内不重复提醒）。
     * 若通知最终没发出去，这个冷却窗口就会白白吃掉用户 60 秒 ——
     * 必须回滚到写入前的值。
     *
     * @param previousRemindedAtMs 写入冷却**之前**的「上次提醒时刻」（0 = 从未提醒过）
     * @param wroteCooldown 本次是否真的写过冷却时间戳
     * @return 需要写回的值；null = 不需要回滚（没写过冷却）
     */
    fun rollbackCooldown(previousRemindedAtMs: Long, wroteCooldown: Boolean): Long? =
        if (wroteCooldown) previousRemindedAtMs else null
}
