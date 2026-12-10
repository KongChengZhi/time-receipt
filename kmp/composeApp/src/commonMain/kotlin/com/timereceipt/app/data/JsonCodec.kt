package com.timereceipt.app.data

import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType

/**
 * 账本记录的 JSON 编解码（T3）。
 *
 * 为什么不用 `org.json`：
 * AGP 在做 JVM 单元测试时用「mockable android.jar」替换 android.jar，
 * 被替换的类里所有方法都会抛 `Method ... not mocked.`（AGP 的
 * `MockableJarGenerator.prefixesToSkip` 只放行 `java.` / `javax.` / `org.xml.` /
 * `org.w3c.` / `junit.` / `org.apache.commons.logging`），
 * **org.json 不在放行名单里**。而任务约束禁止引入任何第三方库（包括 org.json 的独立 artifact），
 * 所以这里用纯 Kotlin 实现一份最小 JSON 编解码器。
 *
 * 落盘格式仍是标准 JSON（`{"v":1,"date":"20261204","totalSeconds":123,...}`），
 * 与 `org.json` 的输出可互换，外部工具能直接读。
 *
 * `v` 是 schema 版本号（审计 C6）：新增字段只追加，解码端对**无版本号的旧数据**保持兼容。
 *
 * 解析失败一律降级为「空记录」，**不抛异常**（规格 §7 要求容错）。
 */
internal object JsonCodec {

    fun encodeDay(record: DayRecord): String {
        val perPackage = StringBuilder()
        perPackage.append('{')
        var first = true
        for ((pkg, seconds) in record.perPackageSeconds) {
            if (!first) perPackage.append(',')
            first = false
            perPackage.append(quote(pkg)).append(':').append(seconds)
        }
        perPackage.append('}')

        val hourly = StringBuilder()
        hourly.append('[')
        for (i in record.hourlySeconds.indices) {
            if (i > 0) hourly.append(',')
            hourly.append(record.hourlySeconds[i])
        }
        hourly.append(']')

        val receipts = StringBuilder()
        receipts.append('[')
        for (i in record.receipts.indices) {
            if (i > 0) receipts.append(',')
            receipts.append(encodeReceipt(record.receipts[i]))
        }
        receipts.append(']')

        val sb = StringBuilder(256)
        sb.append('{')
        sb.append(field(KEY_VERSION, SCHEMA_VERSION.toString()))
        sb.append(',').append(field(KEY_DATE, quote(record.date)))
        sb.append(',').append(field(KEY_TOTAL_SECONDS, record.totalSeconds.toString()))
        sb.append(',').append(field(KEY_PER_PACKAGE, perPackage.toString()))
        sb.append(',').append(field(KEY_HOURLY, hourly.toString()))
        sb.append(',').append(field(KEY_RECEIPTS, receipts.toString()))
        sb.append(',').append(field(KEY_REFUNDS, record.refunds.toString()))
        sb.append('}')
        return sb.toString()
    }

    /** 解析失败（JSON 损坏 / 结构不对）时返回 fallbackDate 的空记录。 */
    fun decodeDay(text: String?, fallbackDate: String): DayRecord {
        if (text.isNullOrBlank()) return emptyDay(fallbackDate)
        return decodeDayOrNull(text, fallbackDate) ?: emptyDay(fallbackDate)
    }

    /**
     * 同 [decodeDay]，但**解析失败时返回 null**，用于区分「没有数据」与「数据损坏」。
     *
     * 审计 B16：损坏的 JSON 需要留一份原文备份，不能和「本来就没有数据」混为一谈。
     * 空串 / 空白串视为「没有数据」，返回 null。
     */
    fun decodeDayOrNull(text: String?, fallbackDate: String): DayRecord? {
        if (text.isNullOrBlank()) return null
        return try {
            val root = JsonParser(text).parse()
            if (root !is Map<*, *>) null else decodeDayFrom(root, fallbackDate)
        } catch (t: Throwable) {
            // 损坏的 JSON 一律降级，不抛异常（规格 §7 容错要求）
            null
        }
    }

