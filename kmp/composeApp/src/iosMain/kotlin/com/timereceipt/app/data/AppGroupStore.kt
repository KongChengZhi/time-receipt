package com.timereceipt.app.data

import platform.Foundation.NSUserDefaults

/**
 * iOS 生产环境实现：App Group 共享的 `NSUserDefaults`。
 *
 * App Group id = `group.com.timereceipt.soft.ios`（与 `kmp/iosApp` 下四个 target 的
 * `.entitlements` 里配置的一致），
 *
 * 这样主 App 与扩展（widget 等）能读到同一份账本/设置。
 *
 * 与 Android `SharedPrefsStore` 的差别：
 * - 没有「apply / commit」两种通道之分：`NSUserDefaults` 写入内存后由系统自动持久化，
 *   所以 [putStringCommit] 退化为普通写入（与 [putString] 同路径）。
 * - 集合类型依赖 Kotlin → Foundation 的桥接（`List` ↔ `NSArray`）。
 *
 * ⚠️ **本文件在 Windows 上不会被编译**（iOS target 由 `hostIsMac` 守卫），
 * 且 Foundation 桥接行为**未在真机/模拟器上验证过**，需在 macOS 上跑一次构建 + 实机回归。
 *
 * ⚠️ 注释里**不要写「斜杠 + 星号 + 文件名」这种路径写法**：Kotlin 的块注释**可嵌套**，
 *   注释里再出现一次斜杠星号会再开一层注释，导致整文件 "Unclosed comment"（run #10 实测）。
 */
class AppGroupStore(
    private val defaults: NSUserDefaults =
        NSUserDefaults(suiteName = APP_GROUP_ID) ?: NSUserDefaults.standardUserDefaults
) : KeyValueStore {

    override fun getString(key: String): String? = defaults.stringForKey(key)

    override fun putString(key: String, value: String) {
        defaults.setObject(value, forKey = key)
    }

    override fun putStringCommit(key: String, value: String) {
        // NSUserDefaults 没有同步落盘通道，写入即入内存、由系统异步持久化。
        putString(key, value)
    }

    /**
     * 读字符串集合。
     *
     * ★ NSUserDefaults 只能存 NSArray（没有 NSSet），所以写进去的集合
     *   在读回来时是 **List**（Kotlin 侧）而不是 Set —— K7 修：
     *   原实现只认 Set，导致 iOS 上被管控清单（managed_packages）永远读成空集。
     *   现在两种形态都收。
     */
    override fun getStringSet(key: String): Set<String> {
        val raw = defaults.objectForKey(key) ?: return emptySet()
        val out = LinkedHashSet<String>()
        when (raw) {
            is Set<*> -> for (item in raw) {
                val text = item as? String ?: continue
                out += text
            }
            is List<*> -> for (item in raw) {
                val text = item as? String ?: continue
                out += text
            }
            else -> Unit
        }
        return out
    }

    override fun putStringSet(key: String, value: Set<String>) {
        defaults.setObject(value.toList(), forKey = key)
    }

    override fun getLong(key: String, default: Long): Long = defaults.integerForKey(key)

    override fun putLong(key: String, value: Long) {
        defaults.setObject(value, forKey = key)
    }

    override fun putLongCommit(key: String, value: Long) {
        putLong(key, value)
    }

    override fun getInt(key: String, default: Int): Int = defaults.integerForKey(key).toInt()

    override fun putInt(key: String, value: Int) {
        defaults.setObject(value, forKey = key)
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = defaults.boolForKey(key)

    override fun putBoolean(key: String, value: Boolean) {
        defaults.setObject(value, forKey = key)
    }

    override fun remove(key: String) {
        defaults.removeObjectForKey(key)
    }

    override fun keys(): Set<String> {
        val out = LinkedHashSet<String>()
        for (key in defaults.dictionaryRepresentation().keys) {
            val text = key as? String ?: continue
            out += text
        }
        return out
    }

    companion object {
        /** App Group id（与 `kmp/iosApp` 下四个 target 的 `.entitlements` 一致）。 */
        const val APP_GROUP_ID = "group.com.timereceipt.soft.ios"
    }
}

/** iOS 侧便利工厂：等价于正式版的 `Settings(context)`。 */
fun settingsOf(defaults: NSUserDefaults): Settings = Settings(AppGroupStore(defaults))

/** iOS 侧便利工厂：等价于正式版的 `Ledger(context)`。 */
fun ledgerOf(defaults: NSUserDefaults): Ledger = Ledger(AppGroupStore(defaults))

/** iOS 侧便利工厂：等价于正式版的 `RuntimeState(context)`。 */
fun runtimeStateOf(defaults: NSUserDefaults): RuntimeState = RuntimeState(AppGroupStore(defaults))
