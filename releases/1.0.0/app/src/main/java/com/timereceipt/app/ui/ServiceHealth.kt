package com.timereceipt.app.ui

/**
 * 服务健康状态（2026-12-07 波次 3 · W18「保活可见化」）：**纯函数**，零 Compose / 零 Android 依赖。
 *
 * 参照 ui/receipt/QuotaLine.kt、ui/PermissionParse.kt 的做法：
 * 需要 JVM 单测的判定与文案一律放独立文件，不放进带 Compose 依赖的界面文件。
 *
 * 背景（2026-12-07 13:34 真机实测）：小米把本应用进程冻结后，
 * AccessibilityManagerService 解绑无障碍服务 → 既不统计也不提醒，用户完全无感。
 * 本文件负责把「服务现在到底还活着没有」变成一句**如实**的话。
 *
 * 判定输入三件套：最后一次心跳时间戳 / 当前时间 / 服务连接标志。
 */
enum class ServiceHealthStatus {
    /** 服务已连接、心跳新鲜：一切正常。 */
    CONNECTED,

    /**
     * 系统里开着、服务却没连上（进程被冻结 / 被系统杀掉）：
     * 提醒与统计都已经**静默失效**了。
     */
    DISCONNECTED,

    /** 从未连上过（没有任何心跳记录）：多半是用户还没开启无障碍服务。 */
    NEVER_CONNECTED,

    /**
     * 连接标志说「连着」，心跳却已经停了：进程被冻结后又被拉起来的「僵尸」态。
     * 单看标志会以为一切正常，所以单列一档。
     */
    FROZEN
}

/**
 * 服务健康状态的判定与文案。
 *
 * 说明为什么不能只看连接标志：[com.timereceipt.app.service.ServiceState.accessibilityConnected]
 * 是**进程内**的易失布尔，进程被冻结再拉起后它可能仍是 true；
 * 心跳时间戳是**落盘**的，进程死了就不会再更新 —— 两者合起来才敢下判断。
 */
object ServiceHealth {

    /**
     * 心跳陈旧阈值：60 秒。
     *
     * tick 是 5 秒一次；息屏 / doze 会把 tick 间隔拉长（服务对 >15 秒的间隔会丢弃时间差，
     * 但心跳本身仍然会写），60 秒足够宽松，不会把正常状态误判成冻结。
     */
    const val STALE_THRESHOLD_MS = 60_000L

    /**
     * 判定服务健康状态（纯函数）。
     *
     * @param lastHeartbeatMs 最后一次心跳时间戳；0 = 从未写过心跳。
     * @param nowMs 当前时间。
     * @param serviceConnected 服务当前是否已连接（ServiceState 的读数）。
     */
    fun evaluate(
        lastHeartbeatMs: Long,
        nowMs: Long,
        serviceConnected: Boolean,
        staleThresholdMs: Long = STALE_THRESHOLD_MS
    ): ServiceHealthStatus {
        // 从没写过心跳：连接标志为 true 说明「刚连上、还没来得及写心跳」→ 正常。
        if (lastHeartbeatMs <= 0L) {
            return if (serviceConnected) ServiceHealthStatus.CONNECTED
            else ServiceHealthStatus.NEVER_CONNECTED
        }
        // 时钟回拨：心跳比现在还新 → 视为正常（审计 C9 已知墙钟限制，不在这里误报）。
        if (lastHeartbeatMs > nowMs) return ServiceHealthStatus.CONNECTED
        val age = nowMs - lastHeartbeatMs
        if (serviceConnected) {
            // 连着但心跳停了：进程被冻结的僵尸态。
            return if (age <= staleThresholdMs) ServiceHealthStatus.CONNECTED
            else ServiceHealthStatus.FROZEN
        }
        // 没连上：无论心跳多新多旧，用户此刻都收不到提醒。
        return ServiceHealthStatus.DISCONNECTED
    }

    /**
     * 心跳距今多久（人类可读）：「刚刚 / 12 秒前 / 5 分钟前 / 2 小时前 / 3 天前 / 从未」。
     */
    fun heartbeatAgoText(lastHeartbeatMs: Long, nowMs: Long): String {
        if (lastHeartbeatMs <= 0L) return "从未"
        if (lastHeartbeatMs > nowMs) return "刚刚"
        val ageMs = nowMs - lastHeartbeatMs
        return when {
            ageMs < 1_000L -> "刚刚"
            ageMs < 60_000L -> "${ageMs / 1_000L} 秒前"
            ageMs < 3_600_000L -> "${ageMs / 60_000L} 分钟前"
            ageMs < 86_400_000L -> "${ageMs / 3_600_000L} 小时前"
            else -> "${ageMs / 86_400_000L} 天前"
        }
    }

    /** 状态标题（如「统计状态：已断开」）。 */
    fun title(status: ServiceHealthStatus): String = when (status) {
        ServiceHealthStatus.CONNECTED -> "统计状态：正常"
        ServiceHealthStatus.DISCONNECTED -> "统计状态：已断开"
        ServiceHealthStatus.NEVER_CONNECTED -> "统计状态：从未连接"
        ServiceHealthStatus.FROZEN -> "统计状态：已冻结"
    }

    /**
     * 状态正文：说清「最后一次心跳是什么时候」以及**后果**。
     *
     * 文案纪律（root 2026-12-07）：如实，不夸大。
     * - 只说「可能已被系统冻结」，不说「一定被冻结」——我们没有能力区分冻结与被杀；
     * - 不说「App 坏了」——服务被回收不等于应用损坏。
     */
    fun detail(status: ServiceHealthStatus, lastHeartbeatMs: Long, nowMs: Long): String =
        when (status) {
            ServiceHealthStatus.CONNECTED ->
                "统计和提醒都在正常运行（最后更新：${heartbeatAgoText(lastHeartbeatMs, nowMs)}）。"
            ServiceHealthStatus.DISCONNECTED ->
                "统计和提醒都停了（最后更新：${heartbeatAgoText(lastHeartbeatMs, nowMs)}）。"
            ServiceHealthStatus.NEVER_CONNECTED ->
                "统计和提醒从来没有启动过。"
            ServiceHealthStatus.FROZEN ->
                "本应用可能已被系统冻结，统计和提醒都停了" +
                    "（最后更新：${heartbeatAgoText(lastHeartbeatMs, nowMs)}）。"
        }

    /** 状态一句话：「统计状态：正常」。 */
    @Suppress("UNUSED_PARAMETER")
    fun statusText(status: ServiceHealthStatus, lastHeartbeatMs: Long, nowMs: Long): String =
        when (status) {
            ServiceHealthStatus.CONNECTED -> "统计状态：正常"
            ServiceHealthStatus.DISCONNECTED -> "统计状态：已断开"
            ServiceHealthStatus.NEVER_CONNECTED -> "统计状态：从未连接"
            ServiceHealthStatus.FROZEN -> "统计状态：已冻结"
        }

    /**
     * 恢复指引：告诉用户下一步做什么。
     *
     * 顺序按「最可能有效的先给」：先放行系统保活（小米自启动），再重连服务。
     */
    fun recoveryHint(status: ServiceHealthStatus): String = when (status) {
        ServiceHealthStatus.CONNECTED ->
            "统计和提醒都在正常运行，消费时长和小票提醒都正常。"
        ServiceHealthStatus.DISCONNECTED ->
            "本应用可能被系统冻结，统计和提醒都停了：先在「小米自启动」里放行，" +
                "再把无障碍关一次再开。"
        ServiceHealthStatus.NEVER_CONNECTED ->
            "还没有开启无障碍服务：开启后才会开始统计时长和弹提醒。"
        ServiceHealthStatus.FROZEN ->
            "本应用可能已被系统冻结，统计和提醒都停了：先在「小米自启动」里放行，再把无障碍关一次再开。"
    }

    /** 是否需要给「去恢复」的动作。正常时不刷屏。 */
    fun needsRecovery(status: ServiceHealthStatus): Boolean =
        status != ServiceHealthStatus.CONNECTED

    /** 恢复动作。 */
    enum class RecoveryAction {
        /** 关一次再开：跳无障碍设置页。 */
        RESTART_ACCESSIBILITY,

        /** 小米自启动管理页。 */
        XIAOMI_AUTOSTART
    }

    /**
     * 该给哪些恢复动作。
     *
     * 非小米机型没有「自启动」这个开关，不给这个动作（免得点进去发现没有这个应用）。
     */
    fun recoveryActions(isXiaomiDevice: Boolean): List<RecoveryAction> {
        val actions = mutableListOf(RecoveryAction.RESTART_ACCESSIBILITY)
        if (isXiaomiDevice) actions.add(RecoveryAction.XIAOMI_AUTOSTART)
        return actions
    }

    /** 动作的按钮文案。 */
    fun actionLabel(action: RecoveryAction): String = when (action) {
        RecoveryAction.RESTART_ACCESSIBILITY -> "关一次再开"
        RecoveryAction.XIAOMI_AUTOSTART -> "小米自启动"
    }
}
