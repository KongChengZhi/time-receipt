package com.timereceipt.app

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.util.Log
import android.view.HapticFeedbackConstants
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.lifecycleScope
import com.timereceipt.app.data.AppCatalog
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.data.Settings as DataSettings
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.notify.NotificationFactory
import com.timereceipt.app.notify.ReminderControl
import com.timereceipt.app.overlay.OverlayInlineTear
import com.timereceipt.app.ui.ReceiptThemeRoot
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.ReceiptHeader
import com.timereceipt.app.ui.receipt.ReceiptLineField
import com.timereceipt.app.ui.receipt.ReceiptPalette
import com.timereceipt.app.ui.receipt.ZigzagTear
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.receiptNo
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import com.timereceipt.app.ui.rememberPressScale
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 撕票后的备注页（规格 §9、§10，T4；批次一视觉统一；第三轮动效）。
 *
 * 由通知 ACTION_CREDIT 的显式 PendingIntent 启动（singleTask + 独立 taskAffinity，
 * 见 T1 Manifest），finish() 后用户回到他本来在刷的 App。
 *
 * 规则：
 * - 备注必填：去掉首尾空格后 ≥ 4 个字符，否则提交按钮禁用 + 行内提示（还差 N 个字）。
 * - 时长三选一 5/10/30 分钟（[Policy.GRACE_OPTIONS_MINUTES]），默认 5，横向等分不折行。
 * - 提交：写 CREDIT 单 → setGrace → 取消通知 → 播 M5 撕票动效 → finish。
 * - 退货：写 REFUND 单 → 取消通知 → 播 M6 盖章 → 回桌面（与 RefundReceiver 同一条链路）。
 * - 返回键 / 取消：不写单、不放行、不取消通知（等于没点）；动效期间返回键被吞（单据已落盘）。
 * - 打开本页即视为「用户点了撕票」：立刻停止强提醒重发（ReminderControl），
 *   但通知保留——只有提交才取消。
 *
 * 第三轮链路硬约束：写单与宽限保持同步且在动效之前；动效关闭时跳过动画直接收尾（仍先写单）。
 * 视觉：整页纸面 + 底部锯齿撕口，备注蓝笔写在票面横线上；所有控件取小票配色。
 */
class CreditActivity : ComponentActivity() {

    private var pkg by mutableStateOf<String?>(null)
    private var trigger by mutableStateOf(TriggerType.OPEN_APP)
    private var notifId by mutableStateOf(NotificationFactory.NOTIF_ID)

    /**
     * B8：票面单据号。
     *
     * 提交/退货时用**提交时刻**重算，与账单里 ReceiptCard 的 receiptNo(receipt.timestamp)
     * 完全一致（原来用打开页面的时刻，两边可能差几分钟）。
     */
    private var headerNo by mutableStateOf(receiptNo(System.currentTimeMillis()))

    /**
     * 波次 3 · W17：浮窗选定的**赊账时长**（NotificationFactory.EXTRA_GRACE_MINUTES）。
     *
     * 浮窗选 10 / 30 分钟时，撕票页应当**预选**该时长。
     * 缺省（没带这个 extra）→ null → 用默认 5 分钟（**既有行为不变**）。
     */
    private var graceMinutesExtra by mutableStateOf<Int?>(null)

    /** B11：草稿代号。新提醒（onNewIntent）自增，备注草稿随之重置。 */
    private var draftKey by mutableStateOf(0)

    /** Q7：只读系统 ANIMATOR_DURATION_SCALE，onResume 读一次。 */
    private var motionEnabled by mutableStateOf(true)

    /** M5/M6 期间两按钮置灰 + 返回键吞掉。 */
    private var submitted by mutableStateOf(false)

    // M5 驱动：a 票面微缩 / b 撕口进度 / 纸屑进度 / c 整页淡出
    private val tearScale = Animatable(1f)
    private val tearB = Animatable(0f)
    private val confettiP = Animatable(0f)
    private val tearC = Animatable(1f)
    // M6 驱动：印章进度 / 票面缩放过冲 / 票面被震位移
    private val stampP = Animatable(0f)
    private val stampPage = Animatable(0f)
    private val stampShake = Animatable(0f)

