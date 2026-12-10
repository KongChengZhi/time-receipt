package com.timereceipt.app.overlay

import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.Pricing
import com.timereceipt.app.domain.ReminderGate
import com.timereceipt.app.domain.ReminderTitles
import com.timereceipt.app.domain.TrackerState
import com.timereceipt.app.domain.TriggerType

/**
 * 悬浮窗硬拦截的**纯判定**（零 Android / 零 Compose 依赖）。
 *
 * 参照 service/ServiceRules.kt 的做法：把「什么时候弹 / 什么时候撤 / 弹出来以后用户按了
 * 按钮意味着什么」这些判定从 Android 胶水里抽出来，JVM 单测直接覆盖。
 *
 * 本文件只 import kotlin.* 与 domain 包（domain 是纯 Kotlin），**不许**引入任何
 * android.* / androidx.compose.* import，否则 JVM 单测会炸在 mockable jar 上。
 *
 * 规格来源：docs/波次2-悬浮窗实施工单.md（§二 触发与免打扰、§五 票面内容、
 * §六 交互与关闭规则、§八 账本与设置）。
 */
object OverlayRules {

    /** 备注最少字数（与 CreditActivity 的 MIN_NOTE_CHARS = 4 同口径）。 */
    const val MIN_NOTE_CHARS = 4

    /**
     * IME 降级判定延迟：点输入框后 1.5 秒还看不到键盘，就给出「点这里写备注」的兜底入口。
     * 工单 §七：IME 可见性检测失败 → 由服务前台启动 CreditActivity 完成备注。
     */
    const val IME_DETECT_DELAY_MS = 1_500L

    /**
     * 弹窗时 worker 线程等待主线程挂窗的**上限**（毫秒）。
     *
     * ★ 波次 2 复核 P2-2：以前是 3000ms —— worker 线程被阻塞 3 秒，
     * 而服务所有业务逻辑（tick / 事件 / 提醒）都串在这一条线程上，
     * 主线程一卡，整个提醒链就停摆。现在压到 800ms：
     * - **小于 1 秒**，满足「worker 不得阻塞超过 1 秒」；
     * - 超时按「宿主不可用」处理 → 降级发通知（OverlayRules.shouldFallbackToNotification），
     *   用户不会静默失联；
     * - 超时时代号自增作废 pending 的 show，不会出现「通知已发、窗口又姗姗来迟」。
     */
    const val OVERLAY_SHOW_TIMEOUT_MS = 800L

    /**
     * 提醒方式取值：硬拦截（默认）。
     *
     * ★ 波次 2 复核 P3-1：**不再硬编码字面量**，直接引用 Settings.DELIVERY_OVERLAY。
     * const val 在编译期内联，运行时不加载 data 包（data/Settings 依赖 android.content.Context，
     * 但常量内联后 JVM 单测不会碰到 Android 类）。
     */
    const val DELIVERY_OVERLAY = Settings.DELIVERY_OVERLAY

    /**
     * 提醒方式取值：仅通知（v1 行为）。
     *
     * ★ 波次 2 复核 P3-1：同 DELIVERY_OVERLAY，引用 Settings.DELIVERY_NOTIFY。
     */
    const val DELIVERY_NOTIFY = Settings.DELIVERY_NOTIFY

    /** 提醒方式。 */
    enum class Delivery {
        /** 硬拦截：弹悬浮窗，不发通知。 */
        OVERLAY,

        /** 仅通知：保持 v1 行为，只发通知不弹窗。 */
        NOTIFY
    }

    /**
     * 提醒方式的**执行计划**（波次 3 · W14，2026-12-07 真机 P1）。
     *
     * 背景：「仅通知」模式在**通知不可用**（权限未授予 / 用户在系统里关掉通知）时
     * 会把提醒**静默跳过**（实测日志：
     * `notifications disabled; reminder skipped pkg=com.tencent.mobileqq`）——
     * 用户既看不到弹窗、也收不到通知，等于彻底失联。
     *
     * 硬拦截（overlay）**不依赖通知权限**，所以这种情况降级成拦截页，绝不静默。
     */
    enum class DeliveryPlan {
        /** 弹悬浮窗拦截页（默认硬拦截，也是「仅通知但通知不可用」的降级结果）。 */
        OVERLAY,

