package com.timereceipt.app.platform

import com.timereceipt.app.domain.TriggerType

/**
 * 小票通知端口（K5 平台抽象接缝）。
 *
 * 对应规格 §3「两级提醒」与 §9「服务与通知契约」：
 * - 轻（`LIGHT`）= 小票通知；强（`STRONG`）= 打印催缴（重发 / 响铃震动）。
 * - 通知 ID 固定 [DEFAULT_NOTIFICATION_ID]（同一时刻只有一条待处理提醒）。
 * - 按钮两枚：**撕票** / **退货**，文案见规格 §5。
 *
 * 平台无关点：
 * - 标题 / 正文由 commonMain 算好（`domain/ReminderTitles` 是单一真源）再交给端口，
 *   平台**不得**自己再拼一套文案（否则两种提醒方式下文案会漂移）。
 * - Android actual 用 `NotificationManager`；iOS actual 用 `UNNotification`。
 */
interface NotificationPort {

    /** 平台是否允许发通知（Android = 通知权限；iOS = 用户授权）。false 时 `notify` 必须返回 false。 */
    val areNotificationsEnabled: Boolean

    /**
     * 发一条小票提醒通知。
     *
     * @param request 通知内容（标题 / 正文 / 两枚按钮 / 载荷）。
     * @return true = 已提交；false = 未发出（权限被拒 / 平台不可用）。
     */
    fun notify(request: ReceiptNotificationRequest): Boolean

    /**
     * 取消一条通知（撕票 / 退货后撤通知）。
     *
     * @param notificationId 通知 ID；不存在时必须是空操作。
     */
    fun cancel(notificationId: Int = DEFAULT_NOTIFICATION_ID)

    /**
     * 注册按钮点击回调（平台无关）。
     *
     * Android：通知上的两枚按钮 → PendingIntent → 宿主 Activity → 本回调。
     * iOS：UNNotificationAction → 扩展 / 主 App → 本回调。
     *
     * @param listener null = 取消注册（此时平台应忽略点击）。
     */
    fun setActionListener(listener: NotificationActionListener?)

    companion object {
        /** 提醒通知 ID（规格 §9：同一时刻只有一条待处理提醒）。 */
        const val DEFAULT_NOTIFICATION_ID = 2001
    }
}

/**
 * 提醒强度（平台无关；对应 data 层的 ReminderLevel）。
 *
 * ★ 注意：与正式版 `data/ReminderLevel` 是同一语义的两个副本 ——
 * 本层刻意不复用 data 包（K3 归属），以免平台层反向依赖数据层。
 * 映射由接线方（K4c / K6）负责。
 */
enum class ReminderStrength {
    /** 轻 · 小票通知。 */
    LIGHT,

    /** 强 · 打印催缴（Android 重发 30 秒；iOS 降级为一次性）。 */
    STRONG
}

/**
 * 一条小票提醒通知的内容。
 *
 * @property notificationId 通知 ID（默认 [NotificationPort.DEFAULT_NOTIFICATION_ID]）。
 * @property strength 提醒强度（决定渠道 / 是否催缴）。
 * @property title 标题（由 `domain/ReminderTitles` 算好）。
 * @property body 正文（规格 §5 模板）。
 * @property subText 折叠态补充提示；null = 不带。
 * @property appId 被管控应用标识（Android = 包名；iOS 可能为 null）。
 * @property trigger 触发源；null = 不带。
 * @property graceMinutes 撕票的赊账时长（5 / 10 / 30）；null = 不带（用默认 5）。
 * @property actionLabels 两枚按钮的文案（撕票 / 退货）。
 */
data class ReceiptNotificationRequest(
    val notificationId: Int = NotificationPort.DEFAULT_NOTIFICATION_ID,
    val strength: ReminderStrength,
    val title: String,
    val body: String,
    val subText: String? = null,
    val appId: String? = null,
    val trigger: TriggerType? = null,
    val graceMinutes: Int? = null,
    val actionLabels: NotificationActionLabels
)

/**
 * 两枚通知按钮的文案（规格 §5：`撕票 · 再刷 5 分钟` / `退货 · 回去学习`）。
 *
 * @property credit 撕票按钮文案。
 * @property refund 退货按钮文案。
 */
data class NotificationActionLabels(
    val credit: String,
    val refund: String
)

/**
 * 通知按钮点击回调（平台无关）。
 *
 * 撕票 = 写赊账单 + 设宽限；退货 = 写退货单 + 断会话。
 * 两者的**记账副作用**由调用方（commonMain 侧的服务/业务层）执行，
 * 平台只负责把「用户点了哪枚按钮」如实报上来。
 */
interface NotificationActionListener {

    /**
     * 用户点了「撕票」。
     *
     * @param request 原通知请求（含 appId / trigger / graceMinutes）。
     */
    fun onCredit(request: ReceiptNotificationRequest)

    /**
     * 用户点了「退货」。
     *
     * @param request 原通知请求（含 appId / trigger）。
     */
    fun onRefund(request: ReceiptNotificationRequest)
}