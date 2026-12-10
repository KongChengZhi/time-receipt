package com.timereceipt.app.ui

import android.app.Activity
import android.app.AppOpsManager
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Process
import android.provider.Settings
import androidx.core.content.ContextCompat
import android.content.pm.PackageManager

/**
 * 权限与系统设置页的检测与跳转（T6 自有，不依赖 T4 的任何类）。
 *
 * 判定逻辑中可单测的部分放在 [PermissionParse]（纯 Kotlin）；
 * 本文件只负责读系统设置、造 Intent、启动页面。
 */
object PermissionSupport {

    /** 无障碍服务组件名，与 AndroidManifest.xml 里声明的一致。 */
    const val ACCESSIBILITY_COMPONENT = "com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService"

    /** 无障碍服务实现类名。 */
    const val ACCESSIBILITY_SERVICE_CLASS = "com.timereceipt.app.service.ReceiptAccessibilityService"

    /** 小米自启动管理页。 */
    private val MIUI_AUTOSTART = ComponentName(
        "com.miui.securitycenter",
        "com.miui.permcenter.autostart.AutoStartManagementActivity"
    )

    /**
     * 系统设置里是否已经勾选了本应用的无障碍服务。
     * 与 [com.timereceipt.app.service.ServiceState.accessibilityConnected] 互为补充：
     * 前者回答「用户开过没有」，后者回答「现在连着没有」。
     *
     * 解析交给 [PermissionParse.serviceEnabledInList]：兼容完整类名与短类名 .service.X。
     */
    fun accessibilityEnabledInSystem(context: Context): Boolean {
        val raw = runCatching {
            Settings.Secure.getString(
                context.contentResolver,
                Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
            )
        }.getOrNull()
        return PermissionParse.serviceEnabledInList(
            raw,
            context.packageName,
            ACCESSIBILITY_SERVICE_CLASS
        )
    }

    /** 通知权限是否已授予。Android 13 以下不需要运行时授权，一律视为已授予。 */
    fun notificationsGranted(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return true
        return ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    /** 无障碍设置页。 */
    fun accessibilitySettingsIntent(): Intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)

    /** 本应用详情页（省电策略在这里改）。 */
    fun appDetailsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.parse("package:${context.packageName}")
    )

    /**
     * 本应用的系统通知设置页（通知权限被永久拒绝后只能来这里开）。
     * 必须带 EXTRA_APP_PACKAGE，否则会落到整个系统的通知设置列表。
     */
    fun notificationSettingsIntent(context: Context): Intent = Intent(
        Settings.ACTION_APP_NOTIFICATION_SETTINGS
    ).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)

    /** 系统的「忽略电池优化」白名单列表页（其它品牌通用引导用）。 */
    fun batteryOptimizationSettingsIntent(): Intent =
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)

    /** 小米自启动管理页；非小米机型或组件不存在时启动会抛 ActivityNotFoundException。 */
    fun miuiAutostartIntent(): Intent = Intent().setComponent(MIUI_AUTOSTART)

    /**
     * 打开小米自启动管理页；打不开（非小米机型 / 该组件不存在）时退到本应用详情页。
     *
     * 波次 3 · W18（保活可见化）：这是「服务已断开」时的恢复入口之一。
     * 2026-12-07 真机实测：用户开启小米「自启动」之后，系统就不再冻结本应用
     * （PolicyMaker 的 reason 从 freeze_able 变成 NO_RESTRICT_APP），
     * 无障碍服务持续绑定、tick 正常 —— 这个入口是**确实有效**的恢复手段。
     */
    fun openAutostartOrDetails(context: Context): Boolean {
        val opened = startSafely(context, miuiAutostartIntent())
        return if (opened) true else startSafely(context, appDetailsIntent(context))
    }

    /** 是否已获得「使用情况访问」授权（PACKAGE_USAGE_STATS 是 AppOps 权限，不是运行时权限）。 */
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

    /**
     * 启动系统设置页；Activity 不存在（或被系统拦）时返回 false，由调用方决定降级方案。
     *
     * B12：TodayTab 的横幅原来直接 startActivity，异形设备上没有无障碍设置页会崩；
     * 现在统一走这里。
     */
    internal fun startSafely(context: Context, intent: Intent): Boolean = try {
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

    /** 从 Context 往上找 Activity（Compose 的 LocalContext 可能是 ContextThemeWrapper）。 */
    internal fun findActivity(context: Context): Activity? {
        var current = context
        while (current is ContextWrapper) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return null
    }
}
