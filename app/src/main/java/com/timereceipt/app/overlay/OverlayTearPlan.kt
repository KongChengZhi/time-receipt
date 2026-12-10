package com.timereceipt.app.overlay

/**
 * 「撕票 → 撕票页」链路的**纯规格**（波次 3 · W15，2026-12-07 真机 P0 → 路线 D）。
 *
 * ★ 路线 D 是什么
 *
 * 真机实测（HyperOS / Android 17，小米 M332BF）：无障碍悬浮窗
 * （TYPE_ACCESSIBILITY_OVERLAY）**拿不到 IME 输入** ——
 * `dumpsys input_method` 里 mServedView 始终是下层 App 的 DecorView。
 * 浮窗里那个输入框是**假 affordance**（看着能打字，实际点不动、键盘永不弹）。
 *
 * 所以浮窗改为**只做决策**（商品 / 应付 / 赊账时长 / 撕票 / 退货），
 * 「撕票」= **打开完整撕票页写备注并赊账**（那一页的 IME 已真机验证可用）。
 *
 * ★ 为什么还要发通知兜底
 *
 * 撕票页是 Activity，从后台服务拉起它会被 MIUI「后台弹出界面」
 * （MIUIOP 10021）**静默拦截**（不抛异常、不给回调），无法检测。
 * 因此撕票动作**同时**发一条指向撕票页的通知：通知点击是前台用户操作，
 * 不受该拦截影响 —— 用户永远有一条能写备注的路（复核报告 P1-2 的约定）。
 *
 * ★ 步骤顺序（单一真源在服务侧）
 *
 * 执行真源是 [com.timereceipt.app.service.OverlayServiceRules.tearToNotePageSteps]，
 * 本文件的 [stepOrder] 只是**同包镜像**，供 JVM 单测比对（两侧必须一致）。
 *
 * 零 Android / 零 Compose 依赖（只 import kotlin.*）。
 */
object OverlayTearPlan {

    /**
     * 撕票 → 撕票页 的步骤。
     *
     * 顺序固定（见 [stepOrder]），服务按这个顺序逐条执行。
     */
    enum class Step {
        /**
         * 第 1 步：**补发一条指向撕票页的提醒通知**。
         *
         * 为什么排最前：通知必须**先于**撤窗存在。若先撤窗、再拉 Activity，
         * 而 Activity 被 ROM 静默拦截，用户就彻底没有路可走
         * （窗口没了、页面没起来、也没有通知可点）。
         * 先发通知 = 先把「一定有一条能走的路」交给用户。
         */
        POST_NOTIFICATION,

        /** 第 2 步：撤掉悬浮窗（此刻**不写单**：备注还没写）。 */
        REMOVE_OVERLAY,

        /** 第 3 步：尝试拉起完整撕票页（CreditActivity）写备注并赊账。 */
        OPEN_CREDIT_ACTIVITY
    }

    /**
     * 步骤顺序（**通知兜底优先**，复核报告 P1-2 的约定）。
     *
     * 与服务侧 [com.timereceipt.app.service.OverlayServiceRules.tearToNotePageSteps]
     * 一一对应（单测会比对两侧）。
     */
    fun stepOrder(): List<Step> = listOf(
        Step.POST_NOTIFICATION,
        Step.REMOVE_OVERLAY,
        Step.OPEN_CREDIT_ACTIVITY
    )

    // ---- 票面字段（纯函数，便于单测；渲染在 OverlayTicket）----

    /** 商品行文案：应用名 · 本次会话时长。 */
    fun productValue(appLabel: String, sessionSeconds: Long): String =
        appLabel + " · " + OverlayRules.sessionLabel(sessionSeconds)

    /** 应付行文案：数字 + 单位名。 */
    fun dueValue(dueUnits: Int, unitName: String): String = "$dueUnits $unitName"

    /** 赊账时长选项文案。 */
    fun graceValue(minutes: Int): String = "$minutes 分钟"

    /** 商品行无障碍描述。 */
    fun productDescription(appLabel: String, sessionSeconds: Long): String =
        "商品 $appLabel，本次会话 " + OverlayRules.sessionLabel(sessionSeconds)

    /** 应付行无障碍描述。 */
    fun dueDescription(dueUnits: Int, unitName: String): String = "应付 $dueUnits $unitName"
}
