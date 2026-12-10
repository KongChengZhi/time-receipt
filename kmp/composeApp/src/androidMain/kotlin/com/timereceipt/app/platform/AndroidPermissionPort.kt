package com.timereceipt.app.platform

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.app.NotificationManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import com.timereceipt.app.ui.PermissionParse

/**
 * Android 权限端口实现（K4c androidMain）。
 *
 * 对应正式版 `ui/PermissionSupport.kt`：读系统设置、造 Intent、启动页面。
 * 正式版那个类依赖 android.content.Context，不能放 commonMain，
 * 因此这里按接缝拆开，界面只通过 [PermissionPort] 拿抽象状态。
 *
 * ★ 引导项与手动确认的持久化沿用正式版的 SharedPreferences 名
 *   （`time_receipt_ui_prefs`），键位也与正式版一致，便于对照排查。
 */
class AndroidPermissionPort(
    private val context: Context,
    private val accessibilityServiceClass: String = DEFAULT_ACCESSIBILITY_SERVICE_CLASS
) : PermissionPort {

    private val prefs = context.getSharedPreferences(UI_PREFS_NAME, Context.MODE_PRIVATE)

    override fun snapshot(): PermissionSnapshot {
        val inSystem = accessibilityEnabledInSystem()
        return PermissionSnapshot(
            accessibilityEnabledInSystem = inSystem,
            accessibilityReady = inSystem && AndroidServiceHealthBridge.connected,
            notificationsGranted = notificationsGranted(),
            notificationPermanentlyDenied = !notificationsGranted() &&
                prefs.getBoolean(KEY_NOTIFICATION_DENIED, false)
        )
    }

    override fun openSettings(target: PermissionTarget): Boolean = when (target) {
        PermissionTarget.ACCESSIBILITY_SETTINGS ->
            startSafely(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        PermissionTarget.NOTIFICATION_SETTINGS ->
            startSafely(
                Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            )
        PermissionTarget.APP_DETAILS ->
            startSafely(appDetailsIntent())
        PermissionTarget.AUTOSTART_OR_DETAILS -> openAutostartOrDetails()
        PermissionTarget.BATTERY_OPTIMIZATION_SETTINGS -> {
            // 其它品牌通用引导：系统「忽略电池优化」列表页；打不开退到应用详情页。
            val opened = startSafely(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            if (!opened) startSafely(appDetailsIntent()) else true
        }
    }

    override fun recordNotificationPermissionResult(granted: Boolean, canAskAgain: Boolean) {
        if (granted || !canAskAgain) {
            prefs.edit().putBoolean(KEY_NOTIFICATION_DENIED, !granted).apply()
        } else {
            prefs.edit().remove(KEY_NOTIFICATION_DENIED).apply()
        }
    }

    /**
     * 系统设置里是否已经勾选了本应用的无障碍服务。
     *
     * 解析交给纯函数 [PermissionParse.serviceEnabledInList]（兼容完整类名与短类名）。
     */
    private fun accessibilityEnabledInSystem(): Boolean {
        val raw = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull()
        return PermissionParse.serviceEnabledInList(
            raw,
            context.packageName,
            accessibilityServiceClass
        )
    }

    /** 通知权限是否已授予。Android 13 以下不需要运行时授权，一律视为已授予。 */
    private fun notificationsGranted(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        // minSdk 24 ≥ API 23，直接用 Context.checkSelfPermission（不引入 androidx.core 依赖）。
        return context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
    }

    /** 本应用详情页（省电策略在这里改）。 */
    private fun appDetailsIntent(): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )

    /**
     * 打开小米自启动管理页；打不开（非小米机型 / 组件不存在）时退到本应用详情页。
     */
    private fun openAutostartOrDetails(): Boolean {
        val opened = startSafely(Intent().setComponent(MIUI_AUTOSTART))
        return if (opened) true else startSafely(appDetailsIntent())
    }

    /** 启动系统设置页；Activity 不存在（或被系统拦）时返回 false。 */
    private fun startSafely(intent: Intent): Boolean = try {
        val use = if (context is Activity) {
            intent
        } else {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(use)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    companion object {
        /** 引导 / 通知拒绝标记的 SharedPreferences 文件名（与正式版一致）。 */
        const val UI_PREFS_NAME = "time_receipt_ui_prefs"

        /** 「通知权限被永久拒绝」的键。 */
        const val KEY_NOTIFICATION_DENIED = "notification_denied"

        /**
         * 无障碍服务实现类名。
         *
         * ★ KMP 宿主目前**还没有**无障碍服务（服务层不在 K4c 范围），
         *   这里先按后续约定的类名占位；真正的服务落地后改这一行即可，
         *   其余逻辑（解析 / 勾选状态）不需要再动。
         */
        const val DEFAULT_ACCESSIBILITY_SERVICE_CLASS =
            "com.timereceipt.kmp.service.ReceiptAccessibilityService"

        /** 小米自启动管理页。 */
        private val MIUI_AUTOSTART = ComponentName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity"
        )
    }
}

/**
 * 从 Context 往上找 Activity（宿主的 Compose Context 可能是 ContextThemeWrapper）。
 *
 * 正式版在 PermissionSupport 里有同名方法，这里保留一份给后续需要 Activity 的端口用。
 */
fun findActivity(context: Context): Activity? {
    var current = context
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}

/** 是否已获得「使用情况访问」授权（AppOps 权限，不是运行时权限）。 */
@Suppress("DEPRECATION")
fun usageStatsAllowed(context: Context): Boolean {
    val appOps = context.getSystemService(AppOpsManager::class.java) ?: return false
    val mode = appOps.checkOpNoThrow(
        AppOpsManager.OPSTR_GET_USAGE_STATS,
        Process.myUid(),
        context.packageName
    )
    return mode == AppOpsManager.MODE_ALLOWED
}

/** 通知是否被用户在系统里关掉（比运行时权限更严格：通道级也管）。 */
fun notificationsEnabled(context: Context): Boolean {
    val manager = context.getSystemService(NotificationManager::class.java) ?: return false
    return manager.areNotificationsEnabled()
}
