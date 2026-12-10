package com.timereceipt.app.ui.receipt

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.timereceipt.app.R

/**
 * 第四轮手写层（工单 T4/T5/T6/T8）。
 *
 * Yozai 悠哉 Regular（SIL OFL 1.1，授权原文 docs/licenses/Yozai-OFL.txt），单文件嵌入、不做子集化
 * （子集外字符会 fallback 成系统字体 → 同行两种字形）。只引 Regular，不引 Medium/Light。
 *
 * 手写体只允许出现在三处：撕票页备注正文、票面备注值、票尾落款。
 * 标签 / 数字 / 编号 / 印章 / 按钮 / 图表标注 / 辅助说明一律保持 monoStyle（机器层）。
 * 暗色态笔画发虚靠 pen 暗色已提亮（#8FA8E8）与字号缓解，不加字重。
 */
val HandFontFamily = FontFamily(Font(R.font.yozai_regular))

/**
 * 手写体样式：与 monoStyle 同构（bodyMedium 底、行高 1.45 倍），只换字族。
 * T8：手写体不得小于 13sp（12sp 笔画糊连），此处强制。
 * [lineHeightStyle] 由调用方在需要「横线与行高精确对齐」时传入（撕票页备注区）。
 */
@Composable
internal fun handStyle(
    size: TextUnit,
    color: Color,
    lineHeight: TextUnit = size * 1.45f,
    lineHeightStyle: LineHeightStyle = LineHeightStyle.Default,
): TextStyle {
    require(size >= 13.sp) { "手写体不得小于 13sp（工单 T8），实际 $size" }
    return MaterialTheme.typography.bodyMedium.copy(
        fontFamily = HandFontFamily,
        fontSize = size,
        lineHeight = lineHeight,
        color = color,
        fontWeight = FontWeight.Normal,
        letterSpacing = 0.sp,
        lineHeightStyle = lineHeightStyle,
    )
}
