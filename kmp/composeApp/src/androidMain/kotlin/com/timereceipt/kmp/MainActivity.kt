package com.timereceipt.kmp

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import com.timereceipt.app.data.SharedPrefsStore
import com.timereceipt.app.data.ledgerOf
import com.timereceipt.app.data.runtimeStateOf
import com.timereceipt.app.data.settingsOf
import com.timereceipt.app.platform.AndroidIconPort
import com.timereceipt.app.platform.AndroidOnboardingPort
import com.timereceipt.app.platform.AndroidPermissionPort
import com.timereceipt.app.platform.AndroidServiceHealthPort
import com.timereceipt.app.platform.AndroidUsageStatsPort
import com.timereceipt.app.platform.AppPorts
import com.timereceipt.app.platform.AndroidPlatformContext
import com.timereceipt.app.platform.Platform
import com.timereceipt.app.platform.PlatformInit
import com.timereceipt.app.platform.androidMotionEnabled
import com.timereceipt.app.ui.CreditPhase
import com.timereceipt.app.ui.MainViewModel
import com.timereceipt.app.ui.ReceiptApp
import com.timereceipt.app.ui.ReceiptThemeRoot
import com.timereceipt.app.ui.soft.SoftApp
import com.timereceipt.app.ui.soft.SoftViewModel

/**
 * KMP Android 宿主 Activity（**形态 2 · 软拦截 + 计划记录**）。
 *
 * 装配顺序（**都必须在 setContent 之前**）：
 * 1. [AndroidPlatformContext.init]：把 applicationContext 交给平台层
 *    （PackageManager / NotificationManager 需要它）。
 * 2. [PlatformInit.initialize]：把本地时区偏移写进单据号 / 时钟 / 票尾落款。
 * 3. 组装数据层（Settings / Ledger / RuntimeState）与平台接缝（[AppPorts]），
 *    构造 [SoftViewModel]，再 setContent 画 [SoftApp]。
 *
 * ## 数据同源（关键）
 *
 * [SoftViewModel] 拿到的 store 与无障碍服务
 * （com.timereceipt.app.service.SoftInterceptAccessibilityService）**是同一份数据**：
 * 两边都用 [SharedPrefsStore] 打开 time_receipt_prefs 这个 SharedPreferences 文件。
 * 计划、进入次数、连续划走计数、干预事件因此在「界面」与「后台服务」之间同源。
 *
 * ## 形态 1 的残留
 *
 * 形态 1（记账 / 欠条 / 时长统计）的装配代码**本轮不删**（AGENTS 规则 2），
 * 但**不再作为主界面**：setContent 画的是 [SoftApp]。
 * 形态 1 的 ReminderCoordinator 装配**已摘掉**——它按形态 1 的 Policy 弹硬拦截并写欠条，
 * 与形态 2「不记账、不写欠条」冲突。
 */
class MainActivity : ComponentActivity() {

    /** 通知授权弹框的回调（拿到结果后转给 ViewModel）。 */
    private var pendingNotificationResult: ((Boolean) -> Unit)? = null

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val callback = pendingNotificationResult
        pendingNotificationResult = null
        callback?.invoke(granted)
    }

    /** 形态 2 的主界面状态持有者。 */
    private var softViewModel: SoftViewModel? = null

    /**
     * 形态 1 的状态持有者（**保留但不再作为主界面**，等批次三统一清理）。
     */
    private var viewModel: MainViewModel? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // 1) 平台层拿到 Context
        AndroidPlatformContext.init(this)

        // 2) 注入本地时区（东八区 = 480），必须在 setContent 之前
        PlatformInit.initialize()

        // 3) 组装数据层与平台接缝
        val appContext = applicationContext
        val services = Platform.services()
        val ports = AppPorts(
            permissions = AndroidPermissionPort(appContext),
            onboarding = AndroidOnboardingPort(appContext),
            serviceHealth = AndroidServiceHealthPort(runtimeStateOf(appContext)),
            usageStats = AndroidUsageStatsPort(appContext),
            icons = AndroidIconPort(services.appCatalog),
            systemMotionEnabled = { androidMotionEnabled(appContext) }
        )

        // 4) 形态 2 的 ViewModel。
        //    ★ store 必须与无障碍服务同源：两边都用 SharedPrefsStore 打开
        //    time_receipt_prefs，这样计划 / 计数 / 干预事件是同一份数据。
        val softVm = SoftViewModel(
            settings = settingsOf(appContext),
            store = SharedPrefsStore(appContext),
            catalog = services.appCatalog,
            ports = ports,
            clock = services.clock
        )
        softViewModel = softVm

        // 5) 形态 1 的装配**保留但不启用**（规则 2：本轮不删代码）。
        //    ⚠️ 这里**刻意不挂 ReminderCoordinator**：它会按形态 1 的 Policy 弹硬拦截、
        //    写欠条、记账，与形态 2「不统计时长、不记账、不写欠条」冲突。
        val vm = MainViewModel(
            settings = settingsOf(appContext),
            ledger = ledgerOf(appContext),
            catalog = services.appCatalog,
            ports = ports,
            clock = services.clock
        )
        viewModel = vm

        setContent {
            ReceiptThemeRoot {
                // 撕票页开着时接管返回键：动效期间**吞掉**（单据已落盘，不许半路退出），
                // 空闲时返回 = 关闭撕票页。
                // （形态 2 不画 ReceiptApp，这里的 creditPage 恒为 null，BackHandler 自然不生效。）
                BackHandler(enabled = vm.creditPage != null) {
                    if (vm.creditPhase != CreditPhase.MOTION) {
                        vm.closeCreditPage()
                    }
                }
                // ★ 形态 2 主界面：计划 / 今天 / 设置。
                SoftApp(
                    vm = softVm,
                    onRequestNotification = { requestSoftNotificationPermission(softVm) }
                )
            }
        }
    }

    /**
     * 发起通知授权（Android 13+ 需要运行时权限）。
     *
     * 被拒时用 Activity.shouldShowRequestPermissionRationale 判断系统还会不会再弹：
     * false = 永久拒绝（只能去系统设置里开），写进端口的持久化标记。
     */
    private fun requestNotificationPermission(vm: MainViewModel) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            vm.onNotificationPermissionResult(granted = true, canAskAgain = true)
            return
        }
        pendingNotificationResult = { granted ->
            val canAskAgain = granted ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            vm.onNotificationPermissionResult(granted = granted, canAskAgain = canAskAgain)
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    /**
     * 形态 2 的通知授权请求（与形态 1 同一条系统权限通道，回调落到 [SoftViewModel]）。
     */
    private fun requestSoftNotificationPermission(vm: SoftViewModel) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
            vm.onNotificationPermissionResult(granted = true, canAskAgain = true)
            return
        }
        pendingNotificationResult = { granted ->
            val canAskAgain = granted ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            vm.onNotificationPermissionResult(granted = granted, canAskAgain = canAskAgain)
        }
        notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    override fun onDestroy() {
        super.onDestroy()
        softViewModel?.dispose()
        softViewModel = null
        viewModel?.dispose()
        viewModel = null
    }
}
