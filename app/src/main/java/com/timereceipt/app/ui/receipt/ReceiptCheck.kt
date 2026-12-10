package com.timereceipt.app.ui.receipt

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlinx.coroutines.launch

/**
 * 票面勾选框：20dp 方格。
 *
 * - 未选 = 纸底 + 1.5dp 墨灰描边
 * - 选中 = 墨底 + 纸色两段折线对勾（自绘，不用图标库）
 *
 * 外层固定 48dp 触摸目标，与 Material Checkbox 的占位完全一致，
 * 替换后不改变行布局。选中态用墨色而不是应付红——红只表示「欠」。
 *
 * M9：常驻 Canvas + progress 控制勾线两段依次画出（段 1 60ms / 段 2 80ms，PathMeasure 取段）；
 * 方格底色淡入 120ms、选中瞬间 scale 0.85→1（pop）。20dp 方格与 48dp 占位不变。
 */
@Composable
fun ReceiptCheck(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    motionEnabled: Boolean = true
) {
    val palette = rememberReceiptPalette()
    val shape = RoundedCornerShape(2.dp)
    val haptic = LocalHapticFeedback.current
    val progress = remember { Animatable(if (checked) 1f else 0f) }
    val scale = remember { Animatable(1f) }
    var prev by remember { mutableStateOf(checked) }
    LaunchedEffect(checked) {
        val changed = prev != checked
        prev = checked
        if (changed && motionEnabled) {
            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            // scale 脉冲与勾线并行：勾线两段 ≤180ms，不等 spring 落定
            launch {
                if (checked) {
                    scale.snapTo(0.85f)
                    scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 700f))
                } else {
                    scale.snapTo(1f)
                }
            }
        }
        progress.animateTo(
            targetValue = if (checked) 1f else 0f,
            animationSpec = tween(
                MotionSpec.CHECK_SEG1_MS + MotionSpec.CHECK_SEG2_MS,
                easing = LinearEasing
            )
        )
    }
    val bg by animateColorAsState(
        targetValue = if (checked) palette.ink else palette.paper,
        animationSpec = tween(MotionSpec.SHORT_MS, easing = LinearEasing),
        label = "checkBg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (checked) palette.ink else palette.inkMuted,
        animationSpec = tween(MotionSpec.SHORT_MS, easing = LinearEasing),
        label = "checkBorder"
    )
    Box(
        modifier = modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .graphicsLayer { scaleX = scale.value; scaleY = scale.value }
                .clip(shape)
                .background(bg)
                .border(1.5.dp, borderColor, shape)
        ) {
            Canvas(modifier = Modifier.size(20.dp)) {
                val p = progress.value
                if (p > 0f) {
                    val w = size.width
                    val h = size.height
                    val a = Offset(w * 0.24f, h * 0.52f)
                    val b = Offset(w * 0.44f, h * 0.72f)
                    val c = Offset(w * 0.78f, h * 0.30f)
                    val len1 = hypot(b.x - a.x, b.y - a.y)
                    val len2 = hypot(c.x - b.x, c.y - b.y)
                    val path = Path().apply {
                        moveTo(a.x, a.y)
                        lineTo(b.x, b.y)
                        lineTo(c.x, c.y)
                    }
                    val measure = PathMeasure()
                    measure.setPath(path, false)
                    // 两段依次：段 1 占 60/140 时长，段 2 占 80/140
                    val p1 = MotionSpec.CHECK_SEG1_MS.toFloat() /
                        (MotionSpec.CHECK_SEG1_MS + MotionSpec.CHECK_SEG2_MS).toFloat()
                    val drawn = if (p <= p1) {
                        len1 * (p / p1)
                    } else {
                        len1 + len2 * ((p - p1) / (1f - p1))
                    }
                    val seg = Path()
                    measure.getSegment(0f, drawn, seg, true)
                    drawPath(
                        path = seg,
                        color = palette.paper,
                        style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }
        }
    }
}