    private fun decodeDayFrom(root: Map<*, *>, fallbackDate: String): DayRecord {
        val date = (root[KEY_DATE] as? String)?.takeIf { it.isNotBlank() } ?: fallbackDate
        val total = (root[KEY_TOTAL_SECONDS] as? Number)?.toLong() ?: 0L

        val perPackage = LinkedHashMap<String, Long>()
        val perObj = root[KEY_PER_PACKAGE]
        if (perObj is Map<*, *>) {
            for ((k, v) in perObj) {
                val pkg = k as? String ?: continue
                perPackage[pkg] = (v as? Number)?.toLong() ?: 0L
            }
        }

        val hourly = IntArray(24)
        val hourlyArr = root[KEY_HOURLY]
        if (hourlyArr is List<*>) {
            for (i in hourlyArr.indices) {
                if (i >= 24) break
                hourly[i] = (hourlyArr[i] as? Number)?.toInt() ?: 0
            }
        }

        val receipts = ArrayList<Receipt>()
        val receiptsArr = root[KEY_RECEIPTS]
        if (receiptsArr is List<*>) {
            for (item in receiptsArr) {
                if (item is Map<*, *>) {
                    decodeReceipt(item)?.let { receipts.add(it) }
                }
            }
        }

        val refunds = (root[KEY_REFUNDS] as? Number)?.toInt() ?: 0

        return DayRecord(
            date = date,
            totalSeconds = total,
            perPackageSeconds = perPackage,
            hourlySeconds = hourly,
            receipts = receipts,
            refunds = refunds
        )
    }

    private fun encodeReceipt(receipt: Receipt): String {
        val sb = StringBuilder(160)
        sb.append('{')
        sb.append(field(KEY_ID, receipt.id.toString()))
        sb.append(',').append(field(KEY_TIMESTAMP, receipt.timestamp.toString()))
        sb.append(',').append(field(KEY_PKG, quote(receipt.pkg)))
        sb.append(',').append(field(KEY_APP_LABEL, quote(receipt.appLabel)))
        sb.append(',').append(field(KEY_MINUTES, receipt.minutes.toString()))
        sb.append(',').append(field(KEY_DUE_UNITS, receipt.dueUnits.toString()))
        sb.append(',').append(field(KEY_NOTE, quote(receipt.note)))
        sb.append(',').append(field(KEY_KIND, quote(receipt.kind.name)))
        sb.append(',').append(field(KEY_TRIGGER, quote(receipt.trigger.name)))
        sb.append('}')
        return sb.toString()
    }

    private fun decodeReceipt(obj: Map<*, *>): Receipt? {
        return try {
            Receipt(
                id = (obj[KEY_ID] as? Number)?.toLong() ?: 0L,
                timestamp = (obj[KEY_TIMESTAMP] as? Number)?.toLong() ?: 0L,
                pkg = obj[KEY_PKG] as? String ?: "",
                appLabel = obj[KEY_APP_LABEL] as? String ?: "",
                minutes = (obj[KEY_MINUTES] as? Number)?.toInt() ?: 0,
                dueUnits = (obj[KEY_DUE_UNITS] as? Number)?.toInt() ?: 0,
                note = obj[KEY_NOTE] as? String ?: "",
                kind = ReceiptKind.entries.firstOrNull { it.name == obj[KEY_KIND] } ?: ReceiptKind.CREDIT,
                trigger = TriggerType.entries.firstOrNull { it.name == obj[KEY_TRIGGER] } ?: TriggerType.OPEN_APP
            )
        } catch (t: Throwable) {
            null
        }
    }

    fun emptyDay(date: String): DayRecord = DayRecord(
        date = date,
        totalSeconds = 0L,
        perPackageSeconds = emptyMap(),
        hourlySeconds = IntArray(24),
        receipts = emptyList(),
        refunds = 0
    )

    private fun field(name: String, value: String): String = "${quote(name)}:$value"

