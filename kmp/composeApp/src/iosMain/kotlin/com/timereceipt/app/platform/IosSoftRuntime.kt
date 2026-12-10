package com.timereceipt.app.platform

import com.timereceipt.app.data.AppGroupStore
import com.timereceipt.app.data.InterventionEvent
import com.timereceipt.app.data.InterventionLog
import com.timereceipt.app.data.InterceptionState
import com.timereceipt.app.data.PlanStore
import com.timereceipt.app.data.Settings
import com.timereceipt.app.domain.ContentInputs
import com.timereceipt.app.domain.InterceptionContent
import com.timereceipt.app.domain.InterceptionContentPolicy
import com.timereceipt.app.domain.SoftDecisionRules
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 形态 2 · iOS 侧软拦截运行时（Kotlin 侧的内容真源 + 事件落库）。
 *
 * ★ 职责：
 * 1. **算内容**：用 commonMain 的 domain/InterceptionContentPolicy.decide() 算出
 *    title / body / tone / goalText，写进 App Group（`ios.soft.content`）
 *    → ShieldConfiguration 扩展读它渲染系统卡片；
 * 2. **写判定快照**：`ios.soft.decision`（总开关 / 有无进行中的计划 / 划走上限）
 *    → ActivityMonitorExtension 读它决定要不要上盾
 *    （扩展里**没有 Kotlin 运行时**，判定必须由 Kotlin 预先算好）；
 * 3. **记干预事件**：用户在 Shield 上按了按钮（Swift 回流）→ 记一条
 *    InterventionEvent（规格 §6 的跨端可比指标：弹了多少次 / 划走了多少次）。
 *
 * ★ iOS 的能力边界（BRIDGE.md §6）：
 * - **取不到前台时长**（无前台 App 检测）→ 干预事件里 reenteredWithin30s 恒为 false；
 * - 「进入次数」只能数到「弹了几次」（系统不告诉扩展用户进过几次）。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
internal class IosSoftRuntime private constructor() {

    /** 存储：App Group（与 Swift 侧、扩展侧同一份）。 */
    private val store = AppGroupStore()

    private val settings = Settings(store)
    private val plans = PlanStore(store)
    private val log = InterventionLog(store)
    private val state = InterceptionState(store)
    private val clock: ClockPort = IosClockPort()

    /** 软拦截呈现端口（宿主可取用）。 */
    val port: IosSoftInterceptionPort = IosSoftInterceptionPort()

    /** 轮询作用域（内容与判定的定期刷新）。 */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** 是否已启动（避免重复起轮询）。 */
    private var started = false

    /**
     * 启动：接上 Swift → Kotlin 的软拦截事件，并算一次内容写进 App Group。
     *
     * ★ 幂等：重复调用不会重复起轮询。
     */
    fun start() {
        IosBridgeBus.softEventListener = { kind, appId, appLabel, atMs, tone ->
            onSoftEvent(kind, appId, appLabel, atMs, tone)
        }
        if (started) return
        started = true
        refresh()
        // 轮询：把「时段变了 / 计划改了 / 总开关关了」及时同步给扩展侧。
        //   （扩展侧只执行 Kotlin 写下的决定；决定不刷新，它就一直守着旧决定。）
        scope.launch {
            while (isActive) {
                delay(POLL_INTERVAL_MS)
                refresh()
            }
        }
    }

    /**
     * 重算内容并写进 App Group。
     *
     * ★ 什么时候调：主 App 启动 / 回到前台 / 计划变更后
     *   （内容里的「时段短语」随小时变、「语气」随连续划走次数变）。
     */
    fun refresh() {
        val nowMs = clock.nowMs()
        val hour = localHourOf(nowMs)
        // 目标文本：该时段生效的计划（没有则 null → 不显示目标行）。
        val goalText = plans.goalAt(hour)
        // 「有无进行中的计划」= 当前时段真的有计划生效。
        val hasActivePlan = goalText != null
        val content = InterceptionContentPolicy.decide(
            ContentInputs(
                hourOfDay = hour,
                goalText = goalText,
                // 内容本身与「进入次数」无关（decide() 不用它），给 1 即可；
                // 「该不该弹」由 shouldShow 判定，不在本文件里做（那是 commonMain 的事）。
                entryIndex = 1,
                consecutiveDismissals = maxDismissals(),
                hasActivePlan = hasActivePlan
            )
        )
        port.publishContent(content, appIndex = null, preparedAtMs = nowMs)
        IosAppGroup.putString(
            IosAppGroup.KEY_SOFT_DECISION,
            IosBridgeJson.encodeObject(
                mapOf(
                    "enabled" to settings.enabled,
                    "hasActivePlan" to hasActivePlan,
                    "limit" to InterceptionContentPolicy.DISMISSAL_LIMIT,
                    "entryIndexThreshold" to SoftDecisionRules.ENTRY_INDEX_THRESHOLD,
                    // ★ 「该由 Kotlin 判定、Swift 只执行」的那条通道：
                    //   下标 → 「现在不该再弹了」（true = 撤盾）。
                    "blocked" to blockedApps(hour, goalText, hasActivePlan),
                    "preparedAtMs" to nowMs
                )
            )
        )
        IosAppGroup.synchronize()
        // ★ 让 Swift 侧**立刻执行**这份决定（该装的装、该撤的撤）。
        //   appIndex = null → Swift 侧走「按 Kotlin 的决定维护盾集合」那条分支。
        applyDecision(content, nowMs)
    }

