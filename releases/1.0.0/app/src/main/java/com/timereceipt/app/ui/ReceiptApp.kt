package com.timereceipt.app.ui

import android.Manifest
import android.os.Build
import android.provider.Settings as SystemSettings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.ActivityCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.LifecycleEventObserver
import com.timereceipt.app.ui.receipt.MotionSpec
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

private val TAB_TITLES = listOf("今日", "商品", "账单")
private val TAB_KINDS = listOf(TabKind.TODAY, TabKind.GOODS, TabKind.BILLS)

/**
 * 主界面骨架：底部三个 Tab（今日 / 商品 / 账单）。
 * 第三轮：M2 Tab 转场（Crossfade 220ms + 纵向 8dp，无横向滑动）；
 * P1-2 指示改墨色 8%（V5 实测 material3 1.4.0 无 indicator 参数，按工单回退）；
 * Q7 动效开关在 ON_RESUME 读系统 ANIMATOR_DURATION_SCALE（不碰 MainActivity）。
 */
@Composable
fun TimeReceiptRoot(vm: MainViewModel) {
    val palette = rememberReceiptPalette()
    var tabIndex by remember { mutableIntStateOf(0) }
    val haptic = LocalHapticFeedback.current
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    // Q7：每次 ON_RESUME 读一次系统动画缩放（用户可能在系统设置里改）
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.updateMotionEnabled(
                    MotionSpec.motionEnabled(
                        SystemSettings.Global.getFloat(
                            context.contentResolver,
                            SystemSettings.Global.ANIMATOR_DURATION_SCALE,
                            1f
                        )
                    )
                )
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // A1：授权被拒时判断系统是否还会再弹框；不再弹框 = 永久拒绝，之后改跳系统通知设置页。
    val currentContext by rememberUpdatedState(context)
    val notificationLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            vm.onNotificationPermissionResult(true)
        } else {
            val activity = PermissionSupport.findActivity(currentContext)
            val canAskAgain = activity != null && ActivityCompat.shouldShowRequestPermissionRationale(
                activity,
                Manifest.permission.POST_NOTIFICATIONS
            )
            vm.onNotificationPermissionDenied(canAskAgain)
        }
    }

    val requestNotification: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            vm.onNotificationPermissionResult(true)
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
                TabBody(vm = vm, tabIndex = tabIndex, requestNotification = requestNotification)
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
