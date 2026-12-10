package com.timereceipt.app.ui.receipt

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.ui.rememberEnterProgress

/**
 * 小票卷：今天所有单据，最新在上，单据之间用锯齿撕口分隔。
 *
 * M8：新增单据 translateY -16dp→0 + alpha 0→1 + 高度 0→自然高（animateContentSize）。
 * [previousCount] 为上次见过的单据数（标记存 MainViewModel，切 Tab / 轮询不重播）；
 * 默认 = 当前数量，预览页等未接线调用点保持静态。ZigzagTear 留在 key() 之外。
 *
 * @param unitName 应付单位名（「个单词」等），由调用方从设置里取，组件不自己拼。
 */
@Composable
fun ReceiptPaper(
    receipts: List<Receipt>,
    unitName: String,
    modifier: Modifier = Modifier,
    onReceiptClick: ((Receipt) -> Unit)? = null,
    previousCount: Int = receipts.size,
    onCountSeen: (Int) -> Unit = {},
    motionEnabled: Boolean = true
) {
    if (receipts.isEmpty()) {
        EmptyReceiptHint(
            text = "今天还没开张",
            hint = "去刷点什么，小票会自己打出来",
            modifier = modifier
        )
        return
    }

    val ordered = receipts.sortedByDescending { it.timestamp }
    // size 变化那一刻捕获新增数；标记回写后 remember 保持，避免动画中途被掐断
    val newCount = remember(receipts.size) {
        (receipts.size - previousCount).coerceAtLeast(0)
    }
    LaunchedEffect(receipts.size) {
        if (receipts.size > previousCount) onCountSeen(receipts.size)
    }
    Column(modifier = modifier.fillMaxWidth()) {
        ordered.forEachIndexed { index, receipt ->
            if (index > 0) {
                ZigzagTear()
            }
            key(receipt.id) {
                val isNew = index < newCount
                var expanded by remember { mutableStateOf(!isNew || !motionEnabled) }
                LaunchedEffect(Unit) { if (isNew) expanded = true }
                val p = rememberEnterProgress(
                    play = isNew && motionEnabled,
                    durationMs = MotionSpec.ITEM_ENTER_MS,
                    useSettleSpring = true
                )
                Box(
                    modifier = Modifier
                        .animateContentSize(
                            tween(MotionSpec.ITEM_HEIGHT_MS, easing = LinearOutSlowInEasing)
                        )
                        .graphicsLayer {
                            alpha = p
                            translationY = (1f - p) * MotionSpec.ITEM_DY_DP.dp.toPx()
                        }
                ) {
                    if (expanded) {
                        ReceiptCard(
                            receipt = receipt,
                            unitName = unitName,
                            onClick = onReceiptClick?.let { click -> { click(receipt) } }
                        )
                    }
                }
            }
        }
    }
}
