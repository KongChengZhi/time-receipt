package com.timereceipt.app.ui.receipt

import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import kotlin.math.roundToInt
import kotlin.random.Random

/**
 * 纸面纹理常量与纯函数（第四轮工单 T1）。纯 Kotlin，零 Compose 依赖，方便 JVM 单测。
 * （参照 MotionSpec.kt / QuotaLine.kt：Compose 侧读取放调用方。）
 *
 * 设计约束（工单 §3.2 T1 / §4）：
 * - 低频受光不均：横向极淡色带，grain 色、alpha 0.025–0.035，固定 seed，不得闪动、不得有可辨重复带。
 * - 微点：直径 0.6–1.0dp，整屏合计 ≤120 个。
 * - 总 draw 调用 ≤8：色带 ≤6 次 drawRect + 全部微点合并成 1 条 Path 一次 drawPath = ≤7。
 * - 色带互不重叠：重叠会叠加 alpha，突破「颗粒对纸面 ΔRGB 浅 8–14 / 暗 6–12」上限。
 *
 * 对工单字面参数的两处适配（小尺寸纸面上的必然选择，已在汇报中声明）：
 * 1. 色带数量按纸面高度自适应 2–6 条（槽位 120dp）：卡片高约 150dp，塞 5–7 条 80–160dp
 *    色带必然多层重叠 → 叠加后 ΔRGB 超上限；大纸面（≥720dp）为 6 条、高 80–160dp，符合字面规格。
 * 2. 微点按「半密度」分配（每 411×800dp² 60 个）：纸面会嵌套（今日小票面板里放单据卡，
 *    两层都是不透明 paper），每层各画全密度会让整屏合计超 120；半密度下首屏合计约 90 个。
 */
internal object PaperSpec {
    const val SEED = 20261206L

    const val BAND_MIN_DP = 80f
    const val BAND_MAX_DP = 160f
    const val BAND_ALPHA_MIN = 0.025f
    // 取规格区间 0.025–0.035 的下半段：保证微点叠在色带上时 ΔRGB 仍 ≤14（浅）/ ≤12（暗）
    const val BAND_ALPHA_MAX = 0.030f
    const val BAND_COUNT_MIN = 2
    const val BAND_COUNT_MAX = 6
    const val BAND_SLOT_DP = 120f

    const val DOT_MAX = 120
    // 取规格区间 0.6–1.0dp 的上半段：420dpi 下 ≥0.85dp 才能保证中心像素满覆盖，ΔRGB ≥8（浅）/ ≥6（暗）
    const val DOT_MIN_DP = 0.95f
    const val DOT_MAX_DP = 1.0f
    /** 微点最小间距（屏 dp 空间）：防止两点叠在同一像素把 ΔRGB 顶出上限。 */
    const val DOT_MIN_SEP_DP = 4f
    const val SCREEN_W_DP = 411f
    const val SCREEN_H_DP = 800f

    /** grain 色烘焙 alpha：0x0F / 255 ≈ 5.88%。 */
    const val GRAIN_ALPHA = 15f / 255f

    const val MAX_DRAW_CALLS = 8

    data class Band(val topDp: Float, val heightDp: Float, val alpha: Float)
    data class Dot(val xFrac: Float, val yFrac: Float, val diameterDp: Float)

    /** 色带条数：按高度自适应，钳制在 [2, 6]。 */
    fun bandCount(heightDp: Float): Int =
        (heightDp / BAND_SLOT_DP).toInt().coerceIn(BAND_COUNT_MIN, BAND_COUNT_MAX)

    /**
     * 色带布局（dp，相对纸面左上角）：固定 seed，槽位分层 + 抖动，互不重叠、不出纸面。
     * 槽位 ≥80dp 时带高取 80–160dp 随机；小纸面槽位不足时带高钳到槽位高（保持互不重叠）。
     */
    fun bands(heightDp: Float): List<Band> {
        if (heightDp <= 0f) return emptyList()
        val rnd = Random(SEED)
        val count = bandCount(heightDp)
        val slot = heightDp / count
        return List(count) { i ->
            val h = minOf(BAND_MIN_DP + rnd.nextFloat() * (BAND_MAX_DP - BAND_MIN_DP), slot)
            val top = i * slot + rnd.nextFloat() * (slot - h)
            val alpha = BAND_ALPHA_MIN + rnd.nextFloat() * (BAND_ALPHA_MAX - BAND_ALPHA_MIN)
            Band(top, h, alpha)
        }
    }