        /** 只发通知、不弹窗（用户明确选了「仅通知」且通知可用）。 */
        NOTIFY,

        /**
         * 用户选了「仅通知」，但通知**不可用**（权限未授予 / 通知被关）
         * → 降级弹拦截页（不静默）。
         */
        OVERLAY_FALLBACK_FROM_NOTIFY
    }

    /**
     * 提醒方式 → 执行计划（纯判定，零 Android 依赖）。
     *
     * @param raw 设置里的原始值（"overlay" / "notify" / null / 脏数据）
     * @param notificationsEnabled 此刻系统通知是否可用
     *   （NotificationManager.areNotificationsEnabled：权限未授予时为 false）
     */
    fun deliveryPlan(raw: String?, notificationsEnabled: Boolean): DeliveryPlan {
        val delivery = deliveryOf(raw)
        return when {
            delivery == Delivery.NOTIFY && !notificationsEnabled ->
                DeliveryPlan.OVERLAY_FALLBACK_FROM_NOTIFY
            delivery == Delivery.NOTIFY -> DeliveryPlan.NOTIFY
            else -> DeliveryPlan.OVERLAY
        }
    }

    /** 这个计划要不要弹拦截页（含「仅通知但通知不可用」的降级）。 */
    fun isOverlayPlan(plan: DeliveryPlan): Boolean = plan != DeliveryPlan.NOTIFY

    /** 系统返回键的处置。 */
    enum class BackKeyAction {
        /** 放行：没有悬浮窗时不消费，事件继续交给系统（→ 被管控 App）。 */
        PASS_THROUGH,

        /** 退货：悬浮窗显示时，返回键等价于「退货 · 回去学习」。 */
        REFUND
    }

    /** 关闭/移除悬浮窗的原因。 */
    enum class RemovalReason {
        /** 离开了被管控 App（窗口事件到了非管控包）。 */
        LEFT_MANAGED_APP,

        /** 息屏。 */
        SCREEN_OFF,

        /** 锁屏 / 息屏导致窗口不再可用（tick 侧兜底）。 */
        SCREEN_INACTIVE,

        /** 无障碍服务被关闭 / onUnbind / onDestroy：防残留。 */
        SERVICE_DISCONNECTED,

        /**
         * 用户撕票（**由完整撕票页写单并设宽限**）。
         *
         * ★ 路线 D（2026-12-07 真机 P0 结论，W15）：浮窗不再收集备注
         * （HyperOS 不给无障碍悬浮窗 IME 输入），所以浮窗侧**不**走这个原因，
         * 实际写单发生在撕票页（CreditActivity）提交时。
         * 本值保留为**规格镜像**（[ledgerEffect] 的映射与既有单测都锁着它）。
         */
        TORN,

        /**
         * 用户点「撕票 · 写备注赊账」：撤窗，去完整撕票页写备注。
         *
         * 此刻**不写单、不放行**（备注还没写）；写单与宽限由撕票页提交时完成。
         */
        TORN_TO_NOTE_PAGE,

        /** 用户退货（含返回键）。 */
        REFUNDED,

        /** 用户按了 HOME：窗口撤掉，HOME 语义交给系统。 */
        HOME,

        /** 被新的提醒替换。 */
        REPLACED,

        /**
         * IME 降级：键盘没出来，用户改走完整撕票页（CreditActivity）写备注。
         * 窗口因此撤掉，但**没有**写单、不放行。
         *
         * ★ 路线 D（W15）：浮窗已无输入框 → 这条降级链在运行时**不再触发**
         * （保留是因既有单测锁着这个枚举与映射）。撕票去撕票页走新的
         * [TORN_TO_NOTE_PAGE]。
         */
        NOTE_FALLBACK,

        /** 总开关被关掉：窗口撤掉，不写单、不放行。 */
        MASTER_OFF
    }

