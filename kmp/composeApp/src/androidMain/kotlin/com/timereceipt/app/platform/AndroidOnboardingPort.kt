package com.timereceipt.app.platform

import android.content.Context
import com.timereceipt.app.ui.ManualGuideKind
import com.timereceipt.app.ui.PermissionParse

/**
 * Android 引导端口实现（K4c androidMain）。
 *
 * 引导项清单与正式版一致：
 * 1. 无障碍服务（自动检测）；
 * 2. 通知权限（自动检测）；
 * 3.. 厂商手动项（小米三项 / 其它品牌一项），需要用户点「我已完成」。
 *
 * 持久化沿用正式版的 SharedPreferences（`time_receipt_ui_prefs`）与键位：
 * - `guide_completed`：引导是否收起；
 * - `manual_<key>`：手动项是否已确认。
 */
class AndroidOnboardingPort(
    private val context: Context,
    private val isXiaomi: Boolean = PermissionParse.isXiaomiFamily(android.os.Build.MANUFACTURER)
) : OnboardingPort {

    private val prefs = context.getSharedPreferences(
        AndroidPermissionPort.UI_PREFS_NAME,
        Context.MODE_PRIVATE
    )

    override fun items(): List<OnboardingItem> {
        val list = ArrayList<OnboardingItem>(2 + MANUAL_ITEM_COUNT_HINT)
        list.add(
            OnboardingItem(
                key = KEY_ACCESSIBILITY,
                title = "无障碍服务",
                hint = accessibilityHint(),
                kind = OnboardingItemKind.ACCESSIBILITY,
                required = true
            )
        )
        list.add(
            OnboardingItem(
                key = KEY_NOTIFICATION,
                title = "通知权限",
                hint = "用于把小票提醒与打印催缴送到通知栏。",
                kind = OnboardingItemKind.NOTIFICATION,
                required = true
            )
        )
        PermissionParse.manualGuideItems(isXiaomi).forEach { item ->
            list.add(
                OnboardingItem(
                    key = item.key,
                    title = item.title,
                    hint = item.hint,
                    kind = when (item.kind) {
                        ManualGuideKind.AUTOSTART -> OnboardingItemKind.MANUAL_AUTOSTART
                        ManualGuideKind.BATTERY_WHITELIST -> OnboardingItemKind.MANUAL_BATTERY
                        ManualGuideKind.BACKGROUND_POPUP -> OnboardingItemKind.MANUAL_BACKGROUND
                    },
                    required = item.required
                )
            )
        }
        return list
    }

    override fun guideCompleted(): Boolean =
        prefs.getBoolean(KEY_GUIDE_COMPLETED, false)

    override fun setGuideCompleted(value: Boolean) {
        prefs.edit().putBoolean(KEY_GUIDE_COMPLETED, value).apply()
    }

    override fun confirmedKeys(): Set<String> {
        val confirmed = LinkedHashSet<String>()
        items().filter { it.manual }.forEach { item ->
            if (prefs.getBoolean(PermissionParse.MANUAL_KEY_PREFIX + item.key, false)) {
                confirmed.add(item.key)
            }
        }
        return confirmed
    }

    override fun confirm(key: String) {
        prefs.edit().putBoolean(PermissionParse.MANUAL_KEY_PREFIX + key, true).apply()
    }

    override fun completedSummary(): String = "无障碍、通知和后台放行都确认过了。"

    /** 无障碍项的提示文案：Android 13+ 侧载安装还要开「允许受限设置」。 */
    private fun accessibilityHint(): String = buildString {
        append("用于识别你正在看哪个商品，只读取应用包名，不读屏幕内容。")
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
            append("侧载安装的还要在应用信息页右上角菜单里打开「允许受限设置」，否则服务开不起来。")
        }
    }

    companion object {
        const val KEY_ACCESSIBILITY = "accessibility"
        const val KEY_NOTIFICATION = "notification"
        const val KEY_GUIDE_COMPLETED = "guide_completed"

        /** 手动项最多三项（小米）。 */
        private const val MANUAL_ITEM_COUNT_HINT = 3
    }
}
