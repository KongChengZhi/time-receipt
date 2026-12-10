package com.timereceipt.app.data

/**
 * 键值存储抽象（T3 定义；KMP 移植版）。
 *
 * 目的：让 [Settings] / [Ledger] 可以脱离任何平台运行时做纯 JVM 单元测试，
 * 不引入 Robolectric 或任何第三方库。
 *
 * 平台实现：
 * - Android：`androidMain` 的 [SharedPrefsStore]（包装 SharedPreferences）
 * - iOS：`iosMain` 的 `AppGroupStore`（包装 App Group 的 NSUserDefaults）
 * - 单元测试：[InMemoryStore]
 *
 * 本接口**不含任何 `android.*` 依赖**，因此可以放在 commonMain。
 */
interface KeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String)

    fun getStringSet(key: String): Set<String>
    fun putStringSet(key: String, value: Set<String>)

    fun getLong(key: String, default: Long): Long
    fun putLong(key: String, value: Long)

    fun getInt(key: String, default: Int): Int
    fun putInt(key: String, value: Int)

    fun getBoolean(key: String, default: Boolean): Boolean
    fun putBoolean(key: String, value: Boolean)

    fun remove(key: String)
    fun keys(): Set<String>

    /**
     * 同步落盘通道（`commit`）：用于**用户决策类**数据（单据、宽限），进程被 OEM 杀掉时不能丢。
     *
     * 审计 B4：`SharedPreferences.apply()` 是异步落盘，最后一批写可能在进程被杀时丢失。
     * 高频累加（tick）仍用 [putString] / [putLong] 的 apply 通道。
     *
     * 默认实现退化为 apply 通道，保证既有实现（以及测试用的自定义实现）不必改写即可编译。
     */
    fun putStringCommit(key: String, value: String) {
        putString(key, value)
    }

    /** [putStringCommit] 的 Long 版本。 */
    fun putLongCommit(key: String, value: Long) {
        putLong(key, value)
    }
}

/**
 * 单元测试用的内存实现（放在 common 源集，体积很小）。
 *
 * 线程安全性：单元测试单线程使用，不加锁。
 */
class InMemoryStore : KeyValueStore {

    private val values = LinkedHashMap<String, Any>()

    override fun getString(key: String): String? = values[key] as? String

    override fun putString(key: String, value: String) {
        values[key] = value
    }

    override fun putStringCommit(key: String, value: String) {
        values[key] = value
    }

    override fun getStringSet(key: String): Set<String> {
        @Suppress("UNCHECKED_CAST")
        val raw = values[key] as? Set<String> ?: return emptySet()
        return LinkedHashSet(raw)
    }

    override fun putStringSet(key: String, value: Set<String>) {
        values[key] = LinkedHashSet(value)
    }

    override fun getLong(key: String, default: Long): Long = values[key] as? Long ?: default

    override fun putLong(key: String, value: Long) {
        values[key] = value
    }

    override fun putLongCommit(key: String, value: Long) {
        values[key] = value
    }

    override fun getInt(key: String, default: Int): Int = values[key] as? Int ?: default

    override fun putInt(key: String, value: Int) {
        values[key] = value
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = values[key] as? Boolean ?: default

    override fun putBoolean(key: String, value: Boolean) {
        values[key] = value
    }

    override fun remove(key: String) {
        values.remove(key)
    }

    override fun keys(): Set<String> = LinkedHashSet(values.keys)
}
