package com.timereceipt.app.domain

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * 形态 2 · 内容决策层单测（纯 JVM，零 Android 依赖）。
 *
 * 覆盖规格 §4.3 的每一条判定规则 + L1 时段文案固定表。
 *
 * ★ 2026-12-12 修订：判定规则从**次数维度**改成**时间维度**
 *   （冷却期 + 可恢复的划走静默期）；进入次数不再参与判定。
 */
class InterceptionContentTest {

    /** 固定的「现在」，方便写相对时间。 */
    private val now = 1_700_000_000_000L

    private fun inputs(
        hourOfDay: Int = 10,
        goalText: String? = null,
        entryIndex: Int = 1,
        consecutiveDismissals: Int = 0,
        hasActivePlan: Boolean = false
    ) = ContentInputs(
        hourOfDay = hourOfDay,
        goalText = goalText,
        entryIndex = entryIndex,
        consecutiveDismissals = consecutiveDismissals,
        hasActivePlan = hasActivePlan
    )

    private fun timing(
        nowMs: Long = now,
        lastShownAtMs: Long = 0L,
        lastDismissedAtMs: Long = 0L
    ) = InterceptionTiming(
        nowMs = nowMs,
        lastShownAtMs = lastShownAtMs,
        lastDismissedAtMs = lastDismissedAtMs
    )

    // ---- shouldShow：总开关 ----

