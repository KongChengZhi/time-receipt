package com.timereceipt.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * P3-d：数据还没就绪时的中性占位。
 *
 * 冷启动时重 IO（账本 JSON、应用枚举、UsageStats）都在后台线程，
 * 第一份真实快照回来之前界面手里只有一份默认的空状态。
 * 直接画出去就是「今日 0 分钟 / 应付 0 个」闪一下再跳成真值——比慢半秒更糟。
 *
 * 所以这里只画一张正在打印的小票：几条短横线 + 一句实话说明。
 * 不用红色（accent 只给系统算出来的欠）、不假装有数据、不新增任何色值。
 */
@Composable
fun DataPendingPlaceholder(modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Column(
        modifier = modifier
            .fillMaxSize()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        ReceiptPanel(title = "正在读取账本", secondary = true) {
            Text(
                text = "稍等一下，第一份数据马上就好。",
                style = monoStyle(12.sp, palette.inkMuted)
            )
            Spacer(modifier = Modifier.height(12.dp))
            // 几条长短不一的短行：像一张还在打印的小票，不带任何数字
            listOf(0.52f, 0.34f, 0.68f, 0.26f).forEach { fraction ->
                Box(
                    modifier = Modifier
                        .fillMaxWidth(fraction)
                        .height(6.dp)
                        .background(
                            palette.inkMuted.copy(alpha = 0.32f),
                            RoundedCornerShape(1.dp)
                        )
                )
                Spacer(modifier = Modifier.height(9.dp))
            }
        }
    }
}
