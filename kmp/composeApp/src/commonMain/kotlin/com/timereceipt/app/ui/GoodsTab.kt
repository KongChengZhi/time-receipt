package com.timereceipt.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.timereceipt.app.data.ReminderLevel
import com.timereceipt.app.platform.ManagedApp
import com.timereceipt.app.platform.PermissionTarget
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.EmptyReceiptHint
import com.timereceipt.app.ui.receipt.ReceiptCell
import com.timereceipt.app.ui.receipt.ReceiptCheck
import com.timereceipt.app.ui.receipt.ReceiptLineField
import com.timereceipt.app.ui.receipt.VerticalDashedDivider
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.rememberReceiptPalette

/**
 * 商品 Tab：被管控商品清单 + 今日额度 + 单笔限额 + 提醒强度 + 提醒方式 + 换算设置。
 *
 * 视觉语言与小票一致：纸面 + 虚线分割，输入写在票面横线上，不出现 Material 圆角卡片。
 *
 * K4c 移植说明：**清单形态按平台能力分支**（[ManagedApp] / AppCatalogPort）：
 * - 支持枚举（Android）：自绘可搜索勾选列表；
 * - 不支持枚举（iOS）：只显示「用系统选择器挑选」入口 + 当前已管控的条目。
 */
@Composable
fun GoodsTab(
    vm: MainViewModel,
    onRequestNotification: () -> Unit
) {
    val state = vm.state
    val palette = rememberReceiptPalette()
    var query by rememberSaveable { mutableStateOf("") }

    val enumerable = vm.supportsEnumeration()
    if (enumerable) {
        LaunchedEffect(Unit) { vm.ensureAppsLoaded() }
    }

    val filtered = remember(state.apps, query) {
        if (query.isBlank()) {
            state.apps
        } else {
            state.apps.filter {
                it.displayLabel.contains(query, ignoreCase = true) ||
                    it.id.contains(query, ignoreCase = true)
            }
        }
    }

    // 不支持枚举的平台：只列当前已管控的条目（标签由端口解析，拿不到用兜底称呼）。
    // remember 必须在 LazyColumn 之外（LazyListScope 不是 @Composable 上下文）。
    val managedEntries = remember(state.managedPackages) {
        state.managedPackages.toList()
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(key = "apps-header") {
            if (enumerable) {
                ReceiptPanel(
                    title = "你管控的商品",
                    subtitle = "已管控 ${state.managedPackages.size} 个 · 设备上共 ${state.apps.size} 个可启动应用"
                ) {
                    ReceiptLineField(
                        value = query,
                        onValueChange = { query = it },
                        label = "搜索",
                        placeholder = "按名称或包名过滤"
                    )
                }
            } else {
                ReceiptPanel(
                    title = "你管控的商品",
                    subtitle = "已管控 ${state.managedPackages.size} 个"
                ) {
                    Text(
                        text = "本机不支持自绘应用清单，请用系统选择器挑选要管控的应用。",
                        style = monoStyle(12.sp, palette.inkMuted)
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "用系统选择器挑选",
                        style = monoStyle(13.sp, palette.ink, bold = true),
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clickable { vm.openSystemPicker() }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }
            }
        }

        if (enumerable) {
            if (filtered.isEmpty()) {
                item(key = "apps-empty") {
                    EmptyReceiptHint(
                        text = "没有匹配的应用",
                        hint = "换个关键词，或清空搜索框",
                        surface = true
                    )
                }
            } else {
                items(filtered, key = { it.id }) { entry ->
                    ManagedAppRow(
                        vm = vm,
                        label = entry.displayLabel,
                        id = entry.id,
                        managed = state.managedPackages.contains(entry.id),
                        onToggle = { checked -> vm.toggleManaged(entry.id, checked) },
                        motionEnabled = vm.motionEnabled
                    )
                }
            }
        } else {
            if (managedEntries.isEmpty()) {
                item(key = "apps-empty") {
                    EmptyReceiptHint(
                        text = "还没有管控任何应用",
                        hint = "点上面的「用系统选择器挑选」",
                        surface = true
                    )
                }
            } else {
                items(managedEntries, key = { it }) { id ->
                    ManagedAppRow(
                        vm = vm,
                        label = vm.labelOf(id),
                        id = id,
                        managed = true,
                        onToggle = { checked -> vm.toggleManaged(id, checked) },
                        motionEnabled = vm.motionEnabled
                    )
                }
            }
        }

        item(key = "daily-limit") {
            ReceiptPanel(
                title = "今日额度",
                subtitle = "你管控的商品每天的累计上限。0 表示关闭额度规则，不再按总额提醒。"
            ) {
                MinuteInputField(
                    value = state.dailyLimitMinutes,
                    range = 0..600,
                    label = "今日额度",
                    suffix = "分钟",
                    onValueChange = { vm.setDailyLimit(it) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                QuickValues(
                    values = intArrayOf(30, 60, 90, 120, 180),
                    current = state.dailyLimitMinutes,
                    onPick = { vm.setDailyLimit(it) },
                    motionEnabled = vm.motionEnabled
                )
            }
        }

        item(key = "session-limit") {
            ReceiptPanel(
                title = "单笔限额",
                subtitle = "单次连续消费的上限。0 表示关闭单笔规则，只按今日额度提醒。"
            ) {
                MinuteInputField(
                    value = state.sessionLimitMinutes,
                    range = 0..240,
                    label = "单笔限额",
                    suffix = "分钟",
                    onValueChange = { vm.setSessionLimit(it) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                QuickValues(
                    values = intArrayOf(10, 15, 20, 30, 60),
                    current = state.sessionLimitMinutes,
                    onPick = { vm.setSessionLimit(it) },
                    motionEnabled = vm.motionEnabled
                )
            }
        }

        item(key = "reminder-level") {
            ReceiptPanel(title = "提醒强度") {
                LevelChoice(
                    selected = state.reminderLevel == ReminderLevel.LIGHT,
                    title = "轻 · 小票通知",
                    description = "响一次提示音、震一下，通知留在通知栏等你处理。",
                    onSelect = { vm.setReminderLevel(ReminderLevel.LIGHT) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                LevelChoice(
                    selected = state.reminderLevel == ReminderLevel.STRONG,
                    title = "强 · 打印催缴",
                    description = "打印声反复响铃震动，最长 30 秒后自动停止，通知仍然保留。",
                    onSelect = { vm.setReminderLevel(ReminderLevel.STRONG) }
                )
            }
        }

        // 波次 2：提醒方式单选（拦截页硬拦截 / 仅通知）。放在「提醒强度」下方。
        item(key = "reminder-delivery") {
            ReceiptPanel(
                title = "提醒方式",
                subtitle = "到点怎么提醒你：直接弹一张小票挡住你，还是只发一条通知留在通知栏。"
            ) {
                ReminderDeliveryOptions(
                    current = state.reminderDelivery,
                    onSelect = { vm.setReminderDelivery(it) }
                )
                // 选了「仅通知」但没有通知权限 = 到点收不到任何提醒（静默失联）。
                val needsPermission = ReminderDelivery.needsNotificationPermission(
                    state.reminderDelivery,
                    state.notificationsGranted
                )
                if (needsPermission) {
                    DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                    NotificationPermissionNotice(
                        text = ReminderDelivery.notificationPermissionHint(
                            state.notificationsGranted
                        ) ?: "",
                        actionText = ReminderDelivery.notificationPermissionAction(),
                        onAction = {
                            if (state.notificationDenied) {
                                // 永久拒绝：系统不会再弹授权框，只能去系统通知设置页。
                                vm.openPermissionSettings(PermissionTarget.NOTIFICATION_SETTINGS)
                            } else {
                                onRequestNotification()
                            }
                        }
                    )
                }
            }
        }

        item(key = "conversion") {
            ReceiptPanel(
                title = "换算设置",
                subtitle = "消费时长按这个换算成应付数量，用来说清今天损失了什么。"
            ) {
                TextInputField(
                    value = state.subjectName,
                    label = "科目名",
                    onValueChange = { vm.setSubjectName(it) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                TextInputField(
                    value = state.unitName,
                    label = "单位名",
                    onValueChange = { vm.setUnitName(it) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                MinuteInputField(
                    value = state.unitsPerHour,
                    range = 1..999,
                    label = "每小时数量",
                    suffix = "个 / 小时",
                    onValueChange = { vm.setUnitsPerHour(it) }
                )
                DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
                Text(
                    text = "预设 · 科目 / 单位 / 每小时数量",
                    style = monoStyle(12.sp, palette.inkMuted)
                )
                Spacer(modifier = Modifier.height(4.dp))
                ConversionPresets(
                    subjectName = state.subjectName,
                    unitName = state.unitName,
                    unitsPerHour = state.unitsPerHour,
                    onPick = { subject, unit, perHour -> vm.applyConversion(subject, unit, perHour) },
                    motionEnabled = vm.motionEnabled
                )
            }
        }
    }
}

/** 一行被管控应用：勾选框 + 图标 + 名称 + id。 */
@Composable
private fun ManagedAppRow(
    vm: MainViewModel,
    label: String,
    id: String,
    managed: Boolean,
    onToggle: (Boolean) -> Unit,
    motionEnabled: Boolean = true
) {
    val palette = rememberReceiptPalette()
    // P1-1：灰度 + 圆形裁切 28dp；已管控行 bannerBg 底；P2-1 行高 56dp
    val grayMatrix = remember { ColorMatrix().apply { setToSaturation(0f) } }
    val icon = vm.iconOf(id)
    LaunchedEffect(id) { vm.loadIcon(id) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (managed) palette.bannerBg else palette.paper)
            .padding(horizontal = 10.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        ReceiptCheck(checked = managed, onCheckedChange = { onToggle(it) }, motionEnabled = motionEnabled)
        if (icon != null) {
            Image(
                bitmap = icon,
                contentDescription = null,
                colorFilter = ColorFilter.colorMatrix(grayMatrix),
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
            )
        } else {
            Box(
                modifier = Modifier
                    .size(28.dp)
                    .clip(CircleShape)
                    .background(palette.bannerBg)
            )
        }
        Column(modifier = Modifier.weight(1f).padding(start = 10.dp)) {
            Text(
                text = label,
                style = monoStyle(14.sp, palette.ink),
                maxLines = 1
            )
            Text(
                text = id,
                style = monoStyle(12.sp, palette.inkMuted),
                maxLines = 1
            )
        }
    }
}

@Composable
private fun LevelChoice(
    selected: Boolean,
    title: String,
    description: String,
    onSelect: () -> Unit
) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        RadioButton(
            selected = selected,
            onClick = onSelect,
            colors = RadioButtonDefaults.colors(
                selectedColor = palette.ink,
                unselectedColor = palette.inkMuted
            )
        )
        Column(modifier = Modifier.weight(1f).padding(top = 10.dp, start = 2.dp)) {
            Text(
                text = title,
                style = monoStyle(14.sp, palette.ink, bold = true),
                fontWeight = FontWeight.Bold
            )
            Text(
                text = description,
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.padding(top = 3.dp)
            )
        }
    }
}

/**
 * 提醒方式单选组（波次 2）。
 *
 * 文案全部来自纯函数 [ReminderDelivery]，这里只负责排版：
 * 选中态 = 墨色加粗（第二轮定：红色只表示应付 / 到线 / 超额，不用于选中态）。
 */
@Composable
private fun ReminderDeliveryOptions(
    current: String,
    onSelect: (String) -> Unit
) {
    val palette = rememberReceiptPalette()
    ReminderDelivery.OPTIONS.forEachIndexed { index, value ->
        if (index > 0) {
            DashedDivider(modifier = Modifier.padding(vertical = 10.dp))
        }
        val selected = ReminderDelivery.normalize(current) == value
        val badge = ReminderDelivery.defaultBadge(value)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            RadioButton(
                selected = selected,
                onClick = { onSelect(value) },
                colors = RadioButtonDefaults.colors(
                    selectedColor = palette.ink,
                    unselectedColor = palette.inkMuted
                )
            )
            Column(modifier = Modifier.weight(1f).padding(top = 10.dp, start = 2.dp)) {
                Text(
                    text = ReminderDelivery.title(value),
                    style = monoStyle(14.sp, if (selected) palette.ink else palette.inkMuted, bold = selected),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                )
                if (badge != null) {
                    Text(
                        text = badge,
                        style = monoStyle(12.sp, palette.inkMuted),
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
                Text(
                    text = ReminderDelivery.description(value),
                    style = monoStyle(12.sp, palette.inkMuted),
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

/**
 * 「仅通知」但没有通知权限时的提示行：一句话 + 一个「去授权」动作。
 *
 * 视觉规范（第二轮定稿）：普通说明一律用 inkMuted，不用红色；
 * 动作文字用 ink 加粗。
 */
@Composable
private fun NotificationPermissionNotice(
    text: String,
    actionText: String,
    onAction: () -> Unit
) {
    val palette = rememberReceiptPalette()
    Column(modifier = Modifier.fillMaxWidth()) {
        Text(
            text = text,
            style = monoStyle(12.sp, palette.inkMuted)
        )
        Text(
            text = actionText,
            style = monoStyle(13.sp, palette.ink, bold = true),
            fontWeight = FontWeight.Bold,
            modifier = Modifier
                .clickable(onClick = onAction)
                .padding(horizontal = 6.dp, vertical = 6.dp)
        )
    }
}

/** 快捷数值：一行等分的小格，选中项用强调色。 */
@Composable
private fun QuickValues(
    values: IntArray,
    current: Int,
    onPick: (Int) -> Unit,
    motionEnabled: Boolean = true
) {
    val palette = rememberReceiptPalette()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        values.forEachIndexed { index, value ->
            if (index > 0) {
                VerticalDashedDivider(modifier = Modifier.width(9.dp))
            }
            ReceiptCell(
                title = "$value",
                subtitle = "",
                selected = value == current,
                onClick = { onPick(value) },
                modifier = Modifier.weight(1f),
                motionEnabled = motionEnabled
            )
        }
    }
}

/** 三档换算预设：压成一行三格，中间用竖虚线分开。 */
@Composable
private fun ConversionPresets(
    subjectName: String,
    unitName: String,
    unitsPerHour: Int,
    onPick: (String, String, Int) -> Unit,
    motionEnabled: Boolean = true
) {
    val presets = listOf(
        Triple("背单词", "个单词", 40),
        Triple("看书", "页", 20),
        Triple("刷题", "题", 15)
    )
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        presets.forEachIndexed { index, preset ->
            if (index > 0) {
                VerticalDashedDivider(modifier = Modifier.width(9.dp))
            }
            ReceiptCell(
                title = preset.first,
                subtitle = "${preset.third} ${preset.second}",
                selected = subjectName == preset.first &&
                    unitName == preset.second &&
                    unitsPerHour == preset.third,
                onClick = { onPick(preset.first, preset.second, preset.third) },
                modifier = Modifier.weight(1f),
                motionEnabled = motionEnabled
            )
        }
    }
}

/**
 * 数字输入框（分钟 / 每小时数量）。
 *
 * B7：超范围的输入自动夹到范围里并给行内提示，界面显示与已保存值始终一致。
 * P3-a：归一化与提示统一交给纯函数 [NumberInput]。
 */
@Composable
private fun MinuteInputField(
    value: Int,
    range: IntRange,
    label: String,
    suffix: String,
    onValueChange: (Int) -> Unit
) {
    val palette = rememberReceiptPalette()
    var text by remember { mutableStateOf(value.toString()) }
    /** 最近一次真正落盘的值（= 已保存值）。 */
    var committed by remember { mutableStateOf(value) }
    /** 用户动过输入框：外部值回写时不要覆盖正在输入的内容。 */
    var dirty by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(value) {
        if (value == committed) {
            dirty = false
            return@LaunchedEffect
        }
        if (text.toIntOrNull() != value && !dirty) {
            text = value.toString()
            committed = value
            dirty = false
            hint = null
        }
    }
    Column {
        ReceiptLineField(
            value = text,
            onValueChange = { raw ->
                // P3-a：显示文本 / 生效值 / 行内提示一次算清，三者恒一致
                val result = NumberInput.resolve(raw, range)
                text = result.text
                committed = result.value
                dirty = true
                hint = result.hint
                onValueChange(result.value)
            },
            label = label,
            suffix = suffix,
            isError = hint != null,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
        )
        val hintText = hint
        if (hintText != null) {
            Text(
                text = hintText,
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}

/**
 * 文本输入框（科目名 / 单位名）。
 *
 * B7：清空输入不再「显示空、实际保留旧值」——失焦时回退到已保存的值，并给出行内说明。
 * B15：科目名 / 单位名最多 12 个字，超出截断并提示。
 */
@Composable
private fun TextInputField(
    value: String,
    label: String,
    onValueChange: (String) -> Unit
) {
    val palette = rememberReceiptPalette()
    var text by remember { mutableStateOf(value) }
    /** 最近一次真正落盘的值（= 已保存值）。 */
    var committed by remember { mutableStateOf(value) }
    /** 用户动过输入框：外部值回写时不要覆盖正在输入的内容。 */
    var dirty by remember { mutableStateOf(false) }
    var hint by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(value) {
        if (value == committed) {
            dirty = false
            return@LaunchedEffect
        }
        if (text != value && !dirty) {
            text = value
            committed = value
            dirty = false
            hint = null
        }
    }
    Column {
        ReceiptLineField(
            value = text,
            onValueChange = { raw ->
                dirty = true
                if (raw.length > MainViewModel.MAX_NAME_LENGTH) {
                    val clipped = raw.take(MainViewModel.MAX_NAME_LENGTH)
                    text = clipped
                    committed = clipped
                    hint = "最多 ${MainViewModel.MAX_NAME_LENGTH} 个字，已截断"
                    onValueChange(clipped)
                } else if (raw.isBlank()) {
                    // 不落盘空值：失焦时回退到已保存的值
                    text = raw
                    dirty = true
                    hint = "留空会沿用已保存的「$committed」"
                } else {
                    text = raw
                    committed = raw
                    hint = null
                    onValueChange(raw)
                }
            },
            label = label,
            isError = hint != null,
            modifier = Modifier.onFocusChanged {
                val nowFocused = it.isFocused
                if (!nowFocused) {
                    // 失焦：回退到已保存的值（清空不生效）
                    text = committed
                    dirty = false
                    hint = null
                }
            }
        )
        val hintText = hint
        if (hintText != null) {
            Text(
                text = hintText,
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.padding(top = 4.dp)
            )
        }
    }
}
