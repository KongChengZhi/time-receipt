# 时间小票 · 第二轮 UI 改进 · 实施工单（定稿）

> 版本：定稿（2026-12-05）· 产出方式：视觉设计指导 Agent 两轮评审 + root 逐题拍板
> 本轮**无真机**：验证仅编译 + 单元测试；视觉验收推迟到手机回来（见 §三）。
> root 对评审稿的 7 条修正 C1–C7 **全部接受**；两个遗留确认点拍板为：
> ① `quotaLineText` 放新建 `ui/receipt/QuotaLine.kt`（零 Compose 依赖，规避 JVM 单测 classpath 风险）；
> ② 商品列表**本轮不加行间分隔线**（desk 间隙已完成分隔，线落缝里会读作浮线）。
> 可选项 R28（GoodsTab 竖虚线补 width）、R30（Tab 指示器换 desk）**留待真机回来后**再议，本轮不做。

## 零、已接受的 7 条修正（实施时必须遵守）

- **C1**：`quotaLineText` / `isOverQuota` 放新建 `ui/receipt/QuotaLine.kt`，只 import `Pricing` 与 `kotlin.math.roundToInt`，零 `androidx.*`。不要放 `ReceiptTotals.kt`（该类其余签名引用 Compose 类型，JVM 单测加载有 classpath 风险；本项目已踩过 mockable jar 坑）。
- **C2**：`VerticalDashedDivider` 实现是 `Canvas(modifier.height(30.dp))`，**不传 width 时在 Row 里宽 0**，竖线只露 0.5dp。所有新增调用点必须传 `Modifier.width(9.dp)`。
- **C3**：预览页 Surface 是 Material 默认 background（非 paper），删 ReceiptCard shadow 后现有 4 个单据 item 会失去纸边。**只新增**一个「退货单包 paper 底容器」item 补验收能力，不改现有 item。
- **C4**：商品列表不加行间 DashedDivider（desk 间隙即分隔）；「看不出哪个被管控」由 ReceiptCheck 墨色选中态解决。
- **C5**：`CreditActivity`「缺少 pkg 参数，无法撕票」改 `ink` + bold（不在红色白名单内）。
- **C6**：ReceiptCheck 外层用 `Modifier.size(48.dp)`（不用 `minimumInteractiveComponentSize()`，免 API opt-in 风险），与 Material Checkbox 占位一致，行布局不变。
- **C7**：desk 引入后 GoodsTab 搜索空态直接落 desk（inkMuted 对 desk 4.23:1 不达标）→ `EmptyReceiptHint` 加 `surface: Boolean = false`，为 true 时 paper 底 + padding；仅 GoodsTab 搜索空态传 true。

**红色白名单（Q2 档 1 全量收敛后，accent 只允许出现在）**：应付数字/金额、额度到线进度条与红点、超额额度行、撕票主按钮填充、备注光标、今日损失句中的数字段、撕票页票尾合计行。其余选中/强调一律 ink（+bold）或 inkMuted / bannerInk。

## 一、实施工单

**依赖顺序（编译期硬依赖）**：
§1 ReceiptTheme.desk → §2 ReceiptApp；§3 QuotaLine.kt → §4 ReceiptTotals → §5 QuotaLineTest；§7 ReceiptCheck.kt → §9 GoodsTab；§6 EmptyReceiptHint → §8 ReceiptPaper / §9 GoodsTab / §14 BillsTab。其余无依赖。

**风险口径**：低 = 常量/颜色/文案；中 = 字号/padding/组件结构；高 = 容器体系。

### §1 · `ui/receipt/ReceiptTheme.kt` — 新增 desk 字段（低/小）

`ReceiptPalette` data class 在 `paper` 之后插入 `val desk: Color,`（注释：桌面色，纸叠在它上面）。
`LightPalette` 加 `desk = Color(0xFFE4DCCB),`；`DarkPalette` 加 `desk = Color(0xFF0F0E0D),`（均在 paper 之后）。
KDoc 补：`浅色纸 #FAF7F0 叠在桌面 #E4DCCB 上，深色纸 #1C1B19 叠在桌面 #0F0E0D 上；面板与单据一律用 paper，只有 Scaffold 背景用 desk。`
**约束**：现有 20 个色值一个不动；全项目仅这两处构造 ReceiptPalette。

### §2 · `ui/ReceiptApp.kt` — 背景换 desk + Tab 去红（低/小）

1. `:51` `containerColor = MaterialTheme.colorScheme.background,` → `containerColor = palette.desk,`
   **不要**改 `ReceiptThemeRoot` 的 `background = palette.paper`；`NavigationBar(containerColor = palette.paper)` 不动。
