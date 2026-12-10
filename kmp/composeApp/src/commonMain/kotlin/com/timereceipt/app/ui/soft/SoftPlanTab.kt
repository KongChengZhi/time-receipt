package com.timereceipt.app.ui.soft

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.data.PlanEntry
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.ReceiptLineField
import com.timereceipt.app.ui.receipt.handStyle
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 形态 2 · 计划页（**形态 2 的核心**：规格 §5）。
 *
 * 三块：
 * 1. 写一条计划（手写体输入 + 时段选择 + 保存）；
 * 2. 当前生效的计划（手写体大字 + 时段 + 落款）；
 * 3. 历史计划（每条可停用）。
 *
 * ## 分层纪律
 *
 * - **手写体只出现在三处**（第四轮分层）：① 计划输入框 ② 计划正文（当前计划 + 历史条目）
 *   ③ 落款。其余（状态 / 时段 / 按钮 / 标签）一律等宽（机器层）。
 * - **红色 accent 只出现在「今天还没做 / 已超时」语义**：无计划（今天还没写）、
 *   有计划但当前不在时段（已过 / 还没到）。选中态一律墨色。
 */
@Composable
fun SoftPlanTab(vm: SoftViewModel) {
    val state = vm.state
    val palette = rememberReceiptPalette()

    // 草稿：本地保存，切页签回来还在（rememberSaveable 随配置变化也保得住）。
    var draft by rememberSaveable { mutableStateOf(state.planText) }
    var startHour by rememberSaveable { mutableStateOf(state.planStartHour) }
    var endHour by rememberSaveable { mutableStateOf(state.planEndHour) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var savedHint by remember { mutableStateOf(false) }

    val nowHour = vm.currentHour()
    val inWindow = state.hasPlan &&
        SoftUiRules.isHourInPlan(state.planStartHour, state.planEndHour, nowHour)
    val activeState = SoftUiRules.planActiveState(state.hasPlan, inWindow)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .imePadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {

        // ── 写计划 ──────────────────────────────────────────────
        SoftPaperPanel(
            title = "今天的计划",
            subtitle = "写一句要做的事，弹窗就会带上它"
        ) {
            // 状态行：红色只给「今天还没做 / 已超时」。
            when (activeState) {
                PlanActiveState.NONE -> Text(
                    text = "今天还没写计划。",
                    style = monoStyle(13.sp, palette.accent, bold = true),
                    fontWeight = FontWeight.Bold
                )
                PlanActiveState.ACTIVE -> Text(
                    text = "现在生效中。",
                    style = monoStyle(13.sp, palette.ink, bold = true),
                    fontWeight = FontWeight.Bold
                )
                PlanActiveState.OUT_OF_WINDOW -> Text(
                    text = "现在不在这个时段。",
                    style = monoStyle(13.sp, palette.accent, bold = true),
                    fontWeight = FontWeight.Bold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // 输入框：手写体（人写层），蓝笔 pen = 用户自己写下的。
            ReceiptLineField(
                value = draft,
                onValueChange = {
                    draft = it
                    errorText = null
                    savedHint = false
                },
                label = "今天要做的事",
                placeholder = "写一句，比如「先把这页做完」",
                singleLine = false,
                minLines = 2,
                handwritten = true,
                handLines = 2,
                lineHeight = 22.sp,
                textColor = palette.pen,
                cursorColor = palette.pen,
                isError = errorText != null
            )

            Spacer(modifier = Modifier.height(12.dp))

            SoftHourPicker(
                label = "从",
                selected = startHour,
                onPick = { startHour = it; savedHint = false }
            )
            Spacer(modifier = Modifier.height(8.dp))
            SoftHourPicker(
                label = "到",
                selected = endHour,
                onPick = { endHour = it; savedHint = false }
            )

            if (endHour < startHour) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "这个时段跨过了零点。",
                    style = monoStyle(12.sp, palette.inkMuted)
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 保存按钮：机器层 → 等宽；主按钮用墨色（红色留给「欠 / 超时」语义）。
            Box(
                modifier = Modifier
                    .align(Alignment.End)
                    .clip(RoundedCornerShape(3.dp))
                    .background(palette.ink)
                    .clickable {
                        val problem = SoftUiRules.planTextError(draft)
                        if (problem != null) {
                            errorText = problem
                            savedHint = false
                        } else {
                            val ok = vm.savePlan(draft, startHour, endHour)
                            errorText = if (ok) null else "这条计划没保存上，再试一次"
                            savedHint = ok
                        }
                    }
                    .padding(horizontal = 18.dp, vertical = 10.dp)
            ) {
                Text(
                    text = "保存计划",
                    style = monoStyle(13.sp, palette.paper, bold = true),
                    fontWeight = FontWeight.Bold
                )
            }

            if (errorText != null) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = errorText!!,
                    style = monoStyle(12.sp, palette.bannerInk),
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(palette.bannerBg)
                        .padding(horizontal = 10.dp, vertical = 8.dp)
                )
            } else if (savedHint) {
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "计划已保存。",
                    style = monoStyle(12.sp, palette.inkMuted)
                )
            }
        }

        Spacer(modifier = Modifier.height(10.dp))

        // ── 当前计划 ────────────────────────────────────────────
        if (state.hasPlan) {
            SoftPaperPanel(title = "当前计划") {
                Text(
                    text = state.planText,
                    style = handStyle(20.sp, palette.pen)
                )
                Spacer(modifier = Modifier.height(6.dp))
                SoftHandRule()
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = SoftUiRules.hourRangeText(state.planStartHour, state.planEndHour),
                    style = monoStyle(13.sp, palette.ink)
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (inWindow) "现在生效" else "现在不生效",
                    style = monoStyle(
                        12.sp,
                        if (inWindow) palette.inkMuted else palette.accent
                    )
                )
                Spacer(modifier = Modifier.height(10.dp))
                // 落款：手写体的第三处（整行是一句人写的话）。
                Text(
                    text = "— " + SoftUiRules.dateText(vm.nowMs(), vm.utcOffsetMinutes()) + " 你自己写的计划",
                    style = handStyle(13.sp, palette.pen)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
        }

        // ── 历史计划 ────────────────────────────────────────────
        SoftPaperPanel(
            title = "历史计划",
            subtitle = if (state.plans.isEmpty()) "一条都还没有" else "共 " + state.plans.size + " 条"
        ) {
            if (state.plans.isEmpty()) {
                EmptyReceiptHint(
                    text = "还没有写过计划",
                    hint = "写一句今天要做的事，弹窗就会带上它"
                )
            } else {
                state.plans.forEachIndexed { index, plan ->
                    if (index > 0) {
                        DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                    }
                    SoftPlanRow(
                        plan = plan,
                        onDisable = { vm.clearPlan(plan.id) }
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(18.dp))
    }
}

/**
 * 小时选择：一排 24 个小格子，横向滚动。
 *
 * 选中态 = 墨底 + 纸字（**不用红色**：红色只给「还没做 / 已超时」语义）。
 */
@Composable
private fun SoftHourPicker(label: String, selected: Int, onPick: (Int) -> Unit) {
    val palette = rememberReceiptPalette()
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            SoftFieldLabel(text = label)
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = SoftUiRules.hourText(selected),
                style = monoStyle(13.sp, palette.ink, bold = true),
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
        ) {
            for (hour in 0..23) {
                val isSelected = hour == selected
                Box(
                    modifier = Modifier
                        .padding(end = 6.dp)
                        .clip(RoundedCornerShape(2.dp))
                        .background(if (isSelected) palette.ink else Color.Transparent)
                        .border(
                            width = 1.dp,
                            color = if (isSelected) palette.ink else palette.rule,
                            shape = RoundedCornerShape(2.dp)
                        )
                        .clickable { onPick(hour) }
                        .padding(horizontal = 9.dp, vertical = 7.dp)
                ) {
                    Text(
                        text = SoftUiRules.hourText(hour).substring(0, 2),
                        style = monoStyle(
                            12.sp,
                            if (isSelected) palette.paper else palette.inkMuted,
                            bold = isSelected
                        ),
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/**
 * 一条历史计划：手写体正文 + 等宽时段 + 停用。
 *
 * 只有当前生效的那条给「停用」按钮；已经停用的只标一句「已停用」
 * （再点一次停用是空操作，给个按钮反而会让人以为有别的用）。
 */
@Composable
private fun SoftPlanRow(plan: PlanEntry, onDisable: () -> Unit) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = plan.text,
                style = handStyle(14.sp, if (plan.active) palette.ink else palette.inkMuted)
            )
            Spacer(modifier = Modifier.height(3.dp))
            Text(
                text = SoftUiRules.hourRangeText(plan.startHour, plan.endHour),
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
        Spacer(modifier = Modifier.width(10.dp))
        if (plan.active) {
            Text(
                text = "停用",
                style = monoStyle(13.sp, palette.ink, bold = true),
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clickable(onClick = onDisable)
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        } else {
            Text(
                text = "已停用",
                style = monoStyle(12.sp, palette.inkMuted)
            )
        }
    }
}
