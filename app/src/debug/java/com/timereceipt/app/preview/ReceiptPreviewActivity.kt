package com.timereceipt.app.preview

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.domain.Receipt
import com.timereceipt.app.domain.ReceiptKind
import com.timereceipt.app.domain.TriggerType
import com.timereceipt.app.ui.charts.HourlyBarChart
import com.timereceipt.app.ui.charts.RankItem
import com.timereceipt.app.ui.charts.RankList
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.PermissionBanner
import com.timereceipt.app.ui.receipt.QuotaProgressBar
import com.timereceipt.app.ui.receipt.ReceiptCard
import com.timereceipt.app.ui.receipt.ReceiptCell
import com.timereceipt.app.ui.receipt.ReceiptCheck
import com.timereceipt.app.ui.receipt.ReceiptColorOverride
import com.timereceipt.app.ui.receipt.ReceiptLineField
import com.timereceipt.app.ui.receipt.ReceiptHero
import com.timereceipt.app.ui.receipt.ReceiptPaper
import com.timereceipt.app.ui.receipt.ReceiptTotals
import com.timereceipt.app.ui.receipt.VerticalDashedDivider
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import java.util.Calendar

/**
 * T5 自测预览页。只在 debug 源集，不进正式包。
 *
 * 假数据全部写死，只依赖 domain/Models.kt，不依赖 data/ 与 domain/ 的其他类型。
 */
class ReceiptPreviewActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) darkColorScheme() else lightColorScheme()
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    PreviewScreen()
                }
            }
        }
    }
}

private const val UNIT_NAME = "个单词"

private fun todayAt(hour: Int, minute: Int): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, hour)
    cal.set(Calendar.MINUTE, minute)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}

private val fakeReceipts = listOf(
    Receipt(
        id = 1L,
        timestamp = todayAt(20, 31),
        pkg = "com.ss.android.ugc.aweme",
        appLabel = "抖音",
        minutes = 20,
        dueUnits = 13,
        note = "就看一眼，马上回",
        kind = ReceiptKind.CREDIT,
        trigger = TriggerType.SESSION_LIMIT
    ),
    Receipt(
        id = 2L,
        timestamp = todayAt(21, 5),
        pkg = "com.tencent.mm",
        appLabel = "微信",
        minutes = 5,
        dueUnits = 4,
        note = "等一条回复就关",
        kind = ReceiptKind.CREDIT,
        trigger = TriggerType.DAILY_LIMIT
    ),
    Receipt(
        id = 3L,
        timestamp = todayAt(22, 12),
        pkg = "com.ss.android.ugc.aweme",
        appLabel = "抖音",
        minutes = 0,
        dueUnits = 0,
        note = "",
        kind = ReceiptKind.REFUND,
        trigger = TriggerType.SESSION_LIMIT
    )
)

private val fakeHourly = intArrayOf(
    0, 0, 0, 0, 0, 0, 12, 40, 95, 180, 240, 300,
    210, 260, 180, 420, 610, 540, 330, 260, 180, 90, 40, 10
)

private val fakeEmptyHourly = IntArray(24)

private val fakeRank = listOf(
    RankItem("抖音", 1860L, 21),
    RankItem("微信", 1320L, 15),
    RankItem("哔哩哔哩", 900L, 10),
    RankItem("知乎", 480L, 5)
)

