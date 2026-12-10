package com.timereceipt.app.platform

/**
 * 被管控应用（商品）的目录端口。
 *
 * 平台无关：commonMain 零 android.* import。
 *
 * ★ 能力差异（docs/iOS移植-统筹方案.md §3）：
 * - Android：`PackageManager` 枚举带桌面图标的应用，可列清单、取名、取图标；
 *   id = 包名。
 * - iOS：`FamilyActivityPicker` 返回**不透明 token**，无法枚举 / 搜索 / 自绘列表，
 *   也可能拿不到显示名与图标（风险 S1）。因此：
 *   - `supportsEnumeration` = false；
 *   - `listSelectableApps()` 返回空列表（只能走 `openSystemPicker`）；
 *   - `label` 可能为 null（拿不到名就只显示「被管控 App」）。
 *
 * KMP 验证宿主（androidMain）用真实 `PackageManager` 实现；
 * iOS actual 是骨架（K6 用 `FamilyActivityPicker` 补齐）。
 */
interface AppCatalogPort {

    /**
     * 平台是否支持「自行枚举可选应用」。
     *
     * false = 只能由系统选择器（iOS `FamilyActivityPicker`）返回不透明 token，
     * 界面应显示「用系统选择器挑选」而不是自绘列表。
     */
    val supportsEnumeration: Boolean

    /**
     * 可被管控的应用清单（已排除自身）。
     *
     * 平台不支持枚举时返回**空列表**（不是 null，避免调用方到处判空）。
     */
    fun listSelectableApps(): List<ManagedApp>

    /**
     * 取应用显示名；取不到（iOS token 不透明）返回 null。
     *
     * @param id Android = 包名；iOS = 不透明 token。
     */
    fun labelOf(id: String): String?

    /**
     * 取图标引用（平台不透明字符串）。
     *
     * 约定：Android actual 返回包名本身（图标由 `appIconPainter(iconRef)` 解析）；
     * iOS 通常返回 null（拿不到图标）。
     */
    fun iconRefOf(id: String): String?

    /**
     * 取应用图标的字节数据（PNG）。
     *
     * UI 侧需要画图标，但 Android 的 `Drawable` / iOS 的 `UIImage` 都不是平台无关类型，
     * 所以统一成**字节**：commonMain 拿到 `ByteArray` 后自行解码成 `ImageBitmap`。
     *
     * @return PNG 字节；取不到（iOS token 不透明 / 无图标 / 读失败）返回 null。
     */
    fun iconBytesOf(id: String): ByteArray?

    /**
     * 打开系统应用选择器（iOS `FamilyActivityPicker`）。
     *
     * @param onPicked 用户选完后回调（可能为空选 = 取消）。
     * @return true = 已请求系统选择器；false = 平台不支持（调用方改走自绘列表）。
     */
    fun openSystemPicker(onPicked: (List<ManagedApp>) -> Unit): Boolean
}

/**
 * 一个可被管控的应用（商品）。
 *
 * @param id 平台内唯一标识：Android = 包名；iOS = 不透明 token。
 * @param label 显示名；**可空**（iOS 可能拿不到名）。
 * @param iconRef 图标引用（平台不透明字符串）；可空。
 */
data class ManagedApp(
    val id: String,
    val label: String?,
    val iconRef: String?
) {
    /** 显示名兜底：拿不到名时统一叫「被管控 App」（不编造名字）。 */
    val displayLabel: String get() = label?.takeIf { it.isNotBlank() } ?: FALLBACK_LABEL

    companion object {
        /** 拿不到显示名时的兜底称呼（规格用词：被管控 App）。 */
        const val FALLBACK_LABEL = "被管控 App"
    }
}
