package com.timereceipt.app.ui

import com.timereceipt.app.platform.InterceptionRemovalReason
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 撕票 / 退货编排契约（[CreditFlow]）的验证。
 *
 * 第三轮动效决定 + 波次 2 复核 P1-2 的硬约束在这里变成机器可验证的断言：
 * 1. **写单恒在动效之前**（不许在动画期间写单，也不许把收尾提到动画之前）；
 * 2. 动效关闭（系统「减少动态效果」）时跳过动效直接收尾，但**仍必须先写单**；
 * 3. 动效期间两按钮置灰 + 返回键吞掉；
 * 4. 只有 TORN / REFUNDED 产生账本副作用。
 */
class CreditFlowTest {

    @Test
    fun `撕票开启动效_三步且写单在最前`() {
        val steps = CreditFlow.steps(CreditAction.TEAR, motionEnabled = true)
        assertEquals(
            listOf(CreditStep.WRITE_LEDGER, CreditStep.PLAY_MOTION, CreditStep.FINISH),
            steps
        )
        assertEquals(0, steps.indexOf(CreditStep.WRITE_LEDGER))
    }

    @Test
    fun `退货开启动效_三步且写单在最前`() {
        val steps = CreditFlow.steps(CreditAction.REFUND, motionEnabled = true)
        assertEquals(
            listOf(CreditStep.WRITE_LEDGER, CreditStep.PLAY_MOTION, CreditStep.FINISH),
            steps
        )
        assertEquals(0, steps.indexOf(CreditStep.WRITE_LEDGER))
    }

    @Test
    fun `写单先于动效_下标严格小于`() {
        for (action in CreditAction.entries) {
            for (motion in listOf(true, false)) {
                val steps = CreditFlow.steps(action, motion)
                val write = CreditFlow.indexOf(CreditStep.WRITE_LEDGER, action, motion)
                assertTrue(write >= 0, action.name + " motion=" + motion + " 必须有写单步骤")
                val motionIndex = CreditFlow.indexOf(CreditStep.PLAY_MOTION, action, motion)
                if (motionIndex >= 0) {
                    assertTrue(
                        write < motionIndex,
                        action.name + " 写单(" + write + ") 必须早于动效(" + motionIndex + ")"
                    )
                }
                val finish = CreditFlow.indexOf(CreditStep.FINISH, action, motion)
                assertTrue(
                    finish > write,
                    action.name + " 收尾(" + finish + ") 必须晚于写单(" + write + ")"
                )
            }
        }
    }

    @Test
    fun `动效关闭_仍先写单且不播动效`() {
        val steps = CreditFlow.steps(CreditAction.TEAR, motionEnabled = false)
        assertEquals(listOf(CreditStep.WRITE_LEDGER, CreditStep.FINISH), steps)
        assertEquals(0, steps.indexOf(CreditStep.WRITE_LEDGER))
        assertEquals(-1, steps.indexOf(CreditStep.PLAY_MOTION))
    }

    @Test
    fun `动效关闭时退货同样仍先写单`() {
        val steps = CreditFlow.steps(CreditAction.REFUND, motionEnabled = false)
        assertEquals(listOf(CreditStep.WRITE_LEDGER, CreditStep.FINISH), steps)
        assertEquals(0, steps.indexOf(CreditStep.WRITE_LEDGER))
    }

    @Test
    fun `收尾恒为最后一步`() {
        for (action in CreditAction.entries) {
            for (motion in listOf(true, false)) {
                val steps = CreditFlow.steps(action, motion)
                assertEquals(
                    CreditStep.FINISH,
                    steps.last(),
                    action.name + " 的最后一步必须是收尾"
                )
            }
        }
    }

    @Test
    fun `动效期间吞输入_其余阶段不吞`() {
        assertTrue(CreditFlow.blocksInput(CreditPhase.MOTION))
        assertFalse(CreditFlow.blocksInput(CreditPhase.IDLE))
        assertFalse(CreditFlow.blocksInput(CreditPhase.DONE))
    }

    @Test
    fun `只有撕票与退货写账本`() {
        assertTrue(CreditFlow.writesLedger(InterceptionRemovalReason.TORN))
        assertTrue(CreditFlow.writesLedger(InterceptionRemovalReason.REFUNDED))
        val mustNotWrite = listOf(
            InterceptionRemovalReason.LEFT_MANAGED_APP,
            InterceptionRemovalReason.SCREEN_OFF,
            InterceptionRemovalReason.SCREEN_INACTIVE,
            InterceptionRemovalReason.SERVICE_DISCONNECTED,
            InterceptionRemovalReason.TORN_TO_NOTE_PAGE,
            InterceptionRemovalReason.HOME,
            InterceptionRemovalReason.REPLACED,
            InterceptionRemovalReason.MASTER_OFF
        )
        for (reason in mustNotWrite) {
            assertFalse(CreditFlow.writesLedger(reason), reason.name + " 不该写账本")
        }
    }

    @Test
    fun `去撕票页本身不写账本`() {
        // TORN_TO_NOTE_PAGE = 撤拦截页、去撕票页写备注，此刻不许写单
        assertFalse(CreditFlow.writesLedger(InterceptionRemovalReason.TORN_TO_NOTE_PAGE))
    }
}
