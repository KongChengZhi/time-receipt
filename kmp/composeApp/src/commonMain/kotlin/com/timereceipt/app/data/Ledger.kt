package com.timereceipt.app.data

import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import kotlin.time.Clock

/**
 * 一天的消费与单据记录。
 *
 * `hourlySeconds` 是长度固定 24 的整型数组（0~23 点）。因为 data class 自动生成的
 * `equals`/`hashCode` 对数组只比较引用，所以这里显式重写为**逐元素**比较。
 *
 * 注意：`copy()` 出来的对象与原对象**共享同一个 `hourlySeconds` 数组**（data class 的固有行为）。
 * 外部若要修改该数组，请先 `copyOf()`。
 */
data class DayRecord(
    val date: String,
    val totalSeconds: Long,
    val perPackageSeconds: Map<String, Long>,
    val hourlySeconds: IntArray,
    val receipts: List<Receipt>,
    val refunds: Int
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is DayRecord) return false
        return date == other.date &&
            totalSeconds == other.totalSeconds &&
            perPackageSeconds == other.perPackageSeconds &&
            hourlySeconds.contentEquals(other.hourlySeconds) &&
            receipts == other.receipts &&
            refunds == other.refunds
    }

    override fun hashCode(): Int {
        var result = date.hashCode()
        result = 31 * result + totalSeconds.hashCode()
        result = 31 * result + perPackageSeconds.hashCode()
        result = 31 * result + hourlySeconds.contentHashCode()
        result = 31 * result + receipts.hashCode()
        result = 31 * result + refunds
        return result
    }
}

/**
 * 账本（KMP 移植版，签名按 docs/设计规格.md §7，T4/T6 依赖，不得改动）。
 *
 * 存储：`KeyValueStore` + **纯 Kotlin JSON 编解码**，**每个日期一个 key**（`day_yyyyMMdd`），
 * 值为 JSON 字符串。不引入 Room / kotlinx.serialization。保留最近 [RETENTION_DAYS] 天。
 *
 * 构造函数：
 * - `Ledger(store, clock)`：接受 [KeyValueStore] 接口（规格 §7 的可测性入口），
 *   `clock` 可注入，单元测试用可控时钟。
 *
 * **KMP 移植说明**：
 * - 正式版的 `Ledger(context: Context)` 便利构造函数依赖 `android.content.Context`，
 *   不能放在 commonMain；它已移到 `androidMain`（工厂函数 `ledgerOf(context)`）。
 * - 正式版的 `java.time.*`（LocalDate / Instant / ZoneId / ChronoUnit）是 JVM 专属，
 *   commonMain 改用纯 Kotlin 的 [PlainDate]（公历 ↔ epochDay 换算）+ [PlatformDate]
 *   的 expect/actual 拿本地时区。
 */
class Ledger {

    private val store: KeyValueStore
    private val clock: () -> Long

    /**
     * 归档互斥标志（ensureCurrentDay ↔ archiveIfNeeded 互相调用；并发调用也只允许一个执行）。
     *
     * 复核 P3-c：此前是实例级普通布尔，「检查 → 置位」非原子，并发调用仍可重入归档体。
     * 改用 [AtomicFlag] + compareAndSet：
     * - 原子地完成置位，保证同一时刻只有一个线程进入归档体；
     * - 失败者立即返回（不做等待），与原先「重入即返回」的语义保持一致；
     *   也不像 synchronized 那样让递归调用真正重入归档体（synchronized 是可重入锁，
     *   内层调用会把归档体再跑一遍）；
     * - finally 里复位，异常路径不会把标志卡死。
     */
    private val archiving = newAtomicFlag()

    constructor(
        store: KeyValueStore,
        clock: () -> Long = { Clock.System.now().toEpochMilliseconds() }
    ) {
        this.store = store
        this.clock = clock
    }

    /** 今日记录；跨日时自动归档旧日期并返回新日期的空记录。 */
    fun today(): DayRecord {
        val date = ensureCurrentDay()
        return readDay(date)
    }

