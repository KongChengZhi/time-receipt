package com.timereceipt.app.ui.receipt

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToLong

/**
 * 小票动效钩子（KMP 版）。
 *
 * ★ Android → CMP 适配：Android 版这三个钩子住在 ui/UiHelpers.kt（ui 根目录，K4c 归属）。
 * 为避免 commonMain 编译期依赖一个尚未落地的跨包符号，这里按原实现原样搬进
 * ui/receipt 包（同包内直接调用，无需 import）：
 * - [rememberEnterProgress]（M1/M8/M15 入场进度）
 * - [rememberCountUp]（M3 count-up）
 * - [rememberPressScale]（M12 按压反馈）
 *
 * 实现与 Android 版逐行一致（时长/曲线/回调时机都取自 MotionSpec）。
 * 若 K4c 把 UiHelpers 搬进 commonMain，两份同包不同包名的实现语义相同，
 * 但**推荐后续由 root 拍板合并为一份**（本轮不越界改 ui/ 根目录）。
 */

/** M1/M8/M15 入场进度：play=true 时 0→1（delayMs 做 stagger），否则恒 1。调用方用 graphicsLayer 套 alpha/translationY。 */
@Composable
internal fun rememberEnterProgress(
    play: Boolean,
    durationMs: Int,
    delayMs: Int = 0,
    useSettleSpring: Boolean = false
): Float {
    val progress = remember { Animatable(if (play) 0f else 1f) }
    LaunchedEffect(play) {
        if (play) {
            if (delayMs > 0) delay(delayMs.toLong())
            progress.animateTo(
                targetValue = 1f,
                animationSpec = if (useSettleSpring) {
                    spring(dampingRatio = 0.82f, stiffness = 380f)
                } else {
                    tween(durationMs, easing = LinearOutSlowInEasing)
                }
            )
        } else {
            progress.snapTo(1f)
        }
    }
    return progress.value
}

/** M3 count-up 结果：显示值 + scale 脉冲。 */
internal data class CountUpState(val displayed: Long, val scale: Float)

/**
 * M3 count-up：从「上一次显示值」插值到目标值；onTrigger 在触发那一刻把新起点写回 ViewModel。
 * 值未变不播（5 秒轮询主场景）；动效关闭时直接到位。
 */
@Composable
internal fun rememberCountUp(
    target: Long,
    lastDisplayed: Long,
    motionEnabled: Boolean,
    onTrigger: (Long) -> Unit
): CountUpState {
    val value = remember { Animatable(lastDisplayed.toFloat()) }
    val scale = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target != lastDisplayed) {
            onTrigger(target)
            if (motionEnabled) {
                launch {
                    value.animateTo(
                        targetValue = target.toFloat(),
                        animationSpec = tween(MotionSpec.COUNT_UP_MS, easing = LinearOutSlowInEasing)
                    )
                }
                scale.snapTo(1f)
                scale.animateTo(1.06f, spring(dampingRatio = 0.6f, stiffness = 500f))
                scale.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = 500f))
            } else {
                value.snapTo(target.toFloat())
            }
        } else {
            value.snapTo(target.toFloat())
        }
    }
    return CountUpState(value.value.roundToLong(), scale.value)
}

/** M12 按压反馈结果：interactionSource + scale。 */
internal data class PressState(val source: MutableInteractionSource, val scale: Float)

/** M12：按下 1→0.985、松开回 1（press 曲线）。调用方把 source 传给 clickable/Button 并用 graphicsLayer 套 scale。 */
@Composable
internal fun rememberPressScale(): PressState {
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = 900f),
        label = "pressScale"
    )
    return PressState(source, scale)
}
