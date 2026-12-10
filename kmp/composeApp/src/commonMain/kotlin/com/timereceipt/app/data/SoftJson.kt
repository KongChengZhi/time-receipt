package com.timereceipt.app.data

/**
 * 形态 2 · 最小 JSON 工具（纯 Kotlin，零 Android 依赖）。
 *
 * 为什么不用 `org.json`：AGP 做 JVM 单元测试时用「mockable android.jar」
 * 替换 android.jar，被替换的类里所有方法都会抛 `Method ... not mocked.`，
 * 而 `org.json` 不在放行名单里（同款说明见 `JsonCodec.kt`）；
 * 项目又禁止引入任何第三方库，所以这里手写一份最小实现。
 *
 * 与 [JsonCodec] 的分工：[JsonCodec] 服务于「一条账本记录」的固定结构；
 * 本对象提供**通用的值级**解析 + 转义工具，供 [PlanJsonCodec] / [InterventionJsonCodec] 复用。
 *
 * 落盘格式仍是标准 JSON，外部工具可以直接读。
 */
internal object SoftJson {

    /** JSON 字符串字面量（含首尾双引号与必要的转义）。 */
    fun quote(text: String): String {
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
                12.toChar() -> sb.append("\\f")
                else -> {
                    if (c < ' ') sb.append(hexEscape(c.code)) else sb.append(c)
                }
            }
        }
        sb.append('"')
        return sb.toString()
    }

    /** 解析 JSON 文本；格式非法抛 [SoftJsonException]。 */
    fun parse(text: String): Any? = Parser(text).parse()

    /** 解析 JSON 文本；空串 / 非法 / 结构不对一律返回 null（**不抛异常**）。 */
    fun parseOrNull(text: String?): Any? {
        if (text.isNullOrBlank()) return null
        return try {
            parse(text)
        } catch (t: Throwable) {
            null
        }
    }

    /** 控制字符的 JSON 转义：`\u00XX`。 */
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

    /** 解析失败（仅内部使用，外部一律走 [parseOrNull]）。 */
    class SoftJsonException(message: String) : RuntimeException(message)

    /** 最小 JSON 解析器：对象 / 数组 / 字符串 / 数字 / 布尔 / null。 */
    private class Parser(private val src: String) {

        private var pos = 0

        fun parse(): Any? {
            skipWhitespace()
            val value = readValue()
            skipWhitespace()
            if (pos != src.length) throw SoftJsonException("内容末尾有多余字符")
            return value
        }

        private fun skipWhitespace() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun readValue(): Any? {
            skipWhitespace()
            if (pos >= src.length) throw SoftJsonException("内容意外结束")
            return when (val c = src[pos]) {
                '{' -> readObject()
                '[' -> readArray()
                '"' -> readString()
                't' -> readLiteral("true", true)
                'f' -> readLiteral("false", false)
                'n' -> readLiteral<Any?>("null", null)
                else -> {
                    if (c == '-' || c in '0'..'9') readNumber()
                    else throw SoftJsonException("无法识别的字符：" + c)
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
                    else -> throw SoftJsonException("对象结构错误")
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
                    else -> throw SoftJsonException("数组结构错误")
                }
            }
        }

        private fun readString(): String {
            expect('"')
            val sb = StringBuilder()
            while (true) {
                if (pos >= src.length) throw SoftJsonException("字符串未结束")
                when (val c = src[pos]) {
                    '"' -> {
                        pos++
                        return sb.toString()
                    }
                    '\\' -> {
                        pos++
                        if (pos >= src.length) throw SoftJsonException("转义未结束")
                        when (val e = src[pos]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append(12.toChar())
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 >= src.length) throw SoftJsonException("Unicode 转义不完整")
                                val hex = src.substring(pos + 1, pos + 5)
                                val code = hex.toIntOrNull(16) ?: throw SoftJsonException("Unicode 转义非法")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw SoftJsonException("无法识别的转义：" + e)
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
            if (text.isEmpty()) throw SoftJsonException("数字非法")
            return if (isInteger) {
                text.toLongOrNull() ?: text.toDouble()
            } else {
                text.toDouble()
            }
        }

        private fun <T> readLiteral(literal: String, value: T): T {
            if (!src.startsWith(literal, pos)) throw SoftJsonException("字面量非法：" + literal)
            pos += literal.length
            return value
        }

        private fun peek(): Char {
            if (pos >= src.length) throw SoftJsonException("内容意外结束")
            return src[pos]
        }

        private fun expect(c: Char) {
            if (pos >= src.length || src[pos] != c) throw SoftJsonException("期望字符：" + c)
            pos++
        }
    }
}
