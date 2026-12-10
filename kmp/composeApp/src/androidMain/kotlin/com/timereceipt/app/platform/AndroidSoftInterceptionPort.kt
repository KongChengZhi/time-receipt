package com.timereceipt.app.platform

import com.timereceipt.app.overlay.SoftOverlayHost

/**
 * 形态 2 · Android 侧软拦截端口实现（无障碍悬浮窗）。
 *
 * 实现 [SoftInterceptionPort]（commonMain 契约，签名未改）：
 * - [show] → [SoftOverlayHost]（包裹内容尺寸 + FLAG_NOT_TOUCH_MODAL 的软浮窗）；
 * - [remove] → 撤浮窗。
 *
 * ### 为什么多一个 [removalListener]
 *
 * 契约里的 [SoftInterceptionEvents.onDismissed] 只有「撤掉了」和「原因」两个信息，
 * 分不出「用户划走」与「3 秒无人交互自动淡出（= 忽略）」。
 * 形态 2 的「惩罚为零」要求这两者区别对待：
 * - 用户划走 → 连续划走 +1（连续 3 次后不再打扰）；
 * - 自动淡出 → **不计入**连续划走。
 *
 * 所以这里额外开一个口子：[removalListener] 存在时用它（带 userInitiated 标记），
 * 不存在时退回契约里的 [SoftInterceptionEvents]。
 */
class AndroidSoftInterceptionPort(
    private val host: SoftOverlayHost
) : SoftInterceptionPort {

    /**
     * 撤窗回调（request, reason, userInitiated）。
     *
     * userInitiated = true → 用户划走（点卡外 / 点「知道了」）；
     * false → 系统自动淡出或服务侧主动撤窗（= 忽略）。
     */
    var removalListener: ((SoftInterceptionRequest, SoftRemovalReason, Boolean) -> Unit)? = null

    override val isShowing: Boolean get() = host.isShowing

    override fun show(request: SoftInterceptionRequest, events: SoftInterceptionEvents): Boolean {
        return host.show(request) { reason, userInitiated ->
            val listener = removalListener
            if (listener != null) {
                listener(request, reason, userInitiated)
            } else {
                events.onDismissed(request, reason)
            }
        }
    }

    override fun remove(reason: SoftRemovalReason) {
        host.remove(reason, userInitiated = false)
    }
}