    /** 微点归一化坐标场（固定 seed + 最小间距拒绝采样）：各纸面按面积取前 N 个缩放使用。 */
    fun generateDots(): List<Dot> {
        val rnd = Random(SEED)
        val out = ArrayList<Dot>(DOT_MAX)
        var guard = 0
        while (out.size < DOT_MAX && guard < 10000) {
            guard++
            val x = rnd.nextFloat()
            val y = rnd.nextFloat()
            val d = DOT_MIN_DP + rnd.nextFloat() * (DOT_MAX_DP - DOT_MIN_DP)
            val sx = x * SCREEN_W_DP
            val sy = y * SCREEN_H_DP
            val tooClose = out.any { p ->
                val dx = p.xFrac * SCREEN_W_DP - sx
                val dy = p.yFrac * SCREEN_H_DP - sy
                dx * dx + dy * dy < DOT_MIN_SEP_DP * DOT_MIN_SEP_DP
            }
            if (!tooClose) out.add(Dot(x, y, d))
        }
        return out
    }

    /** 进程级一次生成，固定 seed 不闪动。 */
    val dots: List<Dot> by lazy { generateDots() }

    /** 单块纸面的微点数：面积 × 半密度（嵌套纸面合计不超整屏预算），上限 120。 */
    fun dotCount(widthDp: Float, heightDp: Float): Int {
        val area = (widthDp * heightDp).coerceAtLeast(0f)
        val n = area / (SCREEN_W_DP * SCREEN_H_DP) * (DOT_MAX / 2f)
        return n.roundToInt().coerceIn(0, DOT_MAX)
    }

    /** 纹理光栅操作数上限：色带逐条 drawRect + 微点合并 1 次 drawPath（烘焙进位图，每帧仅 1 次 drawImage）。 */
    fun drawCalls(heightDp: Float): Int =
        if (heightDp <= 0f) 0 else bandCount(heightDp) + 1

    /** 最坏叠加 alpha：一条最浓色带 + 一个微点（色带互不重叠，故最坏即此）。 */
    fun worstCaseAlpha(): Float = 1f - (1f - BAND_ALPHA_MAX) * (1f - GRAIN_ALPHA)
}

/**
 * 把纹理烘焙成一张缓存位图：≤6 次色带 drawRect + 1 次微点 drawPath（≤7 次光栅操作，工单上限 8）
 * 在 drawWithCache 内一次完成；每帧只 1 次 drawImage（单层 alpha 混合），滚动/动效期间无多层混合开销。
 * 缓存仅在尺寸变化或 grain（浅/暗）变化时重建；固定 seed 保证任何重建结果一致（不闪动）。
 */
internal fun CacheDrawScope.buildPaperImage(grain: Color): ImageBitmap {
    val w = size.width.toInt().coerceAtLeast(1)
    val h = size.height.toInt().coerceAtLeast(1)
    val image = ImageBitmap(w, h)
    val canvas = Canvas(image)
    val bands = PaperSpec.bands(size.height / density)
    val bandPaint = Paint()
    for (b in bands) {
        bandPaint.color = grain.copy(alpha = b.alpha)
        canvas.drawRect(0f, b.topDp * density, size.width, (b.topDp + b.heightDp) * density, bandPaint)
    }
    val n = PaperSpec.dotCount(size.width / density, size.height / density)
    if (n > 0) {
        val path = Path()
        val dots = PaperSpec.dots
        for (i in 0 until n) {
            val d = dots[i]
            val center = Offset(d.xFrac * size.width, d.yFrac * size.height)
            path.addOval(Rect(center, d.diameterDp * density / 2f))
        }
        canvas.drawPath(path, Paint().apply { color = grain })
    }
    return image
}

/**
 * T1：纸面纹理。挂在 paper 背景之后（同一 Modifier 链），
 * 撕票 / 盖章 / 走纸的 graphicsLayer transform 会带着纹理一起动，不形成「贴膜感」。
 */
@Composable
internal fun Modifier.paperTexture(grain: Color): Modifier {
    val grainState = rememberUpdatedState(grain)
    return drawWithCache {
        val image = buildPaperImage(grainState.value)
        onDrawBehind { drawImage(image) }
    }
}
