package com.timereceipt.app.overlay

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.timereceipt.app.platform.SoftInterceptionRequest
import com.timereceipt.app.platform.SoftRemovalReason
import com.timereceipt.app.ui.ReceiptThemeRoot
import com.timereceipt.app.ui.receipt.InterceptionCard
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong

/**
 * 形态 2 · 软拦截浮窗宿主（无障碍悬浮窗）。
 *
 * ## 窗口规格（规格 §3「软」的定义）
 *
 * - 类型 = `TYPE_ACCESSIBILITY_OVERLAY`：无障碍服务原生豁免，**零新增权限**。
 * - 尺寸 = `WRAP_CONTENT` × `WRAP_CONTENT`（**不是** MATCH_PARENT）：
 *   卡只占内容那么大，底下还是用户的 App。
 * - `FLAG_NOT_TOUCH_MODAL`：卡外点击**穿透**到下面的 App（用户划走即继续用）。
 * - `FLAG_WATCH_OUTSIDE_TOUCH`：卡外点击**本窗口也要收到**（ACTION_OUTSIDE），
 *   才能把「卡外点击」判定为「划走」。
 * - **不设** `FLAG_NOT_FOCUSABLE`：窗口要能显示可点击的「知道了」按钮。
 * - 高度 ≤ 屏幕 40%（[SoftOverlaySpec.maxCardHeightDp]）。
 *
 * ## 「划走」的两种判定
 *
 * 1. 用户点卡外 → ACTION_OUTSIDE → [SoftRemovalReason.DISMISSED] + userInitiated = **true**。
 * 2. 用户点「知道了」→ 同一个原因 + userInitiated = **true**。
 *
 * 无人交互 3 秒后自动淡出：**算「忽略」**——reason 仍用 DISMISSED 作传输用，
 * 但 userInitiated = **false**，服务侧据此**不计入连续划走**（惩罚为零）。
 *
 * ## 线程模型
 *
 * 窗口的增删**只在主线程**做（WindowManager 要求）。
 * 服务侧的业务逻辑跑在自己的单线程上，因此 [show] 把任务投到主线程并同步等结果
 * （上限 [SHOW_TIMEOUT_MS]），超时按「宿主不可用」处理（返回 false，调用方降级）。
 */
