package com.timereceipt.app.overlay

import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind

/**
 * 「浮窗内直接撕票」的**纯判定**（波次 3 · W17，2026-12-07 真机 P0 的正解）。
 *
 * ★ 为什么有这份文件（W17，2026-12-07）
 *
 * 真机（HyperOS / Android 17）实测钉死的根因：
 * IME 服务端靠 mCurRootView.getCurrentFocusedView() 选输入目标，走的是
 * **Android View 焦点系统**；而 Compose 的 focusRequester **只改 Compose 内部焦点，
 * 不调用 View.requestFocus()** → IME 在浮窗里查不到任何原生可编辑 View
 * → 不 startInput → 键盘永不弹起。
 *
 * 正解 = 票面备注区用**原生 EditText**（AndroidView 承载、可见有光标），
 * 由浮窗 attach 之后显式 requestFocus() + showSoftInput()；
 * 备注写满 → **浮窗内直接写单**（写 CREDIT 单 → 设宽限 → 撤通知 → 撤窗），
 * 用户**留在被管控 App**（不跳任何界面）。
 *
 * 本文件是那些判定的**单一真源**：零 android.* / 零 androidx.compose.* import，
 * JVM 单测直接覆盖（Compose 文件不进单测 —— 该项目的既有教训）。
 */
object OverlayInlineTear {

    /**
     * 「浮窗内撕票」的步骤。
     *
     * 顺序固定（见 steps）：**先落账、再放行**。
     * 写单失败 → 中止并复位动作守卫（允许重试），**窗口不撤**。
     */
    enum class Step {
        /** 第 1 步：写 CREDIT 单（账本副作用）。 */
        WRITE_CREDIT,

        /** 第 2 步：设宽限（now + N 分钟）—— 放行的前提。 */
        SET_GRACE,

        /** 第 3 步：撤掉提醒通知（浮窗与通知不该并存）。 */
        CANCEL_NOTIFICATION,

        /** 第 4 步：撤掉悬浮窗。 */
        REMOVE_OVERLAY
    }

    /**
     * 「浮窗内撕票」的固定顺序：写单 → 宽限 → 撤通知 → 撤窗。
     *
     * 与服务侧 com.timereceipt.app.service.OverlayServiceRules.inlineTearSteps
     * 一一对应（单测会比对两侧）。
     */
    fun steps(): List<Step> = listOf(
        Step.WRITE_CREDIT,
        Step.SET_GRACE,
        Step.CANCEL_NOTIFICATION,
        Step.REMOVE_OVERLAY
    )

    // ---- 票面文案与启用判定 ----

    /** 主按钮文案：「撕票 · 赊账 N 分钟」（浮窗内直接写单）。 */
    fun tearButtonText(minutes: Int): String = OverlayRules.tornButtonText(minutes)

    /** 备注是否够格撕票（>= 4 字，与撕票页同口径）。 */
    fun canTear(note: String?): Boolean = OverlayRules.checkNote(note).valid

    /** 还差几个字（已达标为 0）。 */
    fun missingChars(note: String?): Int = OverlayRules.checkNote(note).missing

    /**
     * 备注区的行内状态文案。
     *
     * - 不足：「还差 N 个字」（OverlayRules.noteMissingText）
     * - 达标：「已达标 · N 字」（OverlayRules.noteOkText）
     */
    fun noteStatusText(note: String?): String {
        val status = OverlayRules.checkNote(note)
        return if (status.valid) {
            OverlayRules.noteOkText(status.trimmed.length)
        } else {
            OverlayRules.noteMissingText(status.missing)
        }
    }

    /** 票面上「备注区」的说明（浮窗内直接写备注，不再去下一页）。 */
    fun noteAreaHint(): String =
        "备注在这里写；写满 " + OverlayRules.MIN_NOTE_CHARS + " 个字才能撕票。"

    /** 票面上「赊账时长」的说明。 */
    fun durationHint(): String = "赊账时长在下面选。"

    // ---- 时长透传（浮窗 → 撕票页）----

    /**
     * 撕票页的**预选赊账时长**。
     *
     * @param extra Intent 里带来的 EXTRA_GRACE_MINUTES（null = 没带）
     * @param options 合法的时长选项（5 / 10 / 30）
     * @param defaultMinutes 缺省值（= options.first()，通常是 5）
     * @return extra 合法则用它；否则用缺省值（**既有行为不变**）
     */
    fun resolveGraceMinutes(
        extra: Int?,
        options: List<Int>,
        defaultMinutes: Int
    ): Int = if (extra != null && options.contains(extra)) extra else defaultMinutes

    // ---- 账本副作用（单据草稿）----

    /**
     * 浮窗内撕票要写的那张单（纯构造，**不落盘**）。
     *
     * 服务侧用它落库 → 票面显示的「应付」与落库单据的 dueUnits 永远一致
     * （与撕票页同口径：OverlayRules.dueUnitsForMinutes）。
     */
    fun receiptDraft(
        request: OverlayRequest,
        note: String,
        minutes: Int,
        nowMs: Long
    ): Receipt = Receipt(
        id = nowMs,
        timestamp = nowMs,
        pkg = request.pkg,
        appLabel = request.appLabel,
        minutes = minutes,
        dueUnits = OverlayRules.dueUnitsForMinutes(minutes, request.unitsPerHour),
        note = note.trim(),
        kind = ReceiptKind.CREDIT,
        trigger = request.trigger
    )
}
