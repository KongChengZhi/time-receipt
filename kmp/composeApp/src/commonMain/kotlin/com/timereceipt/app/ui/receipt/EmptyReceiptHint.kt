package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 空态提示：上下各一条虚线，中间一行等宽灰字。
 * 第三轮 P0-5：默认在顶部虚线之前加一张「没打印的票」48×56dp 线稿（rule 色、无填充）。
 */
@Composable
fun EmptyReceiptHint(
    text: String,
    modifier: Modifier = Modifier,
    hint: String? = null,
    surface: Boolean = false,
    illustration: Boolean = true
) {
    val palette = rememberReceiptPalette()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(
                if (surface) {
                    Modifier
                        .background(palette.paper)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                } else {
                    Modifier
                }
            ),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (illustration) {
            Canvas(
                modifier = Modifier
                    .size(width = 48.dp, height = 56.dp)
                    .padding(bottom = 10.dp)
            ) {
                val w = size.width
                val h = size.height
                val stroke = 1.5.dp.toPx()
                val inset = 4.dp.toPx()
                val rectH = h - 10.dp.toPx()
                // 票形：线稿圆角矩形，无填充
                drawRoundRect(
                    color = palette.rule,
                    topLeft = Offset(inset, 0f),
                    size = Size(w - inset * 2, rectH),
                    cornerRadius = CornerRadius(2.dp.toPx()),
                    style = Stroke(stroke)
                )
                // 票内三条横线：60% / 80% / 45%（按票内宽），左对齐 w×0.2
                val innerW = w - inset * 2
                val x0 = w * 0.2f
                val lines = listOf(0.28f to 0.60f, 0.48f to 0.80f, 0.68f to 0.45f)
                for ((fy, fl) in lines) {
                    drawLine(
                        color = palette.rule,
                        start = Offset(x0, h * fy),
                        end = Offset(x0 + innerW * fl, h * fy),
                        strokeWidth = 1.dp.toPx()
                    )
                }
                // 票底锯齿：4 齿折线，齿高 6dp
                val teeth = 4
                val toothW = innerW / teeth
                val path = Path()
                var x = inset
                path.moveTo(x, rectH)
                for (i in 0 until teeth) {
                    path.lineTo(x + toothW / 2f, rectH + 6.dp.toPx())
                    path.lineTo(x + toothW, rectH)
                    x += toothW
                }
                drawPath(path = path, color = palette.rule, style = Stroke(stroke))
            }
        }
        DashedDivider(modifier = Modifier.padding(bottom = 10.dp))
        Text(
            text = text,
            style = monoStyle(13.sp, palette.inkMuted),
            textAlign = TextAlign.Center
        )
        if (hint != null) {
            Text(
                text = hint,
                // T7：inkFaint → inkMuted（对比度修复）
                style = monoStyle(12.sp, palette.inkMuted),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        DashedDivider(modifier = Modifier.padding(top = 10.dp))
    }
}
