package com.timereceipt.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.media.AudioAttributes
import android.net.Uri

/**
 * T1：Application 入口。职责只有一个——开机创建两个通知渠道（规格 §3、§9）。
 * 渠道一经创建其声音/震动/重要性不可再改，所以必须在这里一次写到位；
 * T4 的 NotificationFactory 直接引用下方渠道 ID 常量。
 */
class BrainApp : Application() {

    override fun onCreate() {
        super.onCreate()
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        val manager = getSystemService(NotificationManager::class.java)
        val notificationAudio = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_NOTIFICATION)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()

        // 轻 · 小票通知：系统默认提示音一次（渠道默认音）+ 一次短震动（渠道默认模式）
        val light = NotificationChannel(
            CHANNEL_RECEIPT_LIGHT,
            getString(R.string.channel_receipt_light_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_receipt_light_description)
            enableVibration(true)
        }

        // 强 · 打印催缴：打印式高频短震动（5 组短脉冲，约 0.5 秒），
        // 配合 T4 服务内每 6 秒重发、最多 5 次，实现最长 30 秒的催缴后自停。
        val strong = NotificationChannel(
            CHANNEL_RECEIPT_STRONG,
            getString(R.string.channel_receipt_strong_name),
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = getString(R.string.channel_receipt_strong_description)
            enableVibration(true)
            vibrationPattern = longArrayOf(0, 60, 40, 60, 40, 60, 40, 60, 40, 60)
            // printer.wav 归 T5（res/raw/printer.wav），T1 阶段尚未入库，不能引用 R.raw。
            // 渠道声音创建后不可变，这里按资源名指向 URI：T5 放入文件后自动生效，
            // 文件缺失期间系统按默认提示音兜底，不会崩溃。
            setSound(Uri.parse("android.resource://$packageName/raw/printer"), notificationAudio)
        }

        manager.createNotificationChannel(light)
        manager.createNotificationChannel(strong)
    }

    companion object {
        const val CHANNEL_RECEIPT_LIGHT = "receipt_light"
        const val CHANNEL_RECEIPT_STRONG = "receipt_strong"
    }
}