    /**
     * 请 Swift 侧按刚写下的决定维护盾集合。
     *
     * ★ 这一步解决「计划刚改 / 刚写好计划 → 该重新开始拦」的时延：
     *   Kotlin 的判定快照改了，但要有人去执行它；
     *   没有这一步，最长要等一个整点槽位才生效。
     */
    private fun applyDecision(content: InterceptionContent, nowMs: Long) {
        val host = ComposeAppBridge.host ?: return
        host.showSoftShield(
            IosPayloads.softPayload(
                title = content.title,
                body = content.body,
                tone = content.tone.name,
                goalText = content.goalText,
                appIndex = null,
                preparedAtMs = nowMs
            )
        )
    }

    /**
     * 逐个被管控应用算「现在该不该再弹」（= `InterceptionContentPolicy.shouldShow` 的反值）。
     *
     * ★ 判定的三个输入全部来自 commonMain 的纯函数，
     *   Swift 侧只读这份结果去执行（撤盾 / 保留），**不在 Swift 里重写规则**。
     * ★ 计数取 **Kotlin 自己的计数与扩展侧真值计数的较大者**：
     *   扩展侧的计数（`ios.soft.entries.<i>` / `ios.soft.dismissals.<i>`）
     *   是设备上的真值（它数的是真的弹卡与真的划走）。
     */
    private fun blockedApps(hour: Int, goalText: String?, hasActivePlan: Boolean): Map<String, Boolean> {
        val out = LinkedHashMap<String, Boolean>()
        val enabled = settings.enabled
        for (appId in settings.managedPackages) {
            val index = IosPayloads.appIndexOf(appId) ?: continue
            val entries = maxOf(
                state.entryIndex(appId),
                IosAppGroup.int(IosAppGroup.softEntriesKey(index))
            )
            val dismissals = maxOf(
                state.consecutiveDismissals(appId),
                IosAppGroup.int(IosAppGroup.softDismissalsKey(index))
            )
            val show = InterceptionContentPolicy.shouldShow(
                enabled = enabled,
                inputs = ContentInputs(
                    hourOfDay = hour,
                    goalText = goalText,
                    entryIndex = entries,
                    consecutiveDismissals = dismissals,
                    hasActivePlan = hasActivePlan
                )
            )
            out[index.toString()] = !show
        }
        return out
    }

    /**
     * 用户在 Shield 上按了按钮（Swift 侧回流）。
     *
     * - `dismissed` = 点「继续」（划走）：记一次连续划走 + 记一条干预事件；
     * - `recordPlan` = 点「先记一下」（想认真对待这次进入）：记一条干预事件（不算划走）。
     */
    private fun onSoftEvent(
        kind: String,
        appId: String?,
        appLabel: String?,
        atMs: Long,
        tone: String?
    ) {
        val id = appId?.takeIf { it.isNotBlank() } ?: UNKNOWN_APP_ID
        val label = appLabel?.takeIf { it.isNotBlank() } ?: ManagedApp.FALLBACK_LABEL
        val dismissed = kind == KIND_DISMISSED
        when (kind) {
            KIND_DISMISSED -> state.recordDismissal(id)
            KIND_RECORD_PLAN -> Unit // 「先记一下」= 想认真对待 → 不计入连续划走
            else -> Unit
        }
        // 进入次数：iOS 上只能数到「弹了几次」（系统不告诉扩展用户进过几次）。
        state.bumpEntryIndex(id)
        log.record(
            InterventionEvent(
                id = "soft-" + atMs + "-" + id,
                timestampMs = atMs,
                appId = id,
                appLabel = label,
                shown = true,
                dismissed = dismissed,
                // ★ iOS 取不到前台时长 → 30 秒内是否又进了同一 App 无法判定（恒为 false）。
                reenteredWithin30s = false,
                tone = tone ?: TONE_GENTLE
            )
        )
        // 内容里的语气档位跟连续划走次数有关 → 重算一次。
        refresh()
    }

    /** 被管控应用里的最大连续划走次数（语气档位取它）。 */
    private fun maxDismissals(): Int {
        var max = 0
        for (id in settings.managedPackages) {
            val value = state.consecutiveDismissals(id)
            if (value > max) max = value
        }
        return max
    }

    /** 事件时刻落在本地时区的第几小时。 */
    private fun localHourOf(atMs: Long): Int {
        val offsetMs = clock.utcOffsetMinutes().toLong() * 60_000L
        val localMs = atMs + offsetMs
        val hours = localMs / 3_600_000L
        return (((hours % 24L) + 24L) % 24L).toInt()
    }

    companion object {
        /** 进程内唯一实例（与 [IosPlatform] 共用同一份状态）。 */
        val shared: IosSoftRuntime by lazy { IosSoftRuntime() }

        /** 轮询间隔（毫秒）：多久把内容与判定重新同步一次给扩展侧。 */
        private const val POLL_INTERVAL_MS = 30_000L

        /** 「划走」事件（用户点「继续」）。 */
        const val KIND_DISMISSED: String = "dismissed"

        /** 「先记一下」事件（用户点次按钮）。 */
        const val KIND_RECORD_PLAN: String = "recordPlan"

        /** 语气档位（规格 §4.2 的 Tone 名）。 */
        private const val TONE_GENTLE: String = "GENTLE"

        /** 拿不到 appId 时的占位。 */
        private const val UNKNOWN_APP_ID: String = "ios.app.unknown"
    }
}