    /** 账本副作用。 */
    enum class LedgerEffect {
        /** 无账本副作用。 */
        NONE,

        /** 撕票：写 CREDIT 单 + 设置宽限。 */
        WRITE_CREDIT_AND_SET_GRACE,

        /** 退货：写 REFUND 单。 */
        WRITE_REFUND
    }

    /** 备注校验结果。 */
    data class NoteStatus(
        /** 去掉首尾空格后的正文。 */
        val trimmed: String,
        /** 是否达到最少字数。 */
        val valid: Boolean,
        /** 还差几个字（已达标为 0）。 */
        val missing: Int
    )

    /**
     * 提醒方式解析：只认 "notify"，其余（含 null / 脏数据）一律按「硬拦截」处理。
     *
     * 默认值是 overlay（工单 §三：默认「拦截页」），所以这里**不能**把未知值当成 notify。
     */
    fun deliveryOf(raw: String?): Delivery =
        if (raw == DELIVERY_NOTIFY) Delivery.NOTIFY else Delivery.OVERLAY

    /** 是否走硬拦截（弹悬浮窗）。 */
    fun isOverlayDelivery(raw: String?): Boolean = deliveryOf(raw) == Delivery.OVERLAY

    /**
     * 宽限期 / 冷却期内一律不弹（工单 §二）。
     *
     * ★ 波次 2 复核 P2-3：本函数**不再自己实现判定**，改为委托
     * ReminderGate.isSuppressed —— 免打扰（宽限 + 冷却）现在全项目只有一份实现：
     * - domain/Policy.evaluate（生产路径：服务侧提醒判定）；
     * - 本函数（规格侧同口径别名）。
     *
     * @param lastRemindedAtMs 该包名上次提醒时间；0 表示从未提醒过（不冷却）。
     */
    fun isSuppressed(
        nowMs: Long,
        graceUntilMs: Long,
        lastRemindedAtMs: Long,
        cooldownMs: Long = Policy.COOLDOWN_MS
    ): Boolean = ReminderGate.isSuppressed(nowMs, graceUntilMs, lastRemindedAtMs, cooldownMs)

    /**
     * 备注校验：去掉首尾空格后 >= [MIN_NOTE_CHARS] 才算有效（与 CreditActivity 同口径）。
     *
     * 「还差 N 个字」直接由 [NoteStatus.missing] 给票面用。
     *
     * ★ 路线 D（W15）：浮窗已无输入框 → 运行时无调用点；
     * 保留是因为既有单测锁着它（删掉会改动既有期望）。撕票页自己校验备注。
     */
    fun checkNote(raw: String?): NoteStatus {
        val trimmed = raw?.trim().orEmpty()
        val missing = (MIN_NOTE_CHARS - trimmed.length).coerceAtLeast(0)
        return NoteStatus(trimmed = trimmed, valid = trimmed.length >= MIN_NOTE_CHARS, missing = missing)
    }

    /**
     * 系统返回键 → 动作（工单 §六：返回键 = 退货）。
     *
     * **只在悬浮窗显示时消费**；没显示时放行，返回键继续交给被管控 App。
     */
    fun backKeyAction(overlayShowing: Boolean): BackKeyAction =
        if (overlayShowing) BackKeyAction.REFUND else BackKeyAction.PASS_THROUGH

    /**
     * 关闭原因 → 账本副作用（工单 §八）。
     *
     * 只有用户明确做了决定（撕票 / 退货）才写账本；其余关闭原因（离开、息屏、断服务、
     * 回桌面）都不写单、不放行、也不改宽限。
     */
    fun ledgerEffect(reason: RemovalReason): LedgerEffect = when (reason) {
        RemovalReason.TORN -> LedgerEffect.WRITE_CREDIT_AND_SET_GRACE
        RemovalReason.REFUNDED -> LedgerEffect.WRITE_REFUND
        else -> LedgerEffect.NONE
    }

    /**
     * 撕票后的宽限截止时间：now + N 分钟（工单 §八：先写单与宽限，再收窗口）。
     */
    fun graceUntilMs(nowMs: Long, minutes: Int): Long = nowMs + minutes * 60_000L

