package com.timereceipt.app.ui.charts

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * 24 小时柱状图。0 点到 23 点，每小时一根柱子。
 *
 * - 高度按最大值归一化；最高柱顶上方标时长（并列取最左）。
 * - x 轴只标 0 / 6 / 12 / 18 四个刻度。
 * - P2-3：峰值柱与峰值标注用蓝笔 pen，其余墨灰。
 * - P0-6：全 0 数据不再留 120dp 空画布，改 56dp（基线 + 一行字）。
 * - M7：[grow]=true（首次进入账单 Tab）时 24 根柱 stagger 12ms 生长，
 *   峰值标注在全部长完后淡入；标记存 MainViewModel，切回 / 轮询 / 数据变化不重播。
 */
@Composable
fun HourlyBarChart(
    hourlySeconds: IntArray,
    modifier: Modifier = Modifier,
    grow: Boolean = false,
    motionEnabled: Boolean = true
) {
    val palette = rememberReceiptPalette()
    val textMeasurer = rememberTextMeasurer()
    val values = IntArray(24) { index -> hourlySeconds.getOrElse(index) { 0 } }
    val maxValue = values.maxOrNull() ?: 0

    if (maxValue <= 0) {
        Column(
            modifier = modifier
                .fillMaxWidth()
                .height(56.dp),
            verticalArrangement = Arrangement.Bottom
        ) {
            DashedDivider()
            Text(
                text = "今天还没有消费分布",
                // T7：inkFaint → inkMuted（对比度修复）
                style = monoStyle(12.sp, palette.inkMuted),
                textAlign = TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 4.dp)
            )
        }
        return
    }

    val peakHour = values.indexOfFirst { it > 0 && it == maxValue }
    val play = grow && motionEnabled
    val progresses = remember { List(24) { Animatable(if (play) 0f else 1f) } }
    var labelVisible by remember { mutableStateOf(!play) }
    LaunchedEffect(play) {
        if (play) {
            progresses.forEachIndexed { hour, anim ->
                launch {
                    delay(hour * MotionSpec.CHART_STAGGER_MS.toLong())
                    anim.animateTo(1f, spring(dampingRatio = 0.75f, stiffness = 420f))
                }
            }
            delay(MotionSpec.CHART_LABEL_DELAY_MS.toLong())
            labelVisible = true
        } else {
            progresses.forEach { it.snapTo(1f) }
            labelVisible = true
        }
    }
    val labelAlpha by animateFloatAsState(
        targetValue = if (labelVisible) 1f else 0f,
        animationSpec = tween(MotionSpec.CHART_LABEL_MS),
        label = "peakLabel"
    )

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(120.dp)
    ) {
        val hours = 24
        val axisHeight = 18.dp.toPx()
        val baseline = size.height - axisHeight
        val slot = size.width / hours
        val barWidth = slot * 0.58f
        val topGap = 22.dp.toPx()

        // 基线永远画
        drawLine(
            color = palette.rule,
            start = Offset(0f, baseline),
            end = Offset(size.width, baseline),
            strokeWidth = 1.dp.toPx()
        )

        for (hour in 0 until hours) {
            val value = values[hour]
            if (value <= 0) continue
            val barHeight = (value.toFloat() / maxValue.toFloat()) *
                (baseline - topGap) * progresses[hour].value
            if (barHeight <= 0f) continue
            val left = hour * slot + (slot - barWidth) / 2f
            drawRect(
                color = if (hour == peakHour) palette.pen else palette.inkMuted,
                topLeft = Offset(left, baseline - barHeight),
                size = Size(barWidth, barHeight)
            )
        }

        // 峰值标注：最高柱顶上方标出那一小时的时长（P2-3 蓝笔；M7 长完后淡入）
        if (peakHour >= 0 && labelAlpha > 0f) {
            val labelStyle = TextStyle(
                fontFamily = FontFamily.Monospace,
                fontSize = 11.sp,
                color = palette.pen.copy(alpha = labelAlpha)
            )
            val layout = textMeasurer.measure(
                Pricing.formatDuration(maxValue.toLong()),
                style = labelStyle
            )
            val centerX = peakHour * slot + slot / 2f
            val x = (centerX - layout.size.width / 2f)
                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            val y = (topGap - 2.dp.toPx() - layout.size.height).coerceAtLeast(0f)
            drawText(textLayoutResult = layout, topLeft = Offset(x, y))
        }

        // x 轴刻度：只标 0 / 6 / 12 / 18
        val tickStyle = TextStyle(
            fontFamily = FontFamily.Monospace,
            fontSize = 11.sp,
            color = palette.inkMuted
        )
        for (hour in intArrayOf(0, 6, 12, 18)) {
            val layout = textMeasurer.measure(hour.toString(), style = tickStyle)
            val centerX = hour * slot + slot / 2f
            val x = (centerX - layout.size.width / 2f)
                .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
            drawText(
                textLayoutResult = layout,
                topLeft = Offset(x, baseline + 2.dp.toPx())
            )
        }
    }
}
