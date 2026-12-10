package com.timereceipt.app.ui

import com.timereceipt.app.ui.receipt.MotionSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 动效开关与时长常量（MotionSpec）的边界验证。参照 QuotaLineTest 的写法。
 */
class MotionSpecTest {

    @Test
    fun `缩放为零_动效关闭`() {
        assertFalse(MotionSpec.motionEnabled(0f))
    }

    @Test
    fun `缩放减半_动效仍开启`() {
        assertTrue(MotionSpec.motionEnabled(0.5f))
    }

    @Test
    fun `缩放为一_动效开启`() {
        assertTrue(MotionSpec.motionEnabled(1f))
    }

    @Test
    fun `负缩放_视为关闭`() {
        assertFalse(MotionSpec.motionEnabled(-1f))
    }

    @Test
    fun `时长常量全部非负`() {
        val durations = listOf(
            MotionSpec.PRESS_MS, MotionSpec.PRESS_RELEASE_MS, MotionSpec.SHORT_MS,
            MotionSpec.COLOR_MS, MotionSpec.BASE_MS, MotionSpec.ENTER_MS,
            MotionSpec.COUNT_UP_MS, MotionSpec.TEAR_A_MS, MotionSpec.TEAR_MS,
            MotionSpec.TEAR_C_MS, MotionSpec.TEAR_TOTAL_MS, MotionSpec.STAMP_PAGE_MS,
            MotionSpec.STAMP_MS, MotionSpec.STAMP_TOTAL_MS, MotionSpec.HOME_HERO_MS,
            MotionSpec.HOME_SECONDARY_MS, MotionSpec.HOME_STAGGER_MS,
            MotionSpec.CHART_BAR_MS, MotionSpec.CHART_STAGGER_MS,
            MotionSpec.CHART_LABEL_MS, MotionSpec.CHART_LABEL_DELAY_MS,
            MotionSpec.CREDIT_ENTER_MS, MotionSpec.CREDIT_TEAR_DELAY_MS,
            MotionSpec.NOTE_CROSS_MS, MotionSpec.CHECK_SEG1_MS, MotionSpec.CHECK_SEG2_MS,
            MotionSpec.CELL_MS, MotionSpec.SHAKE_MS, MotionSpec.DOT_MS,
            MotionSpec.SCALE_PULSE_MS, MotionSpec.ITEM_ENTER_MS, MotionSpec.ITEM_HEIGHT_MS,
            MotionSpec.COLLAPSE_MS, MotionSpec.COLLAPSE_CROSS_MS, MotionSpec.LOSS_CROSS_MS
        )
        assertTrue(durations.all { it >= 0 })
    }

    @Test
    fun `撕票总时长等于三段之和`() {
        assertEquals(580, MotionSpec.TEAR_TOTAL_MS)
        assertEquals(
            MotionSpec.TEAR_TOTAL_MS,
            MotionSpec.TEAR_A_MS + MotionSpec.TEAR_MS + MotionSpec.TEAR_C_MS
        )
    }

    @Test
    fun `盖章总时长等于票面加印章`() {
        assertEquals(400, MotionSpec.STAMP_TOTAL_MS)
        assertEquals(
            MotionSpec.STAMP_TOTAL_MS,
            MotionSpec.STAMP_PAGE_MS + MotionSpec.STAMP_MS
        )
    }

    @Test
    fun `主时长落在十三档内`() {
        val ladder = setOf(90, 120, 160, 180, 220, 240, 280, 320, 360, 380, 400, 500, 580)
        val mains = listOf(
            MotionSpec.PRESS_MS, MotionSpec.PRESS_RELEASE_MS, MotionSpec.SHORT_MS,
            MotionSpec.COLOR_MS, MotionSpec.BASE_MS, MotionSpec.ENTER_MS,
            MotionSpec.COUNT_UP_MS, MotionSpec.TEAR_MS, MotionSpec.TEAR_C_MS,
            MotionSpec.TEAR_TOTAL_MS, MotionSpec.STAMP_PAGE_MS, MotionSpec.STAMP_MS,
            MotionSpec.STAMP_TOTAL_MS, MotionSpec.HOME_HERO_MS, MotionSpec.CHART_BAR_MS,
            MotionSpec.CHART_LABEL_MS, MotionSpec.CREDIT_ENTER_MS,
            MotionSpec.NOTE_CROSS_MS, MotionSpec.SHAKE_MS, MotionSpec.DOT_MS,
            MotionSpec.SCALE_PULSE_MS, MotionSpec.ITEM_ENTER_MS, MotionSpec.ITEM_HEIGHT_MS,
            MotionSpec.COLLAPSE_MS, MotionSpec.COLLAPSE_CROSS_MS, MotionSpec.LOSS_CROSS_MS
        )
        assertTrue(mains.all { it in ladder })
    }

    @Test
    fun `纸屑六片_震动两档`() {
        assertEquals(6, MotionSpec.CONFETTI_COUNT)
        assertEquals(20L, MotionSpec.VIBRATE_TEAR_MS)
        assertEquals(30L, MotionSpec.VIBRATE_STAMP_MS)
    }

    @Test
    fun `纸屑几何_上抛新规格`() {
        // 第三轮修正（验收记录 §4.3）：生成点撕口上方 6dp、6×9dp、旋转 ±180°
        assertEquals(6, MotionSpec.CONFETTI_SPAWN_UP_DP)
        assertEquals(6, MotionSpec.CONFETTI_W_DP)
        assertEquals(9, MotionSpec.CONFETTI_H_DP)
        assertEquals(180f, MotionSpec.CONFETTI_ROT_DEG, 0f)
        // 6 片峰值上升 26~51dp、横向散开幅度 10~40dp
        val rises = (0 until MotionSpec.CONFETTI_COUNT).map {
            MotionSpec.CONFETTI_RISE_BASE_DP + MotionSpec.CONFETTI_RISE_STEP_DP * it
        }
        assertEquals(listOf(26, 31, 36, 41, 46, 51), rises)
        val drifts = (0 until MotionSpec.CONFETTI_COUNT).map {
            MotionSpec.CONFETTI_DRIFT_BASE_DP + MotionSpec.CONFETTI_DRIFT_STEP_DP * it
        }
        assertEquals(listOf(10, 16, 22, 28, 34, 40), drifts)
    }

    @Test
    fun `纸屑抛物线_端点归零_中点峰值_全程不低于生成点`() {
        assertEquals(0f, MotionSpec.confettiArc(0f), 1e-6f)
        assertEquals(0f, MotionSpec.confettiArc(1f), 1e-6f)
        assertEquals(-1f, MotionSpec.confettiArc(0.5f), 1e-6f)
        assertTrue((0..100).all { MotionSpec.confettiArc(it / 100f) <= 0f })
    }

    @Test
    fun `纸屑透明度_前段不透明_末段淡出_单调不增`() {
        assertEquals(1f, MotionSpec.confettiAlpha(0f), 1e-6f)
        assertEquals(0.75f, MotionSpec.confettiAlpha(0.5f), 1e-6f)
        assertEquals(0f, MotionSpec.confettiAlpha(1f), 1e-6f)
        // p>1 时 1-p²<0 被钳制到 0；负输入按公式对称取值（-0.5 → 0.75）
        assertEquals(0.75f, MotionSpec.confettiAlpha(-0.5f), 1e-6f)
        assertEquals(0f, MotionSpec.confettiAlpha(1.5f), 1e-6f)
        val samples = (0..100).map { MotionSpec.confettiAlpha(it / 100f) }
        assertTrue(samples.zipWithNext().all { (a, b) -> a >= b })
    }
}