@Composable
private fun PreviewScreen() {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            SectionLabel("权限横幅")
            PermissionBanner(
                text = "无障碍服务未连接，无法统计消费时长",
                actionText = "去开启",
                onAction = { }
            )
        }

        item {
            SectionLabel("合计区")
            ReceiptTotals(
                totalSeconds = 4320L,
                dueUnits = 48,
                unitName = UNIT_NAME,
                limitMinutes = 90,
                credits = 2,
                refunds = 1
            )
        }

        item {
            SectionLabel("小票卷（最新在上）")
            ReceiptPaper(
                receipts = fakeReceipts,
                unitName = UNIT_NAME,
                onReceiptClick = { }
            )
        }

        item {
            SectionLabel("单张赊账单")
            ReceiptCard(
                receipt = fakeReceipts[0],
                unitName = UNIT_NAME
            )
        }

        item {
            SectionLabel("单张退货单")
            ReceiptCard(
                receipt = fakeReceipts[2],
                unitName = UNIT_NAME
            )
        }

        item {
            SectionLabel("空态提示")
            EmptyReceiptHint("今天还没有小票")
        }

        item {
            SectionLabel("24 小时柱状图（有数据）")
            HourlyBarChart(hourlySeconds = fakeHourly)
        }

        item {
            SectionLabel("24 小时柱状图（全 0）")
            HourlyBarChart(hourlySeconds = fakeEmptyHourly)
        }

        item {
            SectionLabel("商品排行")
            RankList(items = fakeRank, unitName = UNIT_NAME)
        }

        item {
            SectionLabel("深色模式预览")
            ReceiptColorOverride(dark = true) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(3.dp))
                        .background(Color(0xFF1C1B19))
                        .padding(12.dp)
                ) {
                    ReceiptCard(
                        receipt = fakeReceipts[0],
                        unitName = UNIT_NAME
                    )
                    DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                    ReceiptTotals(
                        totalSeconds = 4320L,
                        dueUnits = 48,
                        unitName = UNIT_NAME,
                        limitMinutes = 90,
                        credits = 2,
                        refunds = 1
                    )
                }
            }
        }

        item {
            SectionLabel("额度进度条（4 态）")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                QuotaProgressBar(usedSeconds = 0L, limitMinutes = 90)
                QuotaProgressBar(usedSeconds = 2700L, limitMinutes = 90)
                QuotaProgressBar(usedSeconds = 5400L, limitMinutes = 90)
                QuotaProgressBar(usedSeconds = 7200L, limitMinutes = 90)
            }
        }

        item {
            SectionLabel("合计区 · 超额（额度行应红）")
            ReceiptTotals(
                totalSeconds = 7200L,
                dueUnits = 80,
                unitName = UNIT_NAME,
                limitMinutes = 90,
                credits = 3,
                refunds = 1
            )
        }

        item {
            SectionLabel("合计区 · 额度关闭（无进度条）")
            ReceiptTotals(
                totalSeconds = 7200L,
                dueUnits = 80,
                unitName = UNIT_NAME,
                limitMinutes = 0,
                credits = 3,
                refunds = 1
            )
        }

        item {
            SectionLabel("退货单 · 纸面底（纸叠纸）")
            val palette = rememberReceiptPalette()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.paper)
                    .padding(14.dp)
            ) {
                ReceiptCard(
                    receipt = fakeReceipts[2],
                    unitName = UNIT_NAME
                )
            }
        }

        item {
            SectionLabel("撕票主按钮 · 禁用 / 启用（参数复刻，验配方不验真实页布局）")
            val palette = rememberReceiptPalette()
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Button(
                    onClick = { },
                    enabled = false,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    border = BorderStroke(1.dp, palette.inkFaint),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.paper,
                        disabledContainerColor = palette.paper,
                        disabledContentColor = palette.inkFaint
                    )
                ) {
                    Text(
                        text = "撕票 · 赊账 5 分钟",
                        style = monoStyle(15.sp, LocalContentColor.current, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }
                Button(
                    onClick = { },
                    enabled = true,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(4.dp),
                    border = null,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = palette.accent,
                        contentColor = palette.paper,
                        disabledContainerColor = palette.paper,
                        disabledContentColor = palette.inkFaint
                    )
                ) {
                    Text(
                        text = "撕票 · 赊账 5 分钟",
                        style = monoStyle(15.sp, LocalContentColor.current, bold = true),
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        item {
            SectionLabel("票面输入 · 正常 / isError")
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                ReceiptLineField(
                    value = "",
                    onValueChange = { },
                    label = "备注（必填）",
                    placeholder = "写下你为什么还要刷"
                )
                ReceiptLineField(
                    value = "abc",
                    onValueChange = { },
                    label = "备注（必填）",
                    isError = true
                )
            }
        }

        item {
            SectionLabel("预设格 · 选中 / 未选")
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReceiptCell(
                    title = "背单词",
                    subtitle = "40 个单词",
                    selected = true,
                    onClick = { },
                    modifier = Modifier.weight(1f)
                )
                VerticalDashedDivider(modifier = Modifier.width(9.dp))
                ReceiptCell(
                    title = "看书",
                    subtitle = "20 页",
                    selected = false,
                    onClick = { },
                    modifier = Modifier.weight(1f)
                )
            }
        }

        item {
            SectionLabel("票面勾选框 · 未选 / 选中")
            Row(verticalAlignment = Alignment.CenterVertically) {
                ReceiptCheck(checked = false, onCheckedChange = { })
                ReceiptCheck(checked = true, onCheckedChange = { })
            }
        }

        item {
            SectionLabel("柱状图 · 单根柱（峰值标注）")
            HourlyBarChart(hourlySeconds = IntArray(24) { if (it == 21) 720 else 0 })
        }

        item {
            SectionLabel("空态提示 · 带第二行")
            EmptyReceiptHint(
                text = "今天还没有小票",
                hint = "打开你管控的商品，小票会自动打印"
            )
        }

        item {
            SectionLabel("主票 ReceiptHero（第三轮新增）")
            ReceiptHero(
                totalSeconds = 4320L,
                dueUnits = 48,
                unitName = UNIT_NAME,
                limitMinutes = 90,
                credits = 2,
                refunds = 1,
                dateStamp = "20261206"
            )
        }

        item {
            SectionLabel("退货单 · 蓝状态与印章（第三轮新增）")
            val palette = rememberReceiptPalette()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.paper)
                    .padding(14.dp)
            ) {
                ReceiptCard(
                    receipt = fakeReceipts[2],
                    unitName = UNIT_NAME
                )
            }
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium.copy(fontFamily = FontFamily.Monospace),
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}
