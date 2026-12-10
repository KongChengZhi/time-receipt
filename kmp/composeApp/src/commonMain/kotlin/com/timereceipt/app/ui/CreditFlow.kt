package com.timereceipt.app.ui

import com.timereceipt.app.platform.InterceptionRemovalReason

/**
 * 撕票页 / 拦截页的**编排契约**（纯 Kotlin，零 Compose 依赖，可 JVM 单测）。
 *
 * 本文件是 K4d 的时序单一真源：撕票与退货两条链路都按这里的顺序走，
 * 界面层只负责「播哪一段动效」，**顺序**由这里定，写单与动效的先后关系因此可测。
 *
 * 硬约束（第三轮动效决定 + 波次 2 复核 P1-2）：
 * 1. **写单与宽限恒在动效之前**（不许在动画期间写单，也不许把收尾提到动画之前）；
 * 2. 动效关闭（系统「减少动态效果」）时跳过动效直接收尾，但**仍必须先写单**；
 * 3. 动效期间两按钮置灰 + 返回键吞掉（单据已落盘，不会丢单）；
 * 4. 只有 [InterceptionRemovalReason.TORN] 与 [InterceptionRemovalReason.REFUNDED]
 *    产生账本副作用（转发平台层的单一真源 [InterceptionRemovalReason.writesLedger]）。
 *
 * ★ 闸门的位置：**判定发生在写单出口**（[CreditWriteRules.writeFor] / MainViewModel 的
 * submitCredit / submitRefund）；调用方只负责如实把 reason 带下来，不许各写一套判定。
 */

/** 撕票页的两个动作。 */
enum class CreditAction {
    /** 撕票 · 赊账：写 CREDIT 单 + 设宽限 → 撕纸动效 → 收尾。 */
    TEAR,

    /** 退货 · 回去学习：写 REFUND 单 → 盖章动效 → 收尾。 */
    REFUND
}

/** 撕票页的编排阶段。 */
enum class CreditPhase {
    /** 空闲：两按钮可点，返回键交宿主处理。 */
    IDLE,

    /** 动效中：两按钮置灰，返回键被吞掉。 */
    MOTION,

    /** 已收尾：等待界面退出。 */
    DONE
}

/** 一次动作的编排步骤（**顺序即契约**）。 */
enum class CreditStep {
    /** 写单与宽限落盘（必须在动效之前）。 */
    WRITE_LEDGER,

    /** 播动效（撕票 = 撕纸，退货 = 盖章）。 */
    PLAY_MOTION,

    /** 收尾：关页 / 返回 / 回主界面。 */
    FINISH
}

/**
 * 界面层与平台层共用的纯函数集合。
 */
object CreditFlow {

    /**
     * 一次动作的步骤序列。
     *
     * - 写单恒为第一步；
     * - 动效开启时才有 [CreditStep.PLAY_MOTION]，关闭时直接跳到收尾；
     * - 收尾恒为最后一步。
     */
    fun steps(action: CreditAction, motionEnabled: Boolean): List<CreditStep> {
        val steps = ArrayList<CreditStep>(3)
        steps.add(CreditStep.WRITE_LEDGER)
        if (motionEnabled) steps.add(CreditStep.PLAY_MOTION)
        steps.add(CreditStep.FINISH)
        return steps
    }

    /** 写单步骤的下标（找不到返回 -1；用于断言「写单先于动效」）。 */
    fun indexOf(step: CreditStep, action: CreditAction, motionEnabled: Boolean): Int =
        steps(action, motionEnabled).indexOf(step)

    /**
     * 该阶段是否要**吞掉**用户输入：动效期间两按钮置灰 + 返回键被吞。
     */
    fun blocksInput(phase: CreditPhase): Boolean = phase == CreditPhase.MOTION

    /**
     * 该移除原因是否产生账本副作用。
     *
     * 单一真源是平台层的 [InterceptionRemovalReason.writesLedger]
     * （只有 TORN / REFUNDED 写账本），本函数只是把它包一层便于单测与调用方统一口径。
     */
    fun writesLedger(reason: InterceptionRemovalReason): Boolean = reason.writesLedger
}

/**
 * 撕票链路的**副作用出口**（界面层与拦截协调器都通过它写单）。
 *
 * 抽成接口是为了让协调器能在 JVM 单测里用假实现验证「谁写单、写几次」。
 * 生产实现是 [MainViewModel]。
 */
interface CreditActions {

    /**
     * 写赊账单 + 记宽限（撕票）。
     *
     * @param reason 移除原因；**账本副作用的闸门在出口**（[CreditFlow.writesLedger]），
     *   调用方必须如实带上原因，不许在这里另写一套判定。
     * @return true = 写了单；false = 闸门不放行（或备注不足 4 字）。
     *   ★ 调用方据此决定**放行不放行**（P1-5：写单成功才解除拦截）。
     */
    fun writeCredit(
        draft: ReceiptDraft,
        note: String,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean

    /**
     * 写退货单 + 记宽限（退货）。
     *
     * @param reason 移除原因；闸门同上（只有 TORN / REFUNDED 写账本）。
     * @return true = 写了单；false = 闸门不放行。
     *   ★ 调用方据此决定**放行不放行**（P1-5：写单成功才解除拦截）。
     */
    fun writeRefund(
        draft: ReceiptDraft,
        graceMinutes: Int,
        reason: InterceptionRemovalReason
    ): Boolean

    /** 打开撕票页（带草稿与预选宽限），等用户写备注后提交。 */
    fun openCreditPage(draft: ReceiptDraft, graceMinutes: Int)

    /** 关闭撕票页。 */
    fun closeCreditPage()
}
