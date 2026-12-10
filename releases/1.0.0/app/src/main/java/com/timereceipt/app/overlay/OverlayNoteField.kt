package com.timereceipt.app.overlay

import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.EditText

/**
 * 浮窗备注框的 **Android 焦点 / IME 桥**（波次 3 · W17）。
 *
 * ★ 为什么必须有这个类（真机根因）
 *
 * IME 服务端通过 mCurRootView.getCurrentFocusedView() 选输入目标，
 * 走的是 **Android View 焦点系统**。Compose 的 focusRequester 只改
 * Compose 内部焦点，**不调用 View.requestFocus()** → IME 在浮窗里
 * 找不到任何原生可编辑 View → 不 startInput → 键盘不弹。
 *
 * 所以这里做三件事（顺序即正确性）：
 *
 * 1. **attach 之后**显式 requestFocus()（拿到 Android 焦点）；
 * 2. 紧接着 InputMethodManager.showSoftInput(editText, 0)（唤起 IME）；
 * 3. 用户点备注区时把 Android 焦点**转回**这个 EditText 并再次 showSoftInput。
 *
 * 全程用 post{} / postDelayed{}：View.post 在未 attach 时会排队，
 * attach 后才执行 → 保证「焦点请求发生在 attach 之后」。
 */
internal class OverlayNoteField {

    /** 票面里的原生 EditText（Compose 的 AndroidView 承载）。 */
    @Volatile
    private var editText: EditText? = null

    /** 主线程 handler：post{} 保证在主线程、attach 之后执行。 */
    private val mainHandler = Handler(Looper.getMainLooper())

    /** 文本变化回传（→ Compose 状态）。 */
    @Volatile
    var onTextChanged: ((String) -> Unit)? = null

    /** Android 焦点变化回传（→ Compose 状态，用于 IME 降级判定）。 */
    @Volatile
    var onFocusChanged: ((Boolean) -> Unit)? = null

    /**
     * **IME 明确拒绝服务本浮窗** 时的回传（→ Compose 立刻切到「去撕票页写备注」形态）。
     *
     * root 代改（2026-12-07 真机）：HyperOS 的 IME 层只服务 Activity 窗口，
     * `showSoftInput` 会直接返回 false 并打 "is not served"。
     * 这个 false 就是**硬证据**——不必再等 1.5 秒轮询探测，应当立刻降级，
     * 否则用户会看到一个点不动的输入框（假 affordance）。
     */
    @Volatile
    var onImeRejected: (() -> Unit)? = null

    /** 绑定 EditText（AndroidView 创建时调用）。 */
    fun attach(view: EditText) {
        editText = view
    }

    /** 解绑（撤窗时调用，避免持有已死的 View）。 */
    fun detach() {
        editText = null
    }

    /** 当前是否持有 Android 焦点。 */
    fun hasFocus(): Boolean = editText?.hasFocus() == true

    /** 此刻键盘是否可见（复用 OverlayIme 的探测口径）。 */
    fun isImeVisible(): Boolean = OverlayIme.isVisible(editText)

    /**
     * 显式拿到 Android 焦点并唤起 IME —— **正解的入口**。
     *
     * 调用时机：浮窗 addView 之后（attach 之后）、用户点备注区时。
     *
     * @return 是否成功拿到焦点
     */
    fun focusAndShowIme(): Boolean {
        val view = editText ?: return false
        val focused = runCatching { view.requestFocus() }.getOrDefault(false)
        showIme(view, focused)
        return focused
    }

    /** 只唤起 IME（不再抢焦点）：用户已经点到 EditText 时用。 */
    fun showIme(): Boolean {
        val view = editText ?: return false
        showIme(view, view.hasFocus())
        return true
    }

    /**
     * attach 之后的焦点请求（宿主在 addView 之后调用）。
     *
     * 双保险：宿主 post 一次（窗口已挂上），EditText 自己也 post 一次
     * （视图已挂到窗口）。两次都失败也不致命 —— 票面上还有兜底入口。
     */
    fun requestFocusAfterAttach() {
        val view = editText ?: return
        mainHandler.post {
            view.post { focusAndShowIme() }
        }
    }

    /** 唤起 IME 并留日志（真机复验要看这行日志）。 */
    private fun showIme(view: EditText, focused: Boolean) {
        val imm = runCatching {
            view.context.getSystemService(InputMethodManager::class.java)
        }.getOrNull()
        // ★ 波次 3（root 代改，2026-12-07 真机 P0 二次定位）：
        // showSoftInput 要求「该 view 已被 IME 服务」（否则系统直接忽略并打
        // "Ignoring showSoftInput() as view=... is not served"），
        // 而 IME 服务端的 served view 仍是被管控 App 的 DecorView。
        //
        // 三步递进（都能失败，失败也不致命——票面有兜底入口）：
        // ① restartInput(view)：公开 API，让 IME 重新选择输入目标；
        // ② 隐藏的 startInput(view)：**主动请求 IME 开始为这个 view 输入**，
        //    不要求它先被 served —— 公开 SDK 里没有（@hide），用反射调运行时 framework.jar；
        // ③ showSoftInput(view, 0)：常规唤起。
        val restarted = runCatching {
            imm?.restartInput(view)
            true
        }.getOrDefault(false)
        val started = startInputHidden(imm, view)
        val shown = runCatching { imm?.showSoftInput(view, 0) }.getOrNull() ?: false
        // showSoftInput 返回 false = IME 拒绝服务这个 view（HyperOS 对无障碍悬浮窗如此）
        if (!shown) {
            runCatching { onImeRejected?.invoke() }
        }
        Log.i(
            TAG,
            "note ime request focused=" + focused +
                " hasWindowFocus=" + view.hasWindowFocus() +
                " restart=" + restarted +
                " startInput=" + started +
                " shown=" + shown +
                " attached=" + view.isAttachedToWindow
        )
    }

    /**
     * 反射调用隐藏的 [InputMethodManager.startInput]。
     *
     * 公开 SDK 里没有这个方法（它是 @hide），但运行时 framework.jar 里有；
     * 它是「主动要求 IME 开始为指定 view 提供输入」的少数入口之一。
     * 失败（被隐藏 API 限制 / 方法不存在）只记日志，不影响主流程。
     */
    private fun startInputHidden(imm: InputMethodManager?, view: EditText): Boolean {
        if (imm == null) return false
        return runCatching {
            val method = InputMethodManager::class.java.getMethod("startInput", View::class.java)
            method.invoke(imm, view)
            true
        }.getOrElse {
            Log.w(TAG, "hidden startInput unavailable: " + it.javaClass.simpleName + " " + it.message)
            false
        }
    }

    companion object {
        private const val TAG = "TimeReceiptOverlay"
    }
}
