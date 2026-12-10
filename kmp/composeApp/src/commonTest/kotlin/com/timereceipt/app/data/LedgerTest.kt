package com.timereceipt.app.data

import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * 账本单元测试（纯 JVM，不依赖 Android 运行时）。
 *
 * KMP 移植说明：
 * - `java.time.LocalDate` → 纯 Kotlin 的 [PlainDate]（公历 ↔ epochDay 换算）；
 * - `LocalDate.atStartOfDay(ZoneId.systemDefault())` → [localStartOfDayMillis]
 *   （Android actual 用 `java.time`，与正式版逐字等价）；
 * - `LocalDate.format(BASIC_ISO_DATE)` → [PlainDate.formatBasic]；
 * - `org.junit.Assert.assertArrayEquals` → `kotlin.test.assertContentEquals`。
 *
 * 断言的**期望值一条未改**。
 */
class LedgerTest {

    private val today: PlainDate = PlainDate(2026, 12, 4)

    private fun millisOf(date: PlainDate): Long = localStartOfDayMillis(date)

    private fun dateStr(date: PlainDate): String = date.formatBasic()

    private fun credit(id: Long = 1L): Receipt = Receipt(
        id = id,
        timestamp = id,
        pkg = "com.tencent.mm",
        appLabel = "微信",
        minutes = 5,
        dueUnits = 3,
        note = "就看一眼，马上回",
        kind = ReceiptKind.CREDIT,
        trigger = TriggerType.OPEN_APP
    )

    private fun refund(id: Long = 2L): Receipt = credit(id).copy(
        minutes = 0,
        dueUnits = 0,
        note = "",
        kind = ReceiptKind.REFUND,
        trigger = TriggerType.DAILY_LIMIT
    )

    private fun dayJson(date: String): String {
        val hourly = (0 until 24).joinToString(",")
        return """{"date":"$date","totalSeconds":10,"perPackageSeconds":{"com.example.app":10},""" +
            """"hourlySeconds":[$hourly],"receipts":[],"refunds":0}"""
    }

