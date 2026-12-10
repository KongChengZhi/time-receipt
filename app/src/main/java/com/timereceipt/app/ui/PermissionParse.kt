package com.timereceipt.app.ui

/**
 * 权限解析的纯函数（零 Compose、零 Android import）。
 *
 * 参照 ui/receipt/QuotaLine.kt 的做法：需要 JVM 单测的判定逻辑一律放这里，
 * 不放进带 Compose 依赖的界面文件。
 *
 * 覆盖三件事：
 * 1. 系统设置里「已启用的无障碍服务」字符串的解析（兼容完整类名与短类名 .service.X）；
 * 2. 厂商判断（小米 / 红米 / POCO 家族）；
 * 3. 引导卡里「需要用户手动确认」的项目清单（按厂商不同）。
 */

/** 引导卡里需要用户手动确认的项。 */
enum class ManualGuideKind {
    /** 小米自启动管理。 */
    AUTOSTART,

    /** 电池优化 / 省电白名单。 */
    BATTERY_WHITELIST,

    /** 小米「后台弹出界面」。 */
    BACKGROUND_POPUP
}

/**
 * 一个手动确认项：键（用于持久化）、标题、提示文案、跳转类型。
 *
 * [required] = 是不是**必做项**（2026-12-07 波次 3 · W18）：
 * 必做项的提示里写明「不做会怎样」，并在引导卡里更醒目地标出来。
 */
data class ManualGuideItem(
    val key: String,
    val title: String,
    val hint: String,
    val kind: ManualGuideKind,
    /** 是否必做；false = 建议做。 */
    val required: Boolean = false
)

/** 引导卡的解析与清单纯函数。 */
internal object PermissionParse {

    /** 键前缀：持久化时写成 manual_<key>。 */
    const val MANUAL_KEY_PREFIX = "manual_"

    /**
     * 判断系统设置里「已启用的无障碍服务」列表里是否包含本应用的服务。
     *
     * @param raw Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES 的原始字符串，形如
     *   com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService:...；
     *   null 或空串视为未开启。
     * @param packageName 本应用包名。
     * @param serviceClass 本应用无障碍服务的完整类名。
     */
    fun serviceEnabledInList(raw: String?, packageName: String, serviceClass: String): Boolean {
        if (raw.isNullOrBlank()) return false
        return raw.split(':').any { entry -> matchesService(entry, packageName, serviceClass) }
    }

    /**
     * 判断一条服务记录是否指向本应用的无障碍服务。
     *
     * 兼容三种写法（都忽略大小写、两端空白）：
     * - 完整类名：com.timereceipt.app/com.timereceipt.app.service.ReceiptAccessibilityService
     * - 短类名：com.timereceipt.app/.service.ReceiptAccessibilityService
     * - 只存简单类名：.service.ReceiptAccessibilityService / ReceiptAccessibilityService
     */
    fun matchesService(entry: String, packageName: String, serviceClass: String): Boolean {
        val trimmed = entry.trim()
        if (trimmed.isEmpty()) return false

        val slash = trimmed.indexOf('/')
        val pkg: String
        val name: String
        if (slash < 0) {
            pkg = ""
            name = trimmed
        } else {
            pkg = trimmed.substring(0, slash).trim()
            name = trimmed.substring(slash + 1).trim()
        }
        if (name.isEmpty()) return false

        // 短类名以 . 开头时要拼上包名才算完整类名。
        val resolved = when {
            name.startsWith(".") && pkg.isNotEmpty() -> pkg + name
            name.startsWith(".") -> packageName + name
            else -> name
        }
        if (resolved.equals(serviceClass, ignoreCase = true)) return true

        // 有些 OEM 只存简单类名，这时退化为「简单类名相同」判定。
        if (pkg.isEmpty()) {
            return simpleName(name).equals(simpleName(serviceClass), ignoreCase = true)
        }
        return false
    }

    /** 取类的简单名（最后一个 . 之后的部分）。 */
    fun simpleName(className: String): String {
        val trimmed = className.trim()
        val dot = trimmed.lastIndexOf('.')
        return if (dot < 0) trimmed else trimmed.substring(dot + 1)
    }

    /** 是否小米家族（小米 / 红米 / POCO），忽略大小写。 */
    fun isXiaomiFamily(manufacturer: String?): Boolean {
        val value = manufacturer?.trim()?.lowercase() ?: return false
        return value == "xiaomi" || value == "redmi" || value == "poco"
    }

    /**
     * 引导卡里需要用户手动确认的项目清单。
     *
     * - 小米家族三项：自启动、省电白名单、后台弹出界面；
     * - 其它品牌一项：通用的电池优化白名单（跳转系统「忽略电池优化」列表）。
     */
    fun manualGuideItems(isXiaomi: Boolean): List<ManualGuideItem> {
        if (isXiaomi) {
            return listOf(
                ManualGuideItem(
                    key = "autostart",
                    title = "小米自启动",
                    // 必做项：2026-12-07 真机实测（13:34 冻结 → 13:53 放行后不再冻结）。
                    // 文案写明后果，不夸大：系统「可能」冻结，不是「一定」。
                    hint = "必做。不放行的话，系统可能冻结本应用，统计和提醒会一起停掉。" +
                        "设置 → 应用管理 → 时间小票 → 自启动 → 打开「时间小票」。",
                    kind = ManualGuideKind.AUTOSTART,
                    required = true
                ),
                ManualGuideItem(
                    key = "battery",
                    title = "省电白名单",
                    hint = "建议做。设成「无限制」后，息屏时系统不会把后台间隔拉得过长，计时不容易丢。" +
                        "设置 → 应用管理 → 时间小票 → 省电策略 → 无限制",
                    kind = ManualGuideKind.BATTERY_WHITELIST
                ),
                ManualGuideItem(
                    key = "bg_popup",
                    title = "后台弹出界面",
                    hint = "建议做。不放行的话，退货单能写好，但你人还留在那个应用里。" +
                        "设置 → 应用管理 → 时间小票 → 权限管理 → 后台弹出界面 → 允许",
                    kind = ManualGuideKind.BACKGROUND_POPUP
                )
            )
        }
        return listOf(
            ManualGuideItem(
                key = "battery",
                title = "电池优化白名单",
                hint = "建议做。设成「不受限制」后，后台计时不容易被系统掐掉。" +
                    "设置 → 应用 → 时间小票 → 电池 → 不受限制",
                kind = ManualGuideKind.BATTERY_WHITELIST
            )
        )
    }
}
