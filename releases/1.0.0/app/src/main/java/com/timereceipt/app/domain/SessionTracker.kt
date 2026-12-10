package com.timereceipt.app.domain

/**
 * 前台会话追踪状态（纯 Kotlin，无 Android 依赖）。
 *
 * @property currentPkg 当前前台包名（不在被管控清单内也记录，便于展示）
 * @property isManaged 当前是否停留在被管控 App（商品）里
 * @property sessionStartMs 本次会话的开始时间戳；会话断开后清零
 * @property lastTickMs 上次结算计时的时间戳；不足 1 秒的余数保留在这里
 * @property sessionSeconds 本次会话已累计的消费秒数
 * @property awaySinceMs 离开所有被管控 App 的时间戳；未离开为 0
 */
data class TrackerState(
    val currentPkg: String? = null,
    val isManaged: Boolean = false,
    val sessionStartMs: Long = 0L,
    val lastTickMs: Long = 0L,
    val sessionSeconds: Long = 0L,
    val awaySinceMs: Long = 0L
)

/**
 * 会话追踪器（设计规格 §2「会话定义」）。
 *
 * 两类驱动：
 * - 事件驱动：[onForeground]，前台包名变化时调用
 * - 计时驱动：[tick]，服务里按固定间隔（如 5 秒）调用，负责累加消费秒数
 *
 * 会话断开规则：离开所有被管控 App 连续 ≥ [Policy.BREAK_MS]（3 分钟）算断开，
 * 断开后会话清零，下次进入为新会话；未满 3 分钟则会话延续（消费秒数不清零）。
 */
object SessionTracker {

    /**
     * 前台包名变化时调用。
     *
     * - pkg 属于 managed：进入/继续会话（isManaged = true，awaySinceMs = 0）。
     *   若此前会话已被判为断开，则开新会话（sessionStartMs = nowMs、sessionSeconds = 0）；
     *   否则延续原会话（sessionStartMs、sessionSeconds 原样保留）。
     * - pkg 为 null 或不属于 managed：若此前在会话中，记录 awaySinceMs = nowMs 并把
     *   isManaged 置 false，但**保留** sessionSeconds（会话尚未断开）；若此前已经离开，
     *   则只更新 currentPkg。
     */
    fun onForeground(state: TrackerState, pkg: String?, nowMs: Long, managed: Set<String>): TrackerState {
        val isManagedPkg = pkg != null && managed.contains(pkg)
        return if (isManagedPkg) {
            // 会话是否还活着：正停在商品里，或者离开但未满 3 分钟
            val continues = state.isManaged ||
                (state.awaySinceMs > 0L && nowMs - state.awaySinceMs < Policy.BREAK_MS)
            if (continues) {
                state.copy(
                    currentPkg = pkg,
                    isManaged = true,
                    awaySinceMs = 0L,
                    // 从「离开」状态回来时重置计时基准，避免把离开的这段时间算成消费
                    lastTickMs = if (state.isManaged) state.lastTickMs else nowMs
                )
            } else {
                TrackerState(
                    currentPkg = pkg,
                    isManaged = true,
                    sessionStartMs = nowMs,
                    lastTickMs = nowMs,
                    sessionSeconds = 0L,
                    awaySinceMs = 0L
                )
            }
        } else {
            if (state.isManaged) {
                state.copy(
                    currentPkg = pkg,
                    isManaged = false,
                    awaySinceMs = nowMs,
                    lastTickMs = nowMs
                )
            } else {
                state.copy(currentPkg = pkg)
            }
        }
    }

    /**
     * 计时驱动：返回「更新后的状态」与「本次应累加到账本的秒数」。
     *
     * - 只有 isManaged 为 true 时才累加，增量 = (nowMs - lastTickMs) / 1000 且必须 ≥ 0。
     * - lastTickMs 每次推进「已消费的整秒」（lastTickMs += 增量 * 1000），
     *   不足 1 秒的余数留在状态里，下次 tick 继续累计，不丢秒。
     * - 不在被管控 App 里时增量为 0。
     * - 若离开已满 [Policy.BREAK_MS]，本次 tick 会话清零（消费秒数、开始时间、离开时间全部归零）。
     */
    fun tick(state: TrackerState, nowMs: Long): Pair<TrackerState, Long> {
        var next = state
        if (!state.isManaged && state.awaySinceMs > 0L && nowMs - state.awaySinceMs >= Policy.BREAK_MS) {
            // 离开超过 3 分钟：会话断开，清零
            next = next.copy(sessionSeconds = 0L, sessionStartMs = 0L, awaySinceMs = 0L)
        }

        val deltaMs = nowMs - next.lastTickMs
        val increment = when {
            !next.isManaged -> 0L
            deltaMs <= 0L -> 0L
            else -> deltaMs / 1000L
        }
        val lastTickMs = if (next.isManaged) next.lastTickMs + increment * 1000L else nowMs
        val finalState = next.copy(
            lastTickMs = lastTickMs,
            sessionSeconds = next.sessionSeconds + increment
        )
        return finalState to increment
    }

    /**
     * 判断「是否新会话」。
     *
     * - next 不在商品里 → false
     * - previous 就在商品里 → 只有会话开始时间变了才算新会话（切换商品不算）
     * - previous 已经离开商品 → 只有从未开启过会话、或离开期间会话已断开
     *   （开始时间被重置）才算新会话；离开未满 [Policy.BREAK_MS] 时会话延续，不算新会话。
     */
    fun isNewSession(previous: TrackerState, next: TrackerState): Boolean {
        if (!next.isManaged) return false
        if (previous.isManaged) return previous.sessionStartMs != next.sessionStartMs
        return previous.sessionStartMs == 0L || previous.sessionStartMs != next.sessionStartMs
    }
}
