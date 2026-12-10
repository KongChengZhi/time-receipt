package com.timereceipt.app.platform

/**
 * 桥接用的**最小 JSON 编解码**（纯 Kotlin，零第三方依赖）。
 *
 * ★ 为什么不用 `org.json`：同正式版 `data/JsonCodec` 的理由 —— AGP 在 JVM 单测时用
 *   「mockable android.jar」替换 android.jar，被替换的类里所有方法都会抛
 *   `Method ... not mocked.`，而 `org.json` 不在放行名单里。
 *   本文件在 iOS 侧，还多一层理由：**iOS target 在 Windows 上根本不编译**，
 *   少一个依赖就少一个「Mac 上才发现的编译错误」。
 *
 * ★ 为什么不用 kotlinx.serialization：会新增依赖（需 root 代改构建文件），
 *   且 Swift 侧用的是 `JSONEncoder`/`JSONDecoder`（标准 JSON），
 *   本文件产出的格式与之完全兼容即可。
 *
 * 能力边界（**只做桥接需要的那几种**）：
 * - 对象 / 数组 / 字符串 / 数字 / 布尔 / null；
 * - 解析失败一律返回 null（**不抛异常、不编造数据**），调用方按「载荷无效」处理。
 */
internal object IosBridgeJson {

    /** 解析一个 JSON 对象；失败（空串 / 格式错 / 不是对象）返回 null。 */
    fun parseObject(text: String?): Map<String, Any?>? {
        if (text.isNullOrBlank()) return null
        return try {
            val parser = Parser(text)
            val value = parser.parseValue()
            @Suppress("UNCHECKED_CAST")
            value as? Map<String, Any?>
        } catch (t: Throwable) {
            null
        }
    }

    /** 把字段表编码成 JSON 对象文本（null 值编码成 `null`，Swift 侧解成 nil）。 */
    fun encodeObject(fields: Map<String, Any?>): String {
        val sb = StringBuilder(128)
        sb.append('{')
        var first = true
        for ((key, value) in fields) {
            if (!first) sb.append(',')
            first = false
            sb.append(quote(key)).append(':').append(value(value))
        }
        sb.append('}')
        return sb.toString()
    }

    /** 取字符串字段（缺失或类型不符 → null）。 */
    fun string(map: Map<String, Any?>?, key: String): String? = map?.get(key) as? String

    /** 取整数字段（缺失 / 类型不符 → default）。 */
    fun long(map: Map<String, Any?>?, key: String, default: Long): Long =
        (map?.get(key) as? Number)?.toLong() ?: default

    /** 取整数字段（缺失 / 类型不符 → default）。 */
    fun int(map: Map<String, Any?>?, key: String, default: Int): Int =
        (map?.get(key) as? Number)?.toInt() ?: default

    /** 取字符串数组字段（缺失 / 类型不符 → 空列表）。 */
    fun stringList(map: Map<String, Any?>?, key: String): List<String> {
        val raw = map?.get(key) as? List<*> ?: return emptyList()
        val out = ArrayList<String>(raw.size)
        for (item in raw) {
            val text = item as? String ?: continue
            out.add(text)
        }
        return out
    }

    private fun value(value: Any?): String = when (value) {
        null -> "null"
        is String -> quote(value)
        is Boolean -> value.toString()
        is Int, is Long, is Short, is Byte -> value.toString()
        is Double -> if (value == value.toLong().toDouble()) value.toLong().toString() else value.toString()
        is Float -> value.toDouble().let { if (it == it.toLong().toDouble()) it.toLong().toString() else it.toString() }
        is List<*> -> {
            val sb = StringBuilder()
            sb.append('[')
            var first = true
            for (item in value) {
                if (!first) sb.append(',')
                first = false
                sb.append(value(item))
            }
            sb.append(']')
            sb.toString()
        }
        is Map<*, *> -> {
            val fields = LinkedHashMap<String, Any?>()
            for ((k, v) in value) {
                fields[k?.toString() ?: "null"] = v
            }
            encodeObject(fields)
        }
        else -> quote(value.toString())
    }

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
                        sb.append("\\u00")
                        sb.append("0123456789abcdef"[(c.code shr 4) and 0xF])
                        sb.append("0123456789abcdef"[c.code and 0xF])
                    } else {
                        sb.append(c)
                    }
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /** 最小 JSON 解析器：对象 / 数组 / 字符串 / 数字 / 布尔 / null。 */
    private class Parser(private val src: String) {

        private var pos = 0

        fun parseValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw IllegalArgumentException("内容意外结束")
            return when (val c = src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral("null", null)
                else -> {
                    if (c == '-' || c in '0'..'9') readNumber()
                    else throw IllegalArgumentException("无法识别的字符：$c")
                }
            }
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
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
                map[key] = parseValue()
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw IllegalArgumentException("对象结构错误")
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
                list.add(parseValue())
                skipWhitespace()
                when (peek()) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw IllegalArgumentException("数组结构错误")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (pos >= src.length) throw IllegalArgumentException("字符串未结束")
                when (val c = src[pos]) {
                    '"' -> {
                        pos++
                        return sb.toString()
                    }
                    '\\' -> {
                        pos++
                        if (pos >= src.length) throw IllegalArgumentException("转义未结束")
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
                                if (pos + 4 >= src.length) {
                                    throw IllegalArgumentException("Unicode 转义不完整")
                                }
                                val hex = src.substring(pos + 1, pos + 5)
                                val code = hex.toIntOrNull(16)
                                    ?: throw IllegalArgumentException("Unicode 转义非法")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw IllegalArgumentException("无法识别的转义：$e")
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
            if (text.isEmpty()) throw IllegalArgumentException("数字非法")
            return if (isInteger) {
                text.toLongOrNull() ?: text.toDouble()
            } else {
                text.toDouble()
            }
        }

        private fun <T> readLiteral(literal: String, value: T): T {
            if (!src.startsWith(literal, pos)) throw IllegalArgumentException("字面量非法：$literal")
            pos += literal.length
            return value
        }

        private fun peek(): Char {
            if (pos >= src.length) throw IllegalArgumentException("内容意外结束")
            return src[pos]
        }

        private fun expect(c: Char) {
            if (pos >= src.length || src[pos] != c) throw IllegalArgumentException("期望字符：$c")
            pos++
        }
    }
}
