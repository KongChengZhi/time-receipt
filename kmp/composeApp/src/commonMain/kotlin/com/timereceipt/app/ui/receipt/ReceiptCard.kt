package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind

/**
 * 单张小票。
 *
 * 赊账单：
 * ```
 * 商品      抖音 · 20 分钟
 * 应付      13 个单词
 * 备注      就看一眼，马上回
 * 20:31     赊账 20 分钟
 * ```
 * 退货单：不显示备注与应付，多一行「状态  已退货 · 未计入」；商品行加删除线，
 * 整单不压暗（纸还在，字迹清楚，只是这一笔作废）。
 *
 * ★ Android → CMP 适配：原先 java.time.LocalDateTime + ZoneId.systemDefault() 的本地时间
 * 换算改为 [civilDateTime]（commonMain 纯 Kotlin，偏移由 [LocalTime.utcOffsetMinutes] 注入），
 * 输出格式逐字不变（单据号 No.yyyyMMdd-HHmm / 时钟 HH:mm / 落款 yyyy.MM.dd）。
 *
 * @param unitName 应付单位名（「个单词」等），由调用方从设置里取，组件不自己拼。
 */
@Composable
fun ReceiptCard(
    receipt: Receipt,
    unitName: String,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    val palette = rememberReceiptPalette()
    val shape = RoundedCornerShape(3.dp)
    val isRefund = receipt.kind == ReceiptKind.REFUND

    val clickModifier = if (onClick != null) {
        Modifier.clickable(onClick = onClick)
    } else {
        Modifier
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.paper)
            // 第四轮 T1：纸面纹理（同一 Modifier 链，跟随纸的 transform）
            .paperTexture(palette.grain)
            .then(clickModifier)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        ReceiptHeader(noText = receiptNo(receipt.timestamp))
        DashedDivider(modifier = Modifier.padding(top = 9.dp, bottom = 9.dp))

        ReceiptRow(
            label = "商品",
            value = productValue(receipt),
            palette = palette,
            lineThrough = isRefund
        )
        if (isRefund) {
            ReceiptRow(
                label = "状态",
                value = "已退货 · 未计入",
                palette = palette,
                valueColor = palette.pen,
                bold = true
            )
        } else {
            ReceiptRow(
                label = "应付",
                value = "${receipt.dueUnits} $unitName",
                palette = palette,
                valueColor = palette.accent,
                bold = true
            )
            ReceiptRow(
                label = "备注",
                value = receipt.note.ifBlank { "—" },
                palette = palette,
                valueColor = palette.pen,
                // 第四轮 T5/T3：值列手写体（标签列仍等宽）+ 值列下 1dp handRule 横线
                handwritten = true,
                underline = true
            )
        }

        DashedDivider(modifier = Modifier.padding(top = 9.dp, bottom = 9.dp))

        // P1-4：时间左 / 印章右。印章 = 旋转 -4° + 1.5dp penRule 描边 + pen 色字（≤8 字，超出退回普通文字）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = clockTime(receipt.timestamp),
                style = monoStyle(13.sp, palette.ink, bold = true)
            )
            Spacer(modifier = Modifier.weight(1f))
            val stampText = if (isRefund) "退货" else "赊账 ${receipt.minutes} 分钟"
            if (stampText.length <= 8) {
                Box(
                    modifier = Modifier
                        .rotate(-4f)
                        .border(1.5.dp, palette.penRule, RoundedCornerShape(2.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = stampText,
                        style = monoStyle(12.sp, palette.pen, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Text(
                    text = stampText,
                    style = monoStyle(13.sp, palette.inkMuted)
                )
            }
        }

        // T6：静态装饰落款（仅 CREDIT 单据，追加在「时间 + 印章」行之后；
        // 零数据改动，日期取 receipt.timestamp；退货单不加落款）
        if (receipt.kind == ReceiptKind.CREDIT) {
            Text(
                text = "— ${signatureDate(receipt.timestamp)} 你自己认的账",
                style = handStyle(13.sp, palette.pen),
                modifier = Modifier.padding(top = 6.dp)
            )
        }
    }
}

/**
 * 标签列 + 内容列，两栏都左对齐。
 * 第四轮新增默认参数（默认 = 现状）：[handwritten] 值列用手写体（T5，标签列仍等宽，
 * 52dp 固定列宽 = 两个语义单元，不算行内混排）；[underline] 值列下方 1dp handRule 横线（T3，
 * 左缘从值列起点 52dp 到内容右缘，与文字间距 4dp）。删掉传参即回退。
 */
@Composable
private fun ReceiptRow(
    label: String,
    value: String,
    palette: ReceiptPalette,
    valueColor: androidx.compose.ui.graphics.Color = palette.ink,
    bold: Boolean = false,
    lineThrough: Boolean = false,
    handwritten: Boolean = false,
    underline: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = label,
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.width(52.dp)
            )
            Text(
                text = value,
                style = if (handwritten) {
                    handStyle(13.sp, valueColor)
                } else {
                    monoStyle(13.sp, valueColor, bold = bold).copy(
                        textDecoration = if (lineThrough) TextDecoration.LineThrough else null
                    )
                },
                fontWeight = if (!handwritten && bold) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
        }
        if (underline) {
            Spacer(modifier = Modifier.height(4.dp))
            Box(
                modifier = Modifier
                    .padding(start = 52.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.handRule)
            )
        }
    }
}

/** 单据号：No.yyyyMMdd-HHmm（本地时区）。 */
internal fun receiptNo(timestamp: Long, utcOffsetMinutes: Int = LocalTime.utcOffsetMinutes): String {
    val t = civilDateTime(timestamp, utcOffsetMinutes)
    return "No." + pad(t.year, 4) + pad(t.month, 2) + pad(t.day, 2) + "-" + pad(t.hour, 2) + pad(t.minute, 2)
}

/** 票面时钟：HH:mm（本地时区）。 */
internal fun clockTime(timestamp: Long, utcOffsetMinutes: Int = LocalTime.utcOffsetMinutes): String {
    val t = civilDateTime(timestamp, utcOffsetMinutes)
    return pad(t.hour, 2) + ":" + pad(t.minute, 2)
}

/** T6 落款日期：yyyy.MM.dd（本地时区）。 */
internal fun signatureDate(timestamp: Long, utcOffsetMinutes: Int = LocalTime.utcOffsetMinutes): String {
    val t = civilDateTime(timestamp, utcOffsetMinutes)
    return pad(t.year, 4) + "." + pad(t.month, 2) + "." + pad(t.day, 2)
}

/** 左侧补零（宽度不足时补 0；已超宽原样返回）。 */
private fun pad(value: Int, width: Int): String {
    val s = value.toString()
    return if (s.length >= width) s else "0".repeat(width - s.length) + s
}

private fun productValue(receipt: Receipt): String =
    if (receipt.minutes > 0) {
        "${receipt.appLabel} · ${receipt.minutes} 分钟"
    } else {
        receipt.appLabel
    }