2. `NavigationBarItemDefaults.colors`：`selectedIconColor = palette.ink`、`selectedTextColor = palette.ink`（原 accent）；`indicatorColor = palette.bannerBg` 不动；unselected 两色不动。
3. `:69` TabGlyph `color = if (selected) palette.ink else palette.inkFaint`。
4. `:76` label `color = if (selected) palette.ink else palette.inkMuted`。

### §3 · `ui/receipt/QuotaLine.kt` — 新建（低/小）

```kotlin
package com.timereceipt.app.ui.receipt

import com.timereceipt.app.domain.Pricing
import kotlin.math.roundToInt

/**
 * 额度行的文字。纯函数，不依赖 Compose，方便 JVM 单测。
 *
 * - 额度 <= 0（规则关闭）：「额度 未设置」
 * - 未超额：「额度 N 分钟 · 已用 P%」，P 四舍五入后夹在 0..100
 * - 超额：「额度 N 分钟 · 已用尽 · 超额 {时长}」
 */
internal fun quotaLineText(totalSeconds: Long, limitMinutes: Int): String {
    if (limitMinutes <= 0) return "额度 未设置"
    val limitSeconds = limitMinutes * 60L
    val over = totalSeconds - limitSeconds
    return if (over > 0L) {
        "额度 $limitMinutes 分钟 · 已用尽 · 超额 ${Pricing.formatDuration(over)}"
    } else {
        val percent = (totalSeconds.toDouble() / limitSeconds.toDouble() * 100.0)
            .roundToInt()
            .coerceIn(0, 100)
        "额度 $limitMinutes 分钟 · 已用 $percent%"
    }
}

/** 是否已超额；用于把额度行染成应付红。 */
internal fun isOverQuota(totalSeconds: Long, limitMinutes: Int): Boolean =
    limitMinutes > 0 && totalSeconds > limitMinutes * 60L
```

### §4 · `ui/receipt/ReceiptTotals.kt` — 额度行调纯函数 + 超额染红（低/小）

1. 删除 `:37-44` 整段 `val quotaLine = ...`。
2. 额度行 Text 替换为：
```kotlin
Text(
    text = quotaLineText(totalSeconds, limitMinutes),
    style = monoStyle(
        13.sp,
        if (isOverQuota(totalSeconds, limitMinutes)) palette.accent else palette.inkMuted
    ),
    modifier = Modifier.padding(bottom = 4.dp)
)
```
3. 删除 `import kotlin.math.roundToInt`；**保留** `Pricing` 导入（大数字仍在用）。
4. KDoc 改为：`额度为 0（规则关闭）时只显示「额度 未设置」，不画进度条。超额时显示「已用尽 · 超额 X」，额度行染应付红；进度条封顶 100% 并在末端点红点。`
**不动**：QuotaProgressBar 调用、26sp 大数字、18sp accent 应付、次数行。

### §5 · `app/src/test/java/com/timereceipt/app/ui/QuotaLineTest.kt` — 新建（root 额外授权）

```kotlin
package com.timereceipt.app.ui

import com.timereceipt.app.ui.receipt.isOverQuota
import com.timereceipt.app.ui.receipt.quotaLineText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 额度行文案（quotaLineText）的边界验证。
 */
class QuotaLineTest {

    @Test
    fun `额度为零_显示未设置且不算超额`() {
        assertEquals("额度 未设置", quotaLineText(7200L, 0))
        assertFalse(isOverQuota(7200L, 0))
    }

    @Test
    fun `零消费_已用零百分比`() {
        assertEquals("额度 90 分钟 · 已用 0%", quotaLineText(0L, 90))
    }

    @Test
    fun `中途_四舍五入到整数百分比`() {
        assertEquals("额度 90 分钟 · 已用 22%", quotaLineText(1200L, 90))
    }

    @Test
    fun `四舍五入_1214秒为22_1216秒为23`() {
        assertEquals("额度 90 分钟 · 已用 22%", quotaLineText(1214L, 90))
        assertEquals("额度 90 分钟 · 已用 23%", quotaLineText(1216L, 90))
    }

    @Test
    fun `四舍五入边界_1215秒为23`() {
        // 1215 / 5400 * 100 = 22.5，roundToInt 对 .5 进位 → 23
        assertEquals("额度 90 分钟 · 已用 23%", quotaLineText(1215L, 90))
    }

    @Test
    fun `恰好用尽_显示百分之百且不算超额`() {
        assertEquals("额度 90 分钟 · 已用 100%", quotaLineText(5400L, 90))
        assertFalse(isOverQuota(5400L, 90))
    }

    @Test
    fun `差一秒用尽_仍显示百分之百且不算超额`() {
        assertEquals("额度 90 分钟 · 已用 100%", quotaLineText(5399L, 90))
        assertFalse(isOverQuota(5399L, 90))
    }

    @Test
    fun `超额_显示已用尽与超额分钟`() {
        assertEquals("额度 90 分钟 · 已用尽 · 超额 30 分钟", quotaLineText(7200L, 90))
        assertTrue(isOverQuota(7200L, 90))
    }

    @Test
    fun `超额不足一分钟_按秒显示`() {
        assertEquals("额度 1 分钟 · 已用尽 · 超额 1 秒", quotaLineText(61L, 1))
    }

    @Test
    fun `超额跨小时_按小时与分显示`() {
        assertEquals("额度 90 分钟 · 已用尽 · 超额 1 小时 12 分", quotaLineText(9720L, 90))
    }
}
```

