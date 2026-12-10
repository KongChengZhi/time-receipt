package com.timereceipt.app.data

/**
 * 形态 2 · 干预事件表（契约壳 · 签名已由 root 钉死，实现由 W-A 负责）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §6。
 * 用途：算「划走率」这个主指标（规格 §1）。
 */

/** 一次干预事件。 */
data class InterventionEvent(
    val id: String,
    val timestampMs: Long,
    val appId: String,
    val appLabel: String,
    /** 是否真的弹出过。 */
    val shown: Boolean,
    /** 用户是否划走。 */
    val dismissed: Boolean,
    /** 划走后 30 秒内是否又进了同一 App。 */
    val reenteredWithin30s: Boolean,
    /** 语气档位（GENTLE / FIRM），存字符串便于跨端读。 */
    val tone: String
)

/** 干预统计。 */
data class InterventionStats(
    val shownCount: Int,
    val dismissedCount: Int,
    val reenteredCount: Int,
    /** 划走次数 / 弹出次数；shownCount 为 0 时取 0f。 */
    val dismissRate: Float
)

/**
 * 干预事件存储。
 *
 * ### 语义
 *
 * - [record] 追加一条事件；**只保留最近 [MAX_EVENTS] 条**，超出丢最旧的
 *   （存储是无界的日志，跑久了会把 SharedPreferences 撑爆）。
 * - [recent] 按时间戳**倒序**返回（最新在前），最多 [limit] 条。
 *   [limit] <= 0 → 返回空列表。
 * - [stats] 基于**全部留存事件**统计：
 *   - [InterventionStats.shownCount] = `shown` 为真的条数；
 *   - [InterventionStats.dismissedCount] = `dismissed` 为真的条数；
 *   - [InterventionStats.reenteredCount] = `reenteredWithin30s` 为真的条数；
 *   - [InterventionStats.dismissRate] = dismissedCount / shownCount，
 *     **shownCount == 0 时取 0f**（不做除零）。
 *
 * 注意：划走计数只统计 `dismissed` 为真的事件，**不要求** `shown` 也为真
 * （数据可能来自别处的补写）；但划走率的分母严格是 `shownCount`。
 *
 * ### 落盘
 *
 * 走 [KeyValueStore] 的字符串通道 + [InterventionJsonCodec]（纯 Kotlin JSON）。
 * 事件是**分析类数据**（不是用户决策），用普通写入通道即可，进程被杀时丢几条不影响使用。
 * 解析失败降级为「空列表」，不抛异常。
 */
class InterventionLog(private val kv: KeyValueStore) {

    /** 记一条事件。 */
    fun record(event: InterventionEvent) {
        val existing = load()
        val appended = existing + event
        // 只保留最近 MAX_EVENTS 条，超出丢最旧的。
        val kept = if (appended.size > MAX_EVENTS) {
            appended.subList(appended.size - MAX_EVENTS, appended.size)
        } else {
            appended
        }
        kv.putString(KEY_EVENTS, InterventionJsonCodec.encode(kept))
    }

    /**
     * 最近的事件，按时间倒序，最多 [limit] 条。
     *
     * @param limit 返回条数上限；<= 0 时返回空列表。
     */
    fun recent(limit: Int): List<InterventionEvent> {
        if (limit <= 0) return emptyList()
        return load()
            .sortedByDescending { it.timestampMs }
            .take(limit)
    }

    /** 汇总统计。 */
    fun stats(): InterventionStats {
        val events = load()
        val shown = events.count { it.shown }
        val dismissed = events.count { it.dismissed }
        val reentered = events.count { it.reenteredWithin30s }
        val rate = if (shown == 0) 0f else dismissed.toFloat() / shown.toFloat()
        return InterventionStats(
            shownCount = shown,
            dismissedCount = dismissed,
            reenteredCount = reentered,
            dismissRate = rate
        )
    }

    /** 读取全部留存事件；解析失败降级为空列表（不抛异常）。 */
    private fun load(): List<InterventionEvent> = InterventionJsonCodec.decode(kv.getString(KEY_EVENTS))

    companion object {
        /** 留存事件条数上限；超出丢最旧的。 */
        const val MAX_EVENTS = 500

        private const val KEY_EVENTS = "soft_interventions_v1"
    }
}