    /** 赊账时长选项（沿用 Policy.GRACE_OPTIONS_MINUTES = 5 / 10 / 30，默认第一个）。 */
    fun graceOptionsMinutes(): List<Int> = Policy.GRACE_OPTIONS_MINUTES.toList()

    /** 赊账时长默认值（5 分钟）。 */
    fun defaultGraceMinutes(): Int = Policy.GRACE_OPTIONS_MINUTES.first()

    /**
     * 赊账 N 分钟的应付单位数。
     *
     * 与 CreditActivity 写单时同一口径（Pricing.dueUnits(minutes * 60, unitsPerHour)），
     * 票面显示的「应付」与落库单据的 dueUnits 因此永远一致。
     */
    fun dueUnitsForMinutes(minutes: Int, unitsPerHour: Int): Int =
        Pricing.dueUnits(minutes * 60L, unitsPerHour)

    /** 商品行里的「本次会话时长」文案。 */
    fun sessionLabel(sessionSeconds: Long): String = Pricing.formatDuration(sessionSeconds)

    /**
     * 触发源标题（工单 §五.1：抬头「时间小票」+ 触发源标题）。
     *
     * ★ 波次 2 复核 P2-5：标题口径的**单一真源**是 ReminderTitles.title，
     * notify/NotificationFactory 的提醒标题也引用它 —— 两处不再各写一遍。
     *
     * @param sessionSeconds 本次会话时长（**标题口径不用**，保留参数以兼容既有调用与单测）
     */
    @Suppress("UNUSED_PARAMETER")
    fun triggerTitle(
        trigger: TriggerType,
        appLabel: String,
        appTodaySeconds: Long,
        sessionSeconds: Long,
        dailyLimitMinutes: Int,
        sessionLimitMinutes: Int
    ): String = ReminderTitles.title(
        trigger = trigger,
        appLabel = appLabel,
        appTodaySeconds = appTodaySeconds,
        dailyLimitMinutes = dailyLimitMinutes,
        sessionLimitMinutes = sessionLimitMinutes
    )
    // ------------------------------------------------------------------
    // 波次 2 追加（2026-12-07，W11）：布局常量 / 文案 / IME 降级 / 会话断开
    // ------------------------------------------------------------------

    /** 票面卡片距屏幕顶部的比例（工单 §四「居中偏上」≈ 12%）。 */
    const val TICKET_TOP_FRACTION = 0.12f

    /** 票面卡片最大高度占屏高的比例（工单 §四：≤ 70%，超出可滚动）。 */
    const val TICKET_MAX_HEIGHT_FRACTION = 0.70f

    /**
     * **键盘弹出时**票面卡片的**最大**高度占屏高的比例（W17）。
     *
     * 悬浮窗是 SOFT_INPUT_ADJUST_NOTHING（不 resize），键盘会盖住屏幕下半部分。
     * 键盘在时把票面压到上半屏，**保证「撕票 / 退货」两枚按钮不会被键盘挡住**。
     */
    const val TICKET_MAX_HEIGHT_FRACTION_WITH_IME = 0.45f

    /**
     * 票面卡片的**最小**高度占屏高的比例。
     *
     * 键盘弹出后可用高度会变小，票面高度按「可用高度」收缩，但**不低于**这个比例，
     * 否则票面会被压成一条缝、按钮点不到。
     */
    const val TICKET_MIN_HEIGHT_FRACTION = 0.35f

    /** 遮罩不透明度（用既有 ink 色低 alpha 叠出来，**不新增色值**）。 */
    const val SCRIM_ALPHA = 0.45f

    /**
     * 票面抬头（工单 §五.1）。
     *
     * 规格镜像，非生产逻辑：当前票面抬头由 ui/receipt 的 ReceiptHeader 承担，
     * 本函数保留规格文案供对照，不参与生产渲染。
     */
    fun ticketTitle(): String = "时间小票"

