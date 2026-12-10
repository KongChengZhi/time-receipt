package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 小票抬头：左侧「时间小票」，右侧单据号（由调用方给出，例如 No.20261204-2031）。
 */
@Composable
fun ReceiptHeader(noText: String, modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = "时间小票",
            style = monoStyle(17.sp, palette.ink, bold = true),
            fontWeight = FontWeight.Bold
        )
        Spacer(modifier = Modifier.weight(1f))
        Text(
            text = noText,
            style = monoStyle(12.sp, palette.inkMuted)
        )
    }
}
