package com.timereceipt.app.service

/**
 * 系统 UI / 瞬时窗口的判定（波次 3 · W21，2026-12-09 真机 P0 ①）。
 *
 * 用户真机报告（2026-12-09）：
 * 「截屏、下滑看所有在线应用这些操作，都会导致我们这个弹窗页面过会儿就会消失。」
 *
 * 根因：服务原来只忽略 4 类包名（自身 / com.android.systemui / android /
 * com.android.permissioncontroller / com.android.providers.*）。
 * 小米系统上的**多任务、截图、状态栏插件、安全中心、输入法**等瞬时系统窗口
 * 不在名单里 → 窗口事件一到就走「不是被管控 App」分支 → 浮窗被误撤。
 *
 * 本文件把「哪些包名算系统 UI」抽成**纯函数**（零 Android / 零 Compose 依赖），
 * JVM 单测直接覆盖（做法参照 service/ServiceRules.kt）。
 *
 * ★ 取舍（为什么**不用** `com.miui.` / `com.xiaomi.` 整体前缀）
 *
 * 小米自家 App 大量使用这两个前缀（com.xiaomi.market 小米商城、com.miui.video、
 * com.miui.gallery、com.miui.notes ……）。整体前缀会把**普通用户 App** 也当成系统 UI →
 * 切过去不算「离开被管控 App」→ 浮窗会挂在别人的 App 上（比误撤更糟）。
 *
 * ★ 2026-12-10 真机复验补漏（P0 ②）：
 *   多任务 / 负一屏 / 搜索框抢焦点时，窗口事件里的包名是
 *   `com.miui.personalassistant`（负一屏）与 `com.android.quicksearchbox`（搜索框），
 *   两者都不在原清单里 → 1.2 秒延迟确认后被判成「真离开」→ 浮窗被误撤。
 *   真机日志实证：
 *   `leave confirmed after 1200ms pkg=com.miui.personalassistant`
 *   `overlay dismissed: LEFT_MANAGED_APP`
 *   `dumpsys window` 证实这两个窗口的宿主是 `LauncherOverlayWindow:`
 *   （mOwnerUid=10138/10137，package=com.miui.home），
 *   但**事件里的包名不是 com.miui.home** → 必须显式列出。
 *
 * 所以这里用「**精确清单 + 有限前缀**」：
 * - 前缀只覆盖**明确是系统组件**的包名族（SystemUI 插件、输入法、权限中心、内容提供方）；
 * - 其余小米系统组件**逐个列出**确知的包名；
 * - 没列到的未知系统包名，由 [LEAVE_CONFIRM_DELAY_MS] 的**延迟确认**兜底
 *   （不是立刻撤窗，而是等一小段时间确认；期间若用户回到被管控 App，这次离开作废）。
 */
object SystemUiWindows {

    /**
     * 「真的离开了被管控 App」的**延迟确认**窗口（毫秒）。
     *
     * 收到「既不是被管控 App、也不在系统 UI 清单」的包名时先不撤窗，
     * 等这么久再确认。取值 1200ms：够短（用户几乎察觉不到浮窗多留一会儿），
     * 够长（能盖住通知栏收起、截图闪一下这类瞬时窗口）。
     */
    const val LEAVE_CONFIRM_DELAY_MS = 1_200L

    /**
     * 精确清单：这些包名是**系统 UI / 系统工具**，
     * 它们的窗口出现或消失**不代表用户离开了被管控 App**。
     */
    private val EXACT_PACKAGES: Set<String> = setOf(
        // ---- AOSP ----
        // 状态栏 / 通知栏 / 亮度条（AOSP SystemUI；MIUI 上也是这个包名）
        "com.android.systemui",
        // 系统进程本身（部分系统弹窗 / 输入法宿主）
        "android",
        // 运行时权限弹窗
        "com.android.permissioncontroller",
        // adb shell 拉起的系统窗口
        "com.android.shell",

        // ---- MIUI / HyperOS ----
        // 桌面 + 多任务（MIUI 的多任务界面由桌面进程承载）
        "com.miui.home",
        // MIUI 状态栏插件（独立进程时事件里的包名）
        "com.miui.systemui.plugin",
        // 安全中心（权限 / 优化 / 加速弹窗）
        "com.miui.securitycenter",
        // MIUI 权限管理
        "com.miui.permcenter",
        // MIUI 截图（旧版本独立包名；新版本并入系统录屏/相册，不存在也无害）
        "com.miui.screenshot",
        // MIUI 录屏（悬浮在应用之上的系统工具）
        "com.miui.screenrecorder",
        // MIUI 旧版多任务框架（MiuiRecents）
        "com.miui.mirage",
        // 部分 MIUI 版本的多任务包名
        "com.miui.recents",
        // ★ 2026-12-10 真机 P0 补漏：负一屏 / 左屏助手（个人助理）
        //   实测日志：leave confirmed after 1200ms pkg=com.miui.personalassistant
        //   它的窗口宿主是 LauncherOverlayWindow（mOwnerUid=10137，package=com.miui.home），
        //   但事件里的包名是 personalassistant → 不在清单里 → 浮窗被误撤。
        "com.miui.personalassistant",
        // ★ 2026-12-10 真机 P0 补漏：小米搜索框 / 全局搜索
        //   实测日志：进入负一屏或搜索框时事件包名为 quicksearchbox → 同上被误撤。
        "com.android.quicksearchbox",
        // 小米搜索（独立进程时事件里的包名）
        "com.miui.search",
        // 小米语音助手（唤醒词 / 语音面板浮在应用之上）
        "com.miui.voiceassist",

        // ---- 输入法 ----
        // AOSP 拉丁输入法
        "com.android.inputmethod.latin",
        // Gboard
        "com.google.android.inputmethod.latin",

        // ---- 自身 ----
        // 本应用自己的窗口（撕票页 / 设置页 / 预览页）
        "com.timereceipt.app"
    )

