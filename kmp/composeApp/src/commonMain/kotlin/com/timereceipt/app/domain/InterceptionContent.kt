package com.timereceipt.app.domain

/**
 * 形态 2 · 内容决策层（契约壳 · 签名已由 root 钉死，实现由 W-A 负责）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §4。
 * 纯 Kotlin、零 Android 依赖 —— Android 与 iOS 共用同一套决策，只渲染分叉。
 */

/** 语气档位：L3 只做两档（规格 §4.1）。 */
enum class Tone { GENTLE, FIRM }

/** 一次内容决策的输入（全部是纯值，无副作用）。 */
data class ContentInputs(
    /** 当前小时（0..23）。 */
    val hourOfDay: Int,
    /** 用户写的当前计划文本；可空。 */
    val goalText: String?,
    /** 本次进入该 App 的第几次（1 起）。 */
    val entryIndex: Int,
    /** 连续划走次数。 */
    val consecutiveDismissals: Int,
    /** 当前是否有进行中的计划。 */
    val hasActivePlan: Boolean
)

/** 一次内容决策的结果（渲染层只照此画，不再做判断）。 */
data class InterceptionContent(
    val title: String,
    val body: String,
    val tone: Tone,
    /** 非空则用手写体渲染；null 则不显示目标行。 */
    val goalText: String?
)

/**
 * 弹不弹 + 弹什么（纯函数）。
 *
 * ★ 实现见规格 §4.3，**不得改签名**。
 */
object InterceptionContentPolicy {

    /** 连续划走达到此数就不再弹（尊重用户，惩罚为零）。 */
    const val DISMISSAL_LIMIT = 3

    /**
     * 是否该弹。
     *
     * 判定顺序（规格 §4.3，短路求值，顺序即优先级）：
     * 1. `enabled == false` → 不弹（总开关关）。
     * 2. `consecutiveDismissals >= DISMISSAL_LIMIT` → 不弹（已经连续划走够多次，不再打扰）。
     * 3. `entryIndex >= 2 && !hasActivePlan` → 不弹（大概率是有意进入，别添乱）。
     * 4. 其余 → 弹。
     *
     * **惩罚为零**：本函数不返回任何「更凶」的结果，划走只影响「还弹不弹」，
     * 不影响内容强度以外的东西。
     */
    fun shouldShow(enabled: Boolean, inputs: ContentInputs): Boolean {
        if (!enabled) return false
        if (inputs.consecutiveDismissals >= DISMISSAL_LIMIT) return false
        if (inputs.entryIndex >= SoftDecisionRules.ENTRY_INDEX_THRESHOLD && !inputs.hasActivePlan) return false
        return true
    }

    /**
     * 该弹什么。
     *
     * - `title` = 目标非空时用目标文本，否则用时段短语。
     * - `body` = 时段短语（L1）；目标存在时追加第二行引导语
     *   （[SoftDecisionRules.GOAL_HINT]）。
     * - `tone` = `consecutiveDismissals >= 1` → [Tone.FIRM]；否则 [Tone.GENTLE]。
     * - `goalText` = `inputs.goalText` 原样透传（规格 §4.3）。
     *
     * 注意（规格字面要求）：**没有目标时 `title` 与 `body` 都是时段短语**，
     * 渲染层可以选择只画其一；这是刻意的，避免无目标时出现空洞的通用说教。
     *
     * 空白（trim 后为空）的目标在标题/正文判定里**按无目标处理**，
     * 但 `goalText` 字段仍原样透传（规格 §4.3 的字面要求）。
     */
    fun decide(inputs: ContentInputs): InterceptionContent {
        val slot = timeSlotText(inputs.hourOfDay)
        val goal = inputs.goalText?.trim()?.takeIf { it.isNotEmpty() }
        val body = if (goal == null) {
            slot
        } else {
            slot + "\n" + SoftDecisionRules.GOAL_HINT
        }
        val tone = if (inputs.consecutiveDismissals >= 1) Tone.FIRM else Tone.GENTLE
        return InterceptionContent(
            title = goal ?: slot,
            body = body,
            tone = tone,
            goalText = inputs.goalText
        )
    }

    /**
     * L1 时段文案表（按 [hourOfDay] 取；规格 §4.3 的固定表）。
     *
     * | 小时 | 短语 |
     * | --- | --- |
     * | 0–5 | 夜深了 |
     * | 6–11 | 早上好 |
     * | 12–13 | 中午了 |
     * | 14–17 | 下午了 |
     * | 18–22 | 晚上好 |
     * | 23 | 夜深了 |
     *
     * 越界小时先按 24 小时制环绕归一化（见 [SoftDecisionRules.normalizeHour]），
     * 不抛异常。
     */
    fun timeSlotText(hourOfDay: Int): String {
        return when (SoftDecisionRules.normalizeHour(hourOfDay)) {
            in 0..5 -> "夜深了"
            in 6..11 -> "早上好"
            in 12..13 -> "中午了"
            in 14..17 -> "下午了"
            in 18..22 -> "晚上好"
            else -> "夜深了"
        }
    }
}
