package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing

/**
 * 合计区：
 * ```
 * 今日消费 1 小时 12 分
 * 应付 48 个单词
 * 额度 90 分钟 · 已用 80%
 * 赊账 2 次 · 退货 1 次
 * ```
 * 额度为 0（规则关闭）时只显示「额度 未设置」，不画进度条。超额时显示「已用尽 · 超额 X」，
 * 额度行染应付红；进度条封顶 100% 并在末端点红点。
 */
@Composable
fun ReceiptTotals(
    totalSeconds: Long,
    dueUnits: Int,
    unitName: String,
    limitMinutes: Int,
    credits: Int,
    refunds: Int,
    modifier: Modifier = Modifier
) {
    val palette = rememberReceiptPalette()

    Column(modifier = modifier.fillMaxWidth()) {
        Text(
            text = "今日消费 ${Pricing.formatDuration(totalSeconds)}",
            style = monoStyle(26.sp, palette.ink, bold = true),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 6.dp)
        )
        Text(
            text = "应付 $dueUnits $unitName",
            style = monoStyle(18.sp, palette.accent, bold = true),
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(bottom = 8.dp)
        )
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
            modifier = Modifier.padding(bottom = 8.dp)
        )
        Text(
            text = "赊账 $credits 次 · 退货 $refunds 次",
            style = monoStyle(13.sp, palette.inkMuted)
        )
    }
}
