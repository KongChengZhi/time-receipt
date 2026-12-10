package com.timereceipt.app.platform

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.graphics.drawable.Icon
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build

/**
 * Android 小票通知实现（K5 androidMain · 基础真实实现）。
 *
 * 用**平台自带** `android.app.Notification`（不引 androidx.core 的 NotificationCompat，
 * 避免在没声明依赖的情况下蹭传递依赖）。
 *
 * ★ 渠道说明：本文件创建的渠道是 **KMP 验证宿主自己的**（applicationId = com.timereceipt.kmp），
 *   渠道按包名隔离，与正式版 `com.timereceipt.app` 的 `receipt_light` / `receipt_strong`
 *   **完全无关、互不影响**。为免与正式版 BrainApp 的渠道混淆，这里用 `kmp_` 前缀。
 *   （正式版渠道由 BrainApp 创建，任何任务不得重建 / 修改 —— 本文件不碰它们。）
 *
 * ★ 按钮落地方式：KMP 宿主没有 CreditActivity / RefundReceiver，也**没有 manifest 声明权限**
 *   （manifest 不在 K5 归属内），所以这里用**运行时注册的 BroadcastReceiver**：
 *   PendingIntent.getBroadcast + 显式包名 → 回到本进程 → 转成 [NotificationActionListener] 回调。
 *   正式版 Android 服务不移植（仍在 app/），故这里是「验证宿主级」实现，不是生产件。
 */
class AndroidNotificationPort(context: Context) : NotificationPort {

    private val appContext: Context = context.applicationContext
    private val notificationManager: NotificationManager =
        appContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private var actionListener: NotificationActionListener? = null

    private var lastRequest: ReceiptNotificationRequest? = null

    /** 运行时注册的按钮接收器（宿主 manifest 未声明 receiver，故用运行时注册）。 */
    private val receiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            val request = lastRequest ?: return
            when (intent.action) {
                ACTION_CREDIT -> actionListener?.onCredit(request)
                ACTION_REFUND -> actionListener?.onRefund(request)
            }
        }
    }

    init {
        ensureChannels()
        val filter = IntentFilter().apply {
            addAction(ACTION_CREDIT)
            addAction(ACTION_REFUND)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            appContext.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            appContext.registerReceiver(receiver, filter)
        }
    }

    override val areNotificationsEnabled: Boolean
        get() = notificationManager.areNotificationsEnabled()

    override fun notify(request: ReceiptNotificationRequest): Boolean {
        if (!areNotificationsEnabled) return false
        return try {
            lastRequest = request
            val notification = build(request)
            notificationManager.notify(request.notificationId, notification)
            true
        } catch (t: Throwable) {
            false
        }
    }

    override fun cancel(notificationId: Int) {
        try {
            notificationManager.cancel(notificationId)
        } catch (t: Throwable) {
            // 取消失败不影响业务（通知本来就不存在）
        }
    }

    override fun setActionListener(listener: NotificationActionListener?) {
        actionListener = listener
    }

    private fun build(request: ReceiptNotificationRequest): Notification {
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(appContext, channelIdOf(request.strength))
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(appContext)
        }

        builder.setSmallIcon(android.R.drawable.ic_dialog_info)
        builder.setContentTitle(request.title)
        builder.setContentText(request.body)
        builder.setStyle(Notification.BigTextStyle().bigText(request.body))
        request.subText?.let { builder.setSubText(it) }
        builder.setCategory(Notification.CATEGORY_REMINDER)
        builder.setAutoCancel(false)
        builder.setShowWhen(true)
        builder.setWhen(System.currentTimeMillis())
        builder.setContentIntent(actionPendingIntent(ACTION_CREDIT, 3001))
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(appContext, android.R.drawable.ic_menu_edit),
                request.actionLabels.credit,
                actionPendingIntent(ACTION_CREDIT, 3001)
            ).build()
        )
        builder.addAction(
            Notification.Action.Builder(
                Icon.createWithResource(appContext, android.R.drawable.ic_menu_close_clear_cancel),
                request.actionLabels.refund,
                actionPendingIntent(ACTION_REFUND, 3002)
            ).build()
        )
        return builder.build()
    }

    private fun actionPendingIntent(action: String, requestCode: Int): PendingIntent {
        val intent = Intent(action).setPackage(appContext.packageName)
        return PendingIntent.getBroadcast(
            appContext,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 幂等建渠道；宿主包的渠道，与正式版互不影响。 */
    private fun ensureChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val light = NotificationChannel(
            CHANNEL_LIGHT,
            "小票通知",
            NotificationManager.IMPORTANCE_HIGH
        )
        val strong = NotificationChannel(
            CHANNEL_STRONG,
            "打印催缴",
            NotificationManager.IMPORTANCE_HIGH
        )
        runCatching {
            notificationManager.createNotificationChannel(light)
            notificationManager.createNotificationChannel(strong)
        }
    }

    private fun channelIdOf(strength: ReminderStrength): String = when (strength) {
        ReminderStrength.LIGHT -> CHANNEL_LIGHT
        ReminderStrength.STRONG -> CHANNEL_STRONG
    }

    companion object {
        /** KMP 宿主自己的轻提醒渠道（与正式版 BrainApp 的渠道按包名隔离）。 */
        const val CHANNEL_LIGHT = "kmp_receipt_light"

        /** KMP 宿主自己的强提醒渠道。 */
        const val CHANNEL_STRONG = "kmp_receipt_strong"

        /** 撕票按钮动作。 */
        const val ACTION_CREDIT = "com.timereceipt.kmp.ACTION_CREDIT"

        /** 退货按钮动作。 */
        const val ACTION_REFUND = "com.timereceipt.kmp.ACTION_REFUND"
    }
}
