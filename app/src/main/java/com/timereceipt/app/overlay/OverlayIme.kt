package com.timereceipt.app.overlay

import android.os.Build
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat

/**
 * IME 可见性探测（工单 §七）—— **历史遗留，运行时已不再调用**。
 *
 * ★ 波次 3 · W15（路线 D，2026-12-07 真机 P0）：浮窗**不再承载任何输入控件**
 * （HyperOS / Android 17 实测：TYPE_ACCESSIBILITY_OVERLAY 窗口拿不到 IME 输入，
 * `dumpsys input_method` 的 mServedView 始终是下层 App 的 DecorView）。
 * 于是「键盘没出来 → 给兜底入口」这条降级链**在运行时已下线**，本探测器
 * **没有任何生产调用点**，仅作为历史实现留档。
 *
 * 为什么还留着（而不是删掉）：
 * - 既有单测锁着 [OverlayRules.shouldShowImeFallback] 等纯函数，删文件会连带改动
 *   既有期望（AGENTS 要求既有用例期望一条未改）；
 * - 本文件含 Android 依赖，**不在** JVM 单测覆盖范围内，留档无编译成本。
 *
 * 探测口径（留档）：
 * - API 30+ 用窗口 insets 的 ime() 可见性（最准）；
 * - 更低版本退回 InputMethodManager.isActive()（近似，但够用）。
 */
internal object OverlayIme {

    /** 此刻键盘是否可见。view 为 null 时按「不可见」处理。 */
    fun isVisible(view: View?): Boolean {
        if (view == null) return false
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val insets = runCatching { ViewCompat.getRootWindowInsets(view) }.getOrNull()
            if (insets != null) {
                return runCatching { insets.isVisible(WindowInsetsCompat.Type.ime()) }
                    .getOrDefault(false)
            }
        }
        val imm = runCatching {
            view.context.getSystemService(InputMethodManager::class.java)
        }.getOrNull()
        return runCatching { imm?.isActive == true }.getOrDefault(false)
    }
}
