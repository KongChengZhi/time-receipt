package com.timereceipt.app.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 复核 P3-c 的专项单测：
 * - 归档互斥（archiving 改 AtomicBoolean）：并发调用不得重入，异常后标志必须复位；
 * - 损坏原文备份改走 commit 同步通道（诊断证据不能因杀进程丢失）；
 * - 日切触发归档的路径不递归。
 *
 * 纯 JVM 单测，不依赖 Android 运行时。
 *
 * **KMP 移植说明（并发用例的机制改写）**：
 * 正式版用 `java.util.concurrent.CountDownLatch` + `Thread` 把另一个线程稳定地卡在归档体内部，
 * 再从主线程并发调用一次 `archiveIfNeeded()`。
 * commonTest 里没有线程与锁（`Thread` / `CountDownLatch` / `synchronized` 都是 JVM 专属，
 * 而 `commonTest` 必须对 iOS target 也能编译），所以这里改成**确定性重入**：
 * 让存储的 `keys()` 在归档体内部回调一次 `archiveIfNeeded()`——
 * 「归档进行中又来一次调用」这个时序被精确复现，且不依赖超时竞速。
 * 被测的守卫（`compareAndSet(false, true)` 的不可重入 + finally 复位）与断言的**期望值一条未改**
 * （并发调用后 keys 调用次数仍为 1、复位后可再次归档为 2）。
 *
 * ★ **覆盖降级说明（K11f 复核补注）**：正式版是 `Thread` + `CountDownLatch` 的**真并行**，
 * 本移植因 commonTest 的跨平台约束（`Thread` / `CountDownLatch` / `synchronized` 都是 JVM 专属，
 * 而 commonTest 必须对 iOS target 也能编译）改成**同线程确定性重入**：
 * 时序被精确复现，但**跨线程 CAS 竞争下的内存可见性覆盖降级**——
 * 期望值 1 / 1 / 2 未变、并发强度下降，真并行用例待 JVM 专用测试源集补。
 */
class LedgerP3Test {

    private val today: PlainDate = PlainDate(2026, 12, 4)

    private fun millisOf(date: PlainDate): Long = localStartOfDayMillis(date)

    private fun dateStr(date: PlainDate): String = date.formatBasic()

    private fun dayJson(date: String): String {
        val hourly = (0 until 24).joinToString(",")
        return """{"date":"$date","totalSeconds":10,"perPackageSeconds":{"com.example.app":10},""" +
            """"hourlySeconds":[$hourly],"receipts":[],"refunds":0}"""
    }

    // ---- 损坏备份走 commit 通道 ----

    @Test
    fun 损坏备份走提交通道而非常规异步通道() {
        val store = RecordingStore()
        store.putString("day_20261204", "not json")
        val ledger = Ledger(store) { millisOf(today) }

        ledger.today()

        assertTrue(store.committed.contains("corrupt_20261204"), "损坏备份必须走 commit 通道")
        assertFalse(store.applied.contains("corrupt_20261204"), "损坏备份不应走 apply 通道")
        assertEquals("not json", store.getString("corrupt_20261204"), "备份内容必须是损坏原文")
    }

    @Test
    fun 数据未损坏时不触发任何提交通道写入() {
        val store = RecordingStore()
        val ledger = Ledger(store) { millisOf(today) }

        ledger.addSeconds("com.a", 60L, 10)
        ledger.today()

        assertFalse(store.committed.contains("corrupt_20261204"), "常态路径不应有 commit 写入")
    }

    // ---- 归档互斥 ----

    @Test
    fun 并发调用归档不会重入且结束后标志复位() {
        val store = ReentrantKeysStore()
        val ledger = Ledger(store) { millisOf(today) }

        // 归档体内部再触发一次归档（等价于「另一个线程在归档进行中并发调用」）
        var entered = false
        store.onKeys = {
            entered = true
            ledger.archiveIfNeeded()
        }

        ledger.archiveIfNeeded()

        assertTrue(entered, "归档体应已执行")
        assertEquals(1, store.keysCalls, "并发调用不得重入归档体")
        assertEquals(1, store.keysCalls, "归档体只应执行一次")

        // 标志已复位：之后仍可正常归档
        store.onKeys = null
        ledger.archiveIfNeeded()
        assertEquals(2, store.keysCalls, "复位后应能再次归档")
    }

