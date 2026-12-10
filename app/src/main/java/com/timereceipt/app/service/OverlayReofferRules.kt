package com.timereceipt.app.service

import com.timereceipt.app.overlay.OverlayRules

/**
 * 「浮窗没下文 → 要不要补弹」的**纯判定**（波次 3 · W21，2026-12-09 真机 P0 ③）。
 *
 * 用户真机报告（2026-12-09）：
 * 「而且这个弹窗页面消失、我们也没做任何操作以后，假如再点开这个 App，它还是不会显示了。」
 *
 * 规格 §2 的 3 分钟规则原本是配合**通知**的（通知留在通知栏里能看见）；
 * 但浮窗是**一次性**的 —— 撤了就没痕迹，用户等于没被提醒过。
 * 所以这里补一条判定：
 * - 上一次浮窗**已被用户处理**（撕票 / 退货）→ 按规格：3 分钟内回同一 App 不重复提醒；
 * - 上一次浮窗**没被处理**（被撤掉、用户什么也没做）→ 3 分钟内回同一 App **再弹一次**。
 *
 * 本文件只 import kotlin.* 与 overlay 包的枚举（overlay 包本身零 Android 依赖），
 * JVM 单测可直接覆盖。
 */
object OverlayReofferRules {

    /**
     * 撤窗原因 → 是否算「用户已经处理」。
     *
     * 只有用户明确做了决定（撕票 / 去撕票页 / 退货）才算处理；
     * 离开、息屏、回桌面、被替换、服务断开、总开关关掉都**不算**
     * —— 这些情况下用户根本没机会做决定，等于没被提醒过。
     */
    fun isHandledRemoval(reason: OverlayRules.RemovalReason): Boolean = when (reason) {
        OverlayRules.RemovalReason.TORN,
        OverlayRules.RemovalReason.TORN_TO_NOTE_PAGE,
        OverlayRules.RemovalReason.REFUNDED -> true

        else -> false
    }

    /**
     * 这次要不要**补弹**浮窗。
     *
     * @param lastShownPkg 上一次浮窗对应的被管控包名（null = 从来没弹过浮窗）
     * @param lastHandled 上一次浮窗是否已被用户处理（撕票 / 退货）
     * @param currentPkg 现在的被管控包名
     * @param sessionContinues 会话是否延续（3 分钟内回到**同一个** App）
     * @param overlayShowing 浮窗此刻是否还显示着（还显示着就不用补）
     * @param alreadyReoffered 本次「浮窗 episode」是否已经补弹过（防重复打扰）
     */
    fun shouldReofferOverlay(
        lastShownPkg: String?,
        lastHandled: Boolean,
        currentPkg: String,
        sessionContinues: Boolean,
        overlayShowing: Boolean,
        alreadyReoffered: Boolean
    ): Boolean {
        // 从来没弹过浮窗 → 没有「没下文」这回事
        if (lastShownPkg == null) return false
        // 上一次浮窗是别的 App → 与本次无关
        if (lastShownPkg != currentPkg) return false
        // 用户已经处理过（撕票 / 退货）→ 按规格不重复提醒
        if (lastHandled) return false
        // 不是「3 分钟内回同一个 App」→ 不在补弹范围内
        if (!sessionContinues) return false
        // 浮窗还挂着 → 不用补
        if (overlayShowing) return false
        // 本次已经补过一次 → 不重复打扰
        if (alreadyReoffered) return false
        return true
    }
}
