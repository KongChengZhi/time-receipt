package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.rememberCountUp

/**
 * 主票（第三轮 P0-3）：今日合计升级为一张有抬头、有撕口、直角、40sp 大数字的主票。
 * 今日 + 账单两处同步调用（保住第二轮「账单首屏与今日一致」）。ReceiptTotals 保留不删。
 *
 * 折行预算（394dp 可用 328dp）：最长「23 小时 59 分」≈278dp < 328dp，单行。
 * M3 count-up 与 M4 到线经参数接线，「不重播」标记存 MainViewModel。
 *
 * @param dateStamp 形如 "20261206"，直接传 DayRecord.date。
 */
@Composable
fun ReceiptHero(
    totalSeconds: Long,
    dueUnits: Int,
    unitName: String,
    limitMinutes: Int,
    credits: Int,
    refunds: Int,
    dateStamp: String,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
    lastSeconds: Long = totalSeconds,
    lastUnits: Int = dueUnits,
    onSecondsDisplayed: (Long) -> Unit = {},
    onUnitsDisplayed: (Int) -> Unit = {},
    quotaHitPlayed: Boolean = true,
    onQuotaHit: () -> Unit = {}
) {
    val palette = rememberReceiptPalette()
    val grainState = rememberUpdatedState(palette.grain)
    val seconds = rememberCountUp(totalSeconds, lastSeconds, motionEnabled, onSecondsDisplayed)
    val units = rememberCountUp(dueUnits.toLong(), lastUnits.toLong(), motionEnabled) {
        onUnitsDisplayed(it.toInt())
    }
    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.paper)
            // P1-5：深色态纸边受光（浅色全透明 = 不画）
            // 第四轮 T1：纸面纹理（同一 Modifier 链，跟随纸的 transform；纹理 draw 调用 ≤7）
            .drawWithCache {
                val texture = buildPaperImage(grainState.value)
                onDrawBehind {
                    drawLine(
                        color = palette.paperEdge,
                        start = Offset(1f, 1f),
                        end = Offset(size.width - 1f, 1f),
                        strokeWidth = 1.dp.toPx()
                    )
                    drawImage(texture)
                }
            }
            .border(1.dp, palette.rule, RoundedCornerShape(0.dp))
            .padding(horizontal = 18.dp, vertical = 16.dp)
    ) {
        ReceiptHeader(noText = "No.$dateStamp")
        DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
        Text(
            text = "今日消费",
            style = monoStyle(12.sp, palette.inkMuted)
        )
        Text(
            text = Pricing.formatDuration(seconds.displayed),
            style = monoStyle(40.sp, palette.ink, bold = true, letterSpacing = (-1).sp),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            modifier = Modifier
                .padding(top = 2.dp, bottom = 10.dp)
                .graphicsLayer { scaleX = seconds.scale; scaleY = seconds.scale }
        )
        Row(
            modifier = Modifier.padding(bottom = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "应付",
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.width(52.dp)
            )
            Text(
                text = "${units.displayed}",
                style = monoStyle(24.sp, palette.accent, bold = true),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.graphicsLayer { scaleX = units.scale; scaleY = units.scale }
            )
            Text(
                text = " $unitName",
                style = monoStyle(13.sp, palette.accent)
            )
        }
        Text(
            text = quotaLineText(totalSeconds, limitMinutes),
            style = monoStyle(
                13.sp,
                if (isOverQuota(totalSeconds, limitMinutes)) palette.accent else palette.inkMuted
            ),
            modifier = Modifier.padding(bottom = 4.dp)
        )
        QuotaProgressBar(
            usedSeconds = totalSeconds,
            limitMinutes = limitMinutes,
            modifier = Modifier.padding(bottom = 8.dp),
            motionEnabled = motionEnabled,
            hitPlayed = quotaHitPlayed,
            onHitPlayed = onQuotaHit
        )
        Row {
            Text(
                text = "赊账 $credits 次",
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.weight(1f)
            )
            Text(
                text = "退货 $refunds 次",
                style = monoStyle(13.sp, palette.pen)
            )
        }
        ZigzagTear()
    }
}
