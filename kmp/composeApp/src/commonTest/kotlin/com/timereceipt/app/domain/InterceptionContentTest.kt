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
 */
class InterceptionContentTest {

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

    // ---- shouldShow：4 条规则 ----

    @Test
    fun 总开关关闭时不弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(false, inputs()),
            "enabled == false 必须不弹（规格 §4.3 规则 1）"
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

    @Test
    fun 连续划走达到上限后不再弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(true, inputs(consecutiveDismissals = 3)),
            "consecutiveDismissals >= 3 必须不弹（规格 §4.3 规则 2）"
        )
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(consecutiveDismissals = 2)),
            "连续划走 2 次还在上限之下，仍应弹"
        )
    }

    @Test
    fun 第二次进入且没有计划时不弹() {
        assertFalse(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 2, hasActivePlan = false)),
            "entryIndex >= 2 且没有计划必须不弹（规格 §4.3 规则 3）"
        )
    }

    @Test
    fun 第二次进入但有计划时照弹() {
        assertTrue(
            InterceptionContentPolicy.shouldShow(true, inputs(entryIndex = 2, hasActivePlan = true)),
            "有计划时不受 entryIndex 限制"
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
}