**边界用例失败时的正确处理**：`四舍五入边界_1215秒为23` 若失败（得 22），属规格边界，**回报 root**，不要改 `quotaLineText` 迁就测试、不要删用例、不要 @Ignore。其余 9 例无浮点边界风险。
**约束**：不改现有 5 个测试类。

### §6 · `ui/receipt/EmptyReceiptHint.kt` — 加 hint 与 surface（低/小）

签名：`fun EmptyReceiptHint(text: String, modifier: Modifier = Modifier, hint: String? = null, surface: Boolean = false)`。
容器：
```kotlin
Column(
    modifier = modifier
        .fillMaxWidth()
        .then(
            if (surface) {
                Modifier
                    .background(palette.paper)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            } else {
                Modifier
            }
        ),
    horizontalAlignment = Alignment.CenterHorizontally
)
```
现有 Text 之后、底部 DashedDivider 之前插入：
```kotlin
if (hint != null) {
    Text(
        text = hint,
        style = monoStyle(12.sp, palette.inkFaint),
        textAlign = TextAlign.Center,
        modifier = Modifier.padding(top = 4.dp)
    )
}
```
新增 import `androidx.compose.foundation.background`。第一行 text 保持 13sp inkMuted；底部 DashedDivider padding 不变。

### §7 · `ui/receipt/ReceiptCheck.kt` — 新建（中/中）

```kotlin
package com.timereceipt.app.ui.receipt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * 票面勾选框：20dp 方格。
 *
 * - 未选 = 纸底 + 1.5dp 墨灰描边
 * - 选中 = 墨底 + 纸色两段折线对勾（自绘，不用图标库）
 *
 * 外层固定 48dp 触摸目标，与 Material Checkbox 的占位完全一致，
 * 替换后不改变行布局。选中态用墨色而不是应付红——红只表示「欠」。
 */
@Composable
fun ReceiptCheck(
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier
) {
    val palette = rememberReceiptPalette()
    val shape = RoundedCornerShape(2.dp)
    Box(
        modifier = modifier
            .size(48.dp)
            .toggleable(
                value = checked,
                role = Role.Checkbox,
                onValueChange = onCheckedChange
            ),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(20.dp)
                .clip(shape)
                .background(if (checked) palette.ink else palette.paper)
                .border(1.5.dp, if (checked) palette.ink else palette.inkMuted, shape)
        ) {
            if (checked) {
                Canvas(modifier = Modifier.size(20.dp)) {
                    val w = size.width
                    val h = size.height
                    val stroke = 1.5.dp.toPx()
                    drawLine(
                        color = palette.paper,
                        start = Offset(w * 0.24f, h * 0.52f),
                        end = Offset(w * 0.44f, h * 0.72f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                    drawLine(
                        color = palette.paper,
                        start = Offset(w * 0.44f, h * 0.72f),
                        end = Offset(w * 0.78f, h * 0.30f),
                        strokeWidth = stroke,
                        cap = StrokeCap.Round
                    )
                }
            }
        }
    }
}
```

### §8 · `ui/receipt/ReceiptPaper.kt` — 空态补 hint（低/小）

空态改：`EmptyReceiptHint(text = "今天还没有小票", hint = "打开被管控的商品，小票会自动打印", modifier = modifier)`。不加 surface（在 ReceiptPanel 内）。

### §9 · `ui/GoodsTab.kt` — 换 ReceiptCheck + 空态 surface + 字号/颜色（低/小）