    /**
     * 累加消费时长。
     *
     * @param pkg 被管控 App 包名
     * @param seconds 增量秒数，`<= 0` 时直接返回，不做任何改动
     * @param hour 0~23 点，超出范围会被裁剪到 [0, 23]
     */
    fun addSeconds(pkg: String, seconds: Long, hour: Int) {
        if (seconds <= 0L) return
        val date = ensureCurrentDay()
        val record = readDay(date)

        val perPackage = LinkedHashMap(record.perPackageSeconds)
        perPackage[pkg] = (perPackage[pkg] ?: 0L) + seconds

        val index = hour.coerceIn(0, 23)
        val hourly = record.hourlySeconds.copyOf()
        hourly[index] = (hourly[index].toLong() + seconds)
            .coerceAtMost(Int.MAX_VALUE.toLong())
            .toInt()

        writeDay(
            date,
            record.copy(
                totalSeconds = record.totalSeconds + seconds,
                perPackageSeconds = perPackage,
                hourlySeconds = hourly
            )
        )
    }

    /**
     * 记一张单据。
     *
     * [ReceiptKind.CREDIT]（赊账）追加到 `receipts`；
     * [ReceiptKind.REFUND]（退货）只让 `refunds` 加 1，**不**进 `receipts`。
     */
    fun addReceipt(receipt: Receipt) {
        val date = ensureCurrentDay()
        val record = readDay(date)
        val updated = if (receipt.kind == ReceiptKind.CREDIT) {
            record.copy(receipts = record.receipts + receipt)
        } else {
            record.copy(refunds = record.refunds + 1)
        }
        // 审计 B4：单据是用户的决策记录，必须同步落盘（commit），
        // 否则进程被 OEM 杀掉时这张单可能整条丢失。
        writeDay(date, updated, sync = true)
    }

    /** 最近 7 个自然日（含今天），按日期升序；没有数据的日期返回全 0 记录。 */
    fun last7Days(): List<DayRecord> {
        val today = ensureCurrentDay()
        val todayDate = parseDate(today)
        return (LAST_DAYS - 1 downTo 0).map { back ->
            val date = formatDate(todayDate.minusDays(back.toLong()))
            readDay(date)
        }
    }

    /** 日结：跨日归档并清理 [RETENTION_DAYS] 天之前的 `day_*` 记录与 `corrupt_*` 损坏备份。 */
    fun archiveIfNeeded() {
        // 重入保护（P3-c）：ensureCurrentDay 在检测到日切时会回调本方法；
        // 并发调用也只允许一个线程进入归档体，失败者直接返回。
        if (!archiving.compareAndSet(false, true)) return
        try {
            val today = ensureCurrentDay()
            val todayDate = parseDate(today)
            for (key in store.keys()) {
                if (key.startsWith(CORRUPT_KEY_PREFIX)) {
                    // 审计 B16：损坏备份与过期日记录同保留期
                    val raw = key.substring(CORRUPT_KEY_PREFIX.length)
                    val date = parseDateOrNull(raw) ?: continue
                    val ageDays = daysBetween(date, todayDate)
                    if (ageDays > RETENTION_DAYS) {
                        store.remove(key)
                    }
                    continue
                }
                if (!key.startsWith(DAY_KEY_PREFIX)) continue
                val raw = key.substring(DAY_KEY_PREFIX.length)
                val date = parseDateOrNull(raw) ?: continue
                val ageDays = daysBetween(date, todayDate)
                if (ageDays > RETENTION_DAYS) {
                    store.remove(key)
                }
            }
        } finally {
            archiving.set(false)
        }
    }

    // ---- 内部实现 ----

