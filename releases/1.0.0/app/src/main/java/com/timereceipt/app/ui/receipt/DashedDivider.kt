package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.dp

/**
 * 虚线分割。用 Canvas 画，不用边框。
 *
 * @param color 虚线颜色；null 表示用小票默认的 [ReceiptPalette.rule]。
 */
@Composable
fun DashedDivider(modifier: Modifier = Modifier, color: androidx.compose.ui.graphics.Color? = null) {
    val palette = rememberReceiptPalette()
    val lineColor = color ?: palette.rule
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(1.dp)
    ) {
        val stroke = 1.dp.toPx()
        val dash = 5.dp.toPx()
        val gap = 4.dp.toPx()
        val y = size.height / 2f
        var x = 0f
        while (x < size.width) {
            val end = minOf(x + dash, size.width)
            drawLine(
                color = lineColor,
                start = Offset(x, y),
                end = Offset(end, y),
                strokeWidth = stroke
            )
            x = end + gap
        }
    }
}