    private val backSwallow = object : OnBackPressedCallback(false) {
        override fun handleOnBackPressed() {
            // 动效期间吞掉返回键：单据与宽限已落盘，不会丢单
        }
    }

    private lateinit var settings: DataSettings
    private lateinit var ledger: Ledger
    private lateinit var catalog: AppCatalog

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = DataSettings(applicationContext)
        ledger = Ledger(applicationContext)
        catalog = AppCatalog(applicationContext)
        readParams(intent)
        readMotionScale()
        onBackPressedDispatcher.addCallback(this, backSwallow)
        ReminderControl.notifyHandled(notifId)
        Log.i(TAG, "credit page opened pkg=$pkg trigger=$trigger notifId=$notifId")
        setContent {
            ReceiptThemeRoot {
                CreditScreen()
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        readParams(intent)
        // B11：新提醒不带旧草稿（备注与赊账时长都从头开始）
        draftKey += 1
        ReminderControl.notifyHandled(notifId)
    }

    override fun onResume() {
        super.onResume()
        readMotionScale()
    }

    private fun readMotionScale() {
        motionEnabled = MotionSpec.motionEnabled(
            Settings.Global.getFloat(
                contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f
            )
        )
    }

    /** 重触感：全应用仅 M5/M6 允许 Vibrator；动效关闭时不震。 */
    private fun vibrateHeavy(ms: Long) {
        if (!motionEnabled) return
        getSystemService(Vibrator::class.java)
            .vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
    }

    private fun readParams(intent: Intent?) {
        pkg = intent?.getStringExtra(NotificationFactory.EXTRA_PKG)?.takeIf { it.isNotBlank() }
        trigger = runCatching {
            TriggerType.valueOf(intent?.getStringExtra(NotificationFactory.EXTRA_TRIGGER) ?: "")
        }.getOrDefault(TriggerType.OPEN_APP)
        notifId = intent?.getIntExtra(
            NotificationFactory.EXTRA_NOTIF_ID,
            NotificationFactory.NOTIF_ID
        ) ?: NotificationFactory.NOTIF_ID
        // ★ 波次 3 · W17：读浮窗选定的赊账时长（没有就是 null → 缺省 5 分钟）
        graceMinutesExtra = intent?.getIntExtra(
            NotificationFactory.EXTRA_GRACE_MINUTES,
            -1
        )?.takeIf { it > 0 }
    }

    @Composable
    private fun CreditScreen() {
        val palette = rememberReceiptPalette()
        val haptic = LocalHapticFeedback.current
        val targetPkg = pkg
        // B11：草稿随 draftKey 重置——新提醒不会带着上一条未提交的备注
        val draft = draftKey
        var note by remember(draft) { mutableStateOf("") }
        // ★ 波次 3 · W17：预选时长 = 浮窗带来的 EXTRA_GRACE_MINUTES（合法则用），
        //   否则仍是默认 5 分钟（既有行为不变）。
        var minutes by remember(draft) {
            mutableStateOf(
                OverlayInlineTear.resolveGraceMinutes(
                    extra = graceMinutesExtra,
                    options = Policy.GRACE_OPTIONS_MINUTES.toList(),
                    defaultMinutes = Policy.GRACE_OPTIONS_MINUTES.first()
                )
            )
        }
        val trimmed = note.trim()
        val noteValid = trimmed.length >= MIN_NOTE_CHARS
        val missing = (MIN_NOTE_CHARS - trimmed.length).coerceAtLeast(0)
        val appLabel = remember(targetPkg) { targetPkg?.let { catalog.labelOf(it) } ?: "—" }
        val dueUnits = Pricing.dueUnits(minutes * 60L, settings.unitsPerHour)

        // M15：整页入场 240ms（不阻塞输入）；撕口延后 120ms 淡入。onNewIntent 复用不重播。
        val enter = remember { Animatable(if (motionEnabled) 0f else 1f) }
        LaunchedEffect(Unit) {
            enter.animateTo(1f, spring(dampingRatio = 0.85f, stiffness = 320f))
        }
        val tearAlpha = remember { Animatable(if (motionEnabled) 0f else 1f) }
        LaunchedEffect(Unit) {
            delay(MotionSpec.CREDIT_TEAR_DELAY_MS.toLong())
            tearAlpha.animateTo(1f, tween(MotionSpec.SHORT_MS, easing = LinearEasing))
        }

        // M16：首次达标轻触感一次；继续打字不重播
        var noteHapticPlayed by remember(draft) { mutableStateOf(false) }
        LaunchedEffect(noteValid) {
            if (noteValid && !noteHapticPlayed) {
                noteHapticPlayed = true
                if (motionEnabled) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                }
            }
        }
        val submitReady = noteValid && targetPkg != null
        val canSubmit = submitReady && !submitted
        val buttonContainer by animateColorAsState(
            targetValue = if (canSubmit) palette.accent else palette.paper,
            animationSpec = tween(MotionSpec.COLOR_MS, easing = LinearEasing),
            label = "submitContainer"
        )
        val buttonBorder by animateColorAsState(
            targetValue = if (canSubmit) Color.Transparent else palette.inkFaint,
            animationSpec = tween(MotionSpec.COLOR_MS, easing = LinearEasing),
            label = "submitBorder"
        )
        val pressMain = rememberPressScale()
        val pressRefund = rememberPressScale()
        var tearOriginY by remember { mutableStateOf(0f) }

        Surface(modifier = Modifier.fillMaxSize(), color = palette.paper) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        alpha = tearC.value
                        val s = tearScale.value * (1f - 0.02f * stampPage.value)
                        scaleX = s
                        scaleY = s
                    }
            ) {
                // Q12：外层 Column 加 imePadding（footer 在滚动区外，只加内容 Column 不够）
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .imePadding()
                        .graphicsLayer {
                            alpha = enter.value
                            translationY = (1f - enter.value) * MotionSpec.CREDIT_DY_DP.dp.toPx() +
                                stampShake.value.dp.toPx()
                        }
                ) {
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 20.dp, vertical = 16.dp)
                            .graphicsLayer {
                                translationY = tearB.value * MotionSpec.TEAR_UPPER_DY_DP.dp.toPx()
                            }
                    ) {
                        ReceiptHeader(noText = headerNo)
                        DashedDivider(modifier = Modifier.padding(vertical = 10.dp))

                        InfoRow("商品", appLabel, palette)
                        InfoRow(
                            "应付", "$dueUnits ${settings.unitName}", palette,
                            valueColor = palette.accent, bold = true
                        )

                        DashedDivider(modifier = Modifier.padding(vertical = 10.dp))

                        // 备注：蓝笔手写区（P0-2 / P1-3：3 行高 + 22sp 行高）
                        Text("备注（必填）", style = monoStyle(13.sp, palette.inkMuted))
                        Spacer(modifier = Modifier.height(6.dp))
                        ReceiptLineField(
                            value = note,
                            onValueChange = { note = it },
                            placeholder = "为什么还要刷？写下来，期末你自己看",
                            isError = note.isNotEmpty() && !noteValid,
                            singleLine = false,
                            minLines = 3,
                            textColor = palette.pen,
                            cursorColor = palette.pen,
                            lineHeight = 22.sp,
                            // 第四轮 T4/T2：备注正文手写体 + 输入区 3 条横线（间距 = 22sp 行高）
                            handwritten = true,
                            handLines = 3
                        )
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // M16：跨越阈值那一次 Crossfade 160ms；继续打字只换字不重播
                            Crossfade(
                                targetState = when {
                                    trimmed.isEmpty() -> 0
                                    noteValid -> 2
                                    else -> 1
                                },
                                animationSpec = tween(MotionSpec.NOTE_CROSS_MS),
                                label = "noteStage"
                            ) { stage ->
                                Text(
                                    text = when (stage) {
                                        0 -> "至少 $MIN_NOTE_CHARS 个字"
                                        2 -> "已达标 · ${trimmed.length} 字"
                                        else -> "还差 ${missing.coerceAtLeast(1)} 个字"
                                    },
                                    style = monoStyle(12.sp, palette.ink, bold = true),
                                    fontWeight = FontWeight.Bold
                                )
                            }
                            Spacer(modifier = Modifier.weight(1f))
                            Text(
                                text = "理由会印在这张票上",
                                style = monoStyle(12.sp, palette.inkMuted)
                            )
                        }

                        Spacer(modifier = Modifier.height(14.dp))
                        Text("赊账时长", style = monoStyle(13.sp, palette.inkMuted))
                        Spacer(modifier = Modifier.height(2.dp))
                        Row(modifier = Modifier.fillMaxWidth()) {
                            Policy.GRACE_OPTIONS_MINUTES.forEach { option ->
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
                                        text = "$option 分钟",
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

                        Spacer(modifier = Modifier.height(18.dp))
                        // P0-7 #2：这句移到主按钮正上方，13sp ink
                        Text(
                            text = "这次赊账会记进账单，期末可以回看",
                            style = monoStyle(13.sp, palette.ink),
                            modifier = Modifier.padding(bottom = 8.dp)
                        )
                        Button(
                            onClick = { submit(trimmed, minutes) },
                            enabled = canSubmit,
                            interactionSource = pressMain.source,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { scaleX = pressMain.scale; scaleY = pressMain.scale },
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, buttonBorder),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = buttonContainer,
                                contentColor = palette.paper,
                                disabledContainerColor = buttonContainer,
                                disabledContentColor = palette.inkFaint
                            )
                        ) {
                            Text(
                                text = "撕票 · 赊账 $minutes 分钟",
                                style = monoStyle(15.sp, LocalContentColor.current, bold = true),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        // 退货兜底入口：本机 HyperOS 通知栏不显示通知的 action 按钮，
                        // 这里给出与 RefundReceiver 同一条链路的退货入口。
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedButton(
                            onClick = { refund() },
                            enabled = targetPkg != null && !submitted,
                            interactionSource = pressRefund.source,
                            modifier = Modifier
                                .fillMaxWidth()
                                .graphicsLayer { scaleX = pressRefund.scale; scaleY = pressRefund.scale },
                            shape = RoundedCornerShape(4.dp),
                            border = BorderStroke(1.dp, palette.inkFaint),
                            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.ink)
                        ) {
                            Text(
                                text = "退货 · 回去学习",
                                style = monoStyle(14.sp, palette.ink, bold = true),
                                fontWeight = FontWeight.Bold
                            )
                        }

                        Spacer(modifier = Modifier.height(4.dp))
                        // P0-7 #3：取消改人话，但语义行必须保留
                        TextButton(
                            onClick = { finish() },
                            enabled = !submitted,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.textButtonColors(contentColor = palette.inkMuted)
                        ) {
                            Text(
                                text = "算了，不撕了",
                                style = monoStyle(13.sp, palette.inkMuted)
                            )
                        }
                        Text(
                            text = "不写单、不放行，通知保留",
                            // T7：inkFaint → inkMuted（对比度修复）
                            style = monoStyle(12.sp, palette.inkMuted),
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (targetPkg == null) {
                            Text(
                                text = "这张票缺了商品信息，暂时撕不了",
                                style = monoStyle(12.sp, palette.ink, bold = true),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        // P0-7 #1：只留用户需要的信息，maxLines 2
                        Text(
                            text = "提交后 $appLabel 宽限 $minutes 分钟，这段时间不再提醒。",
                            style = monoStyle(12.sp, palette.inkMuted),
                            maxLines = 2,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }

                    // 票尾：虚线 → 合计行 → 撕口，钉在底部；M5 的撕裂对象就是这一段
                    Column(
                        modifier = Modifier.graphicsLayer {
                            translationY = tearB.value * MotionSpec.TEAR_FOOTER_DY_DP.dp.toPx()
                            rotationZ = tearB.value * MotionSpec.TEAR_ROT_DEG
                            alpha = 1f - tearB.value
                        }
                    ) {
                        DashedDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                        Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                            InfoRow(
                                label = "合计",
                                value = "应付 $dueUnits ${settings.unitName} · 赊账 $minutes 分钟",
                                palette = palette,
                                valueColor = palette.accent,
                                bold = true
                            )
                        }
                        Box(
                            modifier = Modifier.onGloballyPositioned {
                                tearOriginY = it.positionInRoot().y
                            }
                        ) {
                            ZigzagTear(modifier = Modifier.graphicsLayer { alpha = tearAlpha.value })
                        }
                    }
                    Spacer(modifier = Modifier.navigationBarsPadding())
                }

                // M6：退货印章 overlay（scale 1.6→1 + alpha 0→1 + rotation -8°→-4°）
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

                // M5：撕口处 6 片 6×9dp 三角纸屑（Canvas）。第三轮修正（验收记录 §4.3）：
                // 生成点在撕口线上方 6dp，向上抛起再回落 dy=-A*4p(1-p)（峰值 26~51dp，全程在屏内），
                // 横向散开 ±(10+6i)dp + 旋转 ±180° + 末段淡出 (1-p²)。
                // 对方案 §3.1 M5「下落 60~120dp」的授权偏离：撕口钉在屏幕底边，向下没有空间。
                if (confettiP.value > 0f && confettiP.value < 1f) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val p = confettiP.value
                        val pw = MotionSpec.CONFETTI_W_DP.dp.toPx()
                        val ph = MotionSpec.CONFETTI_H_DP.dp.toPx()
                        val y0 = tearOriginY - MotionSpec.CONFETTI_SPAWN_UP_DP.dp.toPx()
                        for (i in 0 until MotionSpec.CONFETTI_COUNT) {
                            val rise = (MotionSpec.CONFETTI_RISE_BASE_DP + MotionSpec.CONFETTI_RISE_STEP_DP * i).dp.toPx()
                            val dy = rise * MotionSpec.confettiArc(p)
                            val sign = if (i % 2 == 0) 1f else -1f
                            val drift = (MotionSpec.CONFETTI_DRIFT_BASE_DP + MotionSpec.CONFETTI_DRIFT_STEP_DP * i).dp.toPx()
                            val x = size.width * (0.15f + 0.14f * i) + sign * drift * p
                            val y = y0 + dy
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
            }
        }
    }

    @Composable
    private fun InfoRow(
        label: String,
        value: String,
        palette: ReceiptPalette,
        valueColor: Color = palette.ink,
        bold: Boolean = false
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 4.dp)
        ) {
            Text(
                text = label,
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.width(52.dp)
            )
            Text(
                text = value,
                style = monoStyle(13.sp, valueColor, bold = bold),
                fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
                modifier = Modifier.weight(1f)
            )
        }
    }

    /**
     * 提交：写单与宽限**同步**完成 → 播 M5（580ms）→ finish。
     * 动效关闭时跳过动画直接 finish（仍必须先写单）。
     */
    private fun submit(note: String, minutes: Int) {
        val targetPkg = pkg ?: return
        val trimmed = note.trim()
        if (trimmed.length < MIN_NOTE_CHARS) return
        if (submitted) return
        // B9：入口就同步置位——动效关闭的路径也不给第二次点击留窗口（否则写两张单）
        submitted = true
        val now = System.currentTimeMillis()
        // B8：单据号取提交时刻，与账单里的 receiptNo(receipt.timestamp) 一致
        headerNo = receiptNo(now)
        val receipt = Receipt(
            id = now,
            timestamp = now,
            pkg = targetPkg,
            appLabel = catalog.labelOf(targetPkg),
            minutes = minutes,
            dueUnits = Pricing.dueUnits(minutes * 60L, settings.unitsPerHour),
            note = trimmed,
            kind = ReceiptKind.CREDIT,
            trigger = trigger
        )
        val written = runCatching { ledger.addReceipt(receipt) }
        if (written.isFailure) {
            Log.e(TAG, "credit write failed", written.exceptionOrNull())
            submitted = false // 写单失败：恢复可提交状态，让用户重试
            return
        }
        settings.setGrace(targetPkg, now + minutes * 60_000L)
        ReminderControl.notifyHandled(notifId)
        getSystemService(NotificationManager::class.java).cancel(notifId)
        Log.i(TAG, "credit submitted pkg=$targetPkg minutes=$minutes due=${receipt.dueUnits}")
        if (!motionEnabled) {
            finish()
            return
        }
        backSwallow.isEnabled = true
        lifecycleScope.launch {
            // Animatable.animateTo 需要 MonotonicFrameClock：lifecycleScope 没有，须切到 Compose 主调度器
            withContext(AndroidUiDispatcher.Main) {
            // a：80ms 票面微缩 + 中触感
            window.decorView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            tearScale.animateTo(0.97f, tween(MotionSpec.TEAR_A_MS, easing = LinearEasing))
            // b：380ms 撕开 + 纸屑；b 开始重触感 20ms
            vibrateHeavy(MotionSpec.VIBRATE_TEAR_MS)
            launch {
                confettiP.animateTo(
                    1f,
                    tween(MotionSpec.TEAR_MS, easing = FastOutLinearInEasing)
                )
            }
            tearB.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = 260f))
            // c：120ms 整页淡出 → finish
            tearC.animateTo(0f, tween(MotionSpec.TEAR_C_MS, easing = LinearEasing))
            finish()
            }
        }
    }

    /**
     * 退货：写退货单 → 取消通知 → 播 M6 盖章（400ms）→ 回桌面。
     *
     * 这里直接实现而不是发广播给 [RefundReceiver]，是因为本页面此刻在**前台**：
     * 前台 Activity 发起的 HOME intent 不受 Android 10+ 后台启动限制（BAL）约束，
     * 撕票页直接发起最可靠。
     *
     * ★ 与 [RefundReceiver] 的差别（2026-12-06，审计 A4.4 / E 段）
     *
     * 通知栏「退货」按钮没有前台可依附，[RefundReceiver] 过去只能**后台**
     * startActivity(HOME)，会被 MIUI / HyperOS 的「后台弹出界面」（MIUIOP 10021）
     * 静默拦截（logcat：ActivityTaskManager: Abort background activity starts），
     * 表现是「退货单已写入、通知已取消，但人还留在被刷的 App 里」。
     * 现在那条路径改由无障碍服务执行 performGlobalAction(GLOBAL_ACTION_HOME)
     * （见 [com.timereceipt.app.service.HomeAction]）：零新增权限，
     * 不受 BAL 限制，也不受 MIUI 10021 拦截。
     * 本页面的 [goHome] 保持现状——它已经是前台发起，不受 10021 拦截。
     */
    private fun refund() {
        val targetPkg = pkg ?: return
        if (submitted) return
        // B9：同 submit()，入口同步置位，杜绝双击写两张退货单
        submitted = true
        val now = System.currentTimeMillis()
        // B8：单据号与提交时刻对齐
        headerNo = receiptNo(now)
        val written = runCatching {
            ledger.addReceipt(
                Receipt(
                    id = now,
                    timestamp = now,
                    pkg = targetPkg,
                    appLabel = catalog.labelOf(targetPkg),
                    minutes = 0,
                    dueUnits = 0,
                    note = "",
                    kind = ReceiptKind.REFUND,
                    trigger = trigger
                )
            )
        }
        if (written.isFailure) {
            Log.e(TAG, "refund write failed", written.exceptionOrNull())
            submitted = false // 写单失败：恢复可操作状态，让用户重试
            return
        }
        ReminderControl.notifyHandled(notifId)
        getSystemService(NotificationManager::class.java).cancel(notifId)
        Log.i(TAG, "refund written pkg=$targetPkg trigger=$trigger notifId=$notifId")
        if (!motionEnabled) {
            goHome()
            return
        }
        backSwallow.isEnabled = true
        lifecycleScope.launch {
            withContext(AndroidUiDispatcher.Main) {
            // 票面 180ms：scale 1→0.98→1
            stampPage.animateTo(
                1f,
                keyframes {
                    durationMillis = MotionSpec.STAMP_PAGE_MS
                    0f at 0
                    1f at 90
                    0f at 180
                }
            )
            // 印章 220ms 硬落定 + 重触感 30ms + 票面被震 3dp
            vibrateHeavy(MotionSpec.VIBRATE_STAMP_MS)
            launch {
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
            goHome()
            }
        }
    }

    private fun goHome() {
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { startActivity(home) }
            .onFailure { Log.e(TAG, "start HOME failed", it) }
        finish()
    }

    companion object {
        private const val TAG = "TimeReceipt"
        private const val MIN_NOTE_CHARS = 4
    }
}
