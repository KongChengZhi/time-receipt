package com.timereceipt.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.platform.OnboardingItem
import com.timereceipt.app.platform.OnboardingItemKind
import com.timereceipt.app.platform.PermissionTarget
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.VerticalDashedDivider
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 首次启动引导卡片：自动检测项 + 需要用户手动确认的项。
 *
 * K4c 移植说明：正式版把「无障碍 / 通知」两项写死在界面里，其余手动项按厂商决定。
 * 本轮改成**清单驱动**：清单由 [com.timereceipt.app.platform.OnboardingPort] 给出，
 * 所以 iOS（Screen Time + 通知）可以直接复用同一张卡片。
 *
 * - 无障碍 / Screen Time / 通知：实时检测（状态来自端口快照）；
 * - 手动项：系统不提供查询接口，用户点「我已完成」后持久化记住；
 * - 自动项与手动项都完成时，卡片收成一行紧凑提示，把首屏还给今日合计。
 * - M13：展开 ↔ 紧凑 高度 animateContentSize 220ms + 内容 Crossfade 180ms。
 */
@Composable
fun OnboardingCard(
    vm: MainViewModel,
    onRequestNotification: () -> Unit
) {
    val state = vm.state
    val palette = rememberReceiptPalette()

    val coreReady = state.accessibilityOk && state.notificationsGranted
    val pendingManual = state.pendingManualItems
    val manualCount = state.onboardingItems.count { it.manual }
    val totalCount = state.onboardingItems.size

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .animateContentSize(tween(MotionSpec.COLLAPSE_MS, easing = LinearOutSlowInEasing))
    ) {
        Crossfade(
            targetState = coreReady,
            animationSpec = tween(MotionSpec.COLLAPSE_CROSS_MS),
            label = "guideCollapse"
        ) { ready ->
            if (ready) {
                // 紧凑态：一行说清还剩哪些要手动确认；全部确认后可以收起。
                if (pendingManual.isEmpty()) {
                    ReceiptPanel(title = "设置都已完成") {
                        Text(
                            text = vm.onboardingCompletedSummary(),
                            style = monoStyle(13.sp, palette.inkMuted)
                        )
                        // 波次 2：提醒方式的首次说明（紧凑态也要说清默认是什么）。
                        Text(
                            text = ReminderDelivery.onboardingHint(state.reminderDelivery),
                            style = monoStyle(12.sp, palette.inkMuted),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "收起",
                                style = monoStyle(13.sp, palette.ink, bold = true),
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier
                                    .clickable { vm.dismissGuide() }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                        }
                    }
                } else {
                    val requiredPending = pendingManual.count { it.required }
                    ReceiptPanel(
                        title = if (requiredPending > 0) {
                            "还有 ${pendingManual.size} 项需要你确认（其中 $requiredPending 项必做）"
                        } else {
                            "还有 ${pendingManual.size} 项需要你确认"
                        }
                    ) {
                        pendingManual.forEach { item ->
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (item.required) "${item.title}（必做）" else item.title,
                                    style = monoStyle(13.sp, palette.ink),
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    text = "去设置",
                                    style = monoStyle(13.sp, palette.ink, bold = true),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { vm.openPermissionSettings(targetOf(item)) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                                VerticalDashedDivider(modifier = Modifier.width(9.dp))
                                Text(
                                    text = "我已完成",
                                    style = monoStyle(13.sp, palette.ink, bold = true),
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clickable { vm.confirmManualItem(item.key) }
                                        .padding(horizontal = 6.dp, vertical = 4.dp)
                                )
                            }
                        }
                        // 波次 2：提醒方式的首次说明（此态也要说清默认是什么）。
                        Text(
                            text = ReminderDelivery.onboardingHint(state.reminderDelivery),
                            style = monoStyle(12.sp, palette.inkMuted),
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "以后再说",
                                style = monoStyle(13.sp, palette.inkMuted),
                                modifier = Modifier
                                    .clickable { vm.dismissGuide() }
                                    .padding(horizontal = 6.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            } else {
                ReceiptPanel(
                    title = "开始使用前，先完成这 $totalCount 项",
                    subtitle = "这些都完成后，小票提醒才能准时送到你手上。"
                ) {
                    state.onboardingItems.forEachIndexed { index, item ->
                        val confirmed = item.key in state.manualConfirmed
                        GuideRow(
                            index = "${index + 1}",
                            title = item.title,
                            hint = item.hint,
                            status = statusTextOf(item, confirmed, state),
                            done = confirmed || autoDoneOf(item, state),
                            required = item.required,
                            actionText = actionTextOf(item, confirmed, state),
                            onAction = {
                                when (item.kind) {
                                    OnboardingItemKind.NOTIFICATION -> {
                                        if (state.notificationDenied) {
                                            vm.openPermissionSettings(PermissionTarget.NOTIFICATION_SETTINGS)
                                        } else {
                                            onRequestNotification()
                                        }
                                    }
                                    else -> vm.openPermissionSettings(targetOf(item))
                                }
                            },
                            confirmText = if (item.manual && !confirmed) "我已完成" else null,
                            onConfirm = if (item.manual) {
                                { vm.confirmManualItem(item.key) }
                            } else {
                                null
                            }
                        )
                    }

                    // 必做项的**后果**说明：不放行 → 系统冻结本应用 → 统计与提醒静默失效。
                    if (state.onboardingItems.any {
                            it.manual && it.required && it.key !in state.manualConfirmed
                        }) {
                        Text(
                            text = "必做项不放行的后果：系统可能冻结本应用，统计和提醒会一起停掉。",
                            style = monoStyle(12.sp, palette.inkMuted),
                            modifier = Modifier.padding(bottom = 10.dp)
                        )
                    }

                    // 波次 2：提醒方式的首次说明（默认是什么、拦截页会做什么、去哪改）。
                    Text(
                        text = ReminderDelivery.onboardingHint(state.reminderDelivery),
                        style = monoStyle(12.sp, palette.inkMuted),
                        modifier = Modifier.padding(bottom = 10.dp)
                    )

                    DashedDivider(modifier = Modifier.padding(vertical = 2.dp))

                    Spacer(modifier = Modifier.height(4.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        Text(
                            text = "以后再说",
                            style = monoStyle(13.sp, palette.inkMuted),
                            modifier = Modifier
                                .clickable { vm.dismissGuide() }
                                .padding(horizontal = 6.dp, vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

/** 引导项 → 系统设置目标。 */
private fun targetOf(item: OnboardingItem): PermissionTarget = when (item.kind) {
    OnboardingItemKind.ACCESSIBILITY,
    OnboardingItemKind.SCREEN_TIME -> PermissionTarget.ACCESSIBILITY_SETTINGS
    OnboardingItemKind.NOTIFICATION -> PermissionTarget.NOTIFICATION_SETTINGS
    OnboardingItemKind.MANUAL_AUTOSTART -> PermissionTarget.AUTOSTART_OR_DETAILS
    OnboardingItemKind.MANUAL_BATTERY -> PermissionTarget.BATTERY_OPTIMIZATION_SETTINGS
    OnboardingItemKind.MANUAL_BACKGROUND -> PermissionTarget.APP_DETAILS
}

/** 自动检测项是否已经完成。 */
private fun autoDoneOf(item: OnboardingItem, state: UiState): Boolean = when (item.kind) {
    OnboardingItemKind.ACCESSIBILITY,
    OnboardingItemKind.SCREEN_TIME -> state.accessibilityOk
    OnboardingItemKind.NOTIFICATION -> state.notificationsGranted
    else -> false
}

/** 状态文案。 */
private fun statusTextOf(
    item: OnboardingItem,
    confirmed: Boolean,
    state: UiState
): String = when (item.kind) {
    // 无障碍：区分「没开过」与「开过但没连上」两种状态，文案与动作不同。
    OnboardingItemKind.ACCESSIBILITY -> when {
        state.accessibilityOk -> "已完成"
        state.accessibilityEnabledInSystem -> "未连接"
        else -> "未完成"
    }
    OnboardingItemKind.SCREEN_TIME -> "未完成"
    OnboardingItemKind.NOTIFICATION -> "未完成"
    else -> when {
        confirmed -> "已完成"
        item.required -> "必做 · 需你确认"
        else -> "建议 · 需你确认"
    }
}

/** 动作文案。 */
private fun actionTextOf(
    item: OnboardingItem,
    confirmed: Boolean,
    state: UiState
): String? = when (item.kind) {
    OnboardingItemKind.ACCESSIBILITY -> when {
        state.accessibilityOk -> null
        state.accessibilityEnabledInSystem -> "去恢复"
        else -> "去开启"
    }
    OnboardingItemKind.SCREEN_TIME -> "去开启"
    OnboardingItemKind.NOTIFICATION -> "去授权"
    else -> "去设置"
}

/**
 * 一行引导项：序号 + 标题 + 状态 + 动作 +（可选）「我已完成」确认。
 *
 * [required] = 必做项：状态提示用墨色加粗（更醒目），建议项用淡墨色。
 * 红色 accent 有白名单，状态提示**不碰** accent。
 */
@Composable
private fun GuideRow(
    index: String,
    title: String,
    hint: String,
    status: String,
    done: Boolean,
    actionText: String?,
    onAction: () -> Unit,
    confirmText: String? = null,
    onConfirm: (() -> Unit)? = null,
    required: Boolean = false
) {
    val palette = rememberReceiptPalette()
    Column(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = index,
                style = monoStyle(12.sp, palette.inkMuted, bold = true),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.width(18.dp)
            )
            Text(
                text = title,
                style = monoStyle(14.sp, palette.ink, bold = true),
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = status,
                // 必做项用墨色加粗（醒目），建议项用淡墨色（不抢注意力）。
                style = monoStyle(
                    12.sp,
                    if (done || !required) palette.inkMuted else palette.ink,
                    bold = true
                ),
                fontWeight = FontWeight.Bold
            )
            if (actionText != null) {
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = actionText,
                    style = monoStyle(13.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(onClick = onAction)
                        .padding(vertical = 2.dp)
                )
            }
        }
        Text(
            text = hint,
            style = monoStyle(12.sp, palette.inkMuted),
            maxLines = 3,
            modifier = Modifier.padding(start = 18.dp, top = 3.dp)
        )
        if (confirmText != null && onConfirm != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                Text(
                    text = confirmText,
                    style = monoStyle(13.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier
                        .clickable(onClick = onConfirm)
                        .padding(horizontal = 6.dp, vertical = 4.dp)
                )
            }
        }
    }
}
