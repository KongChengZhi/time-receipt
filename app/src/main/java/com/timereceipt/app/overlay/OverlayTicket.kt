package com.timereceipt.app.overlay

import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.util.TypedValue
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import com.timereceipt.app.ui.rememberPressScale
import com.timereceipt.app.ui.receipt.DashedDivider
import com.timereceipt.app.ui.receipt.ReceiptCell
import com.timereceipt.app.ui.receipt.ReceiptHeader
import com.timereceipt.app.ui.receipt.ReceiptPalette
import com.timereceipt.app.ui.receipt.monoStyle
import com.timereceipt.app.ui.receipt.receiptNo
import com.timereceipt.app.ui.receipt.rememberReceiptPalette
import kotlinx.coroutines.delay

/**
 * 悬浮窗票面（工单 §四 / §五）—— **波次 3 · W17：浮窗内直接写备注 + 直接撕票**。
 *
 * 视觉**只读复用** ui/receipt 的既有小票组件（ReceiptHeader / ReceiptCell /
 * DashedDivider / monoStyle / rememberReceiptPalette），**不引入新色值**、
 * 不引入新视觉语言、无角色 / 无拟人 / 无 emoji。
 *
 * 字段（顺序固定）：
 * 1. 抬头「时间小票」+ 触发源标题；
 * 2. 商品行：应用名 · 本次会话时长；
 * 3. 应付行：数字用 accent 红，其余墨色；
 * 4. **备注区**：**原生 EditText**（AndroidView 承载）—— 见下方「为什么是原生 EditText」；
 * 5. 赊账时长 5 / 10 / 30 单选（默认 5）；
 * 6. 主按钮「撕票 · 赊账 N 分钟」（备注 >= 4 字才可点，浮窗内直接写单）；
 * 7. 次入口「撕票 · 写备注赊账」（去完整撕票页写备注；键盘没出来时文案变成
 *    「键盘没出来？点这里写备注」）+ 次按钮「退货 · 回去学习」。
 *
 * ★ 为什么是原生 EditText 而不是 Compose BasicTextField（W17，2026-12-07 真机 P0）
 *
 * 真机（HyperOS / Android 17）实测钉死的根因：
 * IME 服务端靠 `mCurRootView.getCurrentFocusedView()` 选输入目标，走的是
 * **Android View 焦点系统**；而 Compose 的 `focusRequester` **只改 Compose 内部焦点，
 * 不调用 `View.requestFocus()`** → IME 在浮窗里查不到任何原生可编辑 View →
 * 不 `startInput` → 键盘永不弹起（`dumpsys input_method`：mInputShown=false、
 * mServedView=null）。
 *
 * 正解：备注区用**原生 EditText**（可见、有真实光标），由 [OverlayNoteField] 在
 * **浮窗 attach 之后**（主线程、addView 之后）显式 `requestFocus()` +
 * `InputMethodManager.showSoftInput(editText, 0)`；用户点备注区时把 Android 焦点
 * 转回该 EditText；文本变化回传 Compose 状态。
 *
 * ★ 兜底没删
 *
 * 键盘万一还是没出来（ROM 限制），票面仍有「键盘没出来？点这里写备注」入口
 * → 补发通知 → 撤窗 → 前台撕票页写备注（W15 的路线 D 完整保留）。
 *
 * ★ 无障碍（波次 2 复核 P2-4 / P3-2 / P3-3）
 *
 * 关键节点补 contentDescription / semantics，焦点顺序固定为
 * 「赊账时长 → 撕票 → 退货」，触控目标全部 >= 48dp。
 */
