package com.timereceipt.app.platform

import com.timereceipt.app.domain.InterceptionContent

/**
 * 形态 2 · 软拦截的平台端口（**root 钉死的跨端契约**，签名不得改）。
 *
 * 与形态 1 的 [InterceptionPresenter] **并存**（形态 1 的那套不删，但新 App 不再用它）：
 * - 形态 1 = 硬拦截 + 记账：撕票 / 退货 / 写单 / 宽限；
 * - 形态 2 = 软拦截 + 计划记录：**只有「弹一张小票」和「划走」两件事**，不写账。
 *
 * 为什么另起一个端口而不改旧的：形态 1 的 `InterceptionPresenter` 被
 * `ReminderCoordinator` / `CreditFlow` / iOS actual 同时引用，改签名会牵连一片；
 * 新端口是**增量**的，形态 1 的代码原样保留（AGENTS 规则 2 不许删除）。
 *
 * 两端的实现：
 * - Android actual（`androidMain/platform/AndroidSoftInterceptionPort.kt`）：
 *   无障碍悬浮窗，**包裹内容尺寸 + FLAG_NOT_TOUCH_MODAL**（卡外点击穿透到下面的 App）；
 * - iOS actual（`iosMain/platform/IosSoftInterceptionPort.kt`）：
 *   Screen Time Shield（系统卡片，只能 title / subtitle 两行）。
 */

/** 一次软拦截请求（形状 2）。 */
data class SoftInterceptionRequest(
    /** 被管控应用 id（Android = 包名；iOS 可能为不透明 token）。 */
    val appId: String?,
    /** 应用显示名；拿不到时为 null。 */
    val appLabel: String?,
    /** 内容决策结果（**由 commonMain 的 domain 算好，两端共用**）。 */
    val content: InterceptionContent,
    /** 本次进入该 App 的第几次（1 起）。 */
    val entryIndex: Int,
    /** 连续划走次数。 */
    val consecutiveDismissals: Int
)

/** 软拦截被移除的原因（平台无关）。 */
enum class SoftRemovalReason {
    /** 用户划走了（点卡外 / 点「知道了」）。 */
    DISMISSED,

    /** 离开了被管控应用。 */
    LEFT_MANAGED_APP,

    /** 被新的拦截替换。 */
    REPLACED,

    /** 追踪服务断开（防残留）。 */
    SERVICE_DISCONNECTED,

    /** 总开关被关掉。 */
    MASTER_OFF
}

/** 软拦截的用户动作回调（形态 2 **只有「划走」一个动作**）。 */
interface SoftInterceptionEvents {

    /** 小票被划走 / 被移除。 */
    fun onDismissed(request: SoftInterceptionRequest, reason: SoftRemovalReason)
}

/** 软拦截呈现端口（平台无关）。 */
interface SoftInterceptionPort {

    /** 当前是否正在显示小票。 */
    val isShowing: Boolean

    /**
     * 显示一张软拦截小票。
     *
     * @return true = 已显示；false = **宿主不可用**（调用方必须降级，
     *   否则用户会静默失联 —— 与形态 1 的同名约定一致）。
     */
    fun show(request: SoftInterceptionRequest, events: SoftInterceptionEvents): Boolean

    /** 移除小票（幂等；未显示时必须是空操作）。 */
    fun remove(reason: SoftRemovalReason)
}
