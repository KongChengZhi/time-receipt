package com.timereceipt.app.domain

/**
 * 形态 2 · 内容决策层（契约壳 · 签名已由 root 钉死，实现由 W-A 负责）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §4。
 * 纯 Kotlin、零 Android 依赖 —— Android 与 iOS 共用同一套决策，只渲染分叉。
 *
 * ★ 2026-12-12 修订（真机实测「第一次弹、第二次不弹」）：
 *   「弹不弹」从**次数维度**改成**时间维度**（冷却期 + 可恢复的划走静默期），
 *   详见 `docs/形态2-设计规格.md` §4.3。
 */

/** 语气档位：L3 只做两档（规格 §4.1）。 */
enum class Tone { GENTLE, FIRM }

/** 一次内容决策的输入（全部是纯值，无副作用）。 */
data class ContentInputs(
    /** 当前小时（0..23）。 */
    val hourOfDay: Int,
    /** 用户写的当前计划文本；可空。 */
    val goalText: String?,
    /**
     * 本次进入该 App 的第几次（1 起）。
     *
     * ★ 2026-12-12 起**不再参与「弹不弹」的判定**（规格 §4.3 修订）：
     *   继续统计、继续传给渲染层，但只当参考信息。
     *   「不重复打扰」是**时间维度**（冷却期）的事，不是次数维度的事。
     */
    val entryIndex: Int,
    /** 连续划走次数。 */
    val consecutiveDismissals: Int,
    /** 当前是否有进行中的计划。 */
    val hasActivePlan: Boolean
)

/**
 * 判定「弹不弹」需要的时间状态（纯值，无副作用）。
 *
 * ★ 2026-12-12 新增（规格 §4.3 修订）：把「不重复打扰」从次数维度改成时间维度，
 *   就必须有一个地方带着「上次弹过是什么时候 / 最近一次划走是什么时候」。
 *
 * 三个字段全为 0 = 「没有时间信息」（iOS 兼容路径，见 [InterceptionContentPolicy.shouldShow]）。
 */
data class InterceptionTiming(
    /** 判定时刻（毫秒）；0 = 未知。 */
    val nowMs: Long = 0L,
    /** 该 App 上次**成功弹出**小票的时刻（毫秒）；0 = 从未弹过。 */
    val lastShownAtMs: Long = 0L,
    /** 该 App 最近一次**用户划走**的时刻（毫秒）；0 = 从未划过。 */
    val lastDismissedAtMs: Long = 0L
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
    const val DISMISSAL_LIMIT = SoftDecisionRules.DISMISSAL_LIMIT

    /**
     * 是否该弹（**兼容路径**：调用方拿不到时间信息时用这个重载）。
     *
     * 判定顺序（规格 §4.3，短路求值，顺序即优先级）：
     * 1. `enabled == false` → 不弹（总开关关）。
     * 2. 划走静默期生效 → 不弹（连续划走够多次，安静一会儿；期满自动恢复）。
     * 3. 冷却期生效 → 不弹（刚弹过，同一个 App 短时间内不重复打扰）。
     * 4. 其余 → 弹。
     *
     * ★ 这个重载**没有时间信息**（[InterceptionTiming] 全 0）：
     *   - 冷却期不判定（宁可多弹一次，也不要在不知道时间时误判）；
     *   - 划走达上限仍静默（保守口径，与旧行为一致，直到用户重新写计划）。
     *   Android 侧请用带 [InterceptionTiming] 的重载。
     */
    fun shouldShow(enabled: Boolean, inputs: ContentInputs): Boolean =
        shouldShow(enabled, inputs, InterceptionTiming())

    /**
     * 是否该弹（**完整路径**：带时间信息）。
     *
     * 判定顺序（规格 §4.3，短路求值，顺序即优先级）：
     * 1. `enabled == false` → 不弹（总开关关）。
     * 2. 划走静默期生效（连续划走达上限，且距最近一次划走 < 静默期）→ 不弹。
     * 3. 冷却期生效（距上次弹出该 App 的小票 < 冷却期）→ 不弹。
     * 4. 其余 → 弹。
     *
     * ★ `entryIndex`（本次是第几次进入）**不再参与判定**：
     *   它继续被统计、继续传给渲染层，但只当参考信息。
     *   旧规则「第二次进入且没有计划就不弹」已废除 —— 那条规则让形态 2
     *   退化成「一次性提示」，与研究目的（每次进入都给一次停顿）矛盾。
     *
     * ★ `hasActivePlan` 也**不再参与判定**：有没有计划只影响**票面内容**
     *   （有计划 → 票面带目标；没计划 → 只显示时段短语），不影响弹不弹。
     *
     * **惩罚为零**：本函数不返回任何「更凶」的结果；划走只影响「还弹不弹」，
     * 而且静默期一定会过期 —— 不会永久封死任何一个 App。
     */
    fun shouldShow(
        enabled: Boolean,
        inputs: ContentInputs,
        timing: InterceptionTiming
    ): Boolean {
        if (!enabled) return false
        if (SoftDecisionRules.isSilenceActive(
                dismissCount = inputs.consecutiveDismissals,
                lastDismissedAtMs = timing.lastDismissedAtMs,
                nowMs = timing.nowMs
            )
        ) {
            return false
        }
        if (SoftDecisionRules.isCooldownActive(timing.lastShownAtMs, timing.nowMs)) {
            return false
        }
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
     *
     * ★ `entryIndex` 不参与内容决策（2026-12-12 修订）：
     *   语气档位仍只看「连续划走次数」，「第几次进入」只是参考信息。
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
