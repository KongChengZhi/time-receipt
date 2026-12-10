package com.timereceipt.app.platform

import com.timereceipt.app.domain.TriggerType

/**
 * iOS 小票通知实现（K7 · iosMain actual）。
 *
 * ★ 文案不在这里拼：标题 / 正文由 commonMain 算好（domain/ReminderTitles +
 *   ui/ReminderCoordinator 的正文模板），本端口只把 [ReceiptNotificationRequest]
 *   打包成 JSON 交给 Swift 的 NotificationBridge（BRIDGE.md §7）。
 *
 * ★ 授权状态读 App Group 的缓存值（K6 的 NotificationBridge 写 ios.notification_permission）：
 *   UNUserNotificationCenter.getNotificationSettings 是异步的，
 *   所以 Swift 侧缓存一份、Kotlin 侧读缓存（读不到就当没授权，**不假装有**）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosNotificationPort : NotificationPort {

    /** 通知授权状态（读 Swift 侧写入的缓存）。 */
    override val areNotificationsEnabled: Boolean
        get() = IosAppGroup.string(IosAppGroup.KEY_NOTIFICATION_PERMISSION) == "granted"

    override fun notify(request: ReceiptNotificationRequest): Boolean {
        val host = ComposeAppBridge.host ?: return false
        return host.postNotification(IosPayloads.notification(request))
    }

    override fun cancel(notificationId: Int) {
        // ★ K8 已补：ComposeAppHost 现在有第 7 个方法 cancelNotification(json)。
        //   commonMain 的 ReminderCoordinator 在撕票 / 退货两条路径上都会调本方法
        //   （commonMain/ui/ReminderCoordinator.kt）→ iOS 上现在真的会把那条小票通知撤掉。
        val host = ComposeAppBridge.host ?: return
        host.cancelNotification(IosPayloads.cancelNotification(notificationId))
    }

    override fun setActionListener(listener: NotificationActionListener?) {
        IosBridgeBus.notificationActionListener = if (listener == null) {
            null
        } else {
            { action, appId, trigger, graceMinutes ->
                val request = buildRequest(appId, trigger, graceMinutes)
                if (action == ACTION_CREDIT) {
                    listener.onCredit(request)
                } else if (action == ACTION_REFUND) {
                    listener.onRefund(request)
                }
            }
        }
    }

    /**
     * 把桥接载荷还原成 [ReceiptNotificationRequest]。
     *
     * ★ 标题 / 正文不重建：通知按钮回调真正用到的只有 appId / trigger / graceMinutes，
     *   会话秒数由 ReminderCoordinator 用 remember() 记下的上下文补回
     *   （见 commonMain 的 draftOfNotification）。
     */
    private fun buildRequest(
        appId: String?,
        trigger: String?,
        graceMinutes: Int
    ): ReceiptNotificationRequest = ReceiptNotificationRequest(
        strength = ReminderStrength.LIGHT,
        title = "",
        body = "",
        appId = appId,
        trigger = trigger?.let { name ->
            TriggerType.entries.firstOrNull { it.name == name }
        },
        graceMinutes = graceMinutes,
        actionLabels = NotificationActionLabels(credit = "", refund = "")
    )

    companion object {
        /** 通知动作名：撕票。 */
        const val ACTION_CREDIT: String = "credit"

        /** 通知动作名：退货。 */
        const val ACTION_REFUND: String = "refund"
    }
}
