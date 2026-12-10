package com.timereceipt.app

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.timereceipt.app.data.AppCatalog
import com.timereceipt.app.data.Ledger
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.notify.NotificationFactory
import com.timereceipt.app.notify.ReminderControl
import com.timereceipt.app.service.HomeAction
import com.timereceipt.app.service.HomeRules

/**
 * 退货广播（规格 §9、§11，T4）。
 *
 * - ACTION_REFUND：写 REFUND 单（minutes=0、dueUnits=0、note=""，Ledger 只让
 *   refunds+1、不进 receipts 列表）→ 停止强提醒重发 → 取消通知 → 回桌面。
 *
 * 2026-12-06：BOOT_COMPLETED 分支已移除（审计 A3：开机日结功能冗余——
 * Ledger.today() 跨日自动翻篇、归档清理在无障碍服务连接时也会做，
 * 无障碍服务由系统自动恢复）。root 已同步删掉 Manifest 里的
 * RECEIVE_BOOT_COMPLETED 权限与本接收器的 BOOT filter。
 *
 * 回桌面（2026-12-06 改，审计 A4.4 / E 段）：**不再**自己后台 startActivity(HOME)。
 * 后台发 HOME 会被 MIUI / HyperOS 的「后台弹出界面」（MIUIOP 10021）静默拦截
 * （logcat：ActivityTaskManager: Abort background activity starts），
 * 表现是「退货单已写入、通知已取消，但人还留在被刷的 App 里」。
 * 现在改由无障碍服务通过 [HomeAction] 通道执行 performGlobalAction(GLOBAL_ACTION_HOME)：
 * 零新增权限，不受后台启动限制（BAL），也不受 MIUI 10021 拦截。
 * 服务未连接或通道调用失败时**回退**到旧路径（后台 startActivity(HOME)），
 * 决策逻辑见纯函数 [HomeRules]。
 */
class RefundReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        when (intent.action) {
            NotificationFactory.ACTION_REFUND -> handleRefund(app, intent)
            else -> Log.w(TAG, "ignored broadcast action=${intent.action}")
        }
    }

    private fun handleRefund(app: Context, intent: Intent) {
        val pkg = intent.getStringExtra(NotificationFactory.EXTRA_PKG)
        if (pkg.isNullOrBlank()) {
            Log.w(TAG, "refund missing pkg extra; ignored")
            return
        }
        val trigger = runCatching {
            TriggerType.valueOf(intent.getStringExtra(NotificationFactory.EXTRA_TRIGGER) ?: "")
        }.getOrDefault(TriggerType.OPEN_APP)
        val notifId = intent.getIntExtra(
            NotificationFactory.EXTRA_NOTIF_ID,
            NotificationFactory.NOTIF_ID
        )
        val now = System.currentTimeMillis()
        val written = runCatching {
            Ledger(app).addReceipt(
                Receipt(
                    id = now,
                    timestamp = now,
                    pkg = pkg,
                    appLabel = AppCatalog(app).labelOf(pkg),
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
            return
        }
        ReminderControl.notifyHandled(notifId)
        app.getSystemService(NotificationManager::class.java).cancel(notifId)
        Log.i(TAG, "refund written pkg=$pkg trigger=$trigger notifId=$notifId")

        goHome(app, refundWritten = true)
    }

    /**
     * 回桌面：优先走无障碍服务的全局动作通道，失败再回退到旧的后台 HOME Intent。
     *
     * @param refundWritten 退货单是否已成功写入；没写成功就不该把人踢回桌面
     *                      （用户会以为退货已完成，实际没有记录）
     */
    private fun goHome(app: Context, refundWritten: Boolean) {
        if (!HomeRules.shouldGoHome(refundWritten)) {
            Log.w(TAG, "refund not written; skip go home")
            return
        }

        // 1) 首选：无障碍服务通道（performGlobalAction，不受 BAL / MIUI 10021 拦截）
        if (HomeAction.isAvailable()) {
            val outcome = runCatching { HomeAction.request() }
                .fold(
                    onSuccess = { if (it) HomeRules.ServiceOutcome.SUCCEEDED else HomeRules.ServiceOutcome.REJECTED },
                    onFailure = {
                        Log.e(TAG, "home service action failed", it)
                        HomeRules.ServiceOutcome.ERROR
                    }
                )
            val route = HomeRules.afterService(outcome)
            if (route == HomeRules.Route.VIA_SERVICE) {
                Log.i(TAG, "go home via accessibility service")
                return
            }
            Log.w(TAG, "home service route not taken ($outcome); falling back")
        } else {
            Log.w(TAG, "accessibility service not connected; falling back to background HOME")
        }

        // 2) 回退：旧行为——后台 startActivity(HOME)。可能被厂商拦截，但保留兜底。
        val home = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_HOME)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val started = runCatching { app.startActivity(home) }
            .fold(
                onSuccess = { true },
                onFailure = {
                    Log.e(TAG, "start HOME failed", it)
                    false
                }
            )
        val route = HomeRules.afterBackgroundIntent(started)
        if (route == HomeRules.Route.LOG_ONLY) {
            Log.e(TAG, "go home failed on both routes (service + background intent)")
        } else {
            Log.i(TAG, "go home via background intent")
        }
    }

    companion object {
        private const val TAG = "TimeReceipt"
    }
}
