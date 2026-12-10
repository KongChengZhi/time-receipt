package com.timereceipt.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.ReceiptLineField
import com.timereceipt.app.ui.receipt.ZigzagTear
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * 撕票页（K4d · 动效链路收尾版）。
 *
 * 正式版对应 `CreditActivity`：完整链路是「写单与宽限 → 撕纸动效 → 收尾」，
 * 动效时长与纸屑几何都由第三轮工单定稿。
 *
 * ★ **链路顺序是硬约束**（[CreditFlow.steps] 是它的单一真源）：
 * ```
 * 撕票：写 CREDIT 单 + 宽限 → 播 M5 撕纸动效（580ms）→ 收尾
 * 退货：写 REFUND 单          → 播 M6 盖章动效（400ms）→ 收尾
 * ```
 * - 动效关闭（系统「减少动态效果」）时**跳过动画直接收尾**，但**仍必须先写单**；
 * - 动效期间两按钮置灰、返回键被吞掉（单据已落盘，不会丢单）；
 * - 撕裂对象是**页脚合计行**（虚线 + 合计 + 撕口），纸屑向上抛物线。
 *
 * 视觉红线：红色 accent 只用在「撕票」主按钮填充与票尾合计行；退货用蓝笔 pen；
 * 备注正文用手写体（≥13sp，由 [ReceiptLineField] 的 handwritten 参数保证）。
 *
 * ★ 页面规则（正式版 CreditActivity 口径）：
 * - **备注必填**：去掉首尾空格后 ≥ 4 个字，否则撕票按钮禁用 + 行内三态提示；
 * - **赊账时长三选一** 5 / 10 / 30 分钟，默认 5，横向等分不折行；
 * - 票面应付 = `dueUnits(minutes * 60, unitsPerHour)`，与落库口径一致（规格 §14）。
 *
 * @param unitsPerHour 每小时折算单位数（票面应付与落库应付都按它算）。
 * @param onWriteCredit 写赊账单与宽限（**在动效之前**被调用一次，带用户选的时长）。
 * @param onWriteRefund 写退货单（**在动效之前**被调用一次，带用户选的时长）。
 * @param onFinished 收尾（动效播完 / 动效关闭时直接调用）。
 * @param onPhaseChange 阶段变化回报（宿主据此吞掉返回键）。
 */
