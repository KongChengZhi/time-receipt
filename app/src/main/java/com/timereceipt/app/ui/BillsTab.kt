package com.timereceipt.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.charts.HourlyBarChart
import com.timereceipt.app.ui.charts.RankItem
import com.timereceipt.app.ui.charts.RankList
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.ReceiptHero
import com.timereceipt.app.ui.receipt.ReceiptPaper
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 账单 Tab：今日消费大数字 + 每小时柱状图 + 商品排行 + 本周账单 + 全部单据。
 */
@Composable
fun BillsTab(vm: MainViewModel) {
    val state = vm.state
    val palette = rememberReceiptPalette()

    val rankItems = remember(state.today, state.unitsPerHour) {
        state.today.perPackageSeconds.entries
            .sortedByDescending { it.value }
            .map { entry ->
                RankItem(
                    label = vm.labelOf(entry.key),
                    seconds = entry.value,
                    dueUnits = Pricing.dueUnits(entry.value, state.unitsPerHour)
                )
            }
    }

    val weekSummary = remember(state.week, state.unitsPerHour) {
        val perPackage = LinkedHashMap<String, Long>()
        var credits = 0
        var refunds = 0
        state.week.forEach { day ->
            day.perPackageSeconds.forEach { (pkg, seconds) ->
                perPackage[pkg] = (perPackage[pkg] ?: 0L) + seconds
            }
            credits += day.receipts.size
            refunds += day.refunds
        }
        val total = perPackage.values.sum()
        WeekSummary(
            perPackage = perPackage.entries.sortedByDescending { it.value },
            totalSeconds = total,
            credits = credits,
            refunds = refunds
        )
    }

    val allReceipts = remember(state.week) {
        state.week.flatMap { it.receipts }.sortedByDescending { it.timestamp }
    }

    // M7：柱状图生长只在首次进入账单 Tab 播；标记存 ViewModel（when 硬切会丢 remember）
    val growChart = remember { !vm.hourlyChartGrown }
    LaunchedEffect(Unit) { if (growChart) vm.hourlyChartGrown = true }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "big") {
            ReceiptHero(
                totalSeconds = state.today.totalSeconds,
                dueUnits = Pricing.dueUnits(state.today.totalSeconds, state.unitsPerHour),
                unitName = state.unitName,
                limitMinutes = state.dailyLimitMinutes,
                credits = state.today.receipts.size,
                refunds = state.today.refunds,
                dateStamp = state.today.date,
                motionEnabled = vm.motionEnabled,
                lastSeconds = vm.lastDisplayedSeconds,
                lastUnits = vm.lastDisplayedUnits,
                onSecondsDisplayed = { vm.lastDisplayedSeconds = it },
                onUnitsDisplayed = { vm.lastDisplayedUnits = it },
                quotaHitPlayed = vm.quotaHitPlayed,
                onQuotaHit = { vm.quotaHitPlayed = true }
            )
        }

        item(key = "hourly") {
            ReceiptPanel(title = "每小时消费", subtitle = "今天 0 点到 23 点的消费分布") {
                HourlyBarChart(
                    hourlySeconds = state.today.hourlySeconds,
                    grow = growChart,
                    motionEnabled = vm.motionEnabled
                )
            }
        }

        item(key = "rank") {
            ReceiptPanel(title = "商品排行", subtitle = "按今日消费时长排序") {
                if (rankItems.isEmpty()) {
                    EmptyReceiptHint(
                        text = "今天还没开始计时",
                        hint = "打开商品后这里开始计时"
                    )
                } else {
                    RankList(items = rankItems, unitName = state.unitName)
                }
            }
        }

        item(key = "week") {
            ReceiptPanel(title = "本周账单", subtitle = "最近 7 个自然日的合计") {
                Text(
                    text = "本周合计 ${Pricing.formatDuration(weekSummary.totalSeconds)} · 应付 " +
                        "${Pricing.dueUnits(weekSummary.totalSeconds, state.unitsPerHour)} ${state.unitName}",
                    style = monoStyle(15.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold
                )
                Row(modifier = Modifier.padding(top = 4.dp)) {
                    Text(
                        text = "赊账 ${weekSummary.credits} 次",
                        style = monoStyle(12.sp, palette.inkMuted),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "退货 ${weekSummary.refunds} 次",
                        style = monoStyle(12.sp, palette.pen)
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
                if (weekSummary.perPackage.isEmpty()) {
                    EmptyReceiptHint(
                        text = "本周还是空的",
                        hint = "打开商品后按天累计"
                    )
                } else {
                    weekSummary.perPackage.forEach { entry ->
                        val label = vm.labelOf(entry.key)
                        val units = Pricing.dueUnits(entry.value, state.unitsPerHour)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = label,
                                style = monoStyle(13.sp, palette.ink),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f).padding(end = 8.dp)
                            )
                            Text(
                                text = Pricing.formatDuration(entry.value),
                                style = monoStyle(13.sp, palette.inkMuted),
                                textAlign = TextAlign.End,
                                maxLines = 1,
                                modifier = Modifier.width(72.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "应付 $units ${state.unitName}",
                                style = monoStyle(12.sp, palette.pen),
                                textAlign = TextAlign.End,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        item(key = "all-receipts") {
            ReceiptPanel(
                title = "全部单据",
                subtitle = "最近 7 天的小票，按时间倒序；备注完整保留"
            ) {
                if (allReceipts.isEmpty()) {
                    EmptyReceiptHint(
                        text = "最近 7 天没有单据",
                        hint = "撕票或退货后会留在这里"
                    )
                } else {
                    ReceiptPaper(
                        receipts = allReceipts,
                        unitName = state.unitName,
                        previousCount = vm.lastAllReceiptCount,
                        onCountSeen = { vm.lastAllReceiptCount = it },
                        motionEnabled = vm.motionEnabled
                    )
                }
            }
        }
    }
}

/** 本周汇总。 */
private data class WeekSummary(
    val perPackage: List<Map.Entry<String, Long>>,
    val totalSeconds: Long,
    val credits: Int,
    val refunds: Int
)