@Composable
internal fun OverlayTicket(
    request: OverlayRequest,
    screenHeightDp: Int,
    noteField: OverlayNoteField,
    onTearInOverlay: (note: String, minutes: Int) -> Unit,
    onTearToNotePage: (minutes: Int) -> Unit,
    onRefund: () -> Unit
) {
    val palette = rememberReceiptPalette()
    var minutes by remember { mutableStateOf(OverlayRules.defaultGraceMinutes()) }

    // ---- 备注（原生 EditText）----
    var note by remember { mutableStateOf("") }
    var imeVisible by remember { mutableStateOf(false) }
    var androidFocused by remember { mutableStateOf(false) }
    // root 代改（2026-12-07 真机）：IME 明确拒绝服务本浮窗 → 立刻切「去撕票页」形态
    var imeRejected by remember { mutableStateOf(false) }
    var focusedSinceMs by remember { mutableStateOf(0L) }
    // 只用于「每 250ms 触发一次重组」，让「已等待多久」保持新鲜（IME 弹不弹是平台行为）
    var pollTick by remember { mutableStateOf(0L) }

    // 文本 / 焦点回传（EditText → Compose 状态）
    SideEffect {
        noteField.onTextChanged = { text -> note = text }
        noteField.onFocusChanged = { focused ->
            androidFocused = focused
            focusedSinceMs = if (focused) System.currentTimeMillis() else 0L
        }
        noteField.onImeRejected = { imeRejected = true }
    }

    // 轮询 IME 可见性：键盘有没有出来只能运行期观测（窗口 insets 的 ime 可见性）。
    // 只在**持有焦点时**轮询：没焦点就不判降级，也不做无谓的重组。
    LaunchedEffect(androidFocused) {
        if (!androidFocused) return@LaunchedEffect
        while (true) {
            delay(250)
            pollTick = System.currentTimeMillis()
            imeVisible = noteField.isImeVisible()
        }
    }

    // 焦点顺序（复核 P2-4）：赊账时长 → 撕票 → 退货
    val minutesFocus = remember { FocusRequester() }
    val tornFocus = remember { FocusRequester() }
    val refundFocus = remember { FocusRequester() }

    val dueUnits = OverlayRules.dueUnitsForMinutes(minutes, request.unitsPerHour)
    val triggerTitle = OverlayRules.triggerTitle(
        trigger = request.trigger,
        appLabel = request.appLabel,
        appTodaySeconds = request.appTodaySeconds,
        sessionSeconds = request.sessionSeconds,
        dailyLimitMinutes = request.dailyLimitMinutes,
        sessionLimitMinutes = request.sessionLimitMinutes
    )

    // IME 降级判定（纯函数）：拿到焦点超过 1.5 秒仍看不到键盘 → 给兜底入口
    val waitedMs = if (androidFocused) (pollTick - focusedSinceMs).coerceAtLeast(0L) else 0L
    // IME 明确拒绝（硬证据）**或** 等了 1.5 秒仍看不到键盘 → 立刻切「去撕票页」形态
    val imeUnavailable = imeRejected || OverlayRules.shouldShowImeFallback(
        focused = androidFocused,
        waitedMs = waitedMs,
        imeVisible = imeVisible
    )
    val noteStatus = OverlayInlineTear.noteStatusText(note)

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            // 遮罩：既有 ink 色低 alpha 叠出来（不新增色值）
            .background(palette.ink.copy(alpha = OverlayRules.SCRIM_ALPHA))
    ) {
        val topOffset = (screenHeightDp * OverlayRules.TICKET_TOP_FRACTION).dp
        // 票面高度：既不超过 70% 屏高，也不超过「可用高度 - 顶部偏移」，且不低于最小比例
        // 键盘弹出时压低票面（悬浮窗不 resize，键盘会盖住下半屏）→ 按钮不被挡
        val maxHeightFraction = if (imeVisible) {
            OverlayRules.TICKET_MAX_HEIGHT_FRACTION_WITH_IME
        } else {
            OverlayRules.TICKET_MAX_HEIGHT_FRACTION
        }
        val ticketMaxHeight = minOf(
            (screenHeightDp * maxHeightFraction).dp,
            (maxHeight - topOffset).coerceAtLeast(
                (screenHeightDp * OverlayRules.TICKET_MIN_HEIGHT_FRACTION).dp
            )
        )
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(top = topOffset)
                // 最大高度 <= 70% 屏高，超出可滚动
                .heightIn(max = ticketMaxHeight)
                .verticalScroll(rememberScrollState())
                .clip(RoundedCornerShape(4.dp))
                .background(palette.paper)
                .border(1.dp, palette.rule, RoundedCornerShape(4.dp))
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            ReceiptHeader(noText = receiptNo(System.currentTimeMillis()))
            DashedDivider(modifier = Modifier.padding(top = 9.dp, bottom = 9.dp))

            Text(
                text = triggerTitle,
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.semantics { contentDescription = "提醒标题：" + triggerTitle }
            )
            Spacer(modifier = Modifier.height(8.dp))

            TicketRow(
                label = "商品",
                value = OverlayTearPlan.productValue(request.appLabel, request.sessionSeconds),
                palette = palette,
                desc = OverlayTearPlan.productDescription(request.appLabel, request.sessionSeconds)
            )
            TicketRow(
                label = "应付",
                value = OverlayTearPlan.dueValue(dueUnits, request.unitName),
                palette = palette,
                valueColor = palette.accent,
                bold = true,
                desc = OverlayTearPlan.dueDescription(dueUnits, request.unitName)
            )

            DashedDivider(modifier = Modifier.padding(top = 9.dp, bottom = 9.dp))

            // ---- 备注区（浮窗内直接写；原生 EditText）----
            if (!imeUnavailable) {
                Text(
                    text = OverlayInlineTear.noteAreaHint(),
                    style = monoStyle(12.sp, palette.inkMuted),
                    modifier = Modifier.semantics {
                        contentDescription = "备注在这里写，写满 " + OverlayRules.MIN_NOTE_CHARS + " 个字才能撕票"
                    }
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "备注（必填）",
                    style = monoStyle(13.sp, palette.inkMuted),
                    modifier = Modifier
                        // 点备注区 → 把 Android 焦点转给 EditText 并唤起 IME
                        .clickable { noteField.focusAndShowIme() }
                        .semantics { contentDescription = "备注（必填）" }
                )
            }
            Spacer(modifier = Modifier.height(4.dp))
            // ★ root 代改（2026-12-07 真机）：IME 拒绝服务本浮窗时**不显示输入框**——
            // 一个点不动的输入框是假 affordance，比没有更糟。此时直接给「去撕票页」入口。
            if (!imeUnavailable) {
                OverlayNoteInput(
                    note = note,
                    palette = palette,
                    noteField = noteField,
                    onNoteChanged = { note = it },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = noteStatus,
                    style = monoStyle(12.sp, palette.inkMuted),
                    modifier = Modifier.semantics { contentDescription = "备注状态：" + noteStatus }
                )
            } else {
                Text(
                    text = OverlayRules.notePageHintText(),
                    style = monoStyle(12.sp, palette.inkMuted),
                    modifier = Modifier.semantics {
                        contentDescription = "这张小票里调不起键盘，备注会写在下一页的撕票页上"
                    }
                )
                Spacer(modifier = Modifier.height(10.dp))
            }

            Spacer(modifier = Modifier.height(12.dp))
            Text(
                text = OverlayInlineTear.durationHint(),
                style = monoStyle(12.sp, palette.inkMuted),
                modifier = Modifier.semantics { contentDescription = "赊账时长在下面选" }
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = "赊账时长",
                style = monoStyle(13.sp, palette.inkMuted),
                modifier = Modifier.semantics { contentDescription = "赊账时长" }
            )
            Spacer(modifier = Modifier.height(2.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(minutesFocus)
                    .focusProperties {
                        next = tornFocus
                        previous = refundFocus
                    }
                    .semantics { contentDescription = "赊账时长选择" }
            ) {
                OverlayRules.graceOptionsMinutes().forEach { option ->
                    ReceiptCell(
                        title = OverlayTearPlan.graceValue(option),
                        subtitle = "",
                        selected = minutes == option,
                        onClick = { minutes = option },
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "赊账 " + option + " 分钟" }
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            // IME 不可用时没有可写的备注 → 浮窗内撕票不可用 → **只隐藏撕票按钮**，
            // 退货按钮**始终保留**（不困住用户是底线）；撕票走下面的「去撕票页」入口。
            TicketButtons(
                minutes = minutes,
                canTear = OverlayInlineTear.canTear(note),
                palette = palette,
                minutesFocus = minutesFocus,
                tornFocus = tornFocus,
                refundFocus = refundFocus,
                onTearInOverlay = { onTearInOverlay(note, minutes) },
                onRefund = onRefund,
                tearToNotePage = imeUnavailable,
                onTearToNotePage = { onTearToNotePage(minutes) }
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = OverlayRules.tearFooterText(minutes),
                style = monoStyle(12.sp, palette.inkMuted),
                maxLines = 2
            )
        }
    }
}

/**
 * 票面备注框：**原生 EditText**（AndroidView 承载）。
 *
 * ★ 为什么必须是原生 View（W17，2026-12-07 真机 P0）
 *
 * IME 服务端靠 mCurRootView.getCurrentFocusedView() 选输入目标，走的是
 * **Android View 焦点系统**；Compose 的 focusRequester 不调用 View.requestFocus()
 * → IME 找不到输入目标 → 键盘不弹。所以这里用平台 EditText：
 * 可见、有真实光标、点它就自带原生焦点。
 *
 * 焦点与 IME 由 [OverlayNoteField] 接管（attach 之后显式 requestFocus +
 * showSoftInput）。本函数只负责「建视图 + 双向同步文本」。
 */
@Composable
private fun OverlayNoteInput(
    note: String,
    palette: ReceiptPalette,
    noteField: OverlayNoteField,
    onNoteChanged: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            val editText = EditText(ctx).apply {
                setTextColor(palette.ink.toArgb())
                setHintTextColor(palette.inkMuted.toArgb())
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                typeface = Typeface.MONOSPACE
                minLines = 2
                maxLines = 4
                isSingleLine = false
                isFocusable = true
                isFocusableInTouchMode = true
                isCursorVisible = true
                imeOptions = EditorInfo.IME_ACTION_DONE
                inputType = InputType.TYPE_CLASS_TEXT or
                    InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or
                    InputType.TYPE_TEXT_FLAG_MULTI_LINE
                hint = OverlayRules.notePlaceholder()
                background = GradientDrawable().apply {
                    setColor(palette.paper.toArgb())
                    setStroke(density.run { 1.dp.toPx() }.toInt(), palette.rule.toArgb())
                }
                val padH = density.run { 8.dp.toPx() }.toInt()
                val padV = density.run { 6.dp.toPx() }.toInt()
                setPadding(padH, padV, padH, padV)
            }
            editText.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) = Unit
                override fun afterTextChanged(s: Editable?) {
                    val text = s?.toString().orEmpty()
                    noteField.onTextChanged?.invoke(text)
                    onNoteChanged(text)
                }
            })
            editText.setOnFocusChangeListener { _, focused ->
                noteField.onFocusChanged?.invoke(focused)
                // 已经点在 EditText 上：补一次 showSoftInput（浮窗窗口拿焦点慢）
                if (focused) noteField.showIme()
            }
            editText.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) {
                    noteField.showIme()
                    true
                } else {
                    false
                }
            }
            noteField.attach(editText)
            // ★ attach 之后拿焦点 + 唤起 IME（View.post 在未 attach 时排队，attach 后才跑）
            editText.post { noteField.focusAndShowIme() }
            editText
        },
        update = { editText ->
            val current = editText.text?.toString().orEmpty()
            if (current != note) {
                editText.setText(note)
                editText.setSelection(editText.text?.length ?: 0)
            }
        }
    )
}

