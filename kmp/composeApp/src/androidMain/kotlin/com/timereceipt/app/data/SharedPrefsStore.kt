package com.timereceipt.app.data

import android.content.Context
import android.content.SharedPreferences

/**
 * Android 生产环境实现：包装 SharedPreferences，文件名固定为 `time_receipt_prefs`。
 *
 * 正式版这个类在 `app/src/main/.../data/KeyValueStore.kt` 里，
 * 因为它依赖 `android.content.Context`，KMP 移植时必须拆到 `androidMain`。
 */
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
 * Android 侧便利工厂：等价于正式版的 `Settings(context)`。
 *
 * 正式版把 `Context` 便利构造函数直接写在类里；commonMain 不能引用 `android.*`，
 * 所以这里用平台侧工厂函数补上同样的入口。
 */
fun settingsOf(context: Context): Settings = Settings(SharedPrefsStore(context))

/** 等价于正式版的 `Ledger(context)`。 */
fun ledgerOf(context: Context): Ledger = Ledger(SharedPrefsStore(context))

/** 等价于正式版的 `RuntimeState(context)`。 */
fun runtimeStateOf(context: Context): RuntimeState = RuntimeState(SharedPrefsStore(context))

/** 直接拿到本应用的 SharedPreferences 包装（想要自己控制文件名/复用时用）。 */
fun Context.sharedPrefsStore(): SharedPrefsStore = SharedPrefsStore(this)
