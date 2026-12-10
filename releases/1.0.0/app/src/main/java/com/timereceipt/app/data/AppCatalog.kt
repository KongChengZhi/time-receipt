package com.timereceipt.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.drawable.Drawable
import android.os.Build

/** 一个可启动的应用（桌面图标）。 */
data class AppEntry(val packageName: String, val label: String)

/**
 * 应用目录（T3 实现，签名按 docs/设计规格.md §7，T4/T6 依赖，不得改动）。
 *
 * 依赖 AndroidManifest.xml 里的 `<queries>`（MAIN/LAUNCHER）声明，
 * 否则 Android 11+ 上枚举不到其他应用。
 */
class AppCatalog(context: Context) {

    private val appContext: Context = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager

    /** 带桌面图标的应用，排除自身，按应用名排序。 */
    fun launchableApps(): List<AppEntry> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }

        val self = appContext.packageName
        val entries = LinkedHashMap<String, AppEntry>()
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == self) continue
            val label = runCatching { info.loadLabel(packageManager).toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
                ?: pkg
            if (!entries.containsKey(pkg)) {
                entries[pkg] = AppEntry(packageName = pkg, label = label)
            }
        }
        return entries.values.sortedWith(compareBy({ it.label }, { it.packageName }))
    }

    /** 取应用名；取不到时返回包名本身。 */
    fun labelOf(pkg: String): String {
        return try {
            val info = packageManager.getApplicationInfo(pkg, 0)
            val label = info.loadLabel(packageManager).toString()
            if (label.isBlank()) pkg else label
        } catch (t: Throwable) {
            pkg
        }
    }

    /** 取应用图标；取不到时返回 null。 */
    fun iconOf(pkg: String): Drawable? {
        return try {
            packageManager.getApplicationIcon(pkg)
        } catch (t: Throwable) {
            null
        }
    }
}