1. `:224-232` 整块 Checkbox 替换为 `ReceiptCheck(checked = managed, onCheckedChange = { onToggle(it) })`。删 import `material3.Checkbox`、`material3.CheckboxDefaults`；新增 `ui.receipt.ReceiptCheck`。**ManagedAppRow 行容器一行不动**（48dp 外框与原占位一致）。
2. 搜索空态：`EmptyReceiptHint(text = "没有匹配的应用", hint = "换个关键词，或清空搜索框", surface = true)`。
3. `:255` 包名 `monoStyle(11.sp, palette.inkFaint)` → `monoStyle(12.sp, palette.inkMuted)`。
4. `:277-280` 提醒强度单选 `selectedColor = palette.ink`（原 accent），unselected 不动。
5. **不加行间分隔线**（C4）；`spacedBy(10.dp)` 不动。R28 本轮不做。

### §10 · `ui/OnboardingCard.kt` — 字号/颜色/紧凑态/分隔符（低/小）

1. 紧凑态列表行：`text = pendingManual.joinToString(" · ")`（原 `" / "` + `" 待确认"`），13sp inkMuted 不变；标题不变。
2. 「去设置」`monoStyle(13.sp, palette.ink, bold = true)`（原 accent）；clickable/padding 保留。
3. 「去设置」与「以后再说」之间插 `VerticalDashedDivider(modifier = Modifier.width(9.dp))`（**必须带 width**，C2）。
4. 紧凑态「以后再说」`monoStyle(13.sp, palette.inkMuted)`，**删除** `fontWeight = FontWeight.Bold` 行。
5. 展开态「以后再说」同样处理。
6. `MANUAL_ITEMS` 第三项改 `"后台弹出界面"`；展开态 GuideRow 标题保留「后台弹出界面（小米）」。
7. `:199` 状态色 `if (done) palette.inkMuted else palette.ink`（原 accent），bold 保留。
8. `:206` 动作色 `palette.ink`（原 accent），bold 保留。
9. `:216` hint `monoStyle(12.sp, palette.inkMuted)`（原 11sp inkFaint）。
新增 import `ui.receipt.VerticalDashedDivider`（width 已在）。
**不动**：序号色、五项 hint 文案与 intent、dismissGuide、GuideRow 结构。已知代价：展开态增高约 10–15dp（root 已接受）。

### §11 · `ui/receipt/PermissionBanner.kt` — 圆角 + 动作色（低/小）

1. Row modifier 在 background 前加 `.clip(RoundedCornerShape(4.dp))`。
2. `:53` 动作色 `monoStyle(13.sp, palette.bannerInk, bold = true)`（原 accent）。
新增 import `androidx.compose.ui.draw.clip`、`androidx.compose.foundation.shape.RoundedCornerShape`。
**不动**：左侧 3dp×34dp 竖线、bannerBg 底、12sp bannerInk 正文。

### §12 · `ui/UiHelpers.kt` — TabGlyph 第三根柱（低/小）

`:168` `for (i in 0 until 2)` → `for (i in 0 until 3)`（heights 数组本有 3 值，第 3 根从未画出；右边缘 0.948w < w）。
**不动**：ReceiptPanel、SectionHeader、ReceiptThemeRoot 全部映射、rememberIconPainter。

### §13 · `ui/TodayTab.kt` — 今日损失拆色 + 15sp（低/小）

`:95-100` 替换为：
```kotlin
val units = Pricing.dueUnits(seconds, state.unitsPerHour)
Text(
    text = buildAnnotatedString {
        withStyle(SpanStyle(color = palette.ink)) {
            append("这 ${Pricing.formatDuration(seconds)}本来够完成 ")
        }
        withStyle(SpanStyle(color = palette.accent, fontWeight = FontWeight.Bold)) {
            append("$units ${state.unitName}")
        }
    },
    style = monoStyle(15.sp, palette.ink)
)
```
删除原 `fontWeight = FontWeight.Bold`。新增 import `SpanStyle`、`buildAnnotatedString`、`withStyle`；FontWeight 导入保留（全机总时长仍在用）。
**文案一字不动**（规格 §1.7）。**不动**：副行、空态、ReceiptTotals/ReceiptPaper 调用、总开关面板。

### §14 · `ui/BillsTab.kt` — 复用 ReceiptTotals + 词汇修正 + 行重构 + 空态（中/小）

