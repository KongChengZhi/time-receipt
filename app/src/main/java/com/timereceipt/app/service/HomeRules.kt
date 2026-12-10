package com.timereceipt.app.service

/**
 * 回桌面的**决策逻辑**（纯 Kotlin，**零 Android import**，可 JVM 单测）。
 *
 * 审计 A4.4 / E 段：退货回桌面的方式与失败降级是一类“依赖设备特化行为”的决策，
 * 往往堆在 Android 类里，无法单测。这里把决策抽成纯函数（参见 ui/receipt/QuotaLine.kt 的做法），
 * 执行仍留在 [HomeAction] / [RefundReceiver] 里。
 *
 * 三步路由：
 * 1. 服务通道可用 → [Route.VIA_SERVICE]（performGlobalAction，不受 BAL / MIUI 10021 拦截）；
 * 2. 服务通道不可用 → [Route.VIA_BACKGROUND_INTENT]（旧行为兜底，可能被厂商拦截）；
 * 3. 服务通道调用失败（返回 false 或抛异常）→ 降级到后台 Intent；
 * 4. 后台 Intent 也失败 → [Route.LOG_ONLY]（只记日志，不再抛异常、不引起循环重试）。
 */
object HomeRules {

    /** 回桌面的执行路由。 */
    enum class Route {
        /** 走无障碍服务的 performGlobalAction(GLOBAL_ACTION_HOME)。 */
        VIA_SERVICE,

        /** 回退：后台 startActivity(ACTION_MAIN + CATEGORY_HOME)（旧行为兜底）。 */
        VIA_BACKGROUND_INTENT,

        /** 两条路都不可行：只记日志。 */
        LOG_ONLY
    }

    /** 服务通道的调用结果。 */
    enum class ServiceOutcome {
        /** 通道可用，performGlobalAction 返回 true（已真正回桌面）。 */
        SUCCEEDED,

        /** 通道可用，但 performGlobalAction 返回 false（系统拒绝了本次动作）。 */
        REJECTED,

        /** 调用抛异常（包括服务已销毁等意外）。 */
        ERROR,

        /** 服务未连接 / 回调未注册。 */
        UNAVAILABLE
    }

    /**
     * 是否需要回桌面。
     *
     * 退货单未写入时**不回桌面**：单据没落地就把人蹦回桌面，
     * 用户会认为已经退货成功（且通知还在），实际上损失了记录。
     */
    fun shouldGoHome(refundWritten: Boolean): Boolean = refundWritten

    /**
     * 第一步：服务通道可用就走服务，否则回退到后台 Intent。
     */
    fun initialRoute(serviceAvailable: Boolean): Route =
        if (serviceAvailable) Route.VIA_SERVICE else Route.VIA_BACKGROUND_INTENT

    /**
     * 第二步：服务通道的结果→后续路由。
     *
     * 只有 SUCCEEDED 才算回到桌面；其余（REJECTED / ERROR / UNAVAILABLE）
     * 全部降级到后台 Intent，保持旧行为兜底。
     */
    fun afterService(outcome: ServiceOutcome): Route =
        if (outcome == ServiceOutcome.SUCCEEDED) Route.VIA_SERVICE else Route.VIA_BACKGROUND_INTENT

    /**
     * 第三步：后台 Intent 的结果→是否还能再做事。
     *
     * 成功就收工；失败则只记日志（[Route.LOG_ONLY]）——
     * 不抛异常、不重试（重试也不会更好：被拦的是厂商策略，不是瞬时错误）。
     */
    fun afterBackgroundIntent(started: Boolean): Route =
        if (started) Route.VIA_BACKGROUND_INTENT else Route.LOG_ONLY
}