    /** 带引号与转义的 JSON 字符串。 */
    private fun quote(text: String): String {
        val sb = StringBuilder(text.length + 2)
        sb.append('"')
        for (c in text) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> {
                    if (c < ' ') {
                        sb.append(hexEscape(c.code))
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /**
     * 控制字符的 JSON 转义：`\u00XX`。
     *
     * 正式版写的是 `String.format(Locale.ROOT, "\\u%04x", code)`，
     * 但 commonMain 没有 `java.util.Locale`，这里手写十六进制（大小写与 %04x 一致）。
     */
    private fun hexEscape(code: Int): String {
        val hex = "0123456789abcdef"
        val sb = StringBuilder(6)
        sb.append('\\')
        sb.append('u')
        sb.append(hex[(code shr 12) and 0xF])
        sb.append(hex[(code shr 8) and 0xF])
        sb.append(hex[(code shr 4) and 0xF])
        sb.append(hex[code and 0xF])
        return sb.toString()
    }

    /** schema 版本号（审计 C6）。新增字段只追加，解码端对无版本号的旧数据保持兼容。 */
    const val SCHEMA_VERSION = 1

    private const val KEY_VERSION = "v"
    private const val KEY_DATE = "date"
    private const val KEY_TOTAL_SECONDS = "totalSeconds"
    private const val KEY_PER_PACKAGE = "perPackageSeconds"
    private const val KEY_HOURLY = "hourlySeconds"
    private const val KEY_RECEIPTS = "receipts"
    private const val KEY_REFUNDS = "refunds"

    private const val KEY_ID = "id"
    private const val KEY_TIMESTAMP = "timestamp"
    private const val KEY_PKG = "pkg"
    private const val KEY_APP_LABEL = "appLabel"
    private const val KEY_MINUTES = "minutes"
    private const val KEY_DUE_UNITS = "dueUnits"
    private const val KEY_NOTE = "note"
    private const val KEY_KIND = "kind"
    private const val KEY_TRIGGER = "trigger"

    /** 最小 JSON 解析器：对象 / 数组 / 字符串 / 数字 / 布尔 / null。 */
    private class JsonParser(private val src: String) {

        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = readValue()
            skipWhitespace()
            if (pos != src.length) throw JsonParseException("内容末尾有多余字符")
            return value
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun readValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw JsonParseException("内容意外结束")
            return when (val c = src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    if (c == '-' || c in '0'..'9') readNumber()
                    else throw JsonParseException("无法识别的字符：$c")
                }
            }
        }

        private fun readObject(): Map<String, Any?> {
            expect('{')
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (peek() == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                val key = readString()
                skipWhitespace()
                expect(':')
                val value = readValue()
                map[key] = value
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw JsonParseException("对象结构错误")
                }
            }
        }

        private fun readArray(): List<Any?> {
            expect('[')
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (peek() == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(readValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw JsonParseException("数组结构错误")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (pos >= src.length) throw JsonParseException("字符串未结束")
                when (val c = src[pos]) {
                    '"' -> {
                        pos++
                        return sb.toString()
                    }
                    '\\' -> {
                        pos++
                        if (pos >= src.length) throw JsonParseException("转义未结束")
                        when (val e = src[pos]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 >= src.length) throw JsonParseException("Unicode 转义不完整")
                                val hex = src.substring(pos + 1, pos + 5)
                                val code = hex.toIntOrNull(16) ?: throw JsonParseException("Unicode 转义非法")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonParseException("无法识别的转义：$e")
                        }
                        pos++
                    }
                    else -> {
                        sb.append(c)
                        pos++
                    }
                }
            }
        }

        private fun readNumber(): Any {
            val start = pos
            if (pos < src.length && src[pos] == '-') pos++
            while (pos < src.length && src[pos] in '0'..'9') pos++
            var isInteger = true
            if (pos < src.length && src[pos] == '.') {
                isInteger = false
                pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            if (pos < src.length && (src[pos] == 'e' || src[pos] == 'E')) {
                isInteger = false
                pos++
                if (pos < src.length && (src[pos] == '+' || src[pos] == '-')) pos++
                while (pos < src.length && src[pos] in '0'..'9') pos++
            }
            val text = src.substring(start, pos)
            if (text.isEmpty()) throw JsonParseException("数字非法")
            return if (isInteger) {
                text.toLongOrNull() ?: text.toDouble()
            } else {
                text.toDouble()
            }
        }

        private fun <T> readLiteral(literal: String, value: T): T {
            if (!src.startsWith(literal, pos)) throw JsonParseException("字面量非法：$literal")
            pos += literal.length
            return value
        }

        private fun peek(): Char {
            if (pos >= src.length) throw JsonParseException("内容意外结束")
            return src[pos]
        }

        private fun expect(c: Char) {
            if (pos >= src.length || src[pos] != c) throw JsonParseException("期望字符：$c")
            pos++
        }
    }

    private class JsonParseException(message: String) : RuntimeException(message)
}
