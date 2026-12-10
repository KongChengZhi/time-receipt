package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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

/**
 * 权限 / 服务未就绪提示条：一句话 + 一个动作。左侧一道竖线，不使用图标或表情。
 */
@Composable
fun PermissionBanner(
    text: String,
    actionText: String,
    onAction: () -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(4.dp))
            .background(palette.bannerBg)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(
            modifier = Modifier
                .width(3.dp)
                .height(34.dp)
                .background(palette.bannerRule)
        ) {}
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = text,
            style = monoStyle(12.sp, palette.bannerInk),
            modifier = Modifier.weight(1f)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = actionText,
            style = monoStyle(13.sp, palette.bannerInk, bold = true),
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clickable(onClick = onAction)
                .padding(vertical = 4.dp)
        )
    }
}