1. `:80-94` 整块替换为：
```kotlin
item(key = "big") {
    ReceiptPanel(title = "今日合计") {
        ReceiptTotals(
            totalSeconds = state.today.totalSeconds,
            dueUnits = Pricing.dueUnits(state.today.totalSeconds, state.unitsPerHour),
            unitName = state.unitName,
            limitMinutes = state.dailyLimitMinutes,
            credits = state.today.receipts.size,
            refunds = state.today.refunds
        )
    }
}
```
新增 import `ui.receipt.ReceiptTotals`；palette / Pricing 导入保留。
2. `:113-119` 「折合」→「应付」：`"本周合计 ${Pricing.formatDuration(weekSummary.totalSeconds)} · 应付 " + "${Pricing.dueUnits(weekSummary.totalSeconds, state.unitsPerHour)} ${state.unitName}"`（15sp ink bold 不变，**不染红**）。
3. `:129-149` 本周每 App 行整段替换为：
```kotlin
weekSummary.perPackage.forEach { entry ->
    val label = vm.labelOf(entry.key)
    val units = Pricing.dueUnits(entry.value, state.unitsPerHour)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = monoStyle(13.sp, palette.ink),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = "${Pricing.formatDuration(entry.value)} · 应付 $units ${state.unitName}",
            style = monoStyle(13.sp, palette.inkMuted),
            maxLines = 1
        )
    }
}
```
删除 `width(126.dp)`、「本周为 $label 支付」、第二处「折合」。新增 import `androidx.compose.ui.text.style.TextOverflow`；width 导入若未使用可删。
4. 排行空态加 `hint = "打开被管控的商品后，这里会开始计时"`。
5. 本周空态加 `hint = "打开被管控的商品后，这里会按天累计"`。
6. 全部单据空态加 `hint = "撕票或退货后，单据会留在这里"`。
**不动**：rankItems/weekSummary/allReceipts 计算、图表调用、面板标题副标题。

### §15 · `ui/charts/HourlyBarChart.kt` — 高度/峰值标注/去红/刻度（中/中）

1. 画布 `.height(150.dp)` → `.height(120.dp)`。
2. 常量：`val peakHour = values.indexOfFirst { it > 0 && it == maxValue }`；`axisHeight = 18.dp.toPx()`（原 16）；`topGap = 22.dp.toPx()`（原 4）。
3. 柱子颜色一律 `palette.inkMuted`（删 `if (value == maxValue) palette.accent else ...`）。
4. 柱循环后、刻度循环前插峰值标注：
```kotlin
if (peakHour >= 0) {
    val labelStyle = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = 11.sp,
        color = palette.ink
    )
    val layout = textMeasurer.measure(
        Pricing.formatDuration(maxValue.toLong()),
        style = labelStyle
    )
    val centerX = peakHour * slot + slot / 2f
    val x = (centerX - layout.size.width / 2f)
        .coerceIn(0f, (size.width - layout.size.width).coerceAtLeast(0f))
    val y = (topGap - 2.dp.toPx() - layout.size.height).coerceAtLeast(0f)
    drawText(textLayoutResult = layout, topLeft = Offset(x, y))
}
```
（峰值柱顶 y 恒等于 topGap；22dp − 2dp − 文本高约 14dp ≈ 6dp，不出画布；indexOfFirst 保证并列取最左。）
5. 刻度 `fontSize = 11.sp`、`color = palette.inkMuted`（原 10sp inkFaint）。
6. KDoc 补：最高柱顶上方标时长（并列取最左）；全柱墨灰，红只留额度到线。
新增 import `com.timereceipt.app.domain.Pricing`（只读引用）。**不做**当前小时竖虚线。

### §16 · `ui/charts/RankList.kt` — 去红 + 序号色（低/小）

1. `:79` 序号 `monoStyle(12.sp, palette.inkMuted)`（原 inkFaint）。
2. `:111` 进度条 `.background(palette.inkMuted)`（删 isTop accent 分支）。
**不动**：isTop 对 label 的 bold、列结构、3dp 条高、归一化。

### §17 · `ui/receipt/ReceiptFields.kt` — ReceiptCell 选中底 + isError 只染横线（低/小）

1. `:84` `textStyle = monoStyle(14.sp, palette.ink)`（删 isError 分支）；`:85` cursorBrush accent **保留**。
2. `:98` `DashedDivider(color = if (isError) palette.inkMuted else palette.rule)`（签名不变、1dp 不加粗）。
3. ReceiptCell 容器：
```kotlin
Column(
    modifier = modifier
        .clip(RoundedCornerShape(2.dp))
        .background(if (selected) palette.bannerBg else Color.Transparent)
        .clickable(onClick = onClick)
        .padding(horizontal = 6.dp, vertical = 8.dp),
    horizontalAlignment = Alignment.CenterHorizontally
)
```
4. 标题 `monoStyle(13.sp, palette.ink, bold = selected)`（原 selected accent）。
新增 import `background`、`RoundedCornerShape`、`clip`、`Color`。
**不动**：VerticalDashedDivider 实现、ReceiptLineField 布局与 placeholder、QuotaProgressBar。

