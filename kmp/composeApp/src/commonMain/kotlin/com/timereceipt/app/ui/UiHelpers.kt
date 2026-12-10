package com.timereceipt.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RippleConfiguration
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.ui.receipt.buildPaperImage
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/** 三个底部 Tab。 */
enum class TabKind { TODAY, GOODS, BILLS }

/**
 * 应用主题：直接由小票配色（纸与墨）生成 Material3 色板。
 * 整体保持「热敏小票」的冷感：只有黑白灰与一点强调红。
 *
 * K4c 移植说明：与正式版逐行一致，只有两处平台无关化：
 * - 正式版用 android.content.Context 读系统动画缩放 → 本轮挪到 [com.timereceipt.app.platform.AppPorts]；
 * - 正式版的 rememberIconPainter(Drawable) → 本轮图标由 IconPort 直接给 ImageBitmap。
 */
@Composable
fun ReceiptThemeRoot(content: @Composable () -> Unit) {
    val palette = rememberReceiptPalette()
    val dark = isSystemInDarkTheme()
    val scheme = if (dark) {
        darkColorScheme(
            primary = palette.accent,
            onPrimary = palette.paper,
            background = palette.paper,
            onBackground = palette.ink,
            surface = palette.paper,
            onSurface = palette.ink,
            surfaceVariant = palette.bannerBg,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.rule,
            outlineVariant = palette.rule
        )
    } else {
        lightColorScheme(
            primary = palette.accent,
            onPrimary = palette.paper,
            background = palette.paper,
            onBackground = palette.ink,
            surface = palette.paper,
            onSurface = palette.ink,
            surfaceVariant = palette.bannerBg,
            onSurfaceVariant = palette.inkMuted,
            outline = palette.rule,
            outlineVariant = palette.rule
        )
    }
    MaterialTheme(colorScheme = scheme) {
        // M12 / V2：ripple 统一墨色 8%，杜绝红色 ripple（material3 ripple() 读该配置）
        CompositionLocalProvider(
            LocalRippleConfiguration provides RippleConfiguration(color = palette.ink.copy(alpha = 0.08f))
        ) {
            content()
        }
    }
}

/** 纸面板：白底 + 一圈细线，里面放一块内容。 */
@Composable
fun ReceiptPanel(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    secondary: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    val palette = rememberReceiptPalette()
    val grainState = rememberUpdatedState(palette.grain)
    val shape = RoundedCornerShape(4.dp)
    Column(
        modifier = modifier
            .fillMaxWidth()
            .clip(shape)
            .background(palette.paper)
            // P1-5：深色态纸边受光（浅色 paperEdge 全透明 = 不画）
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
            .border(1.dp, palette.rule, shape)
            .padding(horizontal = 14.dp, vertical = 13.dp)
    ) {
        Text(
            text = title,
            style = if (secondary) {
                monoStyle(13.sp, palette.inkMuted)
            } else {
                monoStyle(14.sp, palette.ink, bold = true)
            },
            fontWeight = if (secondary) FontWeight.Normal else FontWeight.Bold
        )
        if (subtitle != null) {
            Text(
                text = subtitle,
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        Spacer(modifier = Modifier.height(10.dp))
        content()
    }
}

/** 小标题（纸面之外的一段说明文字）。 */
@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Text(text = text, style = monoStyle(13.sp, palette.inkMuted), modifier = modifier)
}

/**
 * Tab 图标：手绘的三个几何小图形（收据 / 清单 / 柱状）。
 * 不用图标库，也不用任何表情或形象。
 */
@Composable
fun TabGlyph(kind: TabKind, color: Color, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(22.dp)) {
        val w = size.width
        val h = size.height
        val stroke = 1.8.dp.toPx()
        when (kind) {
            TabKind.TODAY -> {
                drawRect(
                    color = color,
                    topLeft = Offset(w * 0.2f, 0f),
                    size = Size(w * 0.6f, h),
                    style = Stroke(width = stroke)
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.32f, h * 0.3f),
                    end = Offset(w * 0.68f, h * 0.3f),
                    strokeWidth = stroke
                )
                drawLine(
                    color = color,
                    start = Offset(w * 0.32f, h * 0.58f),
                    end = Offset(w * 0.68f, h * 0.58f),
                    strokeWidth = stroke
                )
            }

            TabKind.GOODS -> {
                for (i in 0 until 3) {
                    val y = h * 0.24f + i * h * 0.26f
                    drawLine(
                        color = color,
                        start = Offset(w * 0.1f, y),
                        end = Offset(w * 0.9f, y),
                        strokeWidth = stroke
                    )
                }
            }

            TabKind.BILLS -> {
                val barWidth = w * 0.16f
                val heights = floatArrayOf(h * 0.42f, h * 0.82f, h * 0.6f)
                for (i in 0 until 3) {
                    val x = w * 0.18f + i * (barWidth * 1.9f)
                    drawRect(
                        color = color,
                        topLeft = Offset(x, h - heights[i]),
                        size = Size(barWidth, heights[i])
                    )
                }
            }
        }
    }
}
