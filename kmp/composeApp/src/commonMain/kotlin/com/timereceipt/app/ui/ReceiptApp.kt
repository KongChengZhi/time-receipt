package com.timereceipt.app.ui

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.platform.InterceptionRemovalReason
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import kotlinx.coroutines.delay

private val TAB_TITLES = listOf("今日", "商品", "账单")
private val TAB_KINDS = listOf(TabKind.TODAY, TabKind.GOODS, TabKind.BILLS)

/**
 * 主界面骨架：底部三个 Tab（今日 / 商品 / 账单）。
 *
 * 第三轮：M2 Tab 转场（Crossfade 220ms + 纵向 8dp，无横向滑动）；
 * P1-2 指示改墨色 8%（material3 1.4.0 无 indicator 参数，按工单回退）。
 *
 * K4c 移植说明：
 * - 正式版在这里用 ActivityResultLauncher 弹通知授权框；commonMain 没有 Activity，
 *   改为由宿主传入 [onRequestNotification] 回调（Android = ActivityResultLauncher，
 *   iOS = UNUserNotificationCenter，K6 接）；
 * - 正式版在 MainActivity 里每 5 秒 refresh 一次；本轮把刷新循环放进 [LaunchedEffect]，
 *   组件在组合中即刷新，宿主不用管生命周期。
 */
@Composable
fun ReceiptApp(
    vm: MainViewModel,
    onRequestNotification: () -> Unit
) {
    val palette = rememberReceiptPalette()
    var tabIndex by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current

    // K4d：撕票页整屏盖在 Tab 之上（有草稿时不开底部 Tab 栏）。
    // 草稿来源：拦截页「去撕票页写备注」/ 通知「撕票」按钮。
    val creditPage = vm.creditPage
    if (creditPage != null) {
        CreditPage(
            draft = creditPage.draft,
            unitName = vm.state.unitName,
            unitsPerHour = vm.state.unitsPerHour,
            graceMinutes = creditPage.graceMinutes,
            motionEnabled = vm.motionEnabled,
            // 写单走 [CreditActions] 出口：闸门在出口判定，写完还会撤掉提醒通知。
            onWriteCredit = { note, minutes ->
                vm.writeCredit(
                    creditPage.draft,
                    note,
                    minutes,
                    InterceptionRemovalReason.TORN
                )
            },
            onWriteRefund = { minutes ->
                vm.writeRefund(
                    creditPage.draft,
                    minutes,
                    InterceptionRemovalReason.REFUNDED
                )
            },
            onFinished = { vm.closeCreditPage() },
            onPhaseChange = { phase -> vm.setCreditPhase(phase) }
        )
        return
    }

    // 账本由后台服务持续累加，界面需要定时刷新（正式版是 MainActivity 的 5 秒轮询）。
    LaunchedEffect(Unit) {
        while (true) {
            delay(REFRESH_INTERVAL_MS)
            vm.refresh()
        }
    }

    Scaffold(
        containerColor = palette.desk,
        bottomBar = {
            NavigationBar(containerColor = palette.paper) {
                TAB_KINDS.forEachIndexed { index, kind ->
                    val selected = index == tabIndex
                    NavigationBarItem(
                        selected = selected,
                        onClick = {
                            // M2：点当前 Tab（index 未变）不播、不触感
                            if (index != tabIndex) {
                                if (vm.motionEnabled) {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                }
                                tabIndex = index
                            }
                        },
                        colors = NavigationBarItemDefaults.colors(
                            selectedIconColor = palette.ink,
                            selectedTextColor = palette.ink,
                            indicatorColor = palette.ink.copy(alpha = 0.08f),
                            unselectedIconColor = palette.inkMuted,
                            unselectedTextColor = palette.inkMuted
                        ),
                        icon = {
                            TabGlyph(
                                kind = kind,
                                color = if (selected) palette.ink else palette.inkMuted
                            )
                        },
                        label = {
                            Text(
                                text = TAB_TITLES[index],
                                fontSize = 12.sp,
                                color = if (selected) palette.ink else palette.inkMuted
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // P3-d：真实快照还没到时只画中性占位，不先闪一屏 0
            if (!vm.state.dataReady) {
                DataPendingPlaceholder()
            } else {
                TabBody(vm = vm, tabIndex = tabIndex, requestNotification = onRequestNotification)
            }
        }
    }
}

/**
 * Tab 内容区：M2 的 Crossfade 转场 + 三个 Tab 的分发。
 *
 * 拆成独立 composable：数据未就绪时（P3-d）整块不参与组合，
 * 也就不会出现「先画一屏 0、再跳成真值」的中间帧。
 */
@Composable
private fun TabBody(
    vm: MainViewModel,
    tabIndex: Int,
    requestNotification: () -> Unit
) {
    // M2：Crossfade 220ms；新内容 translateY 8dp→0；旧内容 alpha 1→0（Crossfade 自带）
    Crossfade(
        targetState = tabIndex,
        animationSpec = tween(MotionSpec.BASE_MS, easing = FastOutLinearInEasing),
        label = "tabSwitch"
    ) { index ->
        val dy = remember { Animatable(MotionSpec.TAB_DY_DP.toFloat()) }
        LaunchedEffect(Unit) {
            dy.animateTo(0f, tween(MotionSpec.BASE_MS, easing = FastOutLinearInEasing))
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = dy.value.dp.toPx() }
        ) {
            when (TAB_KINDS[index]) {
                TabKind.TODAY -> TodayTab(vm = vm, onRequestNotification = requestNotification)
                TabKind.GOODS -> GoodsTab(vm = vm, onRequestNotification = requestNotification)
                TabKind.BILLS -> BillsTab(vm = vm)
            }
        }
    }
}

/** 界面刷新间隔（毫秒）：账本由后台服务累加，5 秒一次与正式版一致。 */
const val REFRESH_INTERVAL_MS = 5_000L
