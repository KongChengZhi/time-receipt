package com.timereceipt.app.platform

import com.timereceipt.app.domain.InterceptionContent

/**
 * 形态 2 · iOS 侧软拦截实现（Screen Time Shield）。
 *
 * ★ 与 Android 的差别（BRIDGE.md §6）：
 * - Android 是**自绘悬浮窗**（WRAP_CONTENT + 卡外点击穿透）；
 * - iOS 只能是**系统卡片**（Shield）：**只有 title / subtitle 两行 + 两枚按钮**，
 *   没有自定义视图、没有输入框 → 「写计划」不可能就地完成，只能回到主 App。
 *
 * ★ 内容真源在 commonMain：title / body / tone / goalText 全部由
 *   domain/InterceptionContentPolicy.decide() 算好（Android 与 iOS 共用同一套决策），
 *   本类**只负责搬运**（写 App Group + 请求 Shield），不拼任何文案。
 *
 * ★ 时序（**顺序不能反**）：
 *   ① Kotlin 写内容到 App Group（`ios.soft.content`）→ ② 请求 Swift 上盾。
 *   原因：Shield 由**系统托管**，`ShieldConfiguration` 扩展是在系统回调
 *   `configuration(shielding:)` 时才去读 App Group 的内容；
 *   先上盾后写内容 → 卡片显示的是上一条内容或空卡。
 *
 * ★ 红线：**Shield 不清空 = 用户被永久拦在门外** → [remove] 必须调 `host.removeShield()`。
 *
 * ⚠️ 本文件在 Windows 上不会被编译，未验证。
 */
class IosSoftInterceptionPort : SoftInterceptionPort {

    override var isShowing: Boolean = false
        private set

    /** 最近一次请求（用户动作回流时用它补上下文）。 */
    var lastRequest: SoftInterceptionRequest? = null
        private set

    /** 最近一次事件回调。 */
    var lastEvents: SoftInterceptionEvents? = null
        private set

    /**
     * 把 Kotlin 算好的内容写进 App Group（`ios.soft.content`）。
     *
     * ★ 这是 iOS 上「内容可变」的落点：ShieldConfiguration 扩展读它渲染系统卡片。
     */
    fun publishContent(content: InterceptionContent, appIndex: Int?, preparedAtMs: Long) {
        IosAppGroup.putString(
            IosAppGroup.KEY_SOFT_CONTENT,
            IosPayloads.softContent(
                title = content.title,
                body = content.body,
                tone = content.tone.name,
                goalText = content.goalText,
                appIndex = appIndex,
                preparedAtMs = preparedAtMs
            )
        )
        // 跨进程读（扩展进程）→ 强制刷盘，避免扩展读到旧内容。
        IosAppGroup.synchronize()
    }

    override fun show(request: SoftInterceptionRequest, events: SoftInterceptionEvents): Boolean {
        val host = ComposeAppBridge.host ?: return false
        lastRequest = request
        lastEvents = events
        val appIndex = IosPayloads.appIndexOf(request.appId)
        val nowMs = IosClockPort().nowMs()

        // ① 先写内容（Shield 是系统托管的：回调配置时才读 App Group）。
        publishContent(request.content, appIndex, nowMs)

        // ② 再请求 Shield（Swift 侧会再写一次同样的内容，然后上盾）。
        val applied = host.showSoftShield(
            IosPayloads.softPayload(
                title = request.content.title,
                body = request.content.body,
                tone = request.content.tone.name,
                goalText = request.content.goalText,
                appIndex = appIndex,
                preparedAtMs = nowMs
            )
        )
        isShowing = applied
        // false = 宿主不可用 → 调用方必须降级（BRIDGE.md §3.3）。
        return applied
    }

    override fun remove(reason: SoftRemovalReason) {
        isShowing = false
        val host = ComposeAppBridge.host
        if (host != null && reason != SoftRemovalReason.REPLACED) {
            // ★ 红线：iOS 的 Shield 就是「拦截」本身，不清空 = 用户一直被拦在门外。
            host.removeShield()
        }
        val request = lastRequest
        val events = lastEvents
        if (request != null && events != null) {
            events.onDismissed(request, reason)
        }
    }
}