### §18 · `ui/receipt/ReceiptCard.kt` — 去 alpha/去 shadow/删除线（中/小）

1. 容器删 `.shadow(1.dp, shape)` 与 `.alpha(if (isRefund) 0.55f else 1f)` 及其注释；删 import `draw.shadow`、`draw.alpha`。保留 `clip(shape)`、`background(palette.paper)`、`RoundedCornerShape(3.dp)`、14/12dp padding。
2. 商品行传 `lineThrough = isRefund`。
3. 退货状态行 `valueColor = palette.ink`（原 accent），bold 保留。
4. ReceiptRow 加参数 `lineThrough: Boolean = false`，value 的 style 改：
```kotlin
style = monoStyle(13.sp, valueColor, bold = bold).copy(
    textDecoration = if (lineThrough) TextDecoration.LineThrough else null
),
```
新增 import `androidx.compose.ui.text.style.TextDecoration`。
5. KDoc：`退货单：不显示备注与应付，多一行「状态  已退货 · 未计入」；商品行加删除线，整单不压暗（纸还在，字迹清楚，只是这一笔作废）。`
**不动**：ReceiptHeader、两处 DashedDivider、clockTime/receiptNo/productValue、时间行、应付行 accent、字段顺序。

### §19 · `CreditActivity.kt` — 删触发行/按钮/提示行/footer（中/中）

1. 删 `:152` `InfoRow("触发", triggerLabel(trigger), palette)`；删 `:405-409` triggerLabel 函数。`trigger` 属性与 readParams 不动（写单仍用）；TriggerType 导入保留。
2. 提示行两态都墨粗：
```kotlin
Text(
    text = when {
        trimmed.isEmpty() -> "至少 $MIN_NOTE_CHARS 个字"
        noteValid -> "已达标 · ${trimmed.length} 字"
        else -> "还差 $missing 个字"
    },
    style = monoStyle(12.sp, palette.ink, bold = true),
    fontWeight = FontWeight.Bold
)
```
3. `:191-194` 「理由会印在这张票上」`monoStyle(12.sp, palette.inkMuted)`（原 11sp inkFaint）。
4. 时长单选 `selectedColor = palette.ink`（原 accent）。
5. 时长文字 `monoStyle(13.sp, palette.ink, bold = minutes == option)`（原 selected accent）；fontWeight/maxLines/softWrap 保留。
6. 主按钮：
```kotlin
Button(
    onClick = { submit(trimmed, minutes) },
    enabled = noteValid && targetPkg != null,
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(4.dp),
    border = if (noteValid && targetPkg != null) {
        null
    } else {
        BorderStroke(1.dp, palette.inkFaint)
    },
    colors = ButtonDefaults.buttonColors(
        containerColor = palette.accent,
        contentColor = palette.paper,
        disabledContainerColor = palette.paper,
        disabledContentColor = palette.inkFaint
    )
) {
    Text(
        text = "撕票 · 赊账 $minutes 分钟",
        style = monoStyle(15.sp, LocalContentColor.current, bold = true),
        fontWeight = FontWeight.Bold
    )
}
```
（border 与 enabled 同条件。）
7. 退货按钮：
```kotlin
OutlinedButton(
    onClick = { refund() },
    enabled = targetPkg != null,
    modifier = Modifier.fillMaxWidth(),
    shape = RoundedCornerShape(4.dp),
    border = BorderStroke(1.dp, palette.inkFaint),
    colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.ink)
) {
    Text(
        text = "退货 · 回去学习",
        style = monoStyle(14.sp, palette.ink, bold = true),
        fontWeight = FontWeight.Bold
    )
}
```
8. 缺参提示 `monoStyle(12.sp, palette.ink, bold = true)` + FontWeight.Bold（C5）。
9. `:298-303` 底部说明 `monoStyle(12.sp, palette.inkMuted)`（原 11sp inkFaint）。
10. **footer**：内容 Column 的 `weight(1f) + statusBarsPadding + verticalScroll + padding(20/16)` 一行不改；在其右括号之后、原 `ZigzagTear() + Spacer(navigationBarsPadding())` 处替换为：
```kotlin
                // 票尾：虚线 → 合计行 → 撕口，钉在底部，内容在剩余空间滚动
                DashedDivider(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                Column(modifier = Modifier.padding(horizontal = 20.dp)) {
                    InfoRow(
                        label = "合计",
                        value = "应付 $dueUnits ${settings.unitName} · 赊账 $minutes 分钟",
                        palette = palette,
                        valueColor = palette.accent,
                        bold = true
                    )
                }
                ZigzagTear()
                Spacer(modifier = Modifier.navigationBarsPadding())
```
新增 import `RoundedCornerShape`、`material3.LocalContentColor`；保留 BorderStroke/TextButton/TriggerType/RadioButtonDefaults。
**不动**：Surface(paper)、ReceiptHeader、InfoRow 52dp 标签列、备注 minLines=2、「取消」TextButton、「这次赊账会记进账单，期末可以回看」、submit/refund/onCreate/onNewIntent/readParams 全部逻辑。

