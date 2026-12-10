package com.timereceipt.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * 键值存储抽象（T3 定义）。
 *
 * 目的：让 [Settings] / [Ledger] 可以脱离 Android 运行时做纯 JVM 单元测试，
 * 不引入 Robolectric 或任何第三方库。
 *
 * 默认实现是 [SharedPrefsStore]（包装 SharedPreferences）；
 * 单元测试用 [InMemoryStore]。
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

/** 生产环境实现：包装 SharedPreferences，文件名固定为 `time_receipt_prefs`。 */
class SharedPrefsStore(context: Context) : KeyValueStore {

    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }

    override fun putStringCommit(key: String, value: String) {
        prefs.edit().putString(key, value).commit()
    }

    override fun getStringSet(key: String): Set<String> {
        // SharedPreferences 返回的集合不可被外部修改，复制一份返回
        val raw = prefs.getStringSet(key, null) ?: return emptySet()
        return LinkedHashSet(raw)
    }

    override fun putStringSet(key: String, value: Set<String>) {
        prefs.edit().putStringSet(key, LinkedHashSet(value)).apply()
    }

    override fun getLong(key: String, default: Long): Long = prefs.getLong(key, default)

    override fun putLong(key: String, value: Long) {
        prefs.edit().putLong(key, value).apply()
    }

    override fun putLongCommit(key: String, value: Long) {
        prefs.edit().putLong(key, value).commit()
    }

    override fun getInt(key: String, default: Int): Int = prefs.getInt(key, default)

    override fun putInt(key: String, value: Int) {
        prefs.edit().putInt(key, value).apply()
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = prefs.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }

    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    override fun keys(): Set<String> = LinkedHashSet(prefs.all.keys)

    companion object {
        const val PREFS_NAME = "time_receipt_prefs"
    }
}

/**
 * 单元测试用的内存实现（放在 main 源集，体积很小）。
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
