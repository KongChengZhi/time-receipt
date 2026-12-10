package com.timereceipt.app.notify

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.timereceipt.app.BrainApp
import com.timereceipt.app.CreditActivity
import com.timereceipt.app.MainActivity
import com.timereceipt.app.R
import com.timereceipt.app.RefundReceiver
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.ReminderTitles
import com.timereceipt.app.domain.TriggerType

/**
 * 两级提醒通知工厂（规格 §3、§5、§9）。
 *
 * - 通知 ID 固定 [NOTIF_ID]：同一时刻只有一条待处理提醒，新的覆盖旧的。
 * - 轻 → [BrainApp.CHANNEL_RECEIPT_LIGHT]，强 → [BrainApp.CHANNEL_RECEIPT_STRONG]。
 *   渠道由 T1 在 BrainApp 创建，**这里不创建/修改渠道，也不在通知上设 setSound /
 *   setVibrationPattern**（Android 8+ 以渠道配置为准）。
 * - 无 fullScreenIntent、无前台服务、不切屏：提醒只能是通知。
 * - 强提醒的 30 秒重发由服务内协程负责（每 6 秒重发本工厂产物，最多 5 次），
 *   因此这里 setOnlyAlertOnce(false)，重发时重新响铃震动。
 * - 所有 PendingIntent 带 FLAG_IMMUTABLE（Android 12+ 强制）+ FLAG_UPDATE_CURRENT。
 */
object NotificationFactory {

    /** 提醒通知 ID（规格 §9：同一时刻只有一条待处理提醒）。 */
    const val NOTIF_ID = 2001

    const val ACTION_CREDIT = "com.timereceipt.app.ACTION_CREDIT"
    const val ACTION_REFUND = "com.timereceipt.app.ACTION_REFUND"

    const val EXTRA_PKG = "pkg"
    const val EXTRA_TRIGGER = "trigger"
    const val EXTRA_NOTIF_ID = "notifId"

    /**
     * 撕票页的**赊账时长**（分钟，5 / 10 / 30）。
     *
     * ★ 波次 3 · W15（路线 D）：浮窗上的「赊账时长」选择要带到撕票页，
     * 由 [com.timereceipt.app.CreditActivity] 读取后预选。
     *
     * 撕票页当前**尚未**读取这个 extra（它按自己的默认 5 分钟起），
     * 所以悬浮窗与撕票页的时长可能要等 root 代改撕票页之后才完全一致。
     */
    const val EXTRA_GRACE_MINUTES = "graceMinutes"

    /** 「服务已停止统计」通知 ID（与提醒通知 2001 分开，避免互相覆盖）。 */
    const val NOTIF_ID_SERVICE_STOPPED = 2002

    private const val REQ_CREDIT = 3001
    private const val REQ_REFUND = 3002
    private const val REQ_SERVICE_STOPPED = 3003

    /**
     * 折叠态的补充提示（§1.4）。
     *
     * MIUI 会把两个操作按钮收进折叠卡片，折叠态只剩标题与正文，用户可能以为
     * 点通知是「打开 App」。这句提示有两个落位：
     * - 副标题位（setSubText）：**所有**提醒都带，今日额度 / 单笔限额两个触发源
     *   的正文一个字都不改（这两个触发源的正文必须与规格 §5 逐字一致）。
     * - 「打开商品」（OPEN_APP）的正文首行：实测这台 MIUI 的折叠卡只显示
     *   **两行**正文，提示若放末尾会被第 3 行截掉，所以放在正文最前面一行，
     *   折叠态一眼就能看到「赊账 / 退货」两条路。
     */
    const val HINT_FOLDED = "点开写备注赊账 · 展开可退货"

    /** 「刚开始消费」文案里给出的前瞻时长：20 分钟。 */
    private const val PREVIEW_MINUTES = 20L