### §20 · debug 预览页 `ReceiptPreviewActivity.kt` — 只新增 item（低/中）

**授权边界**：只新增 `item { }`，追加在最后一个现有 item 之后；现有 item 一律不改。
新增 import：`BorderStroke`、`background`、`Row`、`width`、`RoundedCornerShape`、`Button`、`ButtonDefaults`、`LocalContentColor`、`QuotaProgressBar`、`ReceiptCell`、`ReceiptCheck`、`ReceiptLineField`、`VerticalDashedDivider`、`rememberReceiptPalette`、`monoStyle`（以文件现有 import 去重）。
新增 10 个 item（helper 名如 SectionLabel/UNIT_NAME/fakeReceipts 以文件现有为准，若不同用现有等价物）：
1. 额度进度条 4 态：`QuotaProgressBar(0L/2700L/5400L/7200L, 90)` 竖排 spacedBy(10.dp)。
2. 合计区超额：`ReceiptTotals(7200L, 80, UNIT_NAME, 90, 3, 1)`（额度行应红）。
3. 合计区额度关闭：`ReceiptTotals(7200L, 80, UNIT_NAME, 0, 3, 1)`（无进度条）。
4. 退货单纸面底：`Column(fillMaxWidth().background(palette.paper).padding(14.dp)) { ReceiptCard(fakeReceipts[2], UNIT_NAME) }`（fakeReceipts[2] 须为退货单，实施时核对索引）。
5. 撕票主按钮禁用/启用两态（**参数复刻**，配方同 §19 改动 6；诚实标注：验配方不验真实页布局）。
6. 票面输入正常/isError：`ReceiptLineField("", …, label="备注（必填）", placeholder="写下你为什么还要刷")` 与 `ReceiptLineField("abc", …, isError=true)`。
7. 预设格选中/未选：两 ReceiptCell weight(1f) 中间 `VerticalDashedDivider(Modifier.width(9.dp))`。
8. 票面勾选框未选/选中：两 ReceiptCheck 横排。
9. 柱状图单根柱：`HourlyBarChart(IntArray(24) { if (it == 21) 720 else 0 })`。
10. 空态带第二行：`EmptyReceiptHint("今天还没有小票", hint = "打开被管控的商品，小票会自动打印")`。
**明确跳过 OnboardingCard**（两态依赖实时系统权限，静态预览构造不了；验收走真实今日 Tab）。

## 二、「不要动」清单

原 16 条继续有效（通知文案/渠道/NOTIF_ID/PendingIntent/RefundReceiver、词汇表核心词、20 个色值、等宽字体、虚线 dash5/gap4/1dp 与锯齿 16 齿/14dp/1.5dp、单据号格式、单据字段顺序、小票卷排序、引导五项内容与跳转、dismissGuide、预设三档与 GRACE_OPTIONS、Tab 结构与设计意图、红线）。本轮新增：

17. ReceiptThemeRoot 的 colorScheme.background 保持 paper。
18. CreditActivity Surface 保持 paper。
19. NavigationBar containerColor 保持 paper。
20. ReceiptCard 的 3dp shape 与 14/12dp padding 不改。
21. VerticalDashedDivider 实现不改（只调用点传 width）。
22. DashedDivider 签名不改。
23. 预览页现有 item 一律不改。
24. 现有 5 个测试类不改；只新增 QuotaLineTest。
25. domain/data/service/Manifest/构建脚本/strings.xml 一律不改（Pricing 只读引用）。
26. 本轮不实现任何动效；§19 footer 与 §18 去 shadow 改变了批次二动效挂点，批次二定稿时需重新确认「走纸入场」挂哪一层。
27. 不引入新依赖、不加 emoji/角色、不做全屏/切屏。

## 三、手机回来后的验收清单（按序）

