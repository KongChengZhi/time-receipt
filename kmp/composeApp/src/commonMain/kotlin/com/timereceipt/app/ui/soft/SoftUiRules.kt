package com.timereceipt.app.ui.soft

import com.timereceipt.app.domain.SoftDecisionRules
import com.timereceipt.app.ui.receipt.civilDateTime
import kotlin.math.roundToInt

/**
 * 形态 2 · 界面纯规则（零 Compose、零 Android 依赖）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §5（计划）/ §6（干预事件）/ §7（视觉）。
 *
 * 为什么单独成文件：AGENTS 决定「要单测的纯函数不要放进 Compose 文件类」
 * （本项目踩过 mockable jar 坑）。这里只放纯值判定与文案格式化，
 * Compose 侧只负责把结果画出来，不做判断。
 */
object SoftUiRules {

    /** 计划文本最大长度（规格 §5：1..40）。 */
    const val PLAN_TEXT_MAX_LENGTH = 40

    /** 计划文本最小长度（规格 §5：1..40；空白视为无效）。 */
    const val PLAN_TEXT_MIN_LENGTH = 1

    /**
     * 计划文本是否合法；不合法时返回一句可以直接显示的提示。
     *
     * 口径与 `PlanStore.add` 一致：先 trim，再判长度是否落在 1..40。
     */
    fun planTextError(text: String): String? {
        val trimmed = text.trim()
        return when {
            trimmed.length < PLAN_TEXT_MIN_LENGTH -> "先写一句今天要做的事"
            trimmed.length > PLAN_TEXT_MAX_LENGTH -> "一句话最多 " + PLAN_TEXT_MAX_LENGTH + " 个字"
            else -> null
        }
    }

    /** 计划文本是否合法。 */
    fun isPlanTextValid(text: String): Boolean = planTextError(text) == null

    /**
     * 划走率展示格式：0..1 → "42%"。
     *
     * - 越界值夹到 0..1（数据可能由别处补写）；
     * - 四舍五入到整数百分比：这是主指标，不需要小数，也别让人误读成精确值。
     */
    fun dismissRateText(rate: Float): String {
        val percent = (rate.coerceIn(0f, 1f) * 100f).roundToInt()
        return percent.toString() + "%"
    }

    /** 小时 → "09:00"。 */
    fun hourText(hour: Int): String {
        val h = SoftDecisionRules.normalizeHour(hour)
        return pad2(h) + ":00"
    }

    /** 时段 → "09:00–18:00"；跨零点时补 "（跨夜）"。 */
    fun hourRangeText(startHour: Int, endHour: Int): String {
        val base = hourText(startHour) + "–" + hourText(endHour)
        return if (crossesMidnight(startHour, endHour)) base + "（跨夜）" else base
    }

    /** 时段是否跨零点（endHour < startHour）。 */
    fun crossesMidnight(startHour: Int, endHour: Int): Boolean =
        SoftDecisionRules.normalizeHour(startHour) > SoftDecisionRules.normalizeHour(endHour)

    /** 某小时是否落在计划时段内（闭区间，支持跨零点）。 */
    fun isHourInPlan(startHour: Int, endHour: Int, hourOfDay: Int): Boolean =
        SoftDecisionRules.isHourInWindow(startHour, endHour, hourOfDay)

    /** 当前小时（0..23，本地时区）。 */
    fun currentHour(nowMs: Long, utcOffsetMinutes: Int): Int =
        civilDateTime(nowMs, utcOffsetMinutes).hour

    /** 计划当前处于什么状态（决定提示语，以及要不要用红色）。 */
    fun planActiveState(hasPlan: Boolean, inWindow: Boolean): PlanActiveState = when {
        !hasPlan -> PlanActiveState.NONE
        inWindow -> PlanActiveState.ACTIVE
        else -> PlanActiveState.OUT_OF_WINDOW
    }

    /** 事件时刻 → "20:31"。 */
    fun clockText(timestampMs: Long, utcOffsetMinutes: Int): String {
        val t = civilDateTime(timestampMs, utcOffsetMinutes)
        return pad2(t.hour) + ":" + pad2(t.minute)
    }

    /** 事件日期 → "2026.12.10"。 */
    fun dateText(timestampMs: Long, utcOffsetMinutes: Int): String {
        val t = civilDateTime(timestampMs, utcOffsetMinutes)
        return t.year.toString() + "." + pad2(t.month) + "." + pad2(t.day)
    }

    /** 语气档位 → 文案（规格 §4.1 L3：只做两档）。 */
    fun toneLabel(tone: String): String = if (tone == "FIRM") "直接" else "温和"

    /** 一次干预的结果 → 文案。 */
    fun eventResultLabel(shown: Boolean, dismissed: Boolean): String = when {
        !shown -> "没弹出"
        dismissed -> "划走"
        else -> "没划走"
    }

    /** 左侧补零（两位）。 */
    private fun pad2(value: Int): String = if (value < 10) "0" + value else value.toString()
}

/**
 * 计划当前状态。
 *
 * 只有 [OUT_OF_WINDOW] 与 [NONE] 允许用红色 accent：
 * 它们正好是「已超时 / 今天还没做」这一类语义（规格 §7 的红色白名单）。
 */
enum class PlanActiveState {
    /** 没有计划。 */
    NONE,
    /** 有计划，且当前小时落在时段内。 */
    ACTIVE,
    /** 有计划，但当前小时不在时段内（还没到 / 已过）。 */
    OUT_OF_WINDOW
}
