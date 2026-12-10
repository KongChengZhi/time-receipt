package com.timereceipt.app.overlay

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.timereceipt.app.R
import com.timereceipt.app.ui.ReceiptThemeRoot
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 无障碍悬浮窗宿主（工单 §四 / §七）。
 *
 * 窗口规格（**逐条对应工单**）：
 * - 类型 = [WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY]：
 *   无障碍服务原生豁免，**零新增权限**（不需要 SYSTEM_ALERT_WINDOW）。
 * - 尺寸 = 全屏 MATCH_PARENT × MATCH_PARENT：卡外点击被窗口吞掉，
 *   不会落到被管控 App —— 这正是「硬拦截」的前提。
 *   ★ 因此**绝不能**设 FLAG_NOT_TOUCH_MODAL。
 * - **不设** FLAG_NOT_FOCUSABLE：窗口必须能拿到输入焦点，否则 IME 不工作。
 * - softInputMode = SOFT_INPUT_ADJUST_NOTHING：悬浮窗没有 resize 语义。
 *
 * 线程模型：窗口的增删**只在主线程**做（WindowManager 要求）。
 * 服务侧的业务逻辑跑在单后台线程上，因此 [show] 把任务投到主线程并同步等结果，
 * [remove] 只投递不等待（撤窗不需要立刻完成，但必须幂等）。
 *
 * 降级：addView 抛异常（部分 ROM 禁止无障碍悬浮窗）→ [show] 返回 false，
 * 调用方**必须**降级发通知（[OverlayRules.shouldFallbackToNotification]）。
 *
 * ★ 阻塞上限（波次 2 复核 P2-2）：[show] 从后台线程调用时会等主线程挂窗，
 * 等待上限是 [OverlayRules.OVERLAY_SHOW_TIMEOUT_MS]（800ms < 1s），
 * 超时按「宿主不可用」处理（降级发通知）。服务侧所有业务逻辑都跑在同一条
 * worker 线程上，阻塞超过 1 秒会让整条提醒链停摆。
 */
