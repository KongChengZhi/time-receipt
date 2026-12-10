package com.timereceipt.app.ui.receipt

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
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
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.ui.rememberPressScale
import kotlinx.coroutines.launch

/**
 * 票面上的竖向虚线（预设三格之间用）。
 */
@Composable
fun VerticalDashedDivider(modifier: Modifier = Modifier) {
    val palette = rememberReceiptPalette()
    Canvas(modifier = modifier.height(30.dp)) {
        val dash = 5.dp.toPx()
        val gap = 4.dp.toPx()
        val x = size.width / 2f
        var y = 0f
        while (y < size.height) {
            val end = minOf(y + dash, size.height)
            drawLine(
                color = palette.rule,
                start = Offset(x, y),
                end = Offset(x, end),
                strokeWidth = 1.dp.toPx()
            )
            y = end + gap
        }
    }
}

/**
 * 票面输入：标签在上、字写在线上、线下是虚线。
 *
 * 刻意不用 Material 的带边框输入框——小票上写字是「写在横线上」，不是填表格。
 *
 * 第三轮新增默认参数（默认值 = 现状，不影响现有调用点）：
 * [textColor] 文字与 placeholder 色（备注传 pen 蓝笔）；[cursorColor] 光标色；
 * [lineHeight] 非空时覆盖 monoStyle 的行高（备注手写区留呼吸）。
 *
 * 第四轮新增默认参数（默认值 = 现状）：[handwritten] 正文与 placeholder 改手写体（T4）；
 * [handLines] 输入区内 handRule 横线条数（T2，间距 = 行高，只画在输入区内，不压字）。
 */
@Composable
fun ReceiptLineField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    isError: Boolean = false,
    singleLine: Boolean = true,
    minLines: Int = 1,
    suffix: String? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    textColor: Color? = null,
    cursorColor: Color? = null,
    lineHeight: TextUnit? = null,
    handwritten: Boolean = false,
    handLines: Int = 0
) {
    val palette = rememberReceiptPalette()
    // T4：handwritten=true 时正文改手写体（Yozai）；textColor / cursorColor 机制保持第三轮成果
    val baseStyle = if (handwritten) {
        handStyle(14.sp, textColor ?: palette.ink)
    } else {
        monoStyle(14.sp, textColor ?: palette.ink)
    }
    val textStyle = baseStyle.let { base ->
        if (lineHeight != null) base.copy(lineHeight = lineHeight) else base
    }.let { s ->
        // T2：有横线时行高不裁剪，每行恰好占 lineHeight，横线才能与行高精确对齐
        if (handwritten && handLines > 0) {
            s.copy(
                lineHeightStyle = LineHeightStyle(
                    alignment = LineHeightStyle.Alignment.Proportional,
                    trim = LineHeightStyle.Trim.None
                )
            )
        } else {
            s
        }
    }
    Column(modifier = modifier.fillMaxWidth()) {
        if (label != null) {
            Text(text = label, style = monoStyle(12.sp, palette.inkMuted))
            Spacer(modifier = Modifier.height(3.dp))
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        // T2：handLines 条 1dp handRule 横线，间距 = lineHeight，只画在输入区内
                        // （随输入框滚动与键盘 inset 一起动）；位于每行文字下方一个行高处，不压字
                        if (handLines > 0) {
                            Modifier.drawBehind {
                                val lh = (lineHeight ?: textStyle.lineHeight).toPx()
                                val stroke = 1.dp.toPx()
                                for (i in 0 until handLines) {
                                    val y = (i + 1) * lh - stroke
                                    drawLine(
                                        color = palette.handRule,
                                        start = Offset(0f, y),
                                        end = Offset(size.width, y),
                                        strokeWidth = stroke
                                    )
                                }
                            }
                        } else {
                            Modifier
                        }
                    )
            ) {
                if (value.isEmpty() && placeholder != null) {
                    Text(
                        text = placeholder,
                        // T7：inkFaint → inkMuted（对比度修复，只改用法不改色值）；
                        // T4：handwritten 时 placeholder 与正文同一手写体（行高/裁剪一致才能对齐横线）
                        style = textStyle.copy(color = textColor ?: palette.inkMuted)
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    textStyle = textStyle,
                    cursorBrush = SolidColor(cursorColor ?: palette.accent),
                    singleLine = singleLine,
                    minLines = if (singleLine) 1 else minLines,
                    keyboardOptions = keyboardOptions,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (suffix != null) {
                Spacer(modifier = Modifier.width(6.dp))
                Text(text = suffix, style = monoStyle(12.sp, palette.inkMuted))
            }
        }
        Spacer(modifier = Modifier.height(4.dp))
        DashedDivider(color = if (isError) palette.inkMuted else palette.rule)
    }
}

/**
 * 纸面上的一格（预设三格用）：标题 + 副标题，选中时用强调色底。
 * M10：底色 Transparent→bannerBg 淡入 150ms，字重不变（避免文字抖动）。
 * M12：按压 scale + 墨色 8% bounded ripple。
 */
@Composable
fun ReceiptCell(
    title: String,
    subtitle: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true
) {
    val palette = rememberReceiptPalette()
    val haptic = LocalHapticFeedback.current
    val press = rememberPressScale()
    val bg by animateColorAsState(
        targetValue = if (selected) palette.bannerBg else Color.Transparent,
        animationSpec = tween(MotionSpec.CELL_MS, easing = LinearEasing),
        label = "cellBg"
    )
    Column(
        modifier = modifier
            .graphicsLayer { scaleX = press.scale; scaleY = press.scale }
            .clip(RoundedCornerShape(2.dp))
            .background(bg)
            .clickable(
                interactionSource = press.source,
                indication = ripple(bounded = true, color = palette.ink.copy(alpha = 0.08f)),
                onClick = {
                    if (motionEnabled) {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    }
                    onClick()
                }
            )
            .padding(horizontal = 6.dp, vertical = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = title,
            style = monoStyle(
                13.sp,
                palette.ink,
                bold = selected
            ),
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            maxLines = 1
        )
        if (subtitle.isNotBlank()) {
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = subtitle,
                style = monoStyle(11.sp, palette.inkMuted),
                maxLines = 1
            )
        }
    }
}

