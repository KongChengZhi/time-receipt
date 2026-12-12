package com.timereceipt.app.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 形态 2 · 「绝对截止时刻」纯函数单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖 `SoftDecisionRules.cooldownUntilMs` / `silenceUntilMs` 的每一条边界，
 * 并断言它们与既有 `isCooldownActive` / `isSilenceActive` **完全一致**
 * （iOS 侧的 Swift 镜像按同一套算术比较时间戳，两端数据才可比）。
 *
 * ★ 2026-12-12 新增（iOS 侧对齐 Android）：
 *   「弹不弹」从次数维度改成时间维度后，iOS 扩展里没有 Kotlin 运行时，
 *   只能由 Kotlin 把**时长**写进快照、Swift 自己比较时间戳 →
 *   截止时刻的口径必须与 Kotlin 侧的判定是同一套算术。
 */
class SoftDecisionRulesTest {

    /** 固定的「现在」，方便写相对时间。 */
    private val now = 1_700_000_000_000L

    // ---- 冷却期截止时刻 ----

    @Test
    fun 从未弹过时没有冷却期() {
        assertEquals(
            0L,
            SoftDecisionRules.cooldownUntilMs(0L),
            "从未弹过 → 没有冷却期（截止时刻为 0）"
        )
        assertEquals(
            0L,
            SoftDecisionRules.cooldownUntilMs(-1L),
            "负数时间戳同样视为从未弹过"
        )
    }

    @Test
    fun 冷却期截止时刻是上次弹出加冷却时长() {
        assertEquals(
            now + SoftDecisionRules.COOLDOWN_MS,
            SoftDecisionRules.cooldownUntilMs(now),
            "截止时刻 = 上次弹出时刻 + 冷却期"
        )
    }

    @Test
    fun 冷却期截止时刻支持自定义时长() {
        assertEquals(
            now + 1_000L,
            SoftDecisionRules.cooldownUntilMs(now, 1_000L),
            "自定义冷却时长生效"
        )
    }

    @Test
    fun 冷却期截止时刻与冷却期判定完全一致() {
        // 逐个边界对照：只要 nowMs > 0，两个判定必须给出同一个答案。
        val lasts = listOf(0L, -1L, now - 1_000_000L, now - 1L, now, now + 1L, now + 5_000L)
        val offsets = listOf(-100_000L, -1L, 0L, 1L, 1_000L, 599_999L, 600_000L, 600_001L, 900_000L)
        for (last in lasts) {
            for (offset in offsets) {
                val at = now + offset
                val active = SoftDecisionRules.isCooldownActive(last, at)
                val until = SoftDecisionRules.cooldownUntilMs(last)
                val byDeadline = until > 0L && at < until
                assertEquals(
                    active,
                    byDeadline,
                    "last=" + last + " at=" + at + "：截止时刻口径必须与 isCooldownActive 一致"
                )
            }
        }
    }

    @Test
    fun 冷却期截止时刻覆盖设备时间被往回调的保守分支() {
        val last = now + 5_000L
        val until = SoftDecisionRules.cooldownUntilMs(last)
        assertTrue(
            now < until,
            "now < last（时间被往回调）→ 截止时刻口径下同样算仍在冷却期"
        )
        assertTrue(
            SoftDecisionRules.isCooldownActive(last, now),
            "与既有判定的保守分支保持一致"
        )
    }

    @Test
    fun 拿不到时间时冷却期判定仍然不判定() {
        // 截止时刻函数本身与「拿不到时间」无关；既有判定的该分支不许被改动。
        assertFalse(
            SoftDecisionRules.isCooldownActive(now, 0L),
            "nowMs <= 0 → 不做冷却判定（既有行为不变）"
        )
    }

    // ---- 划走静默期截止时刻 ----

    @Test
    fun 划走未达上限时没有静默期() {
        assertEquals(
            0L,
            SoftDecisionRules.silenceUntilMs(0, now),
            "未划走过 → 没有静默期"
        )
        assertEquals(
            0L,
            SoftDecisionRules.silenceUntilMs(2, now),
            "未达上限（2 < 3）→ 没有静默期"
        )
    }

    @Test
    fun 达上限但没有划走时间戳时没有静默期() {
        assertEquals(
            0L,
            SoftDecisionRules.silenceUntilMs(3, 0L),
            "旧版遗留计数（没有时间戳）→ 不继承惩罚，没有静默期"
        )
        assertEquals(
            0L,
            SoftDecisionRules.silenceUntilMs(5, -1L),
            "负数时间戳同样视为没有划走时间戳"
        )
    }

    @Test
    fun 静默期截止时刻是最近一次划走加静默时长() {
        assertEquals(
            now + SoftDecisionRules.DISMISSAL_SILENCE_MS,
            SoftDecisionRules.silenceUntilMs(3, now),
            "截止时刻 = 最近一次划走时刻 + 静默期"
        )
    }

    @Test
    fun 静默期截止时刻支持自定义上限与时长() {
        assertEquals(
            now + 60_000L,
            SoftDecisionRules.silenceUntilMs(5, now, limit = 5, silenceMs = 60_000L),
            "自定义上限与静默时长生效"
        )
    }

    @Test
    fun 静默期截止时刻与静默期判定完全一致() {
        val counts = listOf(0, 1, 2, 3, 4, 9)
        val lasts = listOf(0L, -1L, now - 1_000_000L, now - 1L, now, now + 5_000L)
        val offsets = listOf(-100_000L, -1L, 0L, 1L, 1_000L, 1_799_999L, 1_800_000L, 1_800_001L, 5_000_000L)
        for (count in counts) {
            for (last in lasts) {
                for (offset in offsets) {
                    val at = now + offset
                    val active = SoftDecisionRules.isSilenceActive(count, last, at)
                    val until = SoftDecisionRules.silenceUntilMs(count, last)
                    val byDeadline = until > 0L && at < until
                    assertEquals(
                        active,
                        byDeadline,
                        "count=" + count + " last=" + last + " at=" + at +
                            "：截止时刻口径必须与 isSilenceActive 一致"
                    )
                }
            }
        }
    }

    @Test
    fun 静默期截止时刻覆盖设备时间被往回调的保守分支() {
        val last = now + 5_000L
        val until = SoftDecisionRules.silenceUntilMs(3, last)
        assertTrue(
            now < until,
            "now < last（时间被往回调）→ 截止时刻口径下同样算仍在静默期"
        )
        assertTrue(
            SoftDecisionRules.isSilenceActive(3, last, now),
            "与既有判定的保守分支保持一致"
        )
    }

    @Test
    fun 拿不到时间时静默期判定仍然保守静默() {
        // 既有行为不许改：nowMs <= 0 → 保守静默（直到用户重新写计划）。
        assertTrue(
            SoftDecisionRules.isSilenceActive(3, now, 0L),
            "nowMs <= 0 → 保守静默（既有行为不变）"
        )
    }

    // ---- 与既有判定的一致性（既有行为一条都不许改） ----

    @Test
    fun 冷却期与静默期的时长是规格定的值() {
        assertEquals(600_000L, SoftDecisionRules.COOLDOWN_MS, "冷却期 10 分钟")
        assertEquals(1_800_000L, SoftDecisionRules.DISMISSAL_SILENCE_MS, "静默期 30 分钟")
        assertEquals(3, SoftDecisionRules.DISMISSAL_LIMIT, "划走上限 3")
    }
}