package com.timereceipt.app.platform

import com.timereceipt.app.domain.Policy
import com.timereceipt.app.domain.ReminderTitles
import com.timereceipt.app.ui.reminderBody

/**
 * Kotlin → Swift 的 JSON 载荷构造（K7 · 纯 Kotlin，零 Compose 依赖）。
 *
 * ★ 字段名必须与 K6 的 `kmp/iosApp/Shared/BridgePayloads.swift` **逐字一致**：
 *   - `NotificationRequest`：title / body / subText / graceMinutes / creditLabel / refundLabel；
 *   - `ShieldRequest`：payload（[TicketPayload]）+ appIndex；
 *   - `TicketPayload`：trigger / appLabel / unitName / subjectName / unitsPerHour /
 *     dailyLimitMinutes / sessionLimitMinutes / graceOptionsMinutes / title / subtitle / preparedAtMs。
 *
 * ★ 文案真源在 Kotlin（[ReminderTitles] + 规格 §5 的正文模板），
 *   Swift 侧的 `ReceiptCopy.composePayload` 只是扩展拿不到 Kotlin 时的**镜像兜底**。
 */
internal object IosPayloads {

    /**
     * 通知请求（Kotlin → Swift 的 `postNotification`）。
     *
     * 文案全部由 commonMain 算好传进来（[ReceiptNotificationRequest]），
     * 本函数**不拼任何文案**，只做搬运。
     */
    fun notification(request: ReceiptNotificationRequest): String = IosBridgeJson.encodeObject(
        mapOf(
            "title" to request.title,
            "body" to request.body,
            "subText" to request.subText,
            "graceMinutes" to (request.graceMinutes ?: DEFAULT_GRACE_MINUTES),
            "creditLabel" to request.actionLabels.credit,
            "refundLabel" to request.actionLabels.refund
        )
    )

    /**
     * 拦截请求（Kotlin → Swift 的 `showShield`）。
     *
     * @param request 拦截页请求（票面内容的唯一来源）。
     * @param appIndex 被拦截应用在选择列表中的**下标**（iOS 拿不到包名，只能用下标定位）；
     *   null = 拦截全部被选中的应用。
     * @param preparedAtMs 票面生成时刻（毫秒）。
     */
    fun shield(request: InterceptionRequest, appIndex: Int?, preparedAtMs: Long): String {
        val label = request.appLabel?.takeIf { it.isNotBlank() } ?: ManagedApp.FALLBACK_LABEL
        val title = ReminderTitles.title(
            trigger = request.trigger,
            appLabel = label,
            appTodaySeconds = request.appTodaySeconds,
            dailyLimitMinutes = request.dailyLimitMinutes,
            sessionLimitMinutes = request.sessionLimitMinutes
        )
        val minutes = maxOf(1L, request.sessionSeconds / 60L)
        val graceText = Policy.GRACE_OPTIONS_MINUTES.joinToString(" / ")
        // Shield 只有 title / subtitle 两行 → 正文承载「商品 / 应付 / 赊账」。
        val subtitle = "商品：" + label + " · 本次 " + minutes + " 分钟\n" +
            reminderBody(request) + "\n赊账可选 " + graceText + " 分钟。"

        val payload = mapOf(
            "trigger" to request.trigger.name,
            "appLabel" to request.appLabel,
            "unitName" to request.unitName,
            "subjectName" to request.subjectName,
            "unitsPerHour" to request.unitsPerHour,
            "dailyLimitMinutes" to request.dailyLimitMinutes,
            "sessionLimitMinutes" to request.sessionLimitMinutes,
            "graceOptionsMinutes" to Policy.GRACE_OPTIONS_MINUTES.toList(),
            "title" to title,
            "subtitle" to subtitle,
            "preparedAtMs" to preparedAtMs
        )
        return IosBridgeJson.encodeObject(
            mapOf(
                "payload" to payload,
                "appIndex" to appIndex
            )
        )
    }

    /**
     * 撤通知请求（Kotlin → Swift 的 `cancelNotification`）。
     *
     * @param notificationId 通知 id（= [com.timereceipt.app.platform.NotificationPort.DEFAULT_NOTIFICATION_ID] = 2001）。
     *   Swift 侧的 UN 通知标识固定是字符串 "2001"（与该数字一致）。
     */
    fun cancelNotification(notificationId: Int): String = IosBridgeJson.encodeObject(
        mapOf("notificationId" to notificationId)
    )

    /**
     * 打开系统设置页请求（Kotlin → Swift 的 `openSettings`）。
     *
     * @param target 目标（[com.timereceipt.app.platform.PermissionTarget]；
     *   取 `name` 与 commonMain 的枚举名逐字一致）。
     */
    fun openSettings(target: PermissionTarget): String = IosBridgeJson.encodeObject(
        mapOf("target" to target.name)
    )

    /**
     * **形态 2** · 软拦截载荷（Kotlin → Swift 的 `showSoftShield`）。
     *
     * 字段与 Swift 侧的 `SoftShieldRequest` **逐字一致**：
     * title / body / tone / goalText / appIndex / preparedAtMs。
     *
     * ★ title / body 是 **commonMain 的 domain/InterceptionContentPolicy.decide() 算好的**，
     *   本函数**不拼任何文案**，只做搬运（两端共用同一套决策，见 BRIDGE.md §4）。
     * ★ 同一份 JSON 也写进 App Group（`ios.soft.content`），
     *   供 ShieldConfiguration 扩展在系统回调配置时读取（顺序：先写内容 → 再上盾）。
     */
    fun softPayload(
        title: String,
        body: String,
        tone: String,
        goalText: String?,
        appIndex: Int?,
        preparedAtMs: Long
    ): String = IosBridgeJson.encodeObject(
        mapOf(
            "title" to title,
            "body" to body,
            "tone" to tone,
            "goalText" to goalText,
            "appIndex" to appIndex,
            "preparedAtMs" to preparedAtMs
        )
    )

    /**
     * **形态 2** · 软拦截内容快照（写进 App Group 的 `ios.soft.content`）。
     *
     * ★ 与 [softPayload] 同形：ShieldConfiguration 扩展读的就是这份内容。
     */
    fun softContent(
        title: String,
        body: String,
        tone: String,
        goalText: String?,
        appIndex: Int?,
        preparedAtMs: Long
    ): String = softPayload(title, body, tone, goalText, appIndex, preparedAtMs)

    /**
     * 从 iOS 的占位应用 id（`ios.app.<下标>`）解析出下标。
     *
     * ★ iOS 的 token 不透明，Swift 侧只能报 `ios.app.<下标>` 这种占位 id，
     *   这里的下标对应 K6 落盘的 `ios.monitor_plan` 里的顺序。
     */
    fun appIndexOf(appId: String?): Int? {
        if (appId.isNullOrBlank()) return null
        val marker = "ios.app."
        if (!appId.startsWith(marker)) return null
        return appId.removePrefix(marker).toIntOrNull()
    }

    /** 默认赊账时长（分钟）= domain 三档里的第一档。 */
    private const val DEFAULT_GRACE_MINUTES = 5
}
