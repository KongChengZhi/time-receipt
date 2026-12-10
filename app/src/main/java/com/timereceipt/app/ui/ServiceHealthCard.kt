package com.timereceipt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 服务健康状态条（2026-12-07 波次 3 · W18「保活可见化」）。
 *
 * 目标：把「小米冻结本应用 → 无障碍服务被解绑 → 静默失效」这件事变成**看得见的**。
 *
 * 形态（按 [ServiceHealthStatus] 分两档）：
 * - 正常：一行轻量文字，不刷屏；
 * - 异常：横幅样式（沿用既有的 bannerBg / bannerRule / bannerInk 纸面色，
 *   **不新增色值**），标题 + 后果 + 恢复指引 + 动作按钮。
 *
 * 红线（AGENTS 第二轮）：红色 accent 有白名单，状态提示**不用** accent，
 * 强调一律靠 ink 加粗。
 */
@Composable
fun ServiceHealthCard(
    status: ServiceHealthStatus,
    lastHeartbeatMs: Long,
    nowMs: Long,
    isXiaomiDevice: Boolean,
    onAction: (ServiceHealth.RecoveryAction) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberReceiptPalette()

    if (status == ServiceHealthStatus.CONNECTED) {
        // 正常：一行轻量状态即可，不刷屏。
        Column(modifier = modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Text(
                text = ServiceHealth.statusText(status, lastHeartbeatMs, nowMs),
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
        return
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(palette.bannerBg)
            .padding(horizontal = 12.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.Top) {
            // 左侧一道竖线（与 PermissionBanner 同一套语言）
            Column(
                modifier = Modifier
                    .width(3.dp)
                    .height(44.dp)
                    .background(palette.bannerRule)
            ) {}
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = ServiceHealth.title(status),
                    style = monoStyle(14.sp, palette.bannerInk, bold = true),
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = ServiceHealth.detail(status, lastHeartbeatMs, nowMs),
                    style = monoStyle(12.sp, palette.bannerInk),
                    modifier = Modifier.padding(top = 4.dp)
                )
                Text(
                    text = ServiceHealth.recoveryHint(status),
                    style = monoStyle(12.sp, palette.bannerInk),
                    modifier = Modifier.padding(top = 4.dp)
                )
            }
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically
        ) {
            ServiceHealth.recoveryActions(isXiaomiDevice).forEach { action ->
                Text(
                    text = ServiceHealth.actionLabel(action),
                    style = monoStyle(13.sp, palette.bannerInk, bold = true),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable { onAction(action) }
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                )
            }
        }
    }
}