class SoftOverlayHost(
    private val context: Context,
    private val windowManager: WindowManager,
    private val mainHandler: Handler = Handler(Looper.getMainLooper())
) {

    /** 浮窗被撤掉的回调。 */
    fun interface Listener {
        /**
         * @param reason 撤掉的原因。
         * @param userInitiated true = 用户划走（点卡外 / 点「知道了」）；
         *   false = 系统自动淡出或服务侧主动撤窗（= 忽略，不计连续划走）。
         */
        fun onRemoved(reason: SoftRemovalReason, userInitiated: Boolean)
    }

    private val lock = Any()

    @Volatile
    private var currentView: View? = null

    @Volatile
    private var currentListener: Listener? = null

    @Volatile
    private var currentRequest: SoftInterceptionRequest? = null

    @Volatile
    private var showing: Boolean = false

    /** show 的代号：每次 show / remove 自增，避免「撤了旧的又冒出一个新的」。 */
    private val showGeneration = AtomicLong(0L)

    /** 当前是否正在显示小票。 */
    val isShowing: Boolean get() = showing

    /**
     * 显示一张软拦截小票。
     *
     * @return true = 已显示；false = 宿主不可用（调用方必须降级）。
     */
    fun show(request: SoftInterceptionRequest, listener: Listener): Boolean {
        verifySpecAgainstFramework()
        val generation = showGeneration.incrementAndGet()
        val latch = CountDownLatch(1)
        var result = false
        val task = Runnable {
            try {
                result = if (generation == showGeneration.get()) {
                    runCatching { showOnMain(request, listener) }.getOrElse {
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
                latch.await(SHOW_TIMEOUT_MS, TimeUnit.MILLISECONDS)
            }.getOrDefault(false)
            if (!finished) {
                showGeneration.incrementAndGet()
                Log.w(TAG, "overlay show timed out after ${SHOW_TIMEOUT_MS}ms")
                return false
            }
        }
        return result
    }

    /**
     * 撤掉小票（幂等；未显示时是空操作）。
     *
     * @param userInitiated true = 用户划走；false = 服务侧主动撤（离开 App / 服务断开等）。
     */
    fun remove(reason: SoftRemovalReason, userInitiated: Boolean) {
        // ★ 2026-12-12：浮窗「自回声」的正解已移到**服务侧**
        //   （SoftInterceptAccessibilityService 用 SystemUiPackages.isSystemUi(pkg, packageName)
        //   忽略自身窗口事件，与形态 1 的 SystemUiWindows 同款）。
        //   宿主侧曾用「挂上后 1.5 秒内忽略 LEFT_MANAGED_APP」兜底，但那个时间窗会
        //   **误吞真实的快速划走**（用户挂上后立刻点卡外）→ 已撤掉。
        showGeneration.incrementAndGet()
        if (!showing && currentView == null) {
            Log.i(TAG, "overlay remove requested reason=$reason (not showing; no-op)")
            return
        }
        val task = Runnable { detachNow(reason, userInitiated) }
        if (Looper.myLooper() == Looper.getMainLooper()) {
            task.run()
        } else {
            mainHandler.post(task)
        }
    }

    // ---- 主线程内部实现 ----

    /** 挂窗口（主线程）。 */
    private fun showOnMain(request: SoftInterceptionRequest, listener: Listener): Boolean {
        // 被新的拦截替换：先撤掉旧窗口。
        detachNow(SoftRemovalReason.REPLACED, userInitiated = false)

        val owners = OverlayViewOwners()
        // 形态 2 **不拦截返回键**（规格 §3 / §9）。
        //
        // 浮窗没有设 FLAG_NOT_FOCUSABLE（要能显示按钮），因此它可能拿到输入焦点；
        // 一旦拿到焦点，返回键会先送到本窗口。ComposeView 是 final（不能继承），
        // 所以用一个 FrameLayout 包一层：它吞下返回键（返回 false = 不处理），
        // 事件就继续往下走 → 下面的 App 照常收到返回键。
        val root = BackPassThroughLayout(context)
        val composeView = ComposeView(context)
        composeView.isFocusable = true
        composeView.isFocusableInTouchMode = true
        // 悬浮窗不是 Activity：Compose 需要的三个视图树属主得自己挂。
        // ★ 2026-12-12 真机修复：属主必须挂在**窗口根视图**（root）上，不能挂 ComposeView。
        //   Compose 查找属主是从**父视图链**往上走的；形态 2 的 ComposeView 外面包了一层
        //   BackPassThroughLayout（为了不吞返回键），属主挂在 ComposeView 上 → Compose 往 root
        //   那一层找不到 → 抛 "ViewTreeLifecycleOwner not found from ...BackPassThroughLayout"。
        //   1.0.0 没有这层包装（ComposeView 本身就是根视图），所以挂在 ComposeView 上是对的。
        //   修法：三个属主都挂到 root 上（root 是窗口的直接根视图）。
        root.setViewTreeLifecycleOwner(owners)
        root.setViewTreeSavedStateRegistryOwner(owners)
        root.setViewTreeViewModelStoreOwner(owners)
        composeView.setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnDetachedFromWindow)
        composeView.setContent {
            ReceiptThemeRoot {
                InterceptionCard(
                    content = request.content,
                    appLabel = request.appLabel,
                    maxHeightDp = SoftOverlaySpec.maxCardHeightDp(screenHeightDp()),
                    onDismiss = {
                        // 「知道了」按钮 = 用户划走。
                        detachNow(SoftRemovalReason.DISMISSED, userInitiated = true)
                    }
                )
            }
        }
        // 卡外点击 = 用户划走（FLAG_NOT_TOUCH_MODAL 让点击穿透到下面的 App，
        // FLAG_WATCH_OUTSIDE_TOUCH 让本窗口也收到 ACTION_OUTSIDE）。
        // 监听挂在**窗口根视图**上：ACTION_OUTSIDE 是发给窗口根视图的。
        root.setOnTouchListener { _, event ->
            if (event.action == MotionEvent.ACTION_OUTSIDE) {
                detachNow(SoftRemovalReason.DISMISSED, userInitiated = true)
                true
            } else {
                false
            }
        }
        root.addView(
            composeView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        return try {
            // 属主必须先 attach：窗口一挂上 Compose 就可能创建组合并读 SavedStateRegistry。
            owners.onAttach()
            windowManager.addView(root, buildParams())
            synchronized(lock) {
                currentView = root
                currentListener = listener
                currentRequest = request
            }
            showing = true
            // 无人交互 3 秒后自动淡出（= 忽略，不计连续划走）。
            mainHandler.postDelayed(
                { fadeOutAndDetach() },
                SoftOverlaySpec.AUTO_FADE_MS
            )
            Log.i(TAG, "overlay added pkg=${request.appId}")
            // 量一下卡片实际有多大（真机取证用：窗口尺寸对不上就是没组合起来）。
            root.post {
                Log.i(
                    TAG,
                    "overlay measured w=${root.width} h=${root.height} " +
                        "cardW=${composeView.width} cardH=${composeView.height}"
                )
            }
            true
        } catch (t: Throwable) {
            // ★ 把「窗口类型被拒」这件事说清楚：下次看日志不用再猜。
            //   最常见的两类：
            //     1) 窗口类型写错（不是 TYPE_ACCESSIBILITY_OVERLAY）→ 系统按 alert window
            //        要求 SYSTEM_ALERT_WINDOW 权限 → 「permission denied for window type N」。
            //     2) WindowManager 不是**服务实例**拿的 → 没有无障碍服务的窗口 token
            //        → 同样被拒（token 归属判定）。
            Log.e(
                TAG,
                "overlay addView failed; host unavailable. " +
                    "windowType=" + SoftOverlaySpec.TYPE_ACCESSIBILITY_OVERLAY +
                    " (TYPE_ACCESSIBILITY_OVERLAY should be 2032) " +
                    "flags=" + SoftOverlaySpec.FLAGS +
                    " pkg=" + request.appId,
                t
            )
            owners.onDetach()
            false
        }
    }

    /** 自动淡出（= 忽略）。 */
    private fun fadeOutAndDetach() {
        val view = currentView ?: return
        view.animate()
            .alpha(0f)
            .setDuration(SoftOverlaySpec.FADE_DURATION_MS)
            .withEndAction { detachNow(SoftRemovalReason.DISMISSED, userInitiated = false) }
            .start()
        // 动画回调可能因为视图被提前摘掉而不触发 → 兜底再撤一次（detachNow 幂等）。
        mainHandler.postDelayed(
            { detachNow(SoftRemovalReason.DISMISSED, userInitiated = false) },
            SoftOverlaySpec.FADE_DURATION_MS + 200L
        )
    }

    /** 撤窗口（主线程，幂等）。 */
    private fun detachNow(reason: SoftRemovalReason, userInitiated: Boolean) {
        val view: View?
        val listener: Listener?
        val request: SoftInterceptionRequest?
        synchronized(lock) {
            view = currentView
            listener = currentListener
            request = currentRequest
            currentView = null
            currentListener = null
            currentRequest = null
        }
        showing = false
        if (view != null) {
            runCatching { windowManager.removeViewImmediate(view) }
                .onFailure { Log.w(TAG, "overlay removeView failed", it) }
        }
        if (listener != null && request != null) {
            Log.i(TAG, "overlay detached reason=$reason userInitiated=$userInitiated")
            listener.onRemoved(reason, userInitiated)
        }
    }

    /** 窗口参数（规格 §3）。 */
    private fun buildParams(): WindowManager.LayoutParams {
        val params = WindowManager.LayoutParams(
            SoftOverlaySpec.WRAP_CONTENT,
            SoftOverlaySpec.WRAP_CONTENT,
            SoftOverlaySpec.TYPE_ACCESSIBILITY_OVERLAY,
            // FLAG_NOT_TOUCH_MODAL（卡外点击穿透）
            // + FLAG_WATCH_OUTSIDE_TOUCH（卡外点击本窗口也收到 → 判为划走）
            // + FLAG_LAYOUT_IN_SCREEN
            // 故意**不加** FLAG_NOT_FOCUSABLE：要能显示可点击的按钮。
            SoftOverlaySpec.FLAGS,
            SoftOverlaySpec.PIXEL_FORMAT_TRANSLUCENT
        )
        // = Gravity.TOP or Gravity.CENTER_HORIZONTAL：卡片顶部居中
        params.gravity = SoftOverlaySpec.GRAVITY_TOP_CENTER
        params.y = (SoftOverlaySpec.TOP_OFFSET_DP * density()).toInt()
        params.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
        return params
    }

    /** 屏幕高度（dp）。 */
    private fun screenHeightDp(): Int =
        (context.resources.displayMetrics.heightPixels / density()).toInt().coerceAtLeast(1)

    private fun density(): Float = context.resources.displayMetrics.density.coerceAtLeast(0.1f)

    /**
     * 常量自检：字面量常量与 framework 常量对不上时**打日志报警**（不崩）。
     *
     * [SoftOverlaySpec] 刻意不 import android.view.WindowManager（为了能单测），
     * 这里补一次对照，防止日后常量漂移。
     */
    private fun verifySpecAgainstFramework() {
        if (WindowManager.LayoutParams.WRAP_CONTENT != SoftOverlaySpec.WRAP_CONTENT ||
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY != SoftOverlaySpec.TYPE_ACCESSIBILITY_OVERLAY ||
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL != SoftOverlaySpec.FLAG_NOT_TOUCH_MODAL ||
            WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH != SoftOverlaySpec.FLAG_WATCH_OUTSIDE_TOUCH ||
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN != SoftOverlaySpec.FLAG_LAYOUT_IN_SCREEN ||
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE != SoftOverlaySpec.FLAG_NOT_FOCUSABLE ||
            (Gravity.TOP or Gravity.CENTER_HORIZONTAL) != SoftOverlaySpec.GRAVITY_TOP_CENTER
        ) {
            Log.e(TAG, "SoftOverlaySpec constants drifted from framework values")
        }
    }

    /**
     * 窗口根视图：**不消费返回键**。
     *
     * 浮窗可能拿到输入焦点（没设 FLAG_NOT_FOCUSABLE，因为要能显示按钮），
     * 一旦拿到焦点，返回键会先送到本窗口。返回 false 表示「本窗口不处理」，
     * 事件继续往下走 → 下面的 App 照常收到返回键（形态 2 不拦截返回键）。
     */
    private class BackPassThroughLayout(context: Context) : FrameLayout(context) {
        override fun dispatchKeyEvent(event: KeyEvent): Boolean {
            if (event.keyCode == KeyEvent.KEYCODE_BACK) return false
            return super.dispatchKeyEvent(event)
        }
    }

    companion object {
        private const val TAG = "SoftOverlayHost"

        /** show 从后台线程调用时等待主线程挂窗的上限（毫秒）。 */
        const val SHOW_TIMEOUT_MS: Long = 800L
    }
}
