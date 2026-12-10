package com.timereceipt.app.domain

/**
 * 形态 2 · 纯函数规则集（零 Compose、零 Android 依赖）。
 *
 * 唯一真源：`docs/形态2-设计规格.md` §4。
 *
 * 为什么单独成文件：AGENTS 决定「需要单测的纯函数不要放进 Compose 文件类」
 * （本项目踩过 mockable jar 坑）。这里放的是**纯值判定**，没有任何平台依赖，
 * Android 与 iOS 共用同一套判定。
 */
object SoftDecisionRules {

    /**
     * 「本次进入该 App 的第几次」达到该值即视为「大概率是有意进入」，
     * 此时若没有进行中的计划就**不再弹**（规格 §4.3 规则 3）。
     */
    const val ENTRY_INDEX_THRESHOLD = 2

    /**
     * 目标存在时，票面正文第二行的引导语。
     *
     * 规格只写了「目标存在时的第二行」，没有给死文案；这里给一个固定值，
     * 便于单测断言、跨端一致、后续统一改。
     */
    const val GOAL_HINT = "先照自己写的计划做一步，再决定要不要继续"

    /**
     * 把小时归一化到 0..23。
     *
     * 越界值（负数或 >= 24）按 24 小时制环绕，不抛异常 —— 拦截发生在服务线程里，
     * 一次异常会让服务挂掉，得不偿失。
     */
    fun normalizeHour(hourOfDay: Int): Int = ((hourOfDay % 24) + 24) % 24

    /**
     * 判断某小时是否落在计划时段内（**闭区间**）。
     *
     * - `startHour <= endHour`：普通时段，例如 9..12 → 9、10、11、12 命中。
     * - `endHour < startHour`：**跨零点**，例如 22..3 → 22、23、0、1、2、3 命中。
     * - `startHour == endHour`：只命中这一个小时。
     *
     * @param startHour 起始小时（0..23）
     * @param endHour 结束小时（0..23）
     * @param hourOfDay 待判定小时（越界会先被 [normalizeHour] 归一化）
     */
    fun isHourInWindow(startHour: Int, endHour: Int, hourOfDay: Int): Boolean {
        val hour = normalizeHour(hourOfDay)
        val start = normalizeHour(startHour)
        val end = normalizeHour(endHour)
        return if (start <= end) {
            hour in start..end
        } else {
            // 跨零点：起点之后 或 终点之前
            hour >= start || hour <= end
        }
    }
}