    /**
     * 主按钮文案（工单 §五.6）。
     *
     * ★ 路线 D（2026-12-07 真机 P0 结论，W15）：浮窗**不再承载备注输入**，
     * 「撕票」= 去完整撕票页写备注并赊账，按钮文案随之改由
     * [notePageTornButtonText] 给出。
     *
     * 本函数保留为**历史规格镜像**（既有单测锁着它），不再有生产调用方。
     */
    fun tornButtonText(minutes: Int): String = "撕票 · 赊账 $minutes 分钟"

    // ------------------------------------------------------------------
    // 波次 3 · W15（2026-12-07 真机 P0 → 路线 D）：浮窗只做决策
    // ------------------------------------------------------------------

    /**
     * 主按钮文案（路线 D）：「撕票」= **打开撕票页写备注并赊账**，
     * 不再是「在浮窗内写完备注直接撕票」。
     *
     * ★ 路线 D：HyperOS **不给**无障碍悬浮窗派发 IME 输入（真机实测：
     * `dumpsys input_method` 的 mServedView 始终是下层 App 的 DecorView），
     * 浮窗里的输入框是**假 affordance** → 已移除。写备注改到完整撕票页
     * （那一页的 IME 已真机验证可用）。
     */
    fun notePageTornButtonText(): String = "撕票 · 写备注赊账"

    /**
     * 票面诚实说明（路线 D）：备注不在浮窗里写，写完才放行。
     *
     * 用途：让用户知道「为什么这里没有输入框」——不是坏了，是设计如此。
     */
    fun notePageHintText(): String = "备注要写在下一页；写完才放行。"

    /** 赊账时长的去向说明（路线 D）：时长带去撕票页（那里还能改）。 */
    fun durationCarryText(): String = "时长会带到下一页，下一页也能改。"

    /** 票面底部说明（路线 D）。 */
    fun tearFooterText(minutes: Int): String =
        "撕票后 $minutes 分钟内不再提醒；退货会立刻回桌面并断开本次会话。"

    /** 次按钮文案（工单 §五.6）。 */
    fun refundButtonText(): String = "退货 · 回去学习"

    /**
     * 备注不足时的行内提示（工单 §五.5「还差 N 个字」）—— **历史规格镜像，运行时无调用点**。
     *
     * ★ 路线 D（W15）：浮窗不再有输入框，因此不再显示「还差 N 个字」。
     * 本函数保留是因为既有单测锁着它（删掉会改动既有期望）。
     */
    fun noteMissingText(missing: Int): String = "还差 ${missing.coerceAtLeast(1)} 个字"

    /** 备注达标后的行内提示 —— **历史规格镜像，运行时无调用点**（同 [noteMissingText]）。 */
    fun noteOkText(length: Int): String = "已达标 · $length 字"

    /** 备注输入框的 placeholder —— **历史规格镜像，运行时无调用点**（浮窗已无输入框）。 */
    fun notePlaceholder(): String = "为什么还要刷？写下来，期末你自己看"

    /**
     * IME 没出来时的兜底入口文案（工单 §七）—— **历史规格镜像，运行时无调用点**。
     *
     * ★ 路线 D（W15）：浮窗无输入框 → 无从触发 IME 降级，这条链在运行时已下线。
     * 保留是因为既有单测锁着它（删掉会改动既有期望）。
     */
    fun imeFallbackText(): String = "键盘没出来？点这里写备注"

    /**
     * 兜底入口的**中性**文案 —— **历史规格镜像，运行时无调用点**。
     *
     * 与 [imeFallbackText] 的区别：后者是「键盘确实没出来」的告警，
     * 这条是「还没确认过键盘可用」时一直给出的出口（同一点击 → 同一条降级链）。
     * ★ 路线 D（W15）：浮窗已无输入框，兜底入口由「撕票 · 写备注赊账」主按钮取代。
     */
    fun notePageLinkText(): String = "也可以点这里写备注（完整撕票页）"