    @Test
    fun 新账本的今日记录全为零且日期正确() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }

        val record = ledger.today()

        assertEquals("20261204", record.date)
        assertEquals(0L, record.totalSeconds)
        assertTrue(record.perPackageSeconds.isEmpty())
        assertEquals(24, record.hourlySeconds.size)
        assertEquals(0, record.hourlySeconds.sum())
        assertTrue(record.receipts.isEmpty())
        assertEquals(0, record.refunds)
    }

    @Test
    fun 累加秒数后总量分包与分小时都正确() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }

        ledger.addSeconds("com.a", 60L, 10)
        ledger.addSeconds("com.a", 30L, 10)
        ledger.addSeconds("com.b", 20L, 11)

        val record = ledger.today()
        assertEquals(110L, record.totalSeconds)
        assertEquals(90L, record.perPackageSeconds["com.a"])
        assertEquals(20L, record.perPackageSeconds["com.b"])
        assertEquals(90, record.hourlySeconds[10])
        assertEquals(20, record.hourlySeconds[11])
        assertEquals(0, record.hourlySeconds[12])
    }

    @Test
    fun 零秒与负秒不改变任何数据() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }
        ledger.addSeconds("com.a", 60L, 10)

        ledger.addSeconds("com.a", 0L, 10)
        ledger.addSeconds("com.a", -30L, 11)

        val record = ledger.today()
        assertEquals(60L, record.totalSeconds)
        assertEquals(60L, record.perPackageSeconds["com.a"])
        assertEquals(60, record.hourlySeconds[10])
        assertEquals(0, record.hourlySeconds[11])
        assertFalse(record.perPackageSeconds.containsKey("com.b"))
    }

    @Test
    fun 小时越界会被裁剪到零到二十三() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }

        ledger.addSeconds("com.a", 30L, 25)
        ledger.addSeconds("com.b", 40L, -1)

        val record = ledger.today()
        assertEquals(30, record.hourlySeconds[23])
        assertEquals(40, record.hourlySeconds[0])
        assertEquals(70L, record.totalSeconds)
    }

    @Test
    fun 赊账单进列表退货单只加退货计数() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }

        ledger.addReceipt(credit(1L))
        ledger.addReceipt(refund(2L))
        ledger.addReceipt(refund(3L))

        val record = ledger.today()
        assertEquals(1, record.receipts.size, "只有赊账进列表")
        assertEquals("微信", record.receipts[0].appLabel)
        assertEquals(ReceiptKind.CREDIT, record.receipts[0].kind)
        assertEquals(2, record.refunds, "两次退货计数为 2")
    }

    @Test
    fun 跨日后今日清零且旧日期数据仍可查到() {
        var now = millisOf(today)
        val ledger = Ledger(InMemoryStore()) { now }
        ledger.addSeconds("com.a", 60L, 10)

        now = millisOf(today.minusDays(-1L))
        val fresh = ledger.today()

        assertEquals("20261205", fresh.date)
        assertEquals(0L, fresh.totalSeconds)
        assertTrue(fresh.perPackageSeconds.isEmpty())
        assertEquals(0, fresh.hourlySeconds.sum())

        val week = ledger.last7Days()
        val yesterday = week.first { it.date == "20261204" }
        assertEquals(60L, yesterday.totalSeconds)
        assertEquals(60L, yesterday.perPackageSeconds["com.a"])
        assertEquals(60, yesterday.hourlySeconds[10])
    }

    @Test
    fun 最近七天返回七条按日期升序且今天在最后() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }
        ledger.addSeconds("com.a", 30L, 9)

        val week = ledger.last7Days()

        assertEquals(7, week.size)
        assertEquals(dateStr(today.minusDays(6)), week[0].date)
        assertEquals(dateStr(today), week[6].date)
        for (i in 1 until week.size) {
            assertTrue(week[i - 1].date < week[i].date, "日期必须升序")
        }
        assertEquals(30L, week[6].totalSeconds)
        assertEquals(0L, week[0].totalSeconds, "没有数据的日期返回全 0")
        assertEquals(24, week[0].hourlySeconds.size)
    }

    @Test
    fun 超过三十天的记录会被清理() {
        val store = InMemoryStore()
        for (i in 0 until 40) {
            val date = today.minusDays(i.toLong())
            store.putString("day_${dateStr(date)}", dayJson(dateStr(date)))
        }
        val ledger = Ledger(store) { millisOf(today) }

        ledger.archiveIfNeeded()

        val dayKeys = store.keys().filter { it.startsWith("day_") }
        assertEquals(31, dayKeys.size, "只保留今天往前 30 天边界内的记录")
        assertTrue(store.keys().contains("day_20261204"), "今天的记录必须保留")
        assertTrue(store.keys().contains("day_${dateStr(today.minusDays(30))}"), "30 天前的记录保留")
        assertFalse(store.keys().contains("day_${dateStr(today.minusDays(31))}"), "31 天前的记录应被删除")
        assertFalse(store.keys().contains("day_${dateStr(today.minusDays(39))}"), "39 天前的记录应被删除")
    }

    @Test
    fun 损坏的JSON按空记录处理不抛异常() {
        val store = InMemoryStore()
        store.putString("day_20261204", "not json")
        val ledger = Ledger(store) { millisOf(today) }

        val record = ledger.today()

        assertEquals("20261204", record.date)
        assertEquals(0L, record.totalSeconds)
        assertTrue(record.perPackageSeconds.isEmpty())
        assertEquals(0, record.hourlySeconds.sum())
        assertTrue(record.receipts.isEmpty())
        assertEquals(0, record.refunds)
    }

    @Test
    fun 同一包在两个小时分别累加时分桶与总量都正确() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }

        ledger.addSeconds("com.a", 100L, 8)
        ledger.addSeconds("com.a", 200L, 20)

        val record = ledger.today()
        assertEquals(100, record.hourlySeconds[8])
        assertEquals(200, record.hourlySeconds[20])
        assertEquals(300L, record.totalSeconds, "总量是两个小时之和")
        assertEquals(300L, record.perPackageSeconds["com.a"])
    }

    @Test
    fun 账本以JSON字符串落盘并能被新实例读回() {
        val store = InMemoryStore()
        val ledger = Ledger(store) { millisOf(today) }
        ledger.addSeconds("com.a", 120L, 3)
        ledger.addReceipt(credit(7L))

        val raw = store.getString("day_20261204")
        assertNotNull(raw, "必须以 JSON 字符串落盘")
        assertTrue(raw.contains("\"date\":\"20261204\""))
        assertTrue(raw.contains("totalSeconds"))
        assertTrue(raw.contains("hourlySeconds"))

        val reopened = Ledger(store) { millisOf(today) }
        val record = reopened.today()
        assertEquals(120L, record.totalSeconds)
        assertEquals(120L, record.perPackageSeconds["com.a"])
        assertEquals(120, record.hourlySeconds[3])
        assertEquals(1, record.receipts.size)
        assertEquals(7L, record.receipts[0].id)
        assertEquals(ReceiptKind.CREDIT, record.receipts[0].kind)
        assertEquals(TriggerType.OPEN_APP, record.receipts[0].trigger)
        assertEquals("就看一眼，马上回", record.receipts[0].note)
    }

    @Test
    fun 每小时的数组长度恒为二十四() {
        val ledger = Ledger(InMemoryStore()) { millisOf(today) }
        ledger.addSeconds("com.a", 1L, 0)

        assertEquals(24, ledger.today().hourlySeconds.size)
        assertContentEquals(
            IntArray(24).also { it[0] = 1 },
            ledger.today().hourlySeconds
        )
    }

    // ---- 修复波次 1：B4 / B16 / C6 / B17 ----

    @Test
    fun 秒数累加走异步通道而单据走提交通道() {
        val store = RecordingStore()
        val ledger = Ledger(store) { millisOf(today) }

        ledger.addSeconds("com.a", 60L, 10)
        assertFalse(store.committed.contains("day_20261204"), "秒数累加不应走 commit 通道")
        assertTrue(store.applied.contains("day_20261204"), "秒数累加走 apply 通道")

        store.applied.clear()
        store.committed.clear()

        ledger.addReceipt(credit(1L))
        assertTrue(store.committed.contains("day_20261204"), "单据必须走 commit 通道")
        assertFalse(store.applied.contains("day_20261204"), "单据不应走 apply 通道")
    }

    @Test
    fun 退货单同样走提交通道() {
        val store = RecordingStore()
        val ledger = Ledger(store) { millisOf(today) }

        ledger.addReceipt(refund(2L))

        assertTrue(store.committed.contains("day_20261204"), "退货单必须走 commit 通道")
    }

    @Test
    fun 损坏数据会保留原文备份且仍按空记录返回() {
        val store = InMemoryStore()
        store.putString("day_20261204", "not json")
        val ledger = Ledger(store) { millisOf(today) }

        val record = ledger.today()

        assertEquals(0L, record.totalSeconds, "损坏数据仍返回空记录")
        assertTrue(record.receipts.isEmpty())
        assertEquals("not json", store.getString("corrupt_20261204"), "损坏原文应被备份")
    }

    // P3-c：损坏备份改走 commit 通道后，本例断言改为「不重复写 corrupt_ 备份」
    // （原断言用 committed 总条数比对，隐含假设备份走 apply 通道，通道变更后必然失败）。
    @Test
    fun 损坏备份内容不变时不会重复写() {
        val store = RecordingStore()
        store.putString("day_20261204", "not json")
        val ledger = Ledger(store) { millisOf(today) }

        ledger.today()
        val firstBackupCommits = store.committed.count { it == "corrupt_20261204" }
        store.applied.clear()
        store.committed.clear()

        ledger.today()

        assertEquals(1, firstBackupCommits, "首次损坏读取应写一次备份")
        assertFalse(store.applied.contains("corrupt_20261204"), "相同原文不应重复写备份")
        assertEquals(0, store.committed.count { it == "corrupt_20261204" }, "相同原文不应重复写备份")
    }

    @Test
    fun 保留期内的损坏备份不会被归档清理() {
        val store = InMemoryStore()
        val recent = dateStr(today.minusDays(3))
        store.putString("corrupt_$recent", "broken")
        val ledger = Ledger(store) { millisOf(today) }

        ledger.archiveIfNeeded()

        assertTrue(store.keys().contains("corrupt_$recent"), "保留期内的损坏备份必须留着")
    }

    @Test
    fun 日期变化时自动触发归档清理过期记录() {
        val store = InMemoryStore()
        val old = dateStr(today.minusDays(40))
        store.putString("day_$old", dayJson(old))
        store.putString("corrupt_$old", "broken")
        val ledger = Ledger(store) { millisOf(today) }

        ledger.today()

        assertFalse(store.keys().contains("day_$old"), "过期日记录应被清理")
        assertFalse(store.keys().contains("corrupt_$old"), "过期损坏备份应被清理")
    }

    @Test
    fun 日期变化时触发归档但保留期内的记录不动() {
        val store = InMemoryStore()
        val kept = dateStr(today.minusDays(10))
        store.putString("day_$kept", dayJson(kept))
        val ledger = Ledger(store) { millisOf(today) }

        ledger.today()

        assertTrue(store.keys().contains("day_$kept"), "保留期内的日记录必须留着")
    }

    @Test
    fun 落盘带schema版本号且旧格式数据仍可读回() {
        val store = InMemoryStore()
        val ledger = Ledger(store) { millisOf(today) }
        ledger.addSeconds("com.a", 30L, 9)

        val raw = store.getString("day_20261204")
        assertNotNull(raw)
        assertTrue(raw.contains("\"v\":1"), "落盘必须带 schema 版本号")

        // 无版本号的旧格式（历史数据）仍要能解析
        val hourly = (0 until 24).joinToString(",")
        val legacy = """{"date":"20261203","totalSeconds":42,"perPackageSeconds":{"com.a":42},""" +
            """"hourlySeconds":[$hourly],"receipts":[],"refunds":0}"""
        store.putString("day_20261203", legacy)

        val yesterday = ledger.last7Days().first { it.date == "20261203" }
        assertEquals(42L, yesterday.totalSeconds)
        assertEquals(42L, yesterday.perPackageSeconds["com.a"])
    }
}
