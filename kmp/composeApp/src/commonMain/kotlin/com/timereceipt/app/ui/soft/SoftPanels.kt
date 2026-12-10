package com.timereceipt.app.ui.soft

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.paperTexture
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 形态 2 的三个页。
 *
 * 形态 1 是「今日 / 商品 / 账单」，形态 2 只有三个页：**计划 / 今天 / 设置**
 * （没有时长、没有账本，所以没有那些页）。
 */
enum class SoftTab(val title: String) {
    /** 计划（形态 2 的核心）。 */
    PLAN("计划"),

    /** 今天（看效果：划走率）。 */
    TODAY("今天"),

    /** 设置（开关 / 清单 / 权限）。 */
    SETTINGS("设置")
}

/** 三个页的固定顺序。 */
val SOFT_TABS: List<SoftTab> = listOf(SoftTab.PLAN, SoftTab.TODAY, SoftTab.SETTINGS)

/**
 * 形态 2 的纸面板。
 *
 * 与形态 1 的 ReceiptPanel 同一套视觉语言（纸底 + 细描边 + 纸纹），
 * 但**写在 ui/soft 包里**：形态 1 的界面代码不再被新 App 引用（AGENTS 规则 2）。
 *
 * - 无阴影、无整单 alpha（第二轮定稿）；
 * - 纸纹走 `paperTexture`（第四轮 T1：低频受光不均 + 微点，固定 seed，烘焙成缓存位图）。
 */
@Composable
internal fun SoftPaperPanel(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    secondary: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = rememberReceiptPalette()
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.paper)
            .paperTexture(palette.grain)
            .border(1.dp, palette.rule, shape)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Text(
            text = title,
            style = if (secondary) monoStyle(13.sp, palette.inkMuted) else monoStyle(14.sp, palette.ink, bold = true),
            fontWeight = if (secondary) FontWeight.Normal else FontWeight.Bold
        )
        if (subtitle != null) {
            Spacer(modifier = Modifier.height(4.dp))
            Text(text = subtitle, style = monoStyle(12.sp, palette.inkMuted))
        }
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

/**
 * 页签图标：手绘的三个几何小图形（纸 / 表盘 / 滑杆）。
 * 不用图标库，不用任何表情或形象。
 */
@Composable
internal fun SoftTabGlyph(tab: SoftTab, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        when (tab) {
            SoftTab.PLAN -> {
                // 一张纸 + 两行字
                drawRect(
                    color = color,
                    topLeft = Offset(w * 0.22f, h * 0.06f),
                    size = Size(w * 0.56f, h * 0.88f),
                    style = Stroke(width = stroke)
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.32f, h * 0.36f),
                    end = Offset(w * 0.68f, h * 0.36f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.32f, h * 0.62f),
                    end = Offset(w * 0.60f, h * 0.62f),
                    strokeWidth = stroke
                )
            }
            SoftTab.TODAY -> {
                // 表盘：圆 + 两根针
                drawCircle(
                    color = color,
                    radius = w * 0.34f,
                    center = Offset(w * 0.5f, h * 0.5f),
                    style = Stroke(width = stroke)
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.5f),
                    end = Offset(w * 0.5f, h * 0.28f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.5f, h * 0.5f),
                    end = Offset(w * 0.68f, h * 0.58f),
                    strokeWidth = stroke
                )
            }
            SoftTab.SETTINGS -> {
                // 三根滑杆 + 三个滑块
                drawLine(color, Offset(w * 0.12f, h * 0.28f), Offset(w * 0.88f, h * 0.28f), strokeWidth = stroke)
                drawLine(color, Offset(w * 0.12f, h * 0.50f), Offset(w * 0.88f, h * 0.50f), strokeWidth = stroke)
                drawLine(color, Offset(w * 0.12f, h * 0.72f), Offset(w * 0.88f, h * 0.72f), strokeWidth = stroke)
                drawCircle(color, w * 0.09f, Offset(w * 0.36f, h * 0.28f), style = Stroke(width = stroke))
                drawCircle(color, w * 0.09f, Offset(w * 0.64f, h * 0.50f), style = Stroke(width = stroke))
                drawCircle(color, w * 0.09f, Offset(w * 0.44f, h * 0.72f), style = Stroke(width = stroke))
            }
        }
    }
}

/**
 * 页签指示点：一个墨色小方块（选中态 = 墨色，不碰红色 accent）。
 */
@Composable
internal fun SoftSelectedDot(selected: Boolean, color: Color, modifier: Modifier = Modifier) {
    if (!selected) return
    Canvas(modifier = modifier.size(4.dp)) {
        drawCircle(color = color, radius = size.minDimension / 2f)
    }
}

/** 纸面上的一行小标题（等宽、淡墨）。 */
@Composable
internal fun SoftFieldLabel(text: String, modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Text(
        text = text,
        style = monoStyle(12.sp, palette.inkMuted),
        modifier = modifier
    )
}

/** 纸面上的一条手写横线（轻于 rule，只做装饰，不承载文字）。 */
@Composable
internal fun SoftHandRule(modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Canvas(modifier = modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color = palette.handRule,
            start = Offset(0f, 0f),
            end = Offset(size.width, 0f),
            strokeWidth = size.height
        )
    }
}

