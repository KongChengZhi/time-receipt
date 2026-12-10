package com.timereceipt.app.data

/**
 * 形态 2 · 计划列表的 JSON 编解码（纯 Kotlin，零 Android 依赖）。
 *
 * 落盘格式（标准 JSON）：
 * `{"v":1,"seq":3,"plans":[{"id":"plan-1-1","text":"背单词","startHour":9,"endHour":12,"createdAtMs":1700000000000,"active":true}]}`
 *
 * **解析失败一律降级为「空列表」，不抛异常**（容错要求同 `JsonCodec`）。
 * 单条记录字段缺失 / 类型不对时**跳过该条**，不影响其余记录。
 *
 * [seq] 是单调递增的序号，用来生成**保证唯一**的计划 id
 * （同一个毫秒内连写两条、或停用后再新增，都不会撞 id）。
 */
internal object PlanJsonCodec {

    /** schema 版本号；新增字段只追加。 */
    const val SCHEMA_VERSION = 1

    private const val KEY_VERSION = "v"
    private const val KEY_SEQ = "seq"
    private const val KEY_PLANS = "plans"

    private const val KEY_ID = "id"
    private const val KEY_TEXT = "text"
    private const val KEY_START_HOUR = "startHour"
    private const val KEY_END_HOUR = "endHour"
    private const val KEY_CREATED_AT = "createdAtMs"
    private const val KEY_ACTIVE = "active"

    /** 落盘文件的内存形态：计划列表 + 单调递增序号。 */
    data class PlanFile(
        val plans: List<PlanEntry>,
        val seq: Long
    )

    /** 编码为标准 JSON 字符串。 */
    fun encode(file: PlanFile): String {
        val sb = StringBuilder(256)
        sb.append("{")
        sb.append(SoftJson.quote(KEY_VERSION)).append(":").append(SCHEMA_VERSION)
        sb.append(",").append(SoftJson.quote(KEY_SEQ)).append(":").append(file.seq)
        sb.append(",").append(SoftJson.quote(KEY_PLANS)).append(":[")
        for (i in file.plans.indices) {
            if (i > 0) sb.append(",")
            encodeEntry(sb, file.plans[i])
        }
        sb.append("]}")
        return sb.toString()
    }

    /** 解析；失败返回**空文件**（不抛异常）。 */
    fun decode(text: String?): PlanFile {
        val root = SoftJson.parseOrNull(text) as? Map<*, *> ?: return PlanFile(emptyList(), 0L)
        val seq = (root[KEY_SEQ] as? Number)?.toLong() ?: 0L
        val array = root[KEY_PLANS] as? List<*> ?: return PlanFile(emptyList(), seq)
        val decoded = ArrayList<PlanEntry>(array.size)
        for (item in array) {
            val obj = item as? Map<*, *> ?: continue
            val entry = decodeEntry(obj) ?: continue
            decoded.add(entry)
        }
        return PlanFile(enforceSingleActive(decoded), seq)
    }

    private fun encodeEntry(sb: StringBuilder, entry: PlanEntry) {
        sb.append("{")
        sb.append(SoftJson.quote(KEY_ID)).append(":").append(SoftJson.quote(entry.id))
        sb.append(",").append(SoftJson.quote(KEY_TEXT)).append(":").append(SoftJson.quote(entry.text))
        sb.append(",").append(SoftJson.quote(KEY_START_HOUR)).append(":").append(entry.startHour)
        sb.append(",").append(SoftJson.quote(KEY_END_HOUR)).append(":").append(entry.endHour)
        sb.append(",").append(SoftJson.quote(KEY_CREATED_AT)).append(":").append(entry.createdAtMs)
        sb.append(",").append(SoftJson.quote(KEY_ACTIVE)).append(":").append(if (entry.active) "true" else "false")
        sb.append("}")
    }

    private fun decodeEntry(obj: Map<*, *>): PlanEntry? {
        val id = (obj[KEY_ID] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val text = (obj[KEY_TEXT] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val startHour = (obj[KEY_START_HOUR] as? Number)?.toInt() ?: return null
        val endHour = (obj[KEY_END_HOUR] as? Number)?.toInt() ?: return null
        if (startHour !in 0..23 || endHour !in 0..23) return null
        val createdAt = (obj[KEY_CREATED_AT] as? Number)?.toLong() ?: 0L
        val active = (obj[KEY_ACTIVE] as? Boolean) ?: false
        return PlanEntry(id, text, startHour, endHour, createdAt, active)
    }

    /** 落盘数据被外部改坏时可能有多条 active；只保留最新的一条为 active。 */
    private fun enforceSingleActive(entries: List<PlanEntry>): List<PlanEntry> {
        val activeIndexes = entries.indices.filter { entries[it].active }
        if (activeIndexes.size <= 1) return entries
        val keep = activeIndexes
            .sortedWith(compareByDescending<Int> { entries[it].createdAtMs }.thenByDescending { it })
            .first()
        return entries.mapIndexed { index, entry ->
            if (index == keep || !entry.active) entry else entry.copy(active = false)
        }
    }
}