    /**
     * 有限前缀：只覆盖**明确是系统组件**的包名族。
     *
     * 刻意**不含** `com.miui.` / `com.xiaomi.` / `miui.` 整体前缀（见类注释的取舍说明）。
     */
    private val PREFIXES: List<String> = listOf(
        // SystemUI 插件（globalactions 等）
        "com.android.systemui.",
        // 内容提供方（下载 / 媒体 / 联系人）弹出的系统窗口
        "com.android.providers.",
        // 各类输入法
        "com.android.inputmethod.",
        // Google 输入法
        "com.google.android.inputmethod.",
        // MIUI SystemUI 插件子包
        "com.miui.systemui.",
        // MIUI 权限管理子包
        "com.miui.permcenter."
    )

    /**
     * 这个包名是不是「系统 UI / 瞬时窗口」（**不代表用户离开了被管控 App**）。
     *
     * @param pkg 窗口事件的包名
     * @param ownPackage 本应用自己的包名（运行时给出；null 表示不检查自身）
     */
    fun isSystemUiPackage(pkg: String, ownPackage: String? = null): Boolean {
        if (pkg.isEmpty()) return false
        if (ownPackage != null && pkg == ownPackage) return true
        if (pkg in EXACT_PACKAGES) return true
        return PREFIXES.any { pkg.startsWith(it) }
    }

    /**
     * 一次窗口事件的处置。
     */
    enum class WindowDecision {
        /**
         * 系统 UI / 自身窗口：**完全忽略**（不撤窗、不改会话状态、不结算、不计时）。
         */
        IGNORE,

        /**
         * 被管控 App：立即处理（并作废待确认的「离开」）。
         */
        PROCESS_MANAGED,

        /**
         * 既不是被管控 App、也不在系统 UI 清单：**延迟确认**（未知系统窗口的兜底）。
         */
        DEFER_LEAVE
    }

    /**
     * 一次窗口事件的**最终**处置（纯判定，可单测）。
     *
     * @param isSystemUi 这个包名是不是系统 UI / 自身窗口
     * @param isManagedPkg 这个包名是不是被管控 App
     * @param managedEventDuringDelay 延迟确认窗口内是否收到过被管控 App 的窗口事件
     *   （收到 = 用户其实没离开，这次「离开」作废）
     */
    fun resolveWindowEvent(
        isSystemUi: Boolean,
        isManagedPkg: Boolean,
        managedEventDuringDelay: Boolean = false
    ): WindowDecision = when {
        // 系统 UI 优先：它既不是「离开」，也不该打断正在进行的会话
        isSystemUi -> WindowDecision.IGNORE
        // 被管控 App：立即处理
        isManagedPkg -> WindowDecision.PROCESS_MANAGED
        // 延迟窗口内用户已经回到被管控 App → 这次「离开」不算数
        managedEventDuringDelay -> WindowDecision.IGNORE
        // 未知包名：先不撤窗，等一会儿再确认
        else -> WindowDecision.DEFER_LEAVE
    }

    /**
     * 延迟确认窗口到期后的最终判定。
     *
     * @param managedEventDuringDelay 延迟窗口内是否收到过被管控 App 的窗口事件
     * @return true = 真的离开了（撤窗 + 结算）；false = 这次离开作废，什么都不做
     */
    fun confirmDeferredLeave(managedEventDuringDelay: Boolean): Boolean =
        !managedEventDuringDelay
}