    @Test
    fun 总开关关闭时不弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(false, inputs()),
            "enabled == false 必须不弹（规格 §4.3 规则 1）"
        )
        assertFalse(
            InterceptionContentPolicy.shouldShow(false, inputs(), timing()),
            "完整路径下总开关关闭同样不弹"
        )
    }

    @Test
    fun 总开关关闭时其他条件再满足也不弹() {
        // 规则 1 优先于其余规则：即使有计划、首次进入，也不弹。
        assertFalse(
            InterceptionContentPolicy.shouldShow(false, inputs(hasActivePlan = true, entryIndex = 1)),
            "总开关关闭优先级最高"
        )
    }

    // ---- shouldShow：冷却期（时间维度 · 2026-12-12 新增） ----

    @Test
    fun 冷却期内再次进入不弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(),
                timing(lastShownAtMs = now - 60_000L)
            ),
            "刚弹过 1 分钟 → 冷却期内不弹"
        )
    }

    @Test
    fun 冷却期外再次进入照弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(),
                timing(lastShownAtMs = now - SoftDecisionRules.COOLDOWN_MS)
            ),
            "距上次弹出恰好等于冷却期 → 冷却期已过，可以弹"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(),
                timing(lastShownAtMs = now - SoftDecisionRules.COOLDOWN_MS - 1L)
            ),
            "超过冷却期 → 弹"
        )
    }

    @Test
    fun 从未弹过时不在冷却期() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(), timing(lastShownAtMs = 0L)),
            "从未弹过 → 第一次进入必须弹"
        )
    }

    @Test
    fun 冷却期只影响同一个应用自己() {
        // 冷却期是**每 App** 的状态：别的 App 刚弹过不影响本 App。
        // （本函数只看本 App 的时间戳，调用方按 App 分别取状态。）
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(), timing(lastShownAtMs = 0L)),
            "本 App 没弹过 → 弹"
        )
    }

    // ---- shouldShow：划走静默期（可恢复 · 2026-12-12 新增） ----

    @Test
    fun 连续划走达到上限后不再弹() {
        // 兼容路径（拿不到时间信息）：达上限即静默，直到用户重新写计划。
        assertFalse(
            InterceptionContentPolicy.shouldShow(true, inputs(consecutiveDismissals = 3)),
            "consecutiveDismissals >= 3 必须不弹（兼容路径）"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(consecutiveDismissals = 2)),
            "连续划走 2 次还在上限之下，仍应弹"
        )
    }

    @Test
    fun 划走静默期内不弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(consecutiveDismissals = 3),
                timing(lastDismissedAtMs = now - 60_000L)
            ),
            "刚划走够 3 次 → 静默期内不弹"
        )
    }

    @Test
    fun 划走静默期过后自动恢复照弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(consecutiveDismissals = 3),
                timing(lastDismissedAtMs = now - SoftDecisionRules.DISMISSAL_SILENCE_MS)
            ),
            "距最近一次划走恰好等于静默期 → 静默期已过，自动恢复（惩罚为零）"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(consecutiveDismissals = 3),
                timing(lastDismissedAtMs = now - SoftDecisionRules.DISMISSAL_SILENCE_MS - 1L)
            ),
            "超过静默期 → 弹"
        )
    }

    @Test
    fun 划走未达上限时不受静默期影响() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(
                true,
                inputs(consecutiveDismissals = 2),
                timing(lastDismissedAtMs = now - 1_000L)
            ),
            "只划走 2 次 → 不在静默期，照弹"
        )
    }

    // ---- shouldShow：进入次数不再决定弹不弹（2026-12-12 修订） ----

    @Test
    fun 第二次进入照弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 2, hasActivePlan = false)),
            "entryIndex >= 2 不再导致不弹（规格 §4.3 修订）"
        )
    }

    @Test
    fun 进入次数变大不再导致不弹() {
        for (index in listOf(2, 3, 5, 99)) {
            assertTrue(
                InterceptionContentPolicy.shouldShow(
                    true,
                    inputs(entryIndex = index, hasActivePlan = false),
                    timing()
                ),
                "entryIndex = " + index + " 仍应弹（次数维度已废除）"
            )
        }
    }

    @Test
    fun 有没有计划都不影响弹不弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 1, hasActivePlan = false)),
            "无计划 → 弹"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 1, hasActivePlan = true)),
            "有计划 → 弹"
        )
    }

    @Test
    fun 第一次进入无论有没有计划都弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 1, hasActivePlan = false)),
            "首次进入且无计划应弹"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 1, hasActivePlan = true)),
            "首次进入且有计划应弹"
        )
    }

    // ---- decide：语气分档 ----

    @Test
    fun 没划走过时语气是温和档() {
        assertEquals(
            Tone.GENTLE,
            InterceptionContentPolicy.decide(inputs(consecutiveDismissals = 0)).tone,
            "0 次划走 → GENTLE"
        )
    }

    @Test
    fun 划走过一次后语气是强硬档() {
        assertEquals(
            Tone.FIRM,
            InterceptionContentPolicy.decide(inputs(consecutiveDismissals = 1)).tone,
            "1 次划走 → FIRM"
        )
        assertEquals(
            Tone.FIRM,
            InterceptionContentPolicy.decide(inputs(consecutiveDismissals = 3)).tone,
            "3 次划走 → 仍是 FIRM"
        )
    }

    @Test
    fun 进入次数不影响语气档位() {
        assertEquals(
            Tone.GENTLE,
            InterceptionContentPolicy.decide(inputs(entryIndex = 7)).tone,
            "进入次数不参与语气判定"
        )
    }

    @Test
    fun 有目标时抬头用目标文本且正文带第二行引导语() {
        val content = InterceptionContentPolicy.decide(
            inputs(hourOfDay = 10, goalText = "背完第 3 单元单词")
        )

        assertEquals("背完第 3 单元单词", content.title, "抬头用目标文本")
        assertEquals(
            "早上好\n" + SoftDecisionRules.GOAL_HINT,
            content.body,
            "正文第一行是时段短语，第二行是引导语"
        )
        assertEquals("背完第 3 单元单词", content.goalText, "目标原样透传")
    }

    @Test
    fun 没有目标时抬头与正文都退回时段短语() {
        val content = InterceptionContentPolicy.decide(inputs(hourOfDay = 14, goalText = null))

        assertEquals("下午了", content.title, "无目标时抬头用时段短语")
        assertEquals("下午了", content.body, "无目标时正文只有时段短语")
        assertNull(content.goalText, "无目标时目标行为空")
    }

    @Test
    fun 空白目标按无目标处理() {
        val content = InterceptionContentPolicy.decide(inputs(hourOfDay = 9, goalText = "   "))

        assertEquals("早上好", content.title, "空白目标按无目标处理")
        assertEquals("早上好", content.body, "空白目标不追加引导语")
        assertEquals("   ", content.goalText, "goalText 字段仍原样透传（规格 §4.3）")
    }

    // ---- L1 时段文案表（固定表，逐时段断言） ----

    @Test
    fun 凌晨零点到五点是夜深了() {
        for (h in 0..5) {
            assertEquals("夜深了", InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 早上六点到十一点是早上好() {
        for (h in 6..11) {
            assertEquals("早上好", InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 中午十二点到十三点是中午了() {
        for (h in 12..13) {
            assertEquals("中午了", InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 下午十四点到十七点是下午了() {
        for (h in 14..17) {
            assertEquals("下午了", InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 晚上十八点到二十二点是晚上好() {
        for (h in 18..22) {
            assertEquals("晚上好", InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 二十三点是夜深了() {
        assertEquals("夜深了", InterceptionContentPolicy.timeSlotText(23), "23 点单独一档")
    }

    @Test
    fun 时段文案表覆盖全部二十四小时() {
        val expected = listOf(
            "夜深了", "夜深了", "夜深了", "夜深了", "夜深了", "夜深了",
            "早上好", "早上好", "早上好", "早上好", "早上好", "早上好",
            "中午了", "中午了",
            "下午了", "下午了", "下午了", "下午了",
            "晚上好", "晚上好", "晚上好", "晚上好", "晚上好",
            "夜深了"
        )
        assertEquals(24, expected.size)
        for (h in 0..23) {
            assertEquals(expected[h], InterceptionContentPolicy.timeSlotText(h), "小时 " + h)
        }
    }

    @Test
    fun 越界小时按二十四小时制环绕不抛异常() {
        assertEquals("夜深了", InterceptionContentPolicy.timeSlotText(24), "24 点环绕回 0 点")
        assertEquals("夜深了", InterceptionContentPolicy.timeSlotText(-1), "-1 点环绕回 23 点")
        assertEquals("早上好", InterceptionContentPolicy.timeSlotText(30), "30 点环绕回 6 点")
    }

    // ---- SoftDecisionRules：时间维度的两个纯函数 ----

    @Test
    fun 冷却期判定的时间口径() {
        assertFalse(SoftDecisionRules.isCooldownActive(0L, now), "从未弹过 → 不在冷却期")
        assertFalse(
            SoftDecisionRules.isCooldownActive(now - 60_000L, 0L),
            "没有时间信息 → 不做冷却判定（宁可多弹一次）"
        )
        assertTrue(
            SoftDecisionRules.isCooldownActive(now - 60_000L, now),
            "1 分钟前弹过 → 在冷却期"
        )
        assertFalse(
            SoftDecisionRules.isCooldownActive(now - SoftDecisionRules.COOLDOWN_MS, now),
            "恰好等于冷却期 → 冷却期已过"
        )
        assertTrue(
            SoftDecisionRules.isCooldownActive(now + 5_000L, now),
            "设备时间被往回调 → 保守按仍在冷却期"
        )
    }

    @Test
    fun 静默期判定的时间口径() {
        assertFalse(
            SoftDecisionRules.isSilenceActive(2, now - 1_000L, now),
            "未达上限 → 不在静默期"
        )
        assertFalse(
            SoftDecisionRules.isSilenceActive(3, 0L, now),
            "达上限但没有划走时间戳（旧版本遗留计数）→ 不静默，不继承旧惩罚"
        )
        assertTrue(
            SoftDecisionRules.isSilenceActive(3, now - 1_000L, 0L),
            "达上限但没有时间信息 → 保守静默"
        )
        assertTrue(
            SoftDecisionRules.isSilenceActive(3, now - 1_000L, now),
            "刚划走够 3 次 → 在静默期"
        )
        assertFalse(
            SoftDecisionRules.isSilenceActive(3, now - SoftDecisionRules.DISMISSAL_SILENCE_MS, now),
            "恰好等于静默期 → 已恢复"
        )
    }

    @Test
    fun 冷却期与静默期的时长是规格定的值() {
        assertEquals(600_000L, SoftDecisionRules.COOLDOWN_MS, "冷却期 10 分钟")
        assertEquals(1_800_000L, SoftDecisionRules.DISMISSAL_SILENCE_MS, "静默期 30 分钟")
        assertEquals(3, SoftDecisionRules.DISMISSAL_LIMIT, "划走上限 3")
    }
}
