package com.timereceipt.app.platform

/**
 * iOS 应用目录实现（K7 · iosMain actual）。
 *
 * ★ iOS 的平台性缺失（BRIDGE.md §6）：
 *   FamilyActivityPicker 返回的是**不透明 token**，既不能枚举也不能读出显示名，
 *   所以：
 *   - supportsEnumeration = false（界面改走系统选择器，commonMain 的 GoodsTab 已分支处理）；
 *   - listSelectableApps() = 空列表；
 *   - labelOf() = null（界面用「被管控 App」兜底，见 ManagedApp.FALLBACK_LABEL）；
 *   - iconBytesOf() = null（没有图标可取）。
 *
 * ★ 选择结果怎么回来：
 *   1. openSystemPicker → host.presentPicker()（Swift 侧弹 FamilyActivityPicker）；
 *   2. 用户选完 → Swift 侧 selectionDidChange → KotlinBridge.sendSelectionChanged
 *      → ComposeAppBridge.onSelectionChanged → 本类的 [onSelectionChanged]；
 *   3. Swift 只能报**占位下标**（ios.app.0 / ios.app.1 …），拿不到真名。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosAppCatalogPort : AppCatalogPort {

    override val supportsEnumeration: Boolean = false

    /** 系统选择器回来后的回调（宿主 / 界面等的就是它）。 */
    private var pendingPicker: ((List<ManagedApp>) -> Unit)? = null

    override fun listSelectableApps(): List<ManagedApp> = emptyList()

    override fun labelOf(id: String): String? = null

    override fun iconRefOf(id: String): String? = null

    override fun iconBytesOf(id: String): ByteArray? = null

    override fun openSystemPicker(onPicked: (List<ManagedApp>) -> Unit): Boolean {
        val host = ComposeAppBridge.host ?: return false
        pendingPicker = onPicked
        host.presentPicker()
        return true
    }

    /**
     * Swift 侧的选择变更回执（占位 id 列表）。
     *
     * 由 IosBridgeBus.selectionChangedListener 转调（宿主装配时接线）。
     */
    fun onSelectionChanged(appIds: List<String>) {
        val callback = pendingPicker
        pendingPicker = null
        val apps = appIds.map { ManagedApp(id = it, label = null, iconRef = null) }
        callback?.invoke(apps)
    }
}
