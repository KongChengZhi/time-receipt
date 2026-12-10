package com.timereceipt.app.ui

import com.timereceipt.app.ui.receipt.PaperSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 纸面纹理常量与纯函数（PaperSpec）的边界验证（第四轮工单 T1）。
 * 参照 MotionSpecTest 的写法：纯 Kotlin、零 Compose 依赖。
 */
class PaperSpecTest {

    @Test
    fun `固定seed_色带布局确定不闪动`() {
        for (h in listOf(110f, 150f, 300f, 380f, 800f)) {
            assertEquals(PaperSpec.bands(h), PaperSpec.bands(h))
        }
    }

    @Test
    fun `色带数量_随高度自适应_两端钳制`() {
        assertEquals(2, PaperSpec.bandCount(0f))
        assertEquals(2, PaperSpec.bandCount(110f))
        assertEquals(2, PaperSpec.bandCount(150f))
        assertEquals(2, PaperSpec.bandCount(300f))
        assertEquals(3, PaperSpec.bandCount(360f))
        assertEquals(4, PaperSpec.bandCount(480f))
        assertEquals(5, PaperSpec.bandCount(600f))
        assertEquals(6, PaperSpec.bandCount(800f))
        assertEquals(6, PaperSpec.bandCount(2000f))
    }

    @Test
    fun `大纸面色带高度在80到160dp`() {
        for (h in listOf(480f, 800f, 1200f)) {
            val bands = PaperSpec.bands(h)
            assertTrue(bands.all {
                it.heightDp >= PaperSpec.BAND_MIN_DP && it.heightDp <= PaperSpec.BAND_MAX_DP
            })
        }
    }

    @Test
    fun `色带互不重叠_且不出纸面`() {
        for (h in listOf(110f, 150f, 300f, 380f, 600f, 800f, 1200f)) {
            val bands = PaperSpec.bands(h)
            assertTrue(bands.isNotEmpty())
            var prevBottom = 0f
            for (b in bands) {
                assertTrue(b.topDp >= 0f)
                assertTrue(b.topDp >= prevBottom - 1e-3f)
                prevBottom = b.topDp + b.heightDp
            }
            assertTrue(prevBottom <= h + 1e-3f)
        }
    }

    @Test
    fun `色带alpha在规格区间`() {
        for (h in listOf(150f, 300f, 800f)) {
            assertTrue(PaperSpec.bands(h).all {
                it.alpha >= PaperSpec.BAND_ALPHA_MIN && it.alpha <= PaperSpec.BAND_ALPHA_MAX
            })
        }
    }

    @Test
    fun `色带非周期_高度与间隙有抖动`() {
        val bands = PaperSpec.bands(800f)
        assertTrue(bands.map { it.heightDp }.distinct().size >= 3)
        assertTrue(bands.map { it.alpha }.distinct().size >= 3)
        val gaps = bands.zipWithNext().map { (a, b) -> b.topDp - (a.topDp + a.heightDp) }
        assertTrue(gaps.distinct().size >= 2)
    }

    @Test
    fun `微点一百二十个_直径与坐标规格`() {
        val dots = PaperSpec.dots
        assertEquals(120, dots.size)
        assertTrue(dots.all { it.diameterDp >= 0.6f && it.diameterDp <= 1.0f })
        assertTrue(dots.all { it.xFrac >= 0f && it.xFrac < 1f && it.yFrac >= 0f && it.yFrac < 1f })
    }

    @Test
    fun `微点固定seed_与独立重算一致`() {
        assertEquals(PaperSpec.generateDots(), PaperSpec.dots)
        assertEquals(PaperSpec.generateDots(), PaperSpec.generateDots())
    }

    @Test
    fun `微点最小间距4dp_防同点叠加`() {
        val dots = PaperSpec.dots
        for (i in dots.indices) {
            for (j in i + 1 until dots.size) {
                val dx = (dots[i].xFrac - dots[j].xFrac) * PaperSpec.SCREEN_W_DP
                val dy = (dots[i].yFrac - dots[j].yFrac) * PaperSpec.SCREEN_H_DP
                assertTrue(dx * dx + dy * dy >= 16f - 1e-3f)
            }
        }
    }

    @Test
    fun `微点数_随面积缩放_上限120`() {
        assertEquals(60, PaperSpec.dotCount(411f, 800f))
        assertEquals(120, PaperSpec.dotCount(822f, 1600f))
        assertEquals(120, PaperSpec.dotCount(4110f, 8000f))
        assertEquals(0, PaperSpec.dotCount(0f, 0f))
        assertTrue(PaperSpec.dotCount(355f, 150f) < PaperSpec.dotCount(411f, 800f))
    }

    @Test
    fun `嵌套纸面_首屏微点合计不超预算`() {
        // 今日首屏：主票 + 今日小票面板（内含 2 张卡）+ 今日损失 + 全机总时长 + 管控总开关
        val total = PaperSpec.dotCount(383f, 300f) +
            PaperSpec.dotCount(383f, 380f) +
            PaperSpec.dotCount(355f, 150f) * 2 +
            PaperSpec.dotCount(383f, 110f) * 2 +
            PaperSpec.dotCount(383f, 90f)
        assertTrue(total <= PaperSpec.DOT_MAX)
    }

    @Test
    fun `draw调用数_不超8`() {
        for (h in listOf(0f, 110f, 150f, 300f, 800f, 2000f)) {
            assertTrue(PaperSpec.drawCalls(h) <= PaperSpec.MAX_DRAW_CALLS)
        }
        assertEquals(7, PaperSpec.drawCalls(800f))
    }

    @Test
    fun `最坏叠加ΔRGB_浅8到14_暗6到12`() {
        val grainA = PaperSpec.GRAIN_ALPHA
        val worst = PaperSpec.worstCaseAlpha()
        // 浅：纸 (250,247,240)，grain (107,101,92)；暗：纸 (28,27,25)，grain (154,148,139)
        val lightD = listOf(250 - 107, 247 - 101, 240 - 92)
        val darkD = listOf(154 - 28, 148 - 27, 139 - 25)
        for (d in lightD) {
            assertTrue(d * grainA >= 8f)   // 微点单独可见（下限）
            assertTrue(d * worst <= 14f)   // 微点落在最浓色带上也不超上限
        }
        for (d in darkD) {
            assertTrue(d * grainA >= 6f)
            assertTrue(d * worst <= 12f)
        }
    }
}
