package com.timereceipt.app.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.app.NotificationManager
import android.content.Intent
import android.util.Log
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.data.Settings
import com.timereceipt.app.overlay.OverlayRules
import com.timereceipt.app.service.ServiceState

/**
 * T4 debug 专用验证工具（只在 debug 源集，不进正式包）。T7 端到端自动化的基础。
 *
 * - `com.timereceipt.app.DEBUG_SET`：extras 全部可选，逐项写入 Settings：
 *   enabled(Boolean, --ez)、packages(String 逗号分隔, --es)、dailyLimit(Int, --ei)、
 *   sessionLimit(Int, --ei)、level(String LIGHT/STRONG, --es)、unitsPerHour(Int, --ei)、
 *   unitName(String, --es)、subjectName(String, --es)。写入后自动 dump 一次。
 *   另有两个测试复位 extras（Long, --el，作用于全部被管控包名）：
 *   graceUntil（宽限截止毫秒，0=清除宽限）、lastRemindedAt（上次提醒毫秒，0=清除冷却）。
 * - `com.timereceipt.app.DEBUG_DUMP`：当前设置 + Ledger.today() 全量打到 logcat。
 *
 * tag 固定 `TimeReceiptDebug`，每行一个 key=value，便于：
 * `adb logcat -s TimeReceiptDebug` 直接断言。
 *
 * 2026-12-06 起本接收器带 signature 级权限 com.timereceipt.app.permission.DEBUG，
 * 必须用 run-as 形式发送（普通 adb shell 会被拒；模拟器可 adb root 后直发）。
 *
 * 用法示例（run-as 形式）：
 * ```
 * adb shell run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver \
 *   -a com.timereceipt.app.DEBUG_SET --ez enabled true \
 *   --es packages com.zhihu.android --ei dailyLimit 90 --ei sessionLimit 20 --es level LIGHT
 * adb shell run-as com.timereceipt.app am broadcast --user 0 -n com.timereceipt.app/.debug.DebugConfigReceiver \
 *   -a com.timereceipt.app.DEBUG_DUMP
 * ```
 */
class DebugConfigReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            ACTION_DEBUG_SET -> {
                applySet(app, intent)
                dump(app)
            }
            ACTION_DEBUG_DUMP -> dump(app)
            else -> Log.w(TAG, "unknown action: ${intent.action}")
        }
    }

    private fun applySet(app: Context, intent: Intent) {
        val settings = Settings(app)
        if (intent.hasExtra("enabled")) {
            settings.enabled = intent.getBooleanExtra("enabled", false)
        }
        if (intent.hasExtra("packages")) {
            val raw = intent.getStringExtra("packages") ?: ""
            settings.managedPackages = raw.split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() }
                .toSet()
        }
        if (intent.hasExtra("dailyLimit")) {
            settings.dailyLimitMinutes = intent.getIntExtra("dailyLimit", Settings.DEFAULT_DAILY_LIMIT_MINUTES)
        }
        if (intent.hasExtra("sessionLimit")) {
            settings.sessionLimitMinutes = intent.getIntExtra("sessionLimit", Settings.DEFAULT_SESSION_LIMIT_MINUTES)
        }
        if (intent.hasExtra("level")) {
            val name = intent.getStringExtra("level")
            val level = ReminderLevel.values().firstOrNull { it.name == name }
            if (level != null) {
                settings.reminderLevel = level
            } else {
                Log.w(TAG, "DEBUG_SET unknown level: $name (kept ${settings.reminderLevel})")
            }
        }
        if (intent.hasExtra("unitsPerHour")) {
            settings.unitsPerHour = intent.getIntExtra("unitsPerHour", Settings.DEFAULT_UNITS_PER_HOUR)
        }
        if (intent.hasExtra("unitName")) {
            intent.getStringExtra("unitName")?.let { settings.unitName = it }
        }
        if (intent.hasExtra("subjectName")) {
            intent.getStringExtra("subjectName")?.let { settings.subjectName = it }
        }
        // 测试复位：宽限 / 冷却（作用于全部被管控包名）
        if (intent.hasExtra("graceUntil")) {
            val until = intent.getLongExtra("graceUntil", 0L)
            for (pkg in settings.managedPackages) settings.setGrace(pkg, until)
        }
        if (intent.hasExtra("lastRemindedAt")) {
            val at = intent.getLongExtra("lastRemindedAt", 0L)
            for (pkg in settings.managedPackages) settings.setLastRemindedAt(pkg, at)
        }
        Log.i(TAG, "DEBUG_SET applied")
    }

    private fun dump(app: Context) {
        val settings = Settings(app)
        val today = Ledger(app).today()
        Log.i(TAG, "DUMP_BEGIN")
        Log.i(TAG, "serviceConnected=${ServiceState.accessibilityConnected}")
        Log.i(TAG, "enabled=${settings.enabled}")
        Log.i(TAG, "packages=${settings.managedPackages.sorted().joinToString(",")}")
        Log.i(TAG, "dailyLimit=${settings.dailyLimitMinutes}")
        Log.i(TAG, "sessionLimit=${settings.sessionLimitMinutes}")
        Log.i(TAG, "level=${settings.reminderLevel.name}")
        // ★ 波次 3 · W14（④ 可观测性）：提醒方式与分流结果，真机取证用
        //   reminderDelivery=overlay|notify（用户设置）
        //   notificationsEnabled=true|false（系统通知是否可用）
        //   deliveryPlan=OVERLAY|NOTIFY|OVERLAY_FALLBACK_FROM_NOTIFY（实际走的路）
        Log.i(TAG, "reminderDelivery=${settings.reminderDelivery}")
        val notificationsEnabled = runCatching {
            app.getSystemService(NotificationManager::class.java)?.areNotificationsEnabled() == true
        }.getOrDefault(false)
        Log.i(TAG, "notificationsEnabled=$notificationsEnabled")
        Log.i(
            TAG,
            "deliveryPlan=${OverlayRules.deliveryPlan(settings.reminderDelivery, notificationsEnabled)}"
        )
        Log.i(TAG, "unitsPerHour=${settings.unitsPerHour}")
        Log.i(TAG, "unitName=${settings.unitName}")
        Log.i(TAG, "subjectName=${settings.subjectName}")
        Log.i(TAG, "date=${today.date}")
        Log.i(TAG, "totalSeconds=${today.totalSeconds}")
        Log.i(
            TAG,
            "perPackage=${today.perPackageSeconds.entries.sortedBy { it.key }.joinToString(",") { "${it.key}:${it.value}" }}"
        )
        Log.i(TAG, "hourly=${today.hourlySeconds.joinToString(",")}")
        Log.i(TAG, "receiptsCount=${today.receipts.size}")
        today.receipts.forEachIndexed { index, r ->
            Log.i(
                TAG,
                "receipt[$index]=id:${r.id}|ts:${r.timestamp}|pkg:${r.pkg}|label:${r.appLabel}" +
                    "|minutes:${r.minutes}|due:${r.dueUnits}|kind:${r.kind.name}" +
                    "|trigger:${r.trigger.name}|note:${r.note}"
            )
        }
        Log.i(TAG, "refunds=${today.refunds}")
        for (pkg in settings.managedPackages.sorted()) {
            Log.i(TAG, "graceUntil[$pkg]=${settings.graceUntil(pkg)}")
            Log.i(TAG, "lastRemindedAt[$pkg]=${settings.lastRemindedAt(pkg)}")
        }
        Log.i(TAG, "DUMP_END")
    }

    companion object {
        const val ACTION_DEBUG_SET = "com.timereceipt.app.DEBUG_SET"
        const val ACTION_DEBUG_DUMP = "com.timereceipt.app.DEBUG_DUMP"
        private const val TAG = "TimeReceiptDebug"
    }
}
