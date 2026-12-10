package com.timereceipt.app.data

import com.timereceipt.app.platform.IosAppGroup

/**
 * App Group 存储 + **宽限镜像**（K7 · iosMain）。
 *
 * ★ 为什么要有镜像：
 *   Kotlin 侧把宽限写在 K3 的键上（grace_until_&lt;pkg&gt;，按应用分），
 *   而 Swift 侧解除拦截时读的是 **单个** 全局键（ios.grace_until）——
 *   两边键不同 → iOS 上「宽限到期自动放行」永远不发生（用户被一直拦着）。
 *   这里把 Kotlin 写的宽限**顺手镜像**一份到 ios.grace_until，
 *   Swift 的 ScreenTimeCoordinator.enforceGrace() 就能读到了。
 *
 * ★ 只有一个全局槽位的代价：多应用时以**最后一次写入**为准
 *   （iOS 上 Shield 本来就是「当前拦着的那些应用」的粒度，够用）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
internal class IosMirroredStore(private val inner: KeyValueStore) : KeyValueStore {

    override fun getString(key: String): String? = inner.getString(key)

    override fun putString(key: String, value: String) = inner.putString(key, value)

    override fun putStringCommit(key: String, value: String) = inner.putStringCommit(key, value)

    override fun getStringSet(key: String): Set<String> = inner.getStringSet(key)

    override fun putStringSet(key: String, value: Set<String>) = inner.putStringSet(key, value)

    override fun getLong(key: String, default: Long): Long = inner.getLong(key, default)

    override fun putLong(key: String, value: Long) = inner.putLong(key, value)

    /**
     * 宽限走的是 **commit 通道**（用户决策类数据，进程被杀不能丢），
     * 所以镜像也挂在这里。
     */
    override fun putLongCommit(key: String, value: Long) {
        inner.putLongCommit(key, value)
        if (key.startsWith(GRACE_PREFIX)) {
            IosAppGroup.putLong(IosAppGroup.KEY_GRACE_UNTIL, value)
        }
    }

    override fun getInt(key: String, default: Int): Int = inner.getInt(key, default)

    override fun putInt(key: String, value: Int) = inner.putInt(key, value)

    override fun getBoolean(key: String, default: Boolean): Boolean = inner.getBoolean(key, default)

    override fun putBoolean(key: String, value: Boolean) = inner.putBoolean(key, value)

    override fun remove(key: String) = inner.remove(key)

    override fun keys(): Set<String> = inner.keys()

    companion object {
        /** K3 的宽限键前缀（Settings 里是 grace_until_ + pkg）。 */
        const val GRACE_PREFIX: String = "grace_until_"
    }
}
