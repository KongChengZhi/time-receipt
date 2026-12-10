package com.timereceipt.app.ui.soft

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.data.InterventionEvent
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 形态 2 · 今天页（看效果）。
 *
 * 主指标是**划走率**（规格 §1：导师研究假设的直接观测口径），
 * 加上弹出次数 / 划走次数 / 划走后 30 秒内又回来的次数三个数，
 * 以及最近若干条干预事件。
 *
 * ★ 形态 1 的东西**全部退场**：不画时长图、不画金额、不写欠条、不画额度条。
 * 这一页只有一个意思：弹了没有、划走没有、回来没有。
 */
@Composable
fun SoftTodayTab(vm: SoftViewModel) {
    val state = vm.state
    val palette = rememberReceiptPalette()
    val stats = state.stats

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {

        // ── 主指标：划走率 ──────────────────────────────────────
        SoftPaperPanel(
            title = "划走率",
            subtitle = "弹出之后被划走的比例"
        ) {
            if (stats.shownCount == 0) {
                EmptyReceiptHint(
                    text = "还没有数据",
                    hint = "进一次被管控的应用，这里就会有记录"
                )
            } else {
                Text(
                    text = SoftUiRules.dismissRateText(stats.dismissRate),
                    style = monoStyle(40.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "划走 " + stats.dismissedCount + " 次 / 弹出 " + stats.shownCount + " 次",
                    style = monoStyle(13.sp, palette.inkMuted)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 三个数 ──────────────────────────────────────────────
        SoftPaperPanel(title = "三个数") {
            Row(modifier = Modifier.fillMaxWidth()) {
                SoftStatCell(label = "弹出次数", value = stats.shownCount, modifier = Modifier.weight(1f))
                SoftStatCell(label = "划走次数", value = stats.dismissedCount, modifier = Modifier.weight(1f))
                SoftStatCell(label = "划走后回来", value = stats.reenteredCount, modifier = Modifier.weight(1f))
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 最近的干预 ──────────────────────────────────────────
        SoftPaperPanel(
            title = "最近的干预",
            subtitle = if (state.recent.isEmpty()) "一条都还没有" else "最近 " + state.recent.size + " 条"
        ) {
            if (state.recent.isEmpty()) {
                EmptyReceiptHint(
                    text = "还没有干预记录",
                    hint = "开启软拦截，进一次被管控的应用试试"
                )
            } else {
                state.recent.forEachIndexed { index, event ->
                    if (index > 0) {
                        DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                    }
                    SoftEventRow(
                        event = event,
                        offsetMinutes = vm.utcOffsetMinutes()
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
    }
}

/** 一个数字：等宽大字 + 等宽小标签。 */
@Composable
private fun SoftStatCell(label: String, value: Int, modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Column(modifier = modifier) {
        Text(
            text = value.toString(),
            style = monoStyle(24.sp, palette.ink, bold = true),
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.height(3.dp))
        Text(
            text = label,
            style = monoStyle(12.sp, palette.inkMuted)
        )
    }
}

/**
 * 一条干预事件：应用名 + 时刻 + 语气档位 + 划没划走 + 划走后有没有回来。
 *
 * 全部机器层（等宽）；红色 accent 不用（这里没有「欠 / 超时」语义）。
 */
@Composable
private fun SoftEventRow(event: InterventionEvent, offsetMinutes: Int) {
    val palette = rememberReceiptPalette()
    val dismissed = event.dismissed
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = event.appLabel.ifBlank { "被管控 App" },
                style = monoStyle(14.sp, palette.ink)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = SoftUiRules.clockText(event.timestampMs, offsetMinutes) +
                    " · " + SoftUiRules.toneLabel(event.tone),
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(
                text = SoftUiRules.eventResultLabel(event.shown, dismissed),
                style = monoStyle(13.sp, if (dismissed) palette.ink else palette.inkMuted, bold = dismissed),
                fontWeight = if (dismissed) FontWeight.Bold else FontWeight.Normal
            )
            if (event.reenteredWithin30s) {
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = "30 秒内又进了",
                    style = monoStyle(12.sp, palette.inkMuted)
                )
            }
        }
    }
}
