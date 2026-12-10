package com.timereceipt.app.data

import com.timereceipt.app.domain.SoftDecisionRules

/**
 * 形态 2 · 计划记录（契约壳 · 签名已由 root 钉死，实现由 W-A 负责）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §5。
 * 落盘用纯 Kotlin `JsonCodec`（**不用 org.json**）。
 */

/** 一条计划。 */
data class PlanEntry(
    val id: String,
    /** 用户写的一句计划（手写体渲染）。 */
    val text: String,
    /** 起始小时（0..23）。 */
    val startHour: Int,
    /** 结束小时（0..23）；小于 startHour 表示跨零点。 */
    val endHour: Int,
    val createdAtMs: Long,
    /** 是否为当前生效的那一条。 */
    val active: Boolean
)

/**
 * 计划存储。
 *
 * 规则（规格 §5）：一次只有一条 [PlanEntry.active] 为 true；
 * [add] 会自动把旧的置为不 active；[text] 长度 1..40，空白视为无效。
 *
 * ### 异常与边界（**本实现的拍板，写进了单测**）
 *
 * - [add] 的 `text` 长度不在 1..40（含空白）→ **抛 [IllegalArgumentException]，且不写入**。
 *   选「抛异常」而不是「静默返回原状」，理由：静默失败会让用户以为计划已保存，
 *   而计划是软拦截的**灵魂**（规格 §2：弹窗内容必须带用户自己写下的目标），
 *   丢了目标整个形态 2 就垮了。调用方必须自己 catch 并提示用户。
 * - [add] 的 `startHour` / `endHour` 不在 0..23 → **抛 [IllegalArgumentException]，且不写入**。
 * - [add] 的 `text` 会先 **trim** 再做长度判定与落盘（用户输入的首尾空格不算内容）。
 * - [deactivate] 对不存在的 id 是**空操作**（不抛异常）。
 * - 读取时解析失败**降级为「空列表」，不抛异常**（落盘数据可能被外部改坏，
 *   不该让整个应用崩掉）。
 *
 * ### 「生效」的定义
 *
 * [goalAt] 只认**当前生效（active）的那一条**：旧计划是历史，不是目标。
 * 用户写新计划 = 旧目标作废，这是「计划」这个概念的语义；
 * 所以 [goalAt] 在「当前计划的时段之外」或「没有当前计划」时都返回 null。
 *
 * ### 落盘
 *
 * 走 [KeyValueStore] 的字符串通道 + [PlanJsonCodec]（纯 Kotlin JSON）。
 * 计划属于**用户决策类数据**（写一条少一条），所以用 [KeyValueStore.putStringCommit]
 * 的同步落盘通道，进程被 OEM 杀掉时不能丢。
 */
class PlanStore(private val kv: KeyValueStore) {

    /** 全部计划，按 createdAtMs 倒序。 */
    fun list(): List<PlanEntry> = load().plans.sortedByDescending { it.createdAtMs }

    /** 当前生效的那一条。 */
    fun current(): PlanEntry? = load().plans.firstOrNull { it.active }

    /**
     * 新增一条计划（旧的自动失效）。
     *
     * @param text 用户写的一句计划；trim 后长度必须落在 1..40。
     * @param startHour 起始小时，0..23。
     * @param endHour 结束小时，0..23；小于 [startHour] 表示跨零点（如 22→3）。
     * @param nowMs 创建时间戳（毫秒）。
     * @return 新写入的那条计划（[PlanEntry.active] 为 true）。
     * @throws IllegalArgumentException 文本为空/超长，或小时越界（此时**不写入**）。
     */
    fun add(text: String, startHour: Int, endHour: Int, nowMs: Long): PlanEntry {
        val trimmed = text.trim()
        require(trimmed.isNotEmpty()) { "计划文本不能为空" }
        require(trimmed.length <= MAX_TEXT_LENGTH) {
            "计划文本不能超过 " + MAX_TEXT_LENGTH + " 个字（当前 " + trimmed.length + "）"
        }
        require(startHour in 0..23) { "startHour 必须在 0..23，当前 " + startHour }
        require(endHour in 0..23) { "endHour 必须在 0..23，当前 " + endHour }

        val file = load()
        // 一次只有一条 active：旧的全部置为不 active。
        val deactivated = file.plans.map { if (it.active) it.copy(active = false) else it }
        val seq = file.seq + 1
        val entry = PlanEntry(
            id = "plan-" + seq,
            text = trimmed,
            startHour = startHour,
            endHour = endHour,
            createdAtMs = nowMs,
            active = true
        )
        save(PlanJsonCodec.PlanFile(deactivated + entry, seq))
        return entry
    }

    /**
     * 停用一条计划（不是文件删除）。
     *
     * 停用后该条仍留在 [list] 里（历史可查），只是 [PlanEntry.active] 变为 false。
     * id 不存在时是空操作（不抛异常）。
     */
    fun deactivate(id: String) {
        val file = load()
        if (file.plans.none { it.id == id }) return
        save(file.copy(plans = file.plans.map { if (it.id == id) it.copy(active = false) else it }))
    }

    /**
     * 该时段生效的目标文本；无则 null。
     *
     * 只有**当前生效**（active）的那条计划参与判定：
     * - 当前小时落在它的时段内 → 返回它的文本；
     * - 否则 → null。
     *
     * 时段为**闭区间**，支持跨零点（见 [SoftDecisionRules.isHourInWindow]）：
     * 22→3 覆盖 22、23、0、1、2、3。
     */
    fun goalAt(hourOfDay: Int): String? {
        val active = current() ?: return null
        return if (SoftDecisionRules.isHourInWindow(active.startHour, active.endHour, hourOfDay)) {
            active.text
        } else {
            null
        }
    }

    /** 读取全部计划；解析失败降级为空文件（不抛异常）。 */
    private fun load(): PlanJsonCodec.PlanFile = PlanJsonCodec.decode(kv.getString(KEY_PLANS))

    private fun save(file: PlanJsonCodec.PlanFile) {
        kv.putStringCommit(KEY_PLANS, PlanJsonCodec.encode(file))
    }

    companion object {
        /** 计划文本最大长度（规格 §5：1..40）。 */
        const val MAX_TEXT_LENGTH = 40

        /** 计划文本最小长度（规格 §5：1..40；空白视为无效）。 */
        const val MIN_TEXT_LENGTH = 1

        private const val KEY_PLANS = "soft_plans_v1"
    }
}