    /**
     * 构建「服务已停止统计」的常驻通知。
     *
     * 波次 3 · W18（2026-12-07）：服务 onUnbind/onDestroy 时发，用户一眼知道「提醒已经失效」。
     * 点击正文 → 回主界面（首页有「服务状态 + 恢复入口」）。
     * 渠道复用 receipt_light（渠道不可变，不新建、不改渠道）。
     */
    fun buildServiceStopped(context: Context): Notification {
        val body = "无障碍服务已断开，消费时长不会再记，小票提醒也不会弹。请重新开启无障碍服务。"
        val homePi = PendingIntent.getActivity(
            context,
            REQ_SERVICE_STOPPED,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(context, BrainApp.CHANNEL_RECEIPT_LIGHT)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("时间小票已停止统计")
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setOngoing(true)
            .setAutoCancel(false)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(homePi)
            .build()
    }

    /**
     * 构建一条提醒通知。标题/正文严格按规格 §5 模板替换占位符：
     * - OPEN_APP：{minutes}/{units} 取该商品**今日累计**消费（perPackageSeconds）；
     *   累计为 0 时改用「刚开始消费」文案（§1.3）。
     * - SESSION_LIMIT：{minutes}/{units} 取**本次会话**消费；{limit} = 单笔限额。
     * - DAILY_LIMIT：{limit} = 今日额度；{units} = 再刷一分钟的价钱（dueUnits(60s)）。
     */
    fun buildReminder(
        context: Context,
        level: ReminderLevel,
        trigger: TriggerType,
        pkg: String,
        appLabel: String,
        appTodaySeconds: Long,
        sessionSeconds: Long,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int,
        unitsPerHour: Int,
        unitName: String,
        subjectName: String,
        graceMinutes: Int? = null
    ): Notification {
        val firstGrace = Policy.GRACE_OPTIONS_MINUTES.first()
        // ★ 波次 3 · W15（路线 D）：撕票兜底通知带用户选的时长时，
        //   action 文案按**实际选择**写，不写默认的 5 分钟（正文仍按规格 §5 原文不动）。
        val actionGraceMinutes = graceMinutes ?: firstGrace
        // ★ 波次 2 复核 P2-5：提醒标题的**单一真源**是 domain/ReminderTitles，
        // overlay/OverlayRules.triggerTitle 也引用它 —— 两种提醒方式下的标题不会再漂移。
        val title = ReminderTitles.title(
            trigger = trigger,
            appLabel = appLabel,
            appTodaySeconds = appTodaySeconds,
            dailyLimitMinutes = dailyLimitMinutes,
            sessionLimitMinutes = sessionLimitMinutes
        )
        val body = when (trigger) {
            TriggerType.OPEN_APP -> {
                if (appTodaySeconds <= 0L) {
                    // 刚打开、还没消费：说「已消费 0 分钟 / 应付 0 个单词」像坏了，
                    // 改成给出 20 分钟的前瞻代价。
                    val previewUnits = Pricing.dueUnits(PREVIEW_MINUTES * 60L, unitsPerHour)
                    HINT_FOLDED + "\n" +
                        "继续刷 $PREVIEW_MINUTES 分钟，应付 $previewUnits $unitName。" +
                        "撕票需写备注，可赊账 $firstGrace 分钟；退货则回去$subjectName。"
                } else {
                    val minutes = appTodaySeconds / 60L
                    val units = Pricing.dueUnits(appTodaySeconds, unitsPerHour)
                    HINT_FOLDED + "\n" +
                        "应付 $units $unitName。撕票需写备注，可赊账 $firstGrace 分钟；" +
                        "退货则回去$subjectName。"
                }
            }
            TriggerType.SESSION_LIMIT -> {
                val minutes = sessionSeconds / 60L
                val units = Pricing.dueUnits(sessionSeconds, unitsPerHour)
                "这 $minutes 分钟应付 $units $unitName。"
            }
            TriggerType.DAILY_LIMIT -> {
                val units = Pricing.dueUnits(60L, unitsPerHour)
                "再刷一分钟，账上就多 $units $unitName。"
            }
        }

        val channelId = when (level) {
            ReminderLevel.LIGHT -> BrainApp.CHANNEL_RECEIPT_LIGHT
            ReminderLevel.STRONG -> BrainApp.CHANNEL_RECEIPT_STRONG
        }

        val creditPi = PendingIntent.getActivity(
            context,
            REQ_CREDIT,
            actionIntent(
                context,
                ACTION_CREDIT,
                CreditActivity::class.java,
                pkg,
                trigger,
                graceMinutes
            ),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val refundPi = PendingIntent.getBroadcast(
            context,
            REQ_REFUND,
            actionIntent(context, ACTION_REFUND, RefundReceiver::class.java, pkg, trigger),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(title)
            .setContentText(body)
            // 折叠态提示：让用户知道「点开能写备注赊账、展开能退货」
            .setSubText(HINT_FOLDED)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            // 重发要重新响铃震动（强提醒 30 秒催缴），不能 onlyAlertOnce
            .setOnlyAlertOnce(false)
            // 点正文不自动消失：CreditActivity 按返回时通知必须保留，取消只由提交/退货显式执行
            .setAutoCancel(false)
            .setShowWhen(true)
            .setWhen(System.currentTimeMillis())
            .setContentIntent(creditPi)
            .addAction(0, "撕票 · 再刷 $actionGraceMinutes 分钟", creditPi)
            .addAction(0, "退货 · 回去学习", refundPi)
            .build()
    }

    private fun actionIntent(
        context: Context,
        action: String,
        target: Class<*>,
        pkg: String,
        trigger: TriggerType,
        graceMinutes: Int? = null
    ): Intent = Intent(context, target).apply {
        this.action = action
        putExtra(EXTRA_PKG, pkg)
        putExtra(EXTRA_TRIGGER, trigger.name)
        putExtra(EXTRA_NOTIF_ID, NOTIF_ID)
        // 赊账时长（路线 D）：只在撕票动作的通知里带，普通提醒通知不带（null）
        if (graceMinutes != null) putExtra(EXTRA_GRACE_MINUTES, graceMinutes)
    }
}
