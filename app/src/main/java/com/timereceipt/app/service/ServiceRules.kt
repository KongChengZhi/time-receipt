package com.timereceipt.app.service

import com.timereceipt.app.domain.SessionTracker
import com.timereceipt.app.domain.TrackerState

/**
 * 服务编排里的**可单测纯逻辑**（零 Android / 零 Compose 依赖）。
 *
 * 审计 C3 指出「服务编排逻辑不可单测」：gap 丢弃、离开结算、屏幕暂停、跨日判定
 * 全埋在 Android 类里。这里把判定部分抽成纯函数，服务只留薄胶水，
 * JVM 单测可以直接覆盖（参照 ui/receipt/QuotaLine.kt 的做法）。
 *
 * 本文件只 import kotlin.* 与 domain 包，**不许**引入任何 android.* import。
 */
object ServiceRules {

    /**
     * 单次结算允许的最大时间间隔（毫秒）。
     *
     * 超过这个间隔说明服务进程被 OEM 冻结 / 协程长时间停摆，这段时间**不能**当成消费。
     * 数值与服务里的 tick 间隔（5 秒）对应：3 个 tick 间隔。
     */
    const val MAX_GAP_MS = 15_000L

    /**
     * 息屏 / 锁屏时不算消费（README 承诺：息屏不是消费）。
     *
     * @param screenInteractive 屏幕是否点亮（PowerManager.isInteractive）
     * @param keyguardLocked 锁屏是否已上锁（KeyguardManager.isKeyguardLocked）
     */
    fun shouldAccumulate(screenInteractive: Boolean, keyguardLocked: Boolean): Boolean =
        screenInteractive && !keyguardLocked

    /**
     * 这段间隔是不是「不该算消费」的停摆间隔（进程被冻结 / 协程停摆）。
     *
     * - [TrackerState.lastTickMs] ≤ 0 表示**还没有计时基准**：无从判断经过了多久，
     *   一律按丢弃处理（否则增量会用「现在」当起点，把整段时长一次算进去）。
     *- 间隔 **大于** [maxGapMs] 才算停摆：恰好等于上限时仍然正常结算（边界包含在正常侧）。
     */
    fun shouldDiscardGap(
        previous: TrackerState,
        nowMs: Long,
        maxGapMs: Long = MAX_GAP_MS
    ): Boolean =
        previous.lastTickMs <= 0L || (nowMs - previous.lastTickMs) > maxGapMs

    /**
     * 三条结算路径**共用**的结算规则（复核 P2-b）。
     *
     * 以前只有 tick 路径有「间隔过大就丢弃」的守卫（[ReceiptAccessibilityService] 的 runTick），
     * 而「离开被管控 App」与「息屏」两条结算路径直接调 [SessionTracker.tick]，
     * 增量没有上限：进程被 OEM 冻结数小时后收到一次窗口事件，就会把整段冻结时长
     * 一次性记成消费。现在三条路径都走这里，规则一致：
     *
     * - 间隔 > [maxGapMs]（默认 [MAX_GAP_MS] = 15 秒）→ **丢弃**这段时间：
     *   增量记 0，计时基准推进到当前时刻（避免下一个 tick 再撞一次同一条守卫）。
     * - 还没有计时基准（[TrackerState.lastTickMs] ≤ 0）→ 同样丢弃（无从判断经过多久）。
     * - 间隔 ≤ [maxGapMs] → 正常结算，**不足 1 秒的余数保留**在计时基准里（不丢秒）。
     *
     * 返回「结算后的状态」与「本次应入账的秒数」。
     */
    fun settle(
        previous: TrackerState,
        nowMs: Long,
        maxGapMs: Long = MAX_GAP_MS
    ): Pair<TrackerState, Long> {
        val base = if (shouldDiscardGap(previous, nowMs, maxGapMs)) {
            previous.copy(lastTickMs = nowMs)
        } else {
            previous
        }
        return SessionTracker.tick(base, nowMs)
    }

    /**
     * 离开被管控 App（或息屏）时的**结算**：先把上一段的真实消费算出来，
     * 再切状态，避免丢掉最后 0–5 秒。
     *
     * 返回「结算后的状态」与「本次应入账的秒数」。
     *
     * 等价于 [settle]（含长间隔丢弃规则）；保留此名以兼容既有调用。
     */
    fun settleOnLeave(previous: TrackerState, nowMs: Long): Pair<TrackerState, Long> =
        settle(previous, nowMs)

    /**
     * 这笔结算该不该入账。
     *
     * 只有「之前确实在被管控 App 里」+「总开关开着」+「有正增量」三者同时成立才入账。
     */
    fun billableSeconds(previousIsManaged: Boolean, increment: Long, masterSwitchOn: Boolean): Long =
        if (previousIsManaged && masterSwitchOn && increment > 0L) increment else 0L

    /**
     * 跨日判定：已有日期记录、且与今天不同 ⇒ 今天换日了。
     *
     * 换日时要撤掉昨天的陈旧通知并归档旧账本。
     */
    fun isDayRolled(lastDate: String?, todayDate: String): Boolean =
        lastDate != null && lastDate != todayDate

    /**
     * 冷却时间戳要不要写（审计 B10）。
     *
     * 通知被禁用时**不写**：否则用户刚打开通知权限，60 秒内仍被冷却吞掉。
     */
    fun shouldWriteCooldown(notificationsEnabled: Boolean): Boolean = notificationsEnabled

    /**
     * 重置计时基准（亮屏时用）：把 lastTickMs 推到当前时刻。
     *
     * 这样息屏期间不产生时间差，醒来后第一个 tick 从零开始，
     * 不会因为「间隔 > 15 秒就丢弃」的规则把真实使用一起吞掉。
     */
    fun resetBaseline(state: TrackerState, nowMs: Long): TrackerState =
        state.copy(lastTickMs = nowMs)
}
