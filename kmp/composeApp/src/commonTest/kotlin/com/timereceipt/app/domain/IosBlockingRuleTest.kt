package com.timereceipt.app.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 形态 2 · iOS 端屏蔽判定表单测（纯 JVM，零 Android 依赖）。
 *
 * ★ 本文件锁的是 **iOS 端**「现在该不该弹 / 该不该撤盾」这一张表，
 *   口径出处：docs/形态2-跨端差异与iOS物理限制.md
 *   §三 决策 2（冷却期不参与 iOS 屏蔽判定）+ §四 决策 3（弹卡节拍 = 每次进入）。
 *
 * ★ iOS 端最终语义（本文件逐条断言）：
 *   1. **弹卡节拍 = 每次进入** —— 只要没有静默期，每次进入都弹；
 *   2. **只有「连续划走达上限且仍在 30 分钟静默期内」才撤盾**；
 *   3. **冷却期不参与 iOS 判定**（冷却信息在 iOS 上只是纯数据，供分析）。
 *
 * ★ 与 Android 端的唯一差别 = 第 3 条：
 *   Android 走 InterceptionContentPolicy.shouldShow 的**完整**路径（带冷却期），
 *   iOS 侧刻意传 lastShownAtMs = 0L（不提供冷却期信息）
 *   —— 见 iosMain 的 IosSoftRuntime.blockedApps。
 *
 * ★ 最后一组用例把 **Swift 侧 SoftArming.isBlockedNow(index:) 的算术**
 *   在 JVM 上镜像出来，逐点断言它与 Kotlin 真源 isSilenceActive 完全一致
 *   —— Swift 本机无法编译运行，这组断言就是它唯一的自动化护栏。
 */
class IosBlockingRuleTest {

    /** 固定的「现在」，方便写相对时间。 */
    private val now = 1_700_000_000_000L

    /**
     * iOS 侧的判定口径（与 IosSoftRuntime.blockedApps 的调用完全一致）。
     *
     * ★ lastShownAtMs = 0L 是**决策 2 的落点**：iOS 侧不提供冷却期信息
     *   → 冷却期在 iOS 上不参与判定（isCooldownActive(0L, now) == false）。
     */
    private fun iosShouldShow(
        enabled: Boolean = true,
        consecutiveDismissals: Int = 0,
        lastDismissedAtMs: Long = 0L,
        nowMs: Long = now
    ): Boolean = InterceptionContentPolicy.shouldShow(
        enabled = enabled,
        inputs = ContentInputs(
            hourOfDay = 10,
            goalText = null,
            entryIndex = 1,
            consecutiveDismissals = consecutiveDismissals,
            hasActivePlan = false
        ),
        timing = InterceptionTiming(
            nowMs = nowMs,
            lastShownAtMs = 0L,
            lastDismissedAtMs = lastDismissedAtMs
        )
    )

    // ---- 决策 3：弹卡节拍 = 每次进入 ----

    @Test
    fun iOS端每次进入都弹() {
        assertTrue(
            iosShouldShow(consecutiveDismissals = 0),
            "没划走过 → 每次进入都弹（节拍 = 每次进入）"
        )
        assertTrue(
            iosShouldShow(consecutiveDismissals = 2),
            "划走 2 次（未达上限 3）→ 仍然每次都弹"
        )
    }

    @Test
    fun iOS端进入次数不影响弹不弹() {
        // iOS 上「进入次数」只能数到弹卡次数，且该字段已废除 → 不参与判定。
        for (index in listOf(1, 2, 3, 99)) {
            val shown = InterceptionContentPolicy.shouldShow(
                enabled = true,
                inputs = ContentInputs(
                    hourOfDay = 10,
                    goalText = null,
                    entryIndex = index,
                    consecutiveDismissals = 0,
                    hasActivePlan = false
                ),
                timing = InterceptionTiming(nowMs = now, lastShownAtMs = 0L, lastDismissedAtMs = 0L)
            )
            assertTrue(shown, "entryIndex = " + index + " 仍应弹（进入次数不参与判定）")
        }
    }

    // ---- 决策 2：冷却期不参与 iOS 判定 ----

    @Test
    fun iOS端冷却期不参与判定() {
        // Android 口径：刚弹过 1 分钟 → 冷却期内不弹。
        val androidSide = InterceptionContentPolicy.shouldShow(
            enabled = true,
            inputs = ContentInputs(
                hourOfDay = 10,
                goalText = null,
                entryIndex = 1,
                consecutiveDismissals = 0,
                hasActivePlan = false
            ),
            timing = InterceptionTiming(
                nowMs = now,
                lastShownAtMs = now - 60_000L,
                lastDismissedAtMs = 0L
            )
        )
        assertFalse(androidSide, "Android 侧冷却期内不弹（对照组）")

        // iOS 口径：同样「刚弹过」，但 iOS 不读冷却期 → 照弹。
        assertTrue(
            iosShouldShow(consecutiveDismissals = 0),
            "iOS 侧不提供冷却期信息 → 冷却期不参与判定（决策 2）"
        )
    }