class AccessibilityOverlayHost(
    private val context: Context,
    private val windowManager: WindowManager,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) : OverlayHost {

    /** 主线程上当前挂着的窗口 / 回调 / 属主。 */
    private val lock = Any()

    @Volatile
    private var currentView: View? = null

    @Volatile
    private var currentEvents: OverlayEvents? = null

    @Volatile
    private var currentOwners: OverlayViewOwners? = null

    /**
     * 当前窗口的**备注框桥**（W17）。
     *
     * 用途：撤窗时解绑 EditText（不持有已死的 View）；attach 之后由宿主
     * 显式请求 Android 焦点并唤起 IME（正解的入口）。
     */
    @Volatile
    private var currentNoteField: OverlayNoteField? = null

    /**
     * show 的代号：每次 show / remove 都自增。
     *
     * 用途：show 投到主线程后如果主线程迟迟不执行，调用方会超时并放弃；
     * 这时把代号自增，pending 的 show 任务执行时会发现代号已变 → 不再挂窗口，
     * 避免「超时后窗口姗姗来迟」和「超时后又补发通知」同时发生。
     */
    private val showGeneration = AtomicLong(0L)

    @Volatile
    private var showing = false

    override val isShowing: Boolean get() = showing

    /**
     * 显示拦截页。
     *
     * @return true = 窗口已挂上；false = 宿主不可用（调用方必须降级发通知）。
     */
    override fun show(request: OverlayRequest, events: OverlayEvents): Boolean {
        val generation = showGeneration.incrementAndGet()
        val latch = CountDownLatch(1)
        var result = false
        val task = Runnable {
            try {
                result = if (generation == showGeneration.get()) {
                    runCatching { showOnMain(request, events) }.getOrElse {
                        Log.e(TAG, "overlay show failed", it)
                        false
                    }
                } else {
                    Log.i(TAG, "overlay show superseded; skipped")
                    false
                }
            } finally {
                latch.countDown()
            }
        }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
            val finished = runCatching {
                latch.await(OverlayRules.OVERLAY_SHOW_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
            if (!finished) {
                // 作废这次 show：主线程任务执行时会发现代号已变，直接跳过
                showGeneration.incrementAndGet()
                Log.w(TAG, "overlay show timed out after ${OverlayRules.OVERLAY_SHOW_TIMEOUT_MS}ms")
                return false
            }
        }
        return result
    }

    /**
     * 移除窗口（幂等；窗口未显示时是空操作）。
     *
     * 立即把 [isShowing] 置 false（返回键立刻不再被消费），
     * 真正的 removeView 投到主线程执行。
     */
    override fun remove(reason: OverlayRules.RemovalReason) {
        // 作废尚未执行的 show，防止「撤了旧的、又冒出一个新的」
        showGeneration.incrementAndGet()
        val had = showing
        showing = false
        // ★ 波次 3 · W14（④ 可观测性）：撤窗必须留痕 —— 真机上要能分辨「谁撤的窗口」
        if (!had && currentView == null) {
            Log.i(TAG, "overlay remove requested reason=$reason (not showing; no-op)")
            return
        }
        Log.i(TAG, "overlay remove requested reason=$reason showing=$had")
        val task = Runnable { detachOnMain(reason) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    // ---- 主线程内部实现 ----

    /** 挂窗口（主线程）。 */
    private fun showOnMain(request: OverlayRequest, events: OverlayEvents): Boolean {
        // 被新提醒替换：先撤掉旧窗口（旧窗口不写单、不放行）
        detachOnMain(OverlayRules.RemovalReason.REPLACED)

        val owners = OverlayViewOwners()
        // ★ 波次 3 · W17：备注框的 Android 焦点 / IME 桥（浮窗与票面共享同一个）
        val noteField = OverlayNoteField()
        val themed = ContextThemeWrapper(context, R.style.Theme_TimeReceipt)
        val composeView = ComposeView(themed)
        // ★ 波次 3 · W14：窗口必须能拿焦点，**视图树里也得有可聚焦的根视图**，
        //   否则 Compose 的焦点系统（focusRequester / focusProperties）拿不到焦点。
        // ★ 波次 3 · W15（路线 D）：浮窗**不再承载任何输入控件**，
        //   但焦点顺序（赊账时长 → 撕票 → 退货）仍按无障碍要求保留。
        composeView.isFocusable = true
        composeView.isFocusableInTouchMode = true
        // 悬浮窗不是 Activity：Compose 需要的三个视图树属主得自己挂
        composeView.setViewTreeLifecycleOwner(owners)
        composeView.setViewTreeSavedStateRegistryOwner(owners)
        composeView.setViewTreeViewModelStoreOwner(owners)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.setContent {
            ReceiptThemeRoot {
                OverlayTicket(
                    request = request,
                    screenHeightDp = screenHeightDp(),
                    noteField = noteField,
                    // ★ 波次 3 · W17：浮窗内直接撕票（写 CREDIT 单 + 设宽限 + 撤通知 +
                    //   撤窗），用户**留在被管控 App**（不跳任何界面）。
                    onTearInOverlay = { note, minutes -> events.onTorn(request, note, minutes) },
                    // ★ 路线 D：浮窗只做决策，「撕票」= 去撕票页写备注并赊账。
                    //   撤窗 / 起撕票页 / 发兜底通知的顺序由服务按固定顺序执行
                    //   （service/OverlayServiceRules.tearToNotePageSteps），
                    //   宿主不自己撤窗。
                    onTearToNotePage = { minutes -> events.onTearToNotePage(request, minutes) },
                    onRefund = { events.onRefunded(request) }
                )
            }
        }

        return try {
            // 属主必须**先** attach：窗口一挂上 Compose 就可能创建组合并读 SavedStateRegistry，
            // 而 performRestore 之前用它会抛 IllegalStateException。
            owners.onAttach()
            windowManager.addView(composeView, buildParams())
            synchronized(lock) {
                currentView = composeView
                currentEvents = events
                currentOwners = owners
                currentNoteField = noteField
            }
            // ★ 波次 3 · W17（正解）：**addView 之后**（主线程）显式把 Android 焦点
            //   交给备注框的原生 EditText，并唤起 IME。
            //   IME 服务端靠 mCurRootView.getCurrentFocusedView() 选输入目标
            //   （Android View 焦点系统）—— Compose 的 focusRequester 不调用
            //   View.requestFocus()，所以必须在这里显式调用。
            //   焦点请求用 post{}：确保发生在 EditText attach 之后。
            composeView.post { noteField.requestFocusAfterAttach() }
            showing = true
            Log.i(TAG, "overlay added pkg=${request.pkg} trigger=${request.trigger}")
            true
        } catch (t: Throwable) {
            Log.e(TAG, "overlay addView failed; caller must fall back to notification", t)
            owners.onDetach()
            false
        }
    }

    /** 撤窗口（主线程）。 */
    private fun detachOnMain(reason: OverlayRules.RemovalReason) {
        val view: View?
        val events: OverlayEvents?
        val owners: OverlayViewOwners?
        val noteField: OverlayNoteField?
        synchronized(lock) {
            view = currentView
            events = currentEvents
            owners = currentOwners
            noteField = currentNoteField
            currentView = null
            currentEvents = null
            currentOwners = null
            currentNoteField = null
        }
        // 不再持有已死的 EditText
        noteField?.detach()
        showing = false
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { Log.w(TAG, "overlay removeView failed", it) }
        }
        owners?.onDetach()
        // ★ 波次 3 · W14（④ 可观测性）：撤窗落地日志（覆盖全部 RemovalReason：
        //   LEFT_MANAGED_APP / SCREEN_OFF / SCREEN_INACTIVE / SERVICE_DISCONNECTED /
        //   TORN / REFUNDED / HOME / REPLACED / NOTE_FALLBACK / MASTER_OFF）
        Log.i(TAG, "overlay detached reason=$reason")
        // 窗口撤掉了，通知调用方（撕票 / 退货的副作用由调用方自己写单）
        events?.onDismissed(reason)
    }

    /** 窗口参数（工单 §四）。 */
    private fun buildParams(): WindowManager.LayoutParams {
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            // ★ 不加 FLAG_NOT_TOUCH_MODAL（卡外点击要吞掉），
            //   不加 FLAG_NOT_FOCUSABLE（窗口必须能拿焦点，IME 才工作）
            //
            // ★ 波次 3 · W14（2026-12-07 真机 P0）：加 FLAG_ALT_FOCUSABLE_IM
            //   ——「即使窗口没有输入焦点也允许接收 IME 输入」的标准标志
            //   （SystemUI 的悬浮键盘用的就是它；API 26 起公开，本项目 minSdk 26）。
            // ★ 波次 3 · W15（路线 D）：浮窗**不再有输入控件**，该标志此时不再承载
            //   任何功能（真机已证伪 IME 通路）；为避免改动已真机验证过的窗口标志
            //   组合，本轮**保留**它，只在这里注明它已失效。
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_ALT_FOCUSABLE_IM,
            PixelFormat.TRANSLUCENT
        )
        params.gravity = Gravity.TOP or Gravity.START
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            // R3：避免被刘海屏裁切
            params.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        }
        return params
    }

    /** 屏幕高度（dp），用于票面卡片的定位与最大高度。 */
    private fun screenHeightDp(): Int {
        val dm = context.resources.displayMetrics
        return (dm.heightPixels / dm.density).toInt().coerceAtLeast(1)
    }

    companion object {
        private const val TAG = "TimeReceiptOverlay"
    }
}