    @Test
    fun 归档抛异常后标志仍会复位() {
        val store = FailingKeysStore()
        val ledger = Ledger(store) { millisOf(today) }

        assertFailsWith<IllegalStateException> {
            ledger.archiveIfNeeded()
        }

        ledger.archiveIfNeeded()
        assertEquals(2, store.keysCalls, "异常后应复位标志，允许再次归档")
    }

    // ---- 日切触发路径 ----

    @Test
    fun 日切触发归档不会递归且过期记录被清理() {
        val store = RecordingStore()
        var now = millisOf(today)
        val ledger = Ledger(store) { now }
        ledger.today()
        val old = dateStr(today.minusDays(40))
        store.putString("day_$old", dayJson(old))

        now = millisOf(today.minusDays(-1L))
        val record = ledger.today()

        assertEquals("20261205", record.date)
        assertFalse(store.keys().contains("day_$old"), "过期记录应被日切归档清理")
        assertEquals("20261205", store.getString("ledger_current_date"), "日期指针应更新到新日期")
    }

    /**
     * 在 keys() 上挂起的存储：在归档体内部回调 `archiveIfNeeded()`，用来做「重入不得再进归档体」的断言。
     *
     * 不依赖超时竞速：回调与放行都是显式控制。
     */
    private class ReentrantKeysStore : KeyValueStore {

        private val values = LinkedHashMap<String, String>()

        /** keys() 被调用的次数（正式版用 AtomicInteger，commonTest 里用普通计数即可）。 */
        var keysCalls = 0
            private set

        /** keys() 内部触发的回调（用来在归档体内部再调一次 archiveIfNeeded）。 */
        var onKeys: (() -> Unit)? = null

        override fun getString(key: String): String? = values[key]

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun getStringSet(key: String): Set<String> = emptySet()

        override fun putStringSet(key: String, value: Set<String>) = Unit

        override fun getLong(key: String, default: Long): Long = default

        override fun putLong(key: String, value: Long) = Unit

        override fun getInt(key: String, default: Int): Int = default

        override fun putInt(key: String, value: Int) = Unit

        override fun getBoolean(key: String, default: Boolean): Boolean = default

        override fun putBoolean(key: String, value: Boolean) = Unit

        override fun remove(key: String) {
            values.remove(key)
        }

        override fun keys(): Set<String> {
            keysCalls += 1
            onKeys?.invoke()
            return LinkedHashSet(values.keys)
        }
    }

    /** 第一次 keys() 抛异常、第二次正常：验证 finally 里复位了互斥标志。 */
    private class FailingKeysStore : KeyValueStore {

        private val values = LinkedHashMap<String, String>()

        var keysCalls = 0
            private set

        override fun getString(key: String): String? = values[key]

        override fun putString(key: String, value: String) {
            values[key] = value
        }

        override fun getStringSet(key: String): Set<String> = emptySet()

        override fun putStringSet(key: String, value: Set<String>) = Unit

        override fun getLong(key: String, default: Long): Long = default

        override fun putLong(key: String, value: Long) = Unit

        override fun getInt(key: String, default: Int): Int = default

        override fun putInt(key: String, value: Int) = Unit

        override fun getBoolean(key: String, default: Boolean): Boolean = default

        override fun putBoolean(key: String, value: Boolean) = Unit

        override fun remove(key: String) {
            values.remove(key)
        }

        override fun keys(): Set<String> {
            keysCalls += 1
            if (keysCalls == 1) {
                throw IllegalStateException("模拟归档体内部异常")
            }
            return LinkedHashSet(values.keys)
        }
    }
}