    @Test
    fun iOS端刻意不提供冷却期信息() {
        // 决策 2 的机制：iOS 侧 lastShownAtMs 恒为 0 → 冷却期永远不生效。
        assertFalse(
            SoftDecisionRules.isCooldownActive(0L, now),
            "lastShownAtMs = 0 → 冷却期判定直接为假（iOS 口径）"
        )
    }

    // ---- 静默期：iOS 端唯一会撤盾的条件 ----

    @Test
    fun iOS端划走达上限且仍在静默期内不弹() {
        assertFalse(
            iosShouldShow(consecutiveDismissals = 3, lastDismissedAtMs = now - 60_000L),
            "刚划走够 3 次 → 静默期内不弹（唯一会撤盾的条件）"
        )
    }

    @Test
    fun iOS端静默期已过自动恢复() {
        assertTrue(
            iosShouldShow(
                consecutiveDismissals = 3,
                lastDismissedAtMs = now - SoftDecisionRules.DISMISSAL_SILENCE_MS
            ),
            "距最近一次划走恰好等于静默期 → 已恢复（惩罚为零）"
        )
        assertTrue(
            iosShouldShow(
                consecutiveDismissals = 3,
                lastDismissedAtMs = now - SoftDecisionRules.DISMISSAL_SILENCE_MS - 1L
            ),
            "超过静默期 → 照弹"
        )
    }

    @Test
    fun iOS端旧版遗留计数不继承惩罚() {
        // 达上限但没有划走时间戳（旧版计数）→ 不静默。
        assertTrue(
            iosShouldShow(consecutiveDismissals = 3, lastDismissedAtMs = 0L),
            "没有划走时间戳 → 不继承旧惩罚（照弹）"
        )
    }

    @Test
    fun iOS端总开关关闭一律不弹() {
        assertFalse(
            iosShouldShow(enabled = false, consecutiveDismissals = 0),
            "总开关关 → 不弹（优先级最高）"
        )
        assertFalse(
            iosShouldShow(enabled = false, consecutiveDismissals = 3, lastDismissedAtMs = now - 1_000L),
            "总开关关 → 即使静默期条件也满足也不弹"
        )
    }

    // ---- Swift 侧算术的镜像（isBlockedNow 的唯一自动化护栏） ----

    @Test
    fun Swift侧撤盾算术与Kotlin真源逐点一致() {
        // Swift 的 SoftArming.isBlockedNow(index:) 判定式：
        //   limit > 0 && dismissals >= limit && lastDismissed > 0
        //     && (now - lastDismissed) < dismissalSilenceMs
        // 下面把它原样镜像出来，与 SoftDecisionRules.isSilenceActive 逐点比对。
        for (count in 0..5) {
            for (last in listOf(0L, -1L, now - 60_000L, now - 1L, now, now + 5_000L)) {
                for (at in listOf(now - 1_000L, now, now + 1_000L)) {
                    val swiftStyle = count >= SoftDecisionRules.DISMISSAL_LIMIT &&
                        last > 0L &&
                        (at - last) < SoftDecisionRules.DISMISSAL_SILENCE_MS
                    val kotlin = SoftDecisionRules.isSilenceActive(count, last, at)
                    assertEquals(
                        swiftStyle,
                        kotlin,
                        "count=" + count + " last=" + last + " at=" + at +
                            "：Swift 算术必须与 isSilenceActive 一致"
                    )
                }
            }
        }
    }

    @Test
    fun Swift侧不读冷却期() {
        // isBlockedNow 里**没有** cooldownMs / shownAt 这一支：
        // 刚刚弹过（lastShown 很近）本身不构成撤盾理由。
        val justShown = now - 1_000L
        val swiftStyle = SoftDecisionRules.DISMISSAL_LIMIT > 0 &&
            0 >= SoftDecisionRules.DISMISSAL_LIMIT &&
            justShown > 0L &&
            (now - justShown) < SoftDecisionRules.DISMISSAL_SILENCE_MS
        assertFalse(swiftStyle, "没有划到达上限 → 不撤盾（冷却期不是理由）")
        assertTrue(
            iosShouldShow(consecutiveDismissals = 0),
            "iOS 口径下刚弹过也照弹"
        )
    }
}