package com.timereceipt.app.ui

import android.content.Context
import android.os.Build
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.VerticalDashedDivider
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 首次启动引导卡片：两项自动检测 + 若干项手动确认。
 *
 * - 1 无障碍服务、2 通知权限：实时检测。
 * - 手动项（小米三项 / 其它品牌一项）：系统不提供查询接口，
 *   用户点「我已完成」后持久化记住（A1.5 / D8）。
 * - 无障碍 + 通知都完成时，卡片收成一行紧凑提示（§1.6），把首屏还给今日合计；
 *   手动项也全部确认后，卡片显示「都已完成」，可以收起。
 * - M13：展开 ↔ 紧凑 高度 animateContentSize 220ms + 内容 Crossfade 180ms。
 */
@Composable
fun OnboardingCard(
    vm: MainViewModel,
    onRequestNotification: () -> Unit
) {
    val state = vm.state
    val palette = rememberReceiptPalette()
    val context = LocalContext.current

    val coreReady = state.accessibilityOk && state.notificationsGranted
    val pendingManual = state.pendingManualItems
    val manualCount = state.manualItems.size
    val totalCount = 2 + manualCount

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
                            text = "无障碍、通知和后台放行都确认过了。",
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
                                        .clickable {
                                            openManualSettings(context, item, state.isXiaomiDevice)
                                        }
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
                    // 1 无障碍：区分「没开过」与「开过但没连上」。
                    val accessibilityDone = state.accessibilityOk
                    val accessibilityInSystem = state.accessibilityEnabledInSystem
                    GuideRow(
                        index = "1",
                        title = "无障碍服务",
                        hint = accessibilityHint(),
                        status = when {
                            accessibilityDone -> "已完成"
                            accessibilityInSystem -> "未连接"
                            else -> "未完成"
                        },
                        done = accessibilityDone,
                        required = true,
                        actionText = when {
                            accessibilityDone -> null
                            accessibilityInSystem -> "去恢复"
                            else -> "去开启"
                        },
                        onAction = {
                            PermissionSupport.startSafely(
                                context,
                                PermissionSupport.accessibilitySettingsIntent()
                            )
                        }
                    )
                    // 2 通知权限：永久拒绝后改跳系统通知设置页。
                    GuideRow(
                        index = "2",
                        title = "通知权限",
                        hint = "用于把小票提醒与打印催缴送到通知栏。",
                        status = if (state.notificationsGranted) "已完成" else "未完成",
                        done = state.notificationsGranted,
                        required = true,
                        actionText = if (state.notificationsGranted) null else "去授权",
                        onAction = {
                            if (state.notificationDenied) {
                                PermissionSupport.startSafely(
                                    context,
                                    PermissionSupport.notificationSettingsIntent(context)
                                )
                            } else {
                                onRequestNotification()
                            }
                        }
                    )
                    // 3.. 手动项：按厂商决定数量；用户点「我已完成」后持久化。
                    state.manualItems.forEachIndexed { index, item ->
                        val confirmed = item.key in state.manualConfirmed
                        GuideRow(
                            index = "${index + 3}",
                            title = item.title,
                            hint = item.hint,
                            status = when {
                                confirmed -> "已完成"
                                item.required -> "必做 · 需你确认"
                                else -> "建议 · 需你确认"
                            },
                            done = confirmed,
                            required = item.required,
                            actionText = "去设置",
                            onAction = {
                                openManualSettings(context, item, state.isXiaomiDevice)
                            },
                            confirmText = if (confirmed) null else "我已完成",
                            onConfirm = { vm.confirmManualItem(item.key) }
                        )
                    }

                    // 必做项的**后果**说明（2026-12-07 真机实测）：不放行 → 系统冻结
                    // 本应用 → 无障碍服务被解绑 → 统计与提醒静默失效。
                    if (state.manualItems.any { it.required && it.key !in state.manualConfirmed }) {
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

/** 无障碍项的提示文案：Android 13+ 侧载安装还要开「允许受限设置」。 */
private fun accessibilityHint(): String = buildString {
    append("用于识别你正在看哪个商品，只读取应用包名，不读屏幕内容。")
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        append("侧载安装的还要在应用信息页右上角菜单里打开「允许受限设置」，否则服务开不起来。")
    }
}

/** 手动项的跳转：能开专页就开专页，开不了退到应用详情页。 */
private fun openManualSettings(
    context: Context,
    item: ManualGuideItem,
    isXiaomi: Boolean
) {
    when (item.kind) {
        ManualGuideKind.AUTOSTART -> {
            // 波次 3 · W18：自启动是**必做项**（实测能挡住系统冻结），
            // 跳转统一走 openAutostartOrDetails（打不开就退到应用详情页）。
            PermissionSupport.openAutostartOrDetails(context)
        }
        ManualGuideKind.BATTERY_WHITELIST -> {
            if (isXiaomi) {
                // 小米：省电策略在应用详情页里改。
                PermissionSupport.startSafely(context, PermissionSupport.appDetailsIntent(context))
            } else if (!PermissionSupport.startSafely(
                    context,
                    PermissionSupport.batteryOptimizationSettingsIntent()
                )
            ) {
                PermissionSupport.startSafely(context, PermissionSupport.appDetailsIntent(context))
            }
        }
        ManualGuideKind.BACKGROUND_POPUP -> {
            PermissionSupport.startSafely(context, PermissionSupport.appDetailsIntent(context))
        }
    }
}

/**
 * 一行引导项：序号 + 标题 + 状态 + 动作 +（可选）「我已完成」确认。
 *
 * [required] = 必做项：状态提示用墨色加粗（更醒目），建议项用淡墨色。
 * 红色 accent 有白名单（AGENTS 第二轮），状态提示**不碰** accent。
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
                // T7：inkFaint → inkMuted（对比度修复）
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