/**
 * 票面两枚按钮：主按钮「撕票 · 赊账 N 分钟」+ 次按钮「退货 · 回去学习」。
 *
 * 主按钮**在备注不足时禁用**（纸底淡字）；写满 4 个字后可点 → 浮窗内直接写单。
 * 退货按钮**始终可点**（不困住用户是底线）。
 */
@Composable
private fun TicketButtons(
    minutes: Int,
    canTear: Boolean,
    palette: ReceiptPalette,
    minutesFocus: FocusRequester,
    tornFocus: FocusRequester,
    refundFocus: FocusRequester,
    onTearInOverlay: () -> Unit,
    onRefund: () -> Unit,
    // ★ root 代改（2026-12-07 真机）：IME 拒绝服务浮窗时，浮窗内没有可写的备注 →
    // 浮窗内撕票不可用，此时**主按钮改为「撕票 · 写备注赊账」**（去撕票页写备注），
    // 信息层级不变：撕票是主按钮、退货是次按钮；**退货按钮始终保留**（不困住用户是底线）。
    tearToNotePage: Boolean = false,
    onTearToNotePage: () -> Unit = {}
) {
    val pressMain = rememberPressScale()
    val pressRefund = rememberPressScale()
    Column(modifier = Modifier.fillMaxWidth()) {
        Button(
            onClick = if (tearToNotePage) onTearToNotePage else onTearInOverlay,
            enabled = tearToNotePage || canTear,
            interactionSource = pressMain.source,
            // ★ 复核 P3-3：触控目标 >= 48dp
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .focusRequester(tornFocus)
                // 焦点顺序（复核 P2-4）：撕票 → 退货
                .focusProperties {
                    next = refundFocus
                    previous = minutesFocus
                }
                .semantics {
                    contentDescription = if (tearToNotePage) {
                        "撕票，去下一页写备注，赊账 " + minutes + " 分钟"
                    } else {
                        "撕票，赊账 " + minutes + " 分钟"
                    }
                },
            shape = RoundedCornerShape(4.dp),
            // 禁用态：纸底 + 淡边框 + 淡字（与撕票页同一口径；inkFaint 是既有色值）
            border = if (canTear || tearToNotePage) {
                null
            } else {
                androidx.compose.foundation.BorderStroke(1.dp, palette.inkFaint)
            },
            colors = ButtonDefaults.buttonColors(
                containerColor = palette.accent,
                contentColor = palette.paper,
                disabledContainerColor = palette.paper,
                disabledContentColor = palette.inkMuted
            )
        ) {
            Text(
                text = if (tearToNotePage) {
                    OverlayRules.notePageTornButtonText()
                } else {
                    OverlayInlineTear.tearButtonText(minutes)
                },
                style = monoStyle(15.sp, LocalContentColor.current, bold = true),
                fontWeight = FontWeight.Bold
            )
        }
        // ★ 复核 P3-3：两按钮之间留足间距（12dp），避免误触「撕票」
        Spacer(modifier = Modifier.height(12.dp))
        OutlinedButton(
            onClick = onRefund,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .focusRequester(refundFocus)
                .focusProperties {
                    next = minutesFocus
                    previous = tornFocus
                }
                .semantics { contentDescription = "退货，回去学习" },
            shape = RoundedCornerShape(4.dp),
            border = androidx.compose.foundation.BorderStroke(1.dp, palette.inkMuted),
            colors = ButtonDefaults.outlinedButtonColors(contentColor = palette.ink)
        ) {
            Text(
                text = OverlayRules.refundButtonText(),
                style = monoStyle(14.sp, palette.ink, bold = true),
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/** 票面两栏行（标签 + 内容），与撕票页 InfoRow 同构。 */
@Composable
private fun TicketRow(
    label: String,
    value: String,
    palette: ReceiptPalette,
    valueColor: Color = palette.ink,
    bold: Boolean = false,
    desc: String = ""
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 4.dp)
            .semantics { contentDescription = desc }
    ) {
        Text(
            text = label,
            style = monoStyle(13.sp, palette.inkMuted),
            modifier = Modifier.width(52.dp)
        )
        Text(
            text = value,
            style = monoStyle(13.sp, valueColor, bold = bold),
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            modifier = Modifier.weight(1f)
        )
    }
}