1. **深色模式优先**：今日/商品/账单/撕票页四张深色截图；确认 paper 与 desk 分得开、虚线锯齿可见、inkFaint 可读；分不开 → 浅色 desk 加深 `#D9CFBA`、暗色 `#0A0908`（回退梯度不跳级）。
2. **预览页一次验**（10 新增 item）：进度条 4 态；超额额度行红 + 「已用尽 · 超额 30 分钟」；额度关闭无条；退货单删除线 + 不压暗 + 纸叠纸；按钮两态（禁用读作空方框）；输入两态（文字恒墨、isError 只染横线、光标红）；预设格选中底；勾选框两态 + 48dp 触摸（方框外 10dp 点按应切换）；单根柱峰值标注「12 分钟」不出画布；空态两行。
3. **撕票页四态（必须真机）**：footer 钉底 + 内容滚动；abc → 「还差 1 个字」墨粗 + 禁用按钮 + 墨色单选；abcdef → 「已达标 · 6 字」+ 转红；退货按钮墨粗 + inkFaint 框 + 点击链路；**键盘弹起**看 footer 是否被遮、备注框剩余行数、「还差 N 个字」是否在视口（被遮 → 下一轮给内容 Column 加 imePadding，本轮不做）；「触发」行已删；滚到底最后说明可读。
4. **今日 Tab**：额度调 1 分钟验超额文案（不再 1915%）；损失句 15sp 拆色单行（单位名改 3 字 + 应付两位数再验）；紧凑引导单行 + 竖虚线 + 灰色「以后再说」；展开态 hint 12sp 可读、首屏仍见「今日合计」；横幅 4dp 圆角 + bannerInk 动作；小票卷无 shadow 双层框；desk 色差（缩图 50% 看面板可辨）。
5. **商品 Tab**：墨色勾选一眼可辨已管控项；搜索空态 surface 生效；三格选中底可见。
6. **账单 Tab**：首屏与今日完全一致；无「折合」「支付」；本周行两栏 + 省略号；排行序号/条墨灰；柱图 120dp + 峰值标注 + 11sp 刻度；三空态有 hint。
7. **Tab 栏**：选中墨色；账单图标三根柱；导航纸色与 desk 衔接（突兀 → 议 R30）。

## 四、翻车风险 Top3 与回退梯度

1. **desk 色差不足（最高）**：paper 对 desk 浅 1.27:1 / 暗 1.13:1；删 shadow 后面板描边 rule 对 desk 仅 1.16:1，面板与单据全靠一档色差。检查点：浅/深今日 Tab 缩图 50% 看面板可辨；小票卷单据边界是否只剩锯齿。回退梯度：① 浅 desk `#D9CFBA`（1.44:1）；② 暗 desk `#0A0908`（≈1.19:1）；③ 仍不行 → ReceiptPanel 描边升 inkFaint（2.84:1，退让回框感，需 root 重新拍板）。
2. **撕票页 footer + 键盘**：enableEdgeToEdge 且无 imePadding，窗口不一定 resize；不 resize 则 footer 被键盘盖住、备注框被压。检查点：键盘弹起截图看 footer/备注行数/提示在视口；写满 5 行能滚到底；收起回位。回退：下一轮内容 Column 加 imePadding。
3. **红色收敛后选中态辨识度**：ink vs inkMuted 在 13sp 细笔画下可能不够；RadioButton 与 Tab 栏最薄弱（ReceiptCell 有 bannerBg 1.12:1 也偏弱）。检查点：撕票页/提醒强度单选缩图 50% 可辨；Tab 三图标可辨；预设格底可见。回退梯度：① 单选未选色降 inkFaint 拉大间距；② ReceiptCell 选中底改 desk（1.27:1）；③ Tab 指示器改 desk（R30）；④ 仍不够 → 选中项加 1.5dp 描边或下划线。

次级记录：峰值在 0/23 点时标注被 coerceIn 推边可能与邻柱重叠（真机补峰值在 0 点截图）；预览页现有 4 单据 item 去 shadow 后只剩锯齿分隔（截图确认仍看得出三张单）；引导展开态增高可能再挤「今日合计」（截图确认首屏）。

## 五、验证命令（AGENTS.md 规则 6）

```powershell
subst X: D:\Minimax工作区\time-receipt   # 已存在则忽略重复映射报错
Set-Location X:\
.\gradlew.bat :app:testDebugUnitTest --rerun-tasks
.\gradlew.bat :app:assembleDebug
```

预期：49 旧 + 10 新 = 59 单测全绿；assembleDebug 成功。**本轮无真机，禁止任何 adb 命令。**
