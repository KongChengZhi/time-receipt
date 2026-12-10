package com.timereceipt.app.data

/**
 * 记录型存储（测试用）：在 [InMemoryStore] 之上记录每一次写入走的是哪条通道。
 *
 * 用途：验证审计 B4 的落盘路由——
 * - `applied`：apply 通道（异步落盘，高频累加走这里）
 * - `committed`：commit 通道（同步落盘，用户决策记录走这里）
 *
 * 说明：[remove] 也记在 `applied` 里（删除没有 commit 通道）。
 */
class RecordingStore : KeyValueStore {

    /** 走 apply 通道写过的 key（按写入顺序）。 */
    val applied = mutableListOf<String>()

    /** 走 commit 通道写过的 key（按写入顺序）。 */
    val committed = mutableListOf<String>()

    private val inner = InMemoryStore()

    override fun getString(key: String): String? = inner.getString(key)

    override fun putString(key: String, value: String) {
        applied += key
        inner.putString(key, value)
    }

    override fun putStringCommit(key: String, value: String) {
        committed += key
        inner.putStringCommit(key, value)
    }

    override fun getStringSet(key: String): Set<String> = inner.getStringSet(key)

    override fun putStringSet(key: String, value: Set<String>) {
        applied += key
        inner.putStringSet(key, value)
    }

    override fun getLong(key: String, default: Long): Long = inner.getLong(key, default)

    override fun putLong(key: String, value: Long) {
        applied += key
        inner.putLong(key, value)
    }

    override fun putLongCommit(key: String, value: Long) {
        committed += key
        inner.putLongCommit(key, value)
    }

    override fun getInt(key: String, default: Int): Int = inner.getInt(key, default)

    override fun putInt(key: String, value: Int) {
        applied += key
        inner.putInt(key, value)
    }

    override fun getBoolean(key: String, default: Boolean): Boolean = inner.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) {
        applied += key
        inner.putBoolean(key, value)
    }

    override fun remove(key: String) {
        applied += key
        inner.remove(key)
    }

    override fun keys(): Set<String> = inner.keys()
}