    /**
     * IME 降级判定（工单 §七）：点了输入框，等 [IME_DETECT_DELAY_MS] 之后
     * 仍然看不到键盘 → 票面给出「点这里写备注」的兜底入口。
     *
     * ★ 路线 D（W15）：浮窗无输入框 → 运行时无调用点（保留因既有单测锁定）。
     *
     * @param focused 输入框当前是否持有焦点（没焦点就不判降级）
     * @param waitedMs 从获得焦点起已经等待的毫秒数
     * @param imeVisible 此刻键盘是否可见
     */
    fun shouldShowImeFallback(focused: Boolean, waitedMs: Long, imeVisible: Boolean): Boolean =
        focused && waitedMs >= IME_DETECT_DELAY_MS && !imeVisible

    /**
     * 悬浮窗没能显示时必须降级发通知（工单 §三 / §七）。
     *
     * 用户不能静默失联：弹不出来就退回 v1 的通知提醒。
     */
    fun shouldFallbackToNotification(overlayShown: Boolean): Boolean = !overlayShown

    /** 触发撤窗的外部事件。 */
    enum class OverlayTrigger {
        /** 离开了被管控 App（窗口事件到了非管控包）。 */
        LEFT_MANAGED_APP,

        /** 息屏。 */
        SCREEN_OFF,

        /** 息屏 / 锁屏导致窗口不再可用（tick 侧兜底）。 */
        SCREEN_INACTIVE,

        /** 无障碍服务断开。 */
        SERVICE_DISCONNECTED,

        /** 用户按了 HOME。 */
        HOME,

        /** 被新的提醒替换。 */
        NEW_REMINDER,

        /**
         * IME 降级，转去完整撕票页写备注。
         *
         * ★ 路线 D（W15）：运行时不再触发（浮窗无输入框）；保留供既有单测与规格镜像。
         */
        NOTE_FALLBACK,

        /** 总开关被关掉。 */
        MASTER_OFF
    }

    /** 外部事件 → 撤窗原因（工单 §六）。 */
    fun removalReason(trigger: OverlayTrigger): RemovalReason = when (trigger) {
        OverlayTrigger.LEFT_MANAGED_APP -> RemovalReason.LEFT_MANAGED_APP
        OverlayTrigger.SCREEN_OFF -> RemovalReason.SCREEN_OFF
        OverlayTrigger.SCREEN_INACTIVE -> RemovalReason.SCREEN_INACTIVE
        OverlayTrigger.SERVICE_DISCONNECTED -> RemovalReason.SERVICE_DISCONNECTED
        OverlayTrigger.HOME -> RemovalReason.HOME
        OverlayTrigger.NEW_REMINDER -> RemovalReason.REPLACED
        OverlayTrigger.NOTE_FALLBACK -> RemovalReason.NOTE_FALLBACK
        OverlayTrigger.MASTER_OFF -> RemovalReason.MASTER_OFF
    }

    /**
     * 退货后的**强制断会话**（规格 D3，工单 §六 / §八）。
     *
     * 语义：退货之后人不许「3 分钟内复吸静默」——下一次回到被管控 App
     * 必须按**新会话**处理（重新计时、重新触发「打开商品」提醒）。
     *
     * 为什么不能只把 sessionStartMs / sessionSeconds 归零：
     * [com.timereceipt.app.domain.SessionTracker.isNewSession] 在
     * 「上一次也在商品里」时比较的是 **sessionStartMs 是否变化**，
     * 归零前后都是 0 → 判定为「不是新会话」。所以这里必须同时把
     * isManaged / awaySinceMs 一起清掉，让 [com.timereceipt.app.domain.SessionTracker.onForeground]
     * 走「新会话」分支（sessionStartMs = now、sessionSeconds = 0）。
     *
     * @param state 退货前的会话状态（仅用于对照与文档）
     * @param nowMs 断会话的时刻（作为新的计时基准）
     */
    @Suppress("UNUSED_PARAMETER")
    fun disconnectSession(state: TrackerState, nowMs: Long): TrackerState = TrackerState(
        currentPkg = null,
        isManaged = false,
        sessionStartMs = 0L,
        lastTickMs = nowMs,
        sessionSeconds = 0L,
        awaySinceMs = 0L
    )
}
