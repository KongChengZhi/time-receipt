package com.timereceipt.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * 复核 P3-c 的专项单测：
 * - 归档互斥（archiving 改 AtomicBoolean）：并发调用不得重入，异常后标志必须复位；
 * - 损坏原文备份改走 commit 同步通道（诊断证据不能因杀进程丢失）；
 * - 日切触发归档的路径不递归。
 *
 * 纯 JVM 单测，不依赖 Android 运行时。
 */
class LedgerP3Test {

    private val today: LocalDate = LocalDate.of(2026, 12, 4)

    private fun millisOf(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun dateStr(date: LocalDate): String = date.format(DateTimeFormatter.BASIC_ISO_DATE)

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

        assertTrue("损坏备份必须走 commit 通道", store.committed.contains("corrupt_20261204"))
        assertFalse("损坏备份不应走 apply 通道", store.applied.contains("corrupt_20261204"))
        assertEquals("备份内容必须是损坏原文", "not json", store.getString("corrupt_20261204"))
    }

    @Test
    fun 数据未损坏时不触发任何提交通道写入() {
        val store = RecordingStore()
        val ledger = Ledger(store) { millisOf(today) }

        ledger.addSeconds("com.a", 60L, 10)
        ledger.today()

        assertFalse("常态路径不应有 commit 写入", store.committed.contains("corrupt_20261204"))
    }

    // ---- 归档互斥 ----

    @Test
    fun 并发调用归档不会重入且结束后标志复位() {
        val store = BlockingKeysStore()
        val ledger = Ledger(store) { millisOf(today) }

        val worker = Thread { ledger.archiveIfNeeded() }
        worker.start()
        assertTrue("归档线程应进入归档体", store.enteredKeys.await(5, TimeUnit.SECONDS))

        // 此刻 archiving 标志为 true：并发调用必须立即返回，不得再进归档体
        ledger.archiveIfNeeded()
        assertEquals("并发调用不得重入归档体", 1, store.keysCalls.get())

        store.releaseKeys.countDown()
        worker.join(5000)
        assertFalse("归档线程应已结束", worker.isAlive)
        assertEquals("归档体只应执行一次", 1, store.keysCalls.get())

        // 标志已复位：之后仍可正常归档
        ledger.archiveIfNeeded()
        assertEquals("复位后应能再次归档", 2, store.keysCalls.get())
    }

    @Test
    fun 归档抛异常后标志仍会复位() {
        val store = FailingKeysStore()
        val ledger = Ledger(store) { millisOf(today) }

        try {
            ledger.archiveIfNeeded()
            fail("应当抛出异常")
        } catch (e: IllegalStateException) {
            // 预期：归档体内部抛错
        }

        ledger.archiveIfNeeded()
        assertEquals("异常后应复位标志，允许再次归档", 2, store.keysCalls.get())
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

        now = millisOf(today.plusDays(1))
        val record = ledger.today()

        assertEquals("20261205", record.date)
        assertFalse("过期记录应被日切归档清理", store.keys().contains("day_$old"))
        assertEquals("日期指针应更新到新日期", "20261205", store.getString("ledger_current_date"))
    }

    /**
     * 在 keys() 上挂起的存储：把另一个线程稳定地卡在归档体内部，用来做并发断言。
     *
     * 不依赖超时竞速：进入与放行都由 CountDownLatch 显式控制。
     */
    private class BlockingKeysStore : KeyValueStore {

        private val values = LinkedHashMap<String, String>()
        private val lock = Any()

        val enteredKeys = CountDownLatch(1)
        val releaseKeys = CountDownLatch(1)
        val keysCalls = AtomicInteger(0)

        override fun getString(key: String): String? = synchronized(lock) { values[key] }

        override fun putString(key: String, value: String) {
            synchronized(lock) { values[key] = value }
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
            synchronized(lock) { values.remove(key) }
        }

        override fun keys(): Set<String> {
            keysCalls.incrementAndGet()
            enteredKeys.countDown()
            releaseKeys.await(5, TimeUnit.SECONDS)
            return synchronized(lock) { LinkedHashSet(values.keys) }
        }
    }

    /** 第一次 keys() 抛异常、第二次正常：验证 finally 里复位了互斥标志。 */
    private class FailingKeysStore : KeyValueStore {

        private val values = LinkedHashMap<String, String>()
        private val lock = Any()

        val keysCalls = AtomicInteger(0)

        override fun getString(key: String): String? = synchronized(lock) { values[key] }

        override fun putString(key: String, value: String) {
            synchronized(lock) { values[key] = value }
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
            synchronized(lock) { values.remove(key) }
        }

        override fun keys(): Set<String> {
            if (keysCalls.incrementAndGet() == 1) {
                throw IllegalStateException("模拟归档体内部异常")
            }
            return synchronized(lock) { LinkedHashSet(values.keys) }
        }
    }
}
