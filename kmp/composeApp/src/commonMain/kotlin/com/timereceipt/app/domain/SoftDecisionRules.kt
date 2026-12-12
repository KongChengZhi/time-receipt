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
     * 「本次进入该 App 的第几次」达到该值即视为「大概率是有意进入」。
     *
     * ★ 2026-12-12 起**不再参与「弹不弹」的判定**（规格 §4.3 修订）：
     *   真机实测「第一次进弹票、不到 3 分钟再进不弹」——这与形态 2 的研究目的
     *   直接矛盾（核心假设是「每次进入都给一次停顿」，不是「第一次给机会、
     *   后来就不管了」）。「不重复打扰」改成**时间维度**（冷却期），
     *   不是次数维度。
     *
     * 该常量**保留**：iOS 侧（iosMain 的 IosSoftRuntime）把它写进 App Group 的
     * 判定快照，Swift 侧的即时复查还在读它 —— 删掉会编译不过。
     * ★ 但 Kotlin 侧已不再据此判定，iOS 行为一致性是遗留项（见交付报告）。
     */
    const val ENTRY_INDEX_THRESHOLD = 2

    /**
     * 冷却期：同一个 App 在这段时间内**不重复弹票**（毫秒）。
     *
     * 为什么是时间维度而不是次数维度（规格 §4.3 修订）：
     * - 次数维度（「第二次就不弹」）会把形态 2 退化成「一次性提示」；
     * - 时间维度既能压住「刚划走又进、又划走又进」的连打，
     *   又能在冷却期过后**自动恢复**，符合「惩罚为零」。
     *
     * 取值 10 分钟：足以覆盖一次「随手点开看看」的连续操作周期，
     * 又短到不会让用户一整个下午只被打断一次。
     *
     * ★ 冷却期只压制**小票本身**，不压制用户使用该 App —— 冷却期内再次进入
     *   照样能正常用 App，只是不再弹票。
     */
    const val COOLDOWN_MS = 600_000L

    /**
     * 连续划走达上限后的**静默期**（毫秒）。
     *
     * ★ 惩罚为零（规格 §1）：达上限**不是永久封死**，只是进入一段可恢复的静默；
     *   静默期结束后自动恢复，计数归零（重新开始），语气档位随之回到 GENTLE。
     *   用户也可以随时「重新写一条计划」立刻恢复（既有链路：
     *   保存计划 → InterceptionState.resetDismissals）。
     */
    const val DISMISSAL_SILENCE_MS = 1_800_000L

    /**
     * 连续划走上限（= 规格 §4.2 的 InterceptionContentPolicy.DISMISSAL_LIMIT）。
     */
    const val DISMISSAL_LIMIT = 3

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

    /**
     * 冷却期是否生效（= 同一个 App 距上次弹票还不到 [cooldownMs] → 这一轮不弹）。
     *
     * 判定口径（与「会话断点用严格大于」同族）：
     * - [lastShownAtMs] <= 0（从未弹过）→ 不在冷却期；
     * - [nowMs] <= 0（调用方拿不到时间信息，iOS 兼容路径）→ **不做冷却判定**
     *   （宁可多弹一次，也不要在不知道时间的情况下误判为「刚弹过」）；
     * - 距上次弹票**恰好**等于冷却期 → 冷却期已过，可以弹；
     * - 设备时间被往回调（now < lastShown）→ 保守按仍在冷却期。
     */
    fun isCooldownActive(
        lastShownAtMs: Long,
        nowMs: Long,
        cooldownMs: Long = COOLDOWN_MS
    ): Boolean {
        if (lastShownAtMs <= 0L) return false
        if (nowMs <= 0L) return false
        if (nowMs <= lastShownAtMs) return true
        return (nowMs - lastShownAtMs) < cooldownMs
    }

    /**
     * 划走静默期是否生效（= 连续划走达上限且仍在静默期内 → 这一轮不弹）。
     *
     * 判定口径：
     * - 划走次数未达 [limit] → 不在静默期；
     * - 达上限但**拿不到时间信息**（[nowMs] <= 0，iOS 兼容路径）
     *   → 保守静默，直到用户重新写计划（既有链路会清零划走计数）；
     * - 达上限但**没有划走时间戳**（[lastDismissedAtMs] <= 0）→ **不静默**：
     *   这种计数只可能来自旧版本（旧版没有时间语义）→ 不继承旧惩罚（惩罚为零），
     *   数据层会把它归零重来。
     * - 距最近一次划走**恰好**等于静默期 → 静默期已过，可以弹（自动恢复）；
     * - 设备时间被往回调 → 保守按仍在静默期。
     */
    fun isSilenceActive(
        dismissCount: Int,
        lastDismissedAtMs: Long,
        nowMs: Long,
        limit: Int = DISMISSAL_LIMIT,
        silenceMs: Long = DISMISSAL_SILENCE_MS
    ): Boolean {
        if (dismissCount < limit) return false
        // 拿不到时间信息（iOS 兼容路径）→ 保守静默，等用户重新写计划。
        if (nowMs <= 0L) return true
        // ★ 没有划走时间戳 → **不静默**：这种计数只可能来自旧版本
        //   （旧版没有时间语义）→ 不继承旧惩罚（惩罚为零），由数据层归零重来。
        if (lastDismissedAtMs <= 0L) return false
        if (nowMs <= lastDismissedAtMs) return true
        return (nowMs - lastDismissedAtMs) < silenceMs
    }
}