    /**
     * 跨日检查：若已存的「当前日期」与时钟算出的今天不同，则切换到新日期。
     *
     * 旧日期的数据本来就存在 `day_<旧日期>` 键里，天然完成归档，这里只需更新当前日期指针；
     * 指针更新后顺带触发一次归档清理（审计 B17）。
     */
    private fun ensureCurrentDay(): String {
        val today = formatDate(localDate(clock()))
        val stored = store.getString(KEY_CURRENT_DATE)
        if (stored != today) {
            store.putString(KEY_CURRENT_DATE, today)
            // 审计 B17：日切时顺手做一次归档（此前只有服务连接/开机才做，
            // 长期不重启设备会让过期日期键缓慢累积）。
            // 防递归：指针已更新为今天，archiveIfNeeded 内部再调 ensureCurrentDay 不会再次触发。
            archiveIfNeeded()
        }
        return today
    }

    private fun readDay(date: String): DayRecord {
        val raw = store.getString(dayKey(date))
        val decoded = JsonCodec.decodeDayOrNull(raw, date)
        if (decoded == null) {
            if (!raw.isNullOrBlank()) {
                // 审计 B16：数据损坏时先把原文留一份备份，再按空记录继续（不抛异常）
                backupCorrupt(date, raw)
            }
            return JsonCodec.emptyDay(date)
        }
        // 强制日期以 key 为准，避免历史数据里的日期字段漂移
        return if (decoded.date == date) decoded else decoded.copy(date = date)
    }

    /**
     * 把损坏的原始 JSON 备份到 corrupt_<date> 键（覆盖式）。
     *
     * 复核 P3-c：改走 commit 同步通道——备份是**诊断证据**，进程被 OEM 杀掉时不能丢。
     *
     * 性能说明（无需开关/节流）：[readDay] 虽是热路径，但只有**真的解码失败**才会走到这里；
     * 同一份损坏原文有「内容相同则不重复写」的守卫，所以同一天最多只 commit 一次，
     * 常态（数据未损坏）完全不触发 commit，不影响正常读写性能。
     */
    private fun backupCorrupt(date: String, raw: String) {
        val key = corruptKey(date)
        if (store.getString(key) == raw) return
        store.putStringCommit(key, raw)
    }

    /**
     * 写日记录。
     *
     * @param sync true = 走 commit 通道（用户决策类数据，如单据）；
     *   false = 走 apply 通道（高频 tick 累加，审计 B4）。
     */
    private fun writeDay(date: String, record: DayRecord, sync: Boolean = false) {
        val json = JsonCodec.encodeDay(record)
        if (sync) {
            store.putStringCommit(dayKey(date), json)
        } else {
            store.putString(dayKey(date), json)
        }
    }

    private fun dayKey(date: String) = "$DAY_KEY_PREFIX$date"

    private fun corruptKey(date: String) = "$CORRUPT_KEY_PREFIX$date"

    /** 本地时区下的「今天」（等价于正式版的 `Instant.atZone(ZoneId.systemDefault()).toLocalDate()`）。 */
    private fun localDate(millis: Long): PlainDate = localDateOfEpochMillis(millis)

    /** `yyyyMMdd`（等价于 `DateTimeFormatter.BASIC_ISO_DATE`）。 */
    private fun formatDate(date: PlainDate): String = date.formatBasic()

    /** 解析 `yyyyMMdd`；格式不对抛异常（等价于 `LocalDate.parse`）。 */
    private fun parseDate(raw: String): PlainDate =
        PlainDate.parseBasic(raw) ?: throw IllegalArgumentException("日期格式不对：$raw")

    private fun parseDateOrNull(raw: String): PlainDate? = PlainDate.parseBasic(raw)

    /** 相差天数（等价于 `ChronoUnit.DAYS.between(from, to)`）。 */
    private fun daysBetween(from: PlainDate, to: PlainDate): Long = to.toEpochDay() - from.toEpochDay()

    companion object {
        const val DAY_KEY_PREFIX = "day_"

        /** 损坏数据备份键前缀（审计 B16）：`corrupt_yyyyMMdd`。 */
        const val CORRUPT_KEY_PREFIX = "corrupt_"

        const val KEY_CURRENT_DATE = "ledger_current_date"

        /** 账本保留天数 */
        const val RETENTION_DAYS = 30L

        /** last7Days() 返回的天数 */
        const val LAST_DAYS = 7
    }
}
