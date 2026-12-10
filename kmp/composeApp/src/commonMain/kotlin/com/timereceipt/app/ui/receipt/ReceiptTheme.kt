package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp

/**
 * 小票配色：纸与墨。
 *
 * 浅色纸 #FAF7F0 叠在桌面 #E4DCCB 上，深色纸 #1C1B19 叠在桌面 #0F0E0D 上；
 * 面板与单据一律用 paper，只有 Scaffold 背景用 desk。
 *
 * 除「应付」等少数强调处外，纸面只有黑与灰，
 * 保持超市小票那种冷、具体、只印黑白的感觉。
 *
 * 第三轮新增第二语义色：红 = 系统算出的欠；蓝 = 用户写下的字与用户自己的决定。选中态一律 ink。
 */
data class ReceiptPalette(
    val paper: Color,
    val desk: Color, // 桌面色，纸叠在它上面
    val ink: Color,
    val inkMuted: Color,
    val inkFaint: Color,
    val rule: Color,
    val accent: Color,
    val bannerBg: Color,
    val bannerInk: Color,
    val bannerRule: Color,
    /** 蓝笔：用户写下的字 / 用户自己的决定（备注、退货）。红 = 系统算出的欠；选中态一律 ink。 */
    val pen: Color,
    /** 蓝笔淡线：印章描边等纯装饰，禁止承载任何文字。 */
    val penRule: Color,
    /** 深色态纸边受光（白 5%）；浅色态全透明不画。 */
    val paperEdge: Color,
    /** 纸面颗粒：低频受光不均 / 微点色（alpha 已烘焙 6%，第四轮 T1）。 */
    val grain: Color,
    /** 手写横线：必须轻于 rule，不承载任何文字（撕票页备注区 / 票面备注行下）。 */
    val handRule: Color,
)

private val LightPalette = ReceiptPalette(
    paper = Color(0xFFFAF7F0),
    desk = Color(0xFFE4DCCB),
    ink = Color(0xFF211F1C),
    inkMuted = Color(0xFF6B655C),
    inkFaint = Color(0xFF9A938A),
    rule = Color(0xFFCFC7B6),
    accent = Color(0xFF9B2F25),
    bannerBg = Color(0xFFF2E9DC),
    bannerInk = Color(0xFF4A322C),
    bannerRule = Color(0xFFB99A8E),
    pen = Color(0xFF2B4C9B),
    penRule = Color(0xFFA9B4D3),
    paperEdge = Color(0x00000000),
    grain = Color(0x0F6B655C),
    handRule = Color(0xFFD8D1C2),
)

private val DarkPalette = ReceiptPalette(
    paper = Color(0xFF1C1B19),
    desk = Color(0xFF0F0E0D),
    ink = Color(0xFFE9E4DA),
    inkMuted = Color(0xFF9A948B),
    inkFaint = Color(0xFF6E6961),
    rule = Color(0xFF454039),
    accent = Color(0xFFE08A7C),
    bannerBg = Color(0xFF2A2622),
    bannerInk = Color(0xFFE7C0B7),
    bannerRule = Color(0xFF6A534C),
    pen = Color(0xFF8FA8E8),
    penRule = Color(0xFF4A5578),
    paperEdge = Color(0x0DFFFFFF),
    grain = Color(0x0F9A948B),
    handRule = Color(0xFF3A3733),
)

/**
 * 强制浅/深色；null 表示跟随系统。仅用于预览与特殊场景。
 */
val LocalReceiptDarkOverride = compositionLocalOf<Boolean?> { null }

/** 覆盖当前子树的小票明暗（预览页用）。 */
@Composable
fun ReceiptColorOverride(dark: Boolean, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalReceiptDarkOverride provides dark) { content() }
}

/** 取当前生效的小票配色。 */
@Composable
fun rememberReceiptPalette(): ReceiptPalette {
    val override = LocalReceiptDarkOverride.current
    return if (override ?: isSystemInDarkTheme()) DarkPalette else LightPalette
}

/** 小票正文一律等宽字。 */
@Composable
internal fun monoStyle(
    size: TextUnit,
    color: Color,
    bold: Boolean = false,
    letterSpacing: TextUnit = 0.sp,
): TextStyle = MaterialTheme.typography.bodyMedium.copy(
    fontFamily = FontFamily.Monospace,
    fontSize = size,
    lineHeight = size * 1.45f,
    color = color,
    fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
    letterSpacing = letterSpacing,
)