/**
 * 额度进度条：细长一条，今日消费 ÷ 今日额度；到 100% 变应付红。
 * 额度为 0（规则关闭）时不画。第三轮高度 6dp→8dp（P0-3）。
 *
 * M4 到线：[hitPlayed] 为 false 且首次到线的那一帧触发——填充色淡入红、整条抖动、
 * 末端红点弹出、中触感一次；[onHitPlayed] 立刻把 ViewModel 标记置真（轮询不重播）。
 * 默认 hitPlayed=true：预览页等未接线调用点保持静态。
 */
@Composable
fun QuotaProgressBar(
    usedSeconds: Long,
    limitMinutes: Int,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true,
    hitPlayed: Boolean = true,
    onHitPlayed: () -> Unit = {}
) {
    val palette = rememberReceiptPalette()
    if (limitMinutes <= 0) return
    val limitSeconds = limitMinutes * 60L
    val ratio = (usedSeconds.toDouble() / limitSeconds.toDouble()).coerceIn(0.0, 1.0).toFloat()
    val full = usedSeconds >= limitSeconds
    val haptic = LocalHapticFeedback.current
    val hitNow = full && !hitPlayed
    val shake = remember { Animatable(0f) }
    val dot = remember { Animatable(if (full) 1f else 0f) }
    LaunchedEffect(hitNow) {
        if (hitNow) {
            onHitPlayed()
            if (motionEnabled) {
                haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                launch {
                    shake.animateTo(
                        targetValue = 1f,
                        animationSpec = keyframes {
                            durationMillis = MotionSpec.SHAKE_MS
                            0f at 0
                            -3f at 70
                            3f at 140
                            -2f at 210
                            0f at 280
                        }
                    )
                }
                dot.snapTo(0f)
                dot.animateTo(1.3f, spring(dampingRatio = 0.5f, stiffness = 600f))
                dot.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = 600f))
            } else {
                shake.snapTo(0f)
                dot.snapTo(1f)
            }
        }
    }
    val fillColor by animateColorAsState(
        targetValue = if (full) palette.accent else palette.inkMuted,
        animationSpec = tween(MotionSpec.COLOR_MS, easing = LinearEasing),
        label = "quotaFill"
    )
    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(8.dp)
    ) {
        val radius = size.height / 2f
        translate(left = shake.value.dp.toPx()) {
            // 底线
            drawLine(
                color = palette.rule,
                start = Offset(0f, size.height / 2f),
                end = Offset(size.width, size.height / 2f),
                strokeWidth = size.height
            )
            if (ratio > 0.0) {
                val end = size.width * ratio
                drawLine(
                    color = fillColor,
                    start = Offset(0f, size.height / 2f),
                    end = Offset(end, size.height / 2f),
                    strokeWidth = size.height
                )
                if (full) {
                    // 到线：末端点一个红点，强调「已经用尽」；M4 弹出 scale 0→1.3→1
                    drawCircle(
                        color = palette.accent,
                        radius = radius * dot.value,
                        center = Offset(end, size.height / 2f)
                    )
                }
            }
        }
    }
}
