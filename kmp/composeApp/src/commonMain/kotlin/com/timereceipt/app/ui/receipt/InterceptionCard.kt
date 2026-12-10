package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.InterceptionContent
import com.timereceipt.app.domain.Tone

/**
 * 形态 2 · 软拦截小票（**保留小票的形，去掉账的语义**）。
 *
 * 规格 §7：保留纸纹、手写体、撕口、墨色系；去掉商品行 / 应付 / 赊账时长 / 金额 / 印章文字。
 * 票面只剩三样东西：**抬头（时段短语）+ 目标行（手写体）+ 一句提示**。
 *
 * ## 配色纪律
 *
 * - 红色 `accent` **本组件完全不用**：规格允许红色只出现在「今天还没做 / 已超时」语义上，
 *   而形态 2 **不统计时长、不记账**，没有这类语义 → 没有红色比乱用红色更安全。
 * - 目标行用蓝色笔 `pen`（= 用户自己写下的），第四轮分层里的「人写层」。
 * - 其余文字一律 `ink` / `inkMuted` / `inkFaint` + 等宽字（机器层）。
 *
 * ## 分层
 *
 * - 目标行：手写体，**不小于 13sp**（[handStyle] 内部强制）。
 * - 抬头 / 提示 / 按钮：等宽字（[monoStyle]）。
 *
 * ## 组件内不做判断
 *
 * 弹不弹、弹什么全部由 commonMain 的 [com.timereceipt.app.domain.InterceptionContentPolicy]
 * 算好（[content]）；本组件只照着画。
 *
 * @param content 内容决策结果。
 * @param appLabel 被拦截的应用名（可空；拿来只做「这张票是因为哪个 App」的提示）。
 * @param maxHeightDp 卡片最大高度（dp）；浮窗宿主按屏幕高度的 40% 传进来。
 * @param onDismiss 「知道了」按钮回调（= 用户划走）。
 */
@Composable
fun InterceptionCard(
    content: InterceptionContent,
    modifier: Modifier = Modifier,
    appLabel: String? = null,
    maxHeightDp: Int = 320,
    onDismiss: () -> Unit
) {
    val palette = rememberReceiptPalette()
    val shape = RoundedCornerShape(4.dp)

    // 目标为空（空白）时按「没有目标」处理：只画时段短语，不画目标行。
    val goal = content.goalText?.trim()?.takeIf { it.isNotEmpty() }
    val bodyLines = content.body.lines()
    val slotLine = bodyLines.firstOrNull()?.takeIf { it.isNotBlank() } ?: content.title
    // 有目标时，正文第二行起是提示语；无目标时正文 == 抬头，不重复画。
    val hintLines = if (goal != null) bodyLines.drop(1).filter { it.isNotBlank() } else emptyList()
    // 语气档位只影响提示行的墨色深浅（规格 §4.1 L3：只做两档）。
    val firm = content.tone == Tone.FIRM

    Column(
        modifier = modifier
            .widthIn(max = 320.dp)
            .heightIn(max = maxHeightDp.dp)
            .clip(shape)
            .background(palette.paper)
            // 第四轮 T1：纸面纹理（与纸同一 Modifier 链）
            .paperTexture(palette.grain)
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        // 抬头行：时段短语（左）+ 应用名（右，机器层的淡色小字）
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = slotLine,
                style = monoStyle(13.sp, palette.ink, bold = true)
            )
            Spacer(modifier = Modifier.weight(1f))
            if (!appLabel.isNullOrBlank()) {
                Text(text = appLabel, style = monoStyle(11.sp, palette.inkFaint))
            }
        }

        // 撕口：保留「从纸卷上撕下来」的形
        ZigzagTear(modifier = Modifier.padding(top = 2.dp))

        if (goal != null) {
            // 目标行：用户自己写的那一句 → 手写体（人写层）
            Text(
                text = content.title,
                style = handStyle(15.sp, palette.pen),
                modifier = Modifier.padding(top = 2.dp)
            )
            // 第四轮 T3：手写行下 1dp handRule 横线（轻于 rule，不承载文字）
            Box(
                modifier = Modifier
                    .padding(top = 4.dp)
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(palette.handRule)
            )
        } else {
            // 没有目标：抬头就是全部内容（正文与抬头是同一句，不重复画）
            Text(
                text = content.title,
                style = monoStyle(16.sp, palette.ink, bold = true),
                modifier = Modifier.padding(top = 2.dp)
            )
        }

        for (line in hintLines) {
            Text(
                text = line,
                style = monoStyle(12.sp, if (firm) palette.ink else palette.inkMuted),
                modifier = Modifier.padding(top = 6.dp)
            )
        }

        DashedDivider(modifier = Modifier.padding(top = 10.dp, bottom = 8.dp))

        // 「知道了」= 划走。刻意不用红色（红色只留给「已超时」语义，形态 2 没有）。
        Box(
            modifier = Modifier
                .align(Alignment.End)
                .border(1.dp, palette.rule, RoundedCornerShape(3.dp))
                .clickable(onClick = onDismiss)
                .padding(horizontal = 14.dp, vertical = 7.dp)
        ) {
            Text(text = "知道了", style = monoStyle(13.sp, palette.ink, bold = true))
        }
    }
}
