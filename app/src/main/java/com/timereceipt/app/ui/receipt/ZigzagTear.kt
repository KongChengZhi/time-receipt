package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp

/**
 * 单据之间的锯齿撕口。
 */
@Composable
internal fun ZigzagTear(modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(14.dp)
    ) {
        val teeth = 16
        val w = size.width / teeth
        val mid = size.height / 2f
        val path = Path()
        path.moveTo(0f, mid)
        for (i in 0 until teeth) {
            val x0 = i * w
            path.lineTo(x0 + w / 2f, if (i % 2 == 0) 1f else size.height - 1f)
            path.lineTo(x0 + w, mid)
        }
        drawPath(
            path = path,
            color = palette.rule,
            style = Stroke(width = 1.5.dp.toPx())
        )
        // 两端留白处补一小段基线，撕口不至于悬空
        drawLine(
            color = palette.rule,
            start = Offset(0f, mid),
            end = Offset(size.width, mid),
            strokeWidth = 0.75.dp.toPx()
        )
    }
}
