package com.timereceipt.app.platform

/**
 * Android 硬拦截实现（K5 androidMain · **桩**）。
 *
 * ★ 为什么是桩：正式版的硬拦截是**无障碍悬浮窗**（`TYPE_ACCESSIBILITY_OVERLAY`），
 *   依赖 `AccessibilityService` 宿主（正式版 `overlay/OverlayHost.kt` + 服务），
 *   那套东西不移植到 KMP 宿主（且 KMP 宿主 manifest 无无障碍服务声明）。
 *
 * 本实现按端口契约行事：
 * - `show()` 返回 **false** = 「宿主不可用」——
 *   契约规定调用方此时**必须降级发通知**（否则用户静默失联，见波次 2 工单 §三）。
 * - `remove()` 是空操作；`isShowing` 恒为 false。
 *
 * 接入真悬浮窗时：把 [lastRequest] / [lastEvents] 换成真的 OverlayHost 调用即可。
 */
class AndroidInterceptionPresenter : InterceptionPresenter {

    override var isShowing: Boolean = false
        private set

    /** 最近一次请求（便于宿主/测试查看）。 */
    var lastRequest: InterceptionRequest? = null
        private set

    /** 最近一次事件回调（便于宿主/测试查看）。 */
    var lastEvents: InterceptionEvents? = null
        private set

    override fun show(request: InterceptionRequest, events: InterceptionEvents): Boolean {
        lastRequest = request
        lastEvents = events
        // KMP 宿主无无障碍悬浮窗宿主 → 不可用；调用方按契约降级发通知。
        return false
    }

    override fun remove(reason: InterceptionRemovalReason) {
        isShowing = false
    }
}
