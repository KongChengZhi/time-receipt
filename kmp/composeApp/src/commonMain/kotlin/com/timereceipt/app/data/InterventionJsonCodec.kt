package com.timereceipt.app.data

/**
 * 形态 2 · 干预事件列表的 JSON 编解码（纯 Kotlin，零 Android 依赖）。
 *
 * 落盘格式（标准 JSON）：
 * `{"v":1,"events":[{"id":"e1","timestampMs":1700000000000,"appId":"com.a","appLabel":"应用A","shown":true,"dismissed":false,"reenteredWithin30s":false,"tone":"GENTLE"}]}`
 *
 * **解析失败一律降级为「空列表」，不抛异常**。
 */
internal object InterventionJsonCodec {

    /** schema 版本号；新增字段只追加。 */
    const val SCHEMA_VERSION = 1

    private const val KEY_VERSION = "v"
    private const val KEY_EVENTS = "events"

    private const val KEY_ID = "id"
    private const val KEY_TIMESTAMP = "timestampMs"
    private const val KEY_APP_ID = "appId"
    private const val KEY_APP_LABEL = "appLabel"
    private const val KEY_SHOWN = "shown"
    private const val KEY_DISMISSED = "dismissed"
    private const val KEY_REENTERED = "reenteredWithin30s"
    private const val KEY_TONE = "tone"

    /** 编码为标准 JSON 字符串。 */
    fun encode(events: List<InterventionEvent>): String {
        val sb = StringBuilder(256)
        sb.append("{")
        sb.append(SoftJson.quote(KEY_VERSION)).append(":").append(SCHEMA_VERSION)
        sb.append(",").append(SoftJson.quote(KEY_EVENTS)).append(":[")
        for (i in events.indices) {
            if (i > 0) sb.append(",")
            encodeEvent(sb, events[i])
        }
        sb.append("]}")
        return sb.toString()
    }

    /** 解析；失败返回**空列表**（不抛异常）。 */
    fun decode(text: String?): List<InterventionEvent> {
        val root = SoftJson.parseOrNull(text) as? Map<*, *> ?: return emptyList()
        val array = root[KEY_EVENTS] as? List<*> ?: return emptyList()
        val decoded = ArrayList<InterventionEvent>(array.size)
        for (item in array) {
            val obj = item as? Map<*, *> ?: continue
            val event = decodeEvent(obj) ?: continue
            decoded.add(event)
        }
        return decoded
    }

    private fun encodeEvent(sb: StringBuilder, event: InterventionEvent) {
        sb.append("{")
        sb.append(SoftJson.quote(KEY_ID)).append(":").append(SoftJson.quote(event.id))
        sb.append(",").append(SoftJson.quote(KEY_TIMESTAMP)).append(":").append(event.timestampMs)
        sb.append(",").append(SoftJson.quote(KEY_APP_ID)).append(":").append(SoftJson.quote(event.appId))
        sb.append(",").append(SoftJson.quote(KEY_APP_LABEL)).append(":").append(SoftJson.quote(event.appLabel))
        sb.append(",").append(SoftJson.quote(KEY_SHOWN)).append(":").append(if (event.shown) "true" else "false")
        sb.append(",").append(SoftJson.quote(KEY_DISMISSED)).append(":").append(if (event.dismissed) "true" else "false")
        sb.append(",").append(SoftJson.quote(KEY_REENTERED)).append(":").append(if (event.reenteredWithin30s) "true" else "false")
        sb.append(",").append(SoftJson.quote(KEY_TONE)).append(":").append(SoftJson.quote(event.tone))
        sb.append("}")
    }

    private fun decodeEvent(obj: Map<*, *>): InterventionEvent? {
        val id = (obj[KEY_ID] as? String)?.takeIf { it.isNotBlank() } ?: return null
        val timestamp = (obj[KEY_TIMESTAMP] as? Number)?.toLong() ?: 0L
        val appId = (obj[KEY_APP_ID] as? String) ?: ""
        val appLabel = (obj[KEY_APP_LABEL] as? String) ?: ""
        val shown = (obj[KEY_SHOWN] as? Boolean) ?: false
        val dismissed = (obj[KEY_DISMISSED] as? Boolean) ?: false
        val reentered = (obj[KEY_REENTERED] as? Boolean) ?: false
        val tone = (obj[KEY_TONE] as? String) ?: ""
        return InterventionEvent(id, timestamp, appId, appLabel, shown, dismissed, reentered, tone)
    }
}