@Composable
fun CreditPage(
    draft: ReceiptDraft,
    unitName: String,
    unitsPerHour: Int,
    modifier: Modifier = Modifier,
    graceMinutes: Int = DEFAULT_GRACE_MINUTES,
    motionEnabled: Boolean = true,
    onWriteCredit: (note: String, graceMinutes: Int) -> Unit,
    onWriteRefund: (graceMinutes: Int) -> Unit,
    onFinished: () -> Unit,
    onPhaseChange: (CreditPhase) -> Unit = {}
) {
    val palette = rememberReceiptPalette()
    val haptic = LocalHapticFeedback.current
    // 新草稿 = 新提醒：备注与赊账时长都从头开始（正式版 CreditActivity 的 remember(draft) 口径）。
    var note by remember(draft) { mutableStateOf("") }
    var pendingAction by remember { mutableStateOf<CreditAction?>(null) }
    var phase by remember { mutableStateOf(CreditPhase.IDLE) }

    // 赊账时长三选一（5 / 10 / 30）：带进来的值先归一（非法值回落第一档）。
    var minutes by remember(draft) { mutableStateOf(CreditWriteRules.resolveGraceMinutes(graceMinutes)) }
    // 备注必填（≥ 4 字）+ 行内三态提示；撕票按钮的可用性由它决定。
    val noteValid = CreditWriteRules.isNoteValid(note)
    val noteHint = CreditWriteRules.noteHint(note)
    // 票面应付 = dueUnits(赊账时长 * 60)：与落库口径一致（规格 §14）。
    val dueUnits = Pricing.dueUnits(minutes * 60L, unitsPerHour)

    // M5 驱动：a 票面微缩 / b 撕开 + 纸屑 / c 整页淡出
    val tearScale = remember { Animatable(1f) }
    val tearB = remember { Animatable(0f) }
    val confettiP = remember { Animatable(0f) }
    val tearC = remember { Animatable(1f) }
    // M6 驱动：印章进度 / 票面缩放过冲 / 票面被震位移
    val stampP = remember { Animatable(0f) }
    val stampPage = remember { Animatable(0f) }
    val stampShake = remember { Animatable(0f) }

    // 撕口带高度（ZigzagTear 的高度，布局时量出来，不写死）：
    // 撕口是页脚最后一项 → 其底边 = 页面底边，撕口中线 = 底边 - 高度/2。
    var tearBandHeightPx by remember { mutableStateOf(0f) }

    val busy = phase == CreditPhase.MOTION

    // 撕票按钮可用性：备注达标 + 不在动效中（正式版 canSubmit 口径）。
    val tearEnabled = noteValid && !busy

    /**
     * M5 撕纸：a 80ms 微缩 → b 380ms 撕开 + 纸屑 → c 120ms 整页淡出。
     * 总时长 [MotionSpec.TEAR_TOTAL_MS] = 580ms。
     */
    suspend fun playTear(scope: CoroutineScope) {
        // a：票面微缩 + 中触感
        tearScale.animateTo(0.97f, tween(MotionSpec.TEAR_A_MS, easing = LinearEasing))
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        // b：撕开（页脚走）+ 纸屑并行
        scope.launch {
            confettiP.animateTo(1f, tween(MotionSpec.TEAR_MS, easing = FastOutLinearInEasing))
        }
        tearB.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
        // c：整页淡出
        tearC.animateTo(0f, tween(MotionSpec.TEAR_C_MS, easing = LinearEasing))
    }

    /**
     * M6 盖章：票面 180ms（缩放过冲 + 3dp 震动）→ 印章 220ms 硬落定。
     * 总时长 [MotionSpec.STAMP_TOTAL_MS] = 400ms。
     */
    suspend fun playStamp(scope: CoroutineScope) {
        stampPage.animateTo(
            1f,
            keyframes {
                durationMillis = MotionSpec.STAMP_PAGE_MS
                0f at 0
                1f at 90
                0f at 180
            }
        )
        // 印章落下帧的重触感（Vibrator 属平台层，commonMain 只用轻触感兜底）
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        scope.launch {
            stampShake.animateTo(
                1f,
                keyframes {
                    durationMillis = 120
                    0f at 0
                    3f at 40
                    0f at 120
                }
            )
        }
        stampP.animateTo(1f, spring(dampingRatio = 0.45f, stiffness = 700f))
    }

    // 进页即报告空闲态（宿主据此决定返回键是关页还是退出）。
    LaunchedEffect(Unit) {
        onPhaseChange(CreditPhase.IDLE)
    }

    // 编排：写单 → 动效 → 收尾。动效关闭时没有 PLAY_MOTION，但写单照旧。
    LaunchedEffect(pendingAction) {
        val action = pendingAction ?: return@LaunchedEffect
        phase = CreditPhase.MOTION
        onPhaseChange(CreditPhase.MOTION)
        for (step in CreditFlow.steps(action, motionEnabled)) {
            when (step) {
                CreditStep.WRITE_LEDGER ->
                    if (action == CreditAction.TEAR) {
                        onWriteCredit(note, minutes)
                    } else {
                        onWriteRefund(minutes)
                    }
                CreditStep.PLAY_MOTION ->
                    if (action == CreditAction.TEAR) playTear(this) else playStamp(this)
                CreditStep.FINISH -> {
                    phase = CreditPhase.DONE
                    onPhaseChange(CreditPhase.DONE)
                    onFinished()
                }
            }
        }
        pendingAction = null
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(palette.paper)
            .graphicsLayer {
                alpha = tearC.value
                val s = tearScale.value * (1f - 0.02f * stampPage.value)
                scaleX = s
                scaleY = s
                translationY = stampShake.value.dp.toPx()
            }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // ---- 可滚动内容区 ----
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .graphicsLayer {
                        // 撕纸时上半部分被扯动 +10dp
                        translationY = tearB.value * MotionSpec.TEAR_UPPER_DY_DP.dp.toPx()
                    }
            ) {
                ReceiptPanel(title = "赊账 · " + draft.appLabel, secondary = false) {
                    Text(
                        text = "这次已经刷了 " + Pricing.formatDuration(draft.sessionSeconds) + "。",
                        style = monoStyle(14.sp, palette.ink)
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "赊账 " + minutes + " 分钟，应付 " + dueUnits + " " + unitName + "。",
                        style = monoStyle(14.sp, palette.ink)
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "备注（必填）",
                        style = monoStyle(12.sp, palette.inkMuted)
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    ReceiptLineField(
                        value = note,
                        onValueChange = { note = it },
                        placeholder = "为什么还要刷？写下来，期末你自己看",
                        isError = note.isNotEmpty() && !noteValid,
                        handwritten = true,
                        handLines = 3,
                        singleLine = false,
                        minLines = 3
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = noteHint,
                        style = monoStyle(12.sp, palette.ink, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))

                // 赊账时长三选一（5 / 10 / 30）：横向等分不折行。
                Text(
                    text = "赊账时长",
                    style = monoStyle(13.sp, palette.inkMuted)
                )
                Spacer(modifier = Modifier.height(2.dp))
                Row(modifier = Modifier.fillMaxWidth()) {
                    CreditWriteRules.graceOptions().forEach { option ->
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .weight(1f)
                                .selectable(
                                    selected = minutes == option,
                                    onClick = { minutes = option }
                                )
                        ) {
                            RadioButton(
                                selected = minutes == option,
                                onClick = { minutes = option },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = palette.ink,
                                    unselectedColor = palette.inkMuted
                                )
                            )
                            Text(
                                text = option.toString() + " 分钟",
                                style = monoStyle(
                                    13.sp,
                                    palette.ink,
                                    bold = minutes == option
                                ),
                                fontWeight = if (minutes == option) {
                                    FontWeight.Bold
                                } else {
                                    FontWeight.Normal
                                },
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // 退货：蓝笔（用户自己的决定），不做填充。动效期间置灰。
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .border(
                                1.dp,
                                if (busy) palette.inkFaint else palette.pen,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable(enabled = !busy) { pendingAction = CreditAction.REFUND }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "退货 · 回去学习",
                            style = monoStyle(
                                14.sp,
                                if (busy) palette.inkFaint else palette.pen,
                                bold = true
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }

                    // 撕票：主按钮填充（红色 accent 在白名单里）。
                    // 动效期间置灰；备注不足 4 字时同样置灰（提交不了就不给按）。
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(4.dp))
                            .background(if (tearEnabled) palette.accent else palette.paper)
                            .border(
                                1.dp,
                                if (tearEnabled) Color.Transparent else palette.inkFaint,
                                RoundedCornerShape(4.dp)
                            )
                            .clickable(enabled = tearEnabled) { pendingAction = CreditAction.TEAR }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "撕票 · 赊账 " + minutes + " 分钟",
                            style = monoStyle(
                                14.sp,
                                if (tearEnabled) palette.paper else palette.inkFaint,
                                bold = true
                            ),
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    Text(
                        text = "关闭",
                        style = monoStyle(13.sp, palette.inkMuted),
                        modifier = Modifier
                            .clickable(enabled = !busy) { onFinished() }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }
            }

            // ---- 页脚（钉底，在滚动内容之外）：虚线 → 合计行 → 撕口 ----
            // M5 的撕裂对象就是这一段。
            Column(
                modifier = Modifier.graphicsLayer {
                    translationY = tearB.value * MotionSpec.TEAR_FOOTER_DY_DP.dp.toPx()
                    rotationZ = tearB.value * MotionSpec.TEAR_ROT_DEG
                    alpha = (1f - tearB.value).coerceIn(0f, 1f)
                }
            ) {
                DashedDivider(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp)
                ) {
                    Text(
                        text = "合计",
                        style = monoStyle(13.sp, palette.inkMuted),
                        modifier = Modifier.width(52.dp)
                    )
                    Text(
                        text = "应付 " + dueUnits + " " + unitName +
                            " · 赊账 " + minutes + " 分钟",
                        style = monoStyle(13.sp, palette.accent, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }
                Box(
                    modifier = Modifier.onGloballyPositioned {
                        tearBandHeightPx = it.size.height.toFloat()
                    }
                ) {
                    ZigzagTear(modifier = Modifier.fillMaxWidth())
                }
            }
        }

        // M5 纸屑：撕口上方 6dp 生成，向上抛物线（MotionSpec.confettiArc / confettiAlpha）
        if (confettiP.value > 0f && confettiP.value < 1f) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p = confettiP.value
                val pw = MotionSpec.CONFETTI_W_DP.dp.toPx()
                val ph = MotionSpec.CONFETTI_H_DP.dp.toPx()
                // 撕口中线在页面底边往上 tearBandHeightPx/2 处；纸屑再往上 6dp 生成
                val originY = size.height - tearBandHeightPx / 2f -
                    MotionSpec.CONFETTI_SPAWN_UP_DP.dp.toPx()
                for (i in 0 until MotionSpec.CONFETTI_COUNT) {
                    val rise = (MotionSpec.CONFETTI_RISE_BASE_DP +
                        MotionSpec.CONFETTI_RISE_STEP_DP * i).dp.toPx()
                    val dy = rise * MotionSpec.confettiArc(p)
                    val sign = if (i % 2 == 0) 1f else -1f
                    val drift = (MotionSpec.CONFETTI_DRIFT_BASE_DP +
                        MotionSpec.CONFETTI_DRIFT_STEP_DP * i).dp.toPx()
                    val x = size.width * (0.15f + 0.14f * i) + sign * drift * p
                    val y = originY + dy
                    val rot = sign * MotionSpec.CONFETTI_ROT_DEG * p
                    val piece = Path().apply {
                        moveTo(0f, 0f)
                        lineTo(pw, 0f)
                        lineTo(pw / 2f, ph)
                        close()
                    }
                    translate(x, y) {
                        rotate(rot, pivot = Offset.Zero) {
                            drawPath(
                                path = piece,
                                color = palette.inkMuted.copy(alpha = MotionSpec.confettiAlpha(p))
                            )
                        }
                    }
                }
            }
        }

        // M6 退货章 overlay：scale 1.6→1 + alpha 0→1 + rotation -8°→-4°
        if (stampP.value > 0f) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .graphicsLayer {
                            val s = 1.6f - 0.6f * stampP.value
                            scaleX = s
                            scaleY = s
                            alpha = stampP.value
                            rotationZ = -8f + 4f * stampP.value
                        }
                        .border(2.dp, palette.penRule, RoundedCornerShape(4.dp))
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                ) {
                    Text(
                        text = "已退货",
                        style = monoStyle(20.sp, palette.pen, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** 缺省赊账时长（分钟）：domain 三档里的第一档。 */
internal const val DEFAULT_GRACE_MINUTES: Int = 5
