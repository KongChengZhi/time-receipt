package com.timereceipt.app.ui.charts

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 排行项：一个商品 + 它花掉的时长 + 折算出的应付单位数。
 */
data class RankItem(
    val label: String,
    val seconds: Long,
    val dueUnits: Int
)

/**
 * 商品排行列表。每行：序号 · 名称 · 时长 · 应付 N 单位，下方一条按占比的细进度条。
 */
@Composable
fun RankList(
    items: List<RankItem>,
    unitName: String,
    modifier: Modifier = Modifier
) {
    val palette = rememberReceiptPalette()
    val maxSeconds = items.maxOfOrNull { it.seconds } ?: 0L

    Column(modifier = modifier.fillMaxWidth()) {
        items.forEachIndexed { index, item ->
            RankRow(
                rank = index + 1,
                item = item,
                unitName = unitName,
                maxSeconds = maxSeconds,
                isTop = index == 0
            )
            if (index < items.lastIndex) {
                Spacer(modifier = Modifier.height(8.dp))
            }
        }
    }
}

@Composable
private fun RankRow(
    rank: Int,
    item: RankItem,
    unitName: String,
    maxSeconds: Long,
    isTop: Boolean
) {
    val palette = rememberReceiptPalette()
    val fraction = if (maxSeconds > 0L) {
        (item.seconds.toFloat() / maxSeconds.toFloat()).coerceIn(0f, 1f)
    } else {
        0f
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = rank.toString(),
                style = monoStyle(12.sp, palette.inkMuted),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(22.dp)
            )
            Text(
                text = item.label,
                style = monoStyle(14.sp, palette.ink, bold = isTop),
                fontWeight = if (isTop) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = Pricing.formatDuration(item.seconds),
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.padding(end = 8.dp)
            )
            Text(
                text = "应付 ${item.dueUnits} $unitName",
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
        Spacer(modifier = Modifier.height(4.dp))
        // P0-6：条高 6dp + 圆角；单项最多 92% 宽，右端留白，不再读作分隔线
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(6.dp)
                .clip(RoundedCornerShape(3.dp))
                .background(palette.rule)
        ) {
            if (fraction > 0f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction * 0.92f)
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .background(palette.inkMuted)
                )
            }
        }
    }
}
