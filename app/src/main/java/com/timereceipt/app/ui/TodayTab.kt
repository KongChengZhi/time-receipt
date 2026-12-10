package com.timereceipt.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.PermissionBanner
import com.timereceipt.app.ui.receipt.ReceiptHero
import com.timereceipt.app.ui.receipt.ReceiptPaper
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 今日 Tab：状态条 → 主票 → 今日损失 → 全机总时长 → 今日小票卷 → 总开关。
 * 第三轮：主票化（P0-3）+ 从票降级（P0-4）+ M1 入场 / M3 count-up / M4 到线 / M8 新单据 / M14 换字。
 */
@Composable
fun TodayTab(
    vm: MainViewModel,
    onRequestNotification: () -> Unit
) {
    val state = vm.state
    val palette = rememberReceiptPalette()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val motion = vm.motionEnabled

    // P3-d：冷启动第一帧不要闪 0 —— 真实快照还没到时只画中性占位。
    // 放在动效 remember 之前：真数据到达前不播 M1 入场，也不播 count-up。
    if (!state.dataReady) {
        DataPendingPlaceholder()
        return
    }

    // M1：只在首次进入今日 Tab 播；标记存 ViewModel（when 硬切会丢 remember）
    val playHome = remember { !vm.homeEntered }
    LaunchedEffect(Unit) { if (playHome) vm.homeEntered = true }
    val heroP = rememberEnterProgress(playHome && motion, MotionSpec.HOME_HERO_MS, useSettleSpring = true)
    val lossP = rememberEnterProgress(playHome && motion, MotionSpec.HOME_SECONDARY_MS, delayMs = 0)
    val deviceP = rememberEnterProgress(playHome && motion, MotionSpec.HOME_SECONDARY_MS, delayMs = MotionSpec.HOME_STAGGER_MS)
    val paperP = rememberEnterProgress(playHome && motion, MotionSpec.HOME_SECONDARY_MS, delayMs = MotionSpec.HOME_STAGGER_MS * 2)
    val switchP = rememberEnterProgress(playHome && motion, MotionSpec.HOME_SECONDARY_MS, delayMs = MotionSpec.HOME_STAGGER_MS * 3)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // 波次 3 · W18（保活可见化）：服务健康状态条。
        // 小米冻结本应用 → 无障碍服务被解绑 → 既不统计也不提醒，用户完全无感。
        // 这里把「最后一次心跳」摆出来，失联立刻显形；正常时只是一行轻量文字。
        // 「从未开启过」的情况由下面的无障碍横幅负责，这里不重复画。
        if (state.accessibilityEnabledInSystem || state.lastHeartbeatMs > 0L) {
            item(key = "service-health") {
                ServiceHealthCard(
                    status = state.serviceHealth,
                    lastHeartbeatMs = state.lastHeartbeatMs,
                    nowMs = System.currentTimeMillis(),
                    isXiaomiDevice = state.isXiaomiDevice,
                    onAction = { action ->
                        when (action) {
                            ServiceHealth.RecoveryAction.RESTART_ACCESSIBILITY ->
                                PermissionSupport.startSafely(
                                    context,
                                    PermissionSupport.accessibilitySettingsIntent()
                                )

                            ServiceHealth.RecoveryAction.XIAOMI_AUTOSTART ->
                                PermissionSupport.openAutostartOrDetails(context)
                        }
                    }
                )
            }
        }

        if (!state.guideCompleted) {
            item(key = "guide") {
                OnboardingCard(vm = vm, onRequestNotification = onRequestNotification)
            }
        }

        // A1：区分「系统里没开过」与「开过但服务没连上」两种状态，文案与动作不同。
        // B12：startActivity 统一走 startSafely，没有无障碍设置页的机型不再崩。
        if (!state.accessibilityEnabledInSystem) {
            item(key = "banner-accessibility") {
                PermissionBanner(
                    text = "无障碍服务未开启，无法统计消费时长",
                    actionText = "去开启",
                    onAction = {
                        PermissionSupport.startSafely(
                            context,
                            PermissionSupport.accessibilitySettingsIntent()
                        )
                    }
                )
            }
        } else if (!state.notificationsGranted) {
            item(key = "banner-notification") {
                PermissionBanner(
                    // 文案按提醒方式区分：仅通知模式说清「靠通知权限才能收到提醒」，
                    // 拦截页模式沿用通用口径（通知只用于兜底）。
                    text = ReminderDelivery.notificationBannerText(
                        delivery = state.reminderDelivery,
                        notificationsGranted = state.notificationsGranted,
                        permanentlyDenied = state.notificationDenied
                    ) ?: "通知权限未开启，收不到小票提醒",
                    actionText = ReminderDelivery.notificationPermissionAction(),
                    onAction = {
                        if (state.notificationDenied) {
                            // 永久拒绝：系统不会再弹授权框，只能去系统通知设置页。
                            PermissionSupport.startSafely(
                                context,
                                PermissionSupport.notificationSettingsIntent(context)
                            )
                        } else {
                            onRequestNotification()
                        }
                    }
                )
            }
        }

        // D12：前提条件（总开关 / 管控清单）没有状态提示，用户会误以为在统计。
        if (!state.enabled) {
            item(key = "status-disabled") {
                StatusHint(
                    title = "管控未启用，不会统计",
                    hint = "打开下面「启用管控」开关后才会开始计时。"
                )
            }
        } else if (state.managedPackages.isEmpty()) {
            item(key = "status-no-packages") {
                StatusHint(
                    // D12 补全：把「前提条件」说全 —— 服务正常但清单为空，同样不会统计。
                    title = if (state.serviceHealth == ServiceHealthStatus.CONNECTED) {
                        "服务正常，但还没勾选商品，不会统计"
                    } else {
                        "还没勾选商品，不会统计"
                    },
                    hint = "在「商品」Tab 勾选要管控的应用，这里才会开始累计。"
                )
            }
        }

        // 波次 2：仅通知模式提示（当前不会弹拦截页，别让用户以为被拦住了）。
        // 未授权通知权限时改用不说谎的措辞（到点靠通知提醒），
        // 「收不到通知条」这句由上面的通知权限横幅说，两边不重复。
        if (ReminderDelivery.normalize(state.reminderDelivery) == ReminderDelivery.NOTIFY) {
            item(key = "delivery-notify") {
                StatusHint(
                    title = ReminderDelivery.notifyModeTitle(),
                    hint = ReminderDelivery.notifyModeNotice(state.notificationsGranted)
                )
            }
        }

        item(key = "totals") {
            Box(
                modifier = Modifier
                    .padding(bottom = 6.dp)
                    .graphicsLayer {
                        alpha = heroP
                        translationY = (1f - heroP) * MotionSpec.HERO_DY_DP.dp.toPx()
                    }
            ) {
                ReceiptHero(
                    totalSeconds = state.today.totalSeconds,
                    dueUnits = Pricing.dueUnits(state.today.totalSeconds, state.unitsPerHour),
                    unitName = state.unitName,
                    limitMinutes = state.dailyLimitMinutes,
                    credits = state.today.receipts.size,
                    refunds = state.today.refunds,
                    dateStamp = state.today.date,
                    motionEnabled = motion,
                    lastSeconds = vm.lastDisplayedSeconds,
                    lastUnits = vm.lastDisplayedUnits,
                    onSecondsDisplayed = { vm.lastDisplayedSeconds = it },
                    onUnitsDisplayed = { vm.lastDisplayedUnits = it },
                    quotaHitPlayed = vm.quotaHitPlayed,
                    onQuotaHit = { vm.quotaHitPlayed = true }
                )
            }
        }

        item(key = "loss") {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = lossP
                    translationY = (1f - lossP) * MotionSpec.SECONDARY_DY_DP.dp.toPx()
                }
            ) {
                ReceiptPanel(title = "今日损失", secondary = true) {
                    val seconds = state.today.totalSeconds
                    if (seconds <= 0L) {
                        Text(
                            text = "今天还没开始计时",
                            style = monoStyle(13.sp, palette.inkMuted)
                        )
                    } else {
                        // M14：整句 Crossfade（值未变不播），不做逐字
                        Crossfade(
                            targetState = seconds to Pricing.dueUnits(seconds, state.unitsPerHour),
                            animationSpec = tween(MotionSpec.LOSS_CROSS_MS),
                            label = "lossSentence"
                        ) { (s, u) ->
                            Column {
                                Text(
                                    text = buildAnnotatedString {
                                        withStyle(SpanStyle(color = palette.ink)) {
                                            append("这 ${Pricing.formatDuration(s)}本来够完成 ")
                                        }
                                        withStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.Bold)) {
                                            append("$u ${state.unitName}")
                                        }
                                    },
                                    style = monoStyle(15.sp, palette.ink)
                                )
                                Text(
                                    text = "科目：${state.subjectName} · 每小时 ${state.unitsPerHour} ${state.unitName}",
                                    style = monoStyle(12.sp, palette.inkMuted),
                                    modifier = Modifier.padding(top = 6.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        val deviceSeconds = state.deviceTodaySeconds
        if (deviceSeconds != null) {
            item(key = "device-total") {
                Box(
                    modifier = Modifier.graphicsLayer {
                        alpha = deviceP
                        translationY = (1f - deviceP) * MotionSpec.SECONDARY_DY_DP.dp.toPx()
                    }
                ) {
                    ReceiptPanel(title = "全机今日总时长", secondary = true) {
                        val cu = rememberCountUp(deviceSeconds, vm.lastDisplayedDeviceSeconds, motion) {
                            vm.lastDisplayedDeviceSeconds = it
                        }
                        Text(
                            text = Pricing.formatDuration(cu.displayed),
                            style = monoStyle(19.sp, palette.ink, bold = true),
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.graphicsLayer { scaleX = cu.scale; scaleY = cu.scale }
                        )
                        Text(
                            text = "这台手机今天所有应用在前台的合计时长",
                            style = monoStyle(12.sp, palette.inkMuted),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            }
        }

        item(key = "paper") {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = paperP
                    translationY = (1f - paperP) * MotionSpec.SECONDARY_DY_DP.dp.toPx()
                }
            ) {
                ReceiptPanel(title = "今日小票", secondary = true) {
                    ReceiptPaper(
                        receipts = state.today.receipts,
                        unitName = state.unitName,
                        previousCount = vm.lastTodayReceiptCount,
                        onCountSeen = { vm.lastTodayReceiptCount = it },
                        motionEnabled = motion
                    )
                }
            }
        }

        item(key = "switch") {
            Box(
                modifier = Modifier.graphicsLayer {
                    alpha = switchP
                    translationY = (1f - switchP) * MotionSpec.SECONDARY_DY_DP.dp.toPx()
                }
            ) {
                ReceiptPanel(title = "管控总开关", secondary = true) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "启用管控",
                                style = monoStyle(15.sp, palette.ink, bold = true),
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "开启后，打开你管控的商品会收到小票提醒",
                                style = monoStyle(12.sp, palette.inkMuted),
                                modifier = Modifier.padding(top = 4.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        // P0-8：开关去红（墨色胶囊）；M11 轻触感一次
                        Switch(
                            checked = state.enabled,
                            onCheckedChange = {
                                if (motion) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                vm.setEnabled(it)
                            },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = palette.paper,
                                checkedTrackColor = palette.ink,
                                uncheckedThumbColor = palette.paper,
                                uncheckedTrackColor = palette.rule,
                                uncheckedBorderColor = palette.inkMuted,
                                checkedBorderColor = palette.ink
                            )
                        )
                    }
                }
            }
        }
    }
}

/**
 * D12：前提条件不满足时的一行状态提示（没有动作按钮）。
 *
 * 排在权限横幅之后：先说「权限 / 服务没就绪」，再说「就算就绪了也不会统计」。
 */
@Composable
private fun StatusHint(title: String, hint: String) {
    val palette = rememberReceiptPalette()
    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(
            text = title,
            style = monoStyle(14.sp, palette.ink, bold = true),
            fontWeight = FontWeight.Bold
        )
        Text(
            text = hint,
            style = monoStyle(12.sp, palette.inkMuted),
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}
