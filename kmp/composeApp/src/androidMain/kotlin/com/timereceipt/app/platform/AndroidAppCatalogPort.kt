package com.timereceipt.app.platform

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import android.os.Build
import java.io.ByteArrayOutputStream

/**
 * Android 应用目录实现（K5 androidMain · 真实实现，基于 PackageManager）。
 *
 * 对应正式版 `data/AppCatalog.kt`（T3），但**不搬**那个类：
 * 本实现是平台层的无状态版本，只依赖 `Context`。
 *
 * ★ Android 11+ 限制：`PackageManager.queryIntentActivities` 要枚举别的应用，
 *   宿主 manifest 必须声明 `<queries>`（ACTION_MAIN + CATEGORY_LAUNCHER）。
 *   **KMP 宿主的 manifest 目前没有这段**（K5 不拥有 manifest 文件）→
 *   在 Android 11+ 设备上本方法会返回空列表。
 *   → 已列入「需要 root 代改」清单。
 *
 * 图标：`Drawable` → PNG 字节（commonMain 侧再解码成 ImageBitmap）。
 */
class AndroidAppCatalogPort(context: Context) : AppCatalogPort {

    private val appContext: Context = context.applicationContext
    private val packageManager: PackageManager = appContext.packageManager

    override val supportsEnumeration: Boolean = true

    override fun listSelectableApps(): List<ManagedApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            packageManager.queryIntentActivities(intent, 0)
        }

        val self = appContext.packageName
        val entries = LinkedHashMap<String, ManagedApp>()
        for (info in resolved) {
            val activityInfo = info.activityInfo ?: continue
            val pkg = activityInfo.packageName ?: continue
            if (pkg == self || entries.containsKey(pkg)) continue
            val label = runCatching { info.loadLabel(packageManager).toString() }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }
            entries[pkg] = ManagedApp(id = pkg, label = label, iconRef = pkg)
        }
        return entries.values.sortedWith(
            compareBy(
                { it.displayLabel },
                { it.id }
            )
        )
    }

    override fun labelOf(id: String): String? {
        return try {
            val info = packageManager.getApplicationInfo(id, 0)
            info.loadLabel(packageManager).toString().takeIf { it.isNotBlank() }
        } catch (t: Throwable) {
            null
        }
    }

    override fun iconRefOf(id: String): String? = id

    override fun iconBytesOf(id: String): ByteArray? {
        val drawable: Drawable = try {
            packageManager.getApplicationIcon(id)
        } catch (t: Throwable) {
            return null
        }
        return drawableToPng(drawable)
    }

    /**
     * Android 没有「系统应用选择器」这种统一入口（选择被管控 App 是本应用自绘列表），
     * 因此返回 false，界面走自绘清单。
     */
    override fun openSystemPicker(onPicked: (List<ManagedApp>) -> Unit): Boolean = false

    private fun drawableToPng(drawable: Drawable): ByteArray? {
        return try {
            val width = drawable.intrinsicWidth.coerceAtLeast(1)
            val height = drawable.intrinsicHeight.coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            drawable.setBounds(0, 0, width, height)
            drawable.draw(canvas)
            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            out.toByteArray()
        } catch (t: Throwable) {
            null
        }
    }
}
