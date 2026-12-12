package com.timereceipt.app.service

/**
 * 系统层窗口包名判定（**纯 Kotlin，零 Android 依赖** → 可 JVM 单测）。
 *
 * ★ 1.0.0 真机 P0 缺陷的修法（形态 1 遗留）：原实现漏判
 *   `com.android.quicksearchbox`（搜索框）与 `com.miui.personalassistant`（负一屏），
 *   导致用户下拉搜索 / 打开负一屏时，浮窗被误判成「离开了被管控应用」而撤掉。
 *
 * ## 语义
 *
 * 这些包名**既不是「进入」，也不是「离开」**：
 * 它们是系统层窗口，出现在它们上面时用户并没有离开被管控应用
 * （被管控 App 还在后台，只是不在前台）。
 *
 * 因此命中系统层包名时，服务**完全忽略这次窗口事件**：
 * 不记进入、不撤浮窗、不改前台包名。
 *
 * ## 维护提醒
 *
 * 新增机型相关的系统层包名时，**先在真机上确认包名**再往 [EXACT] 里加，
 * 不要凭印象加前缀（加错会把用户的真实 App 当成系统层，浮窗永远不撤）。
 */
object SystemUiPackages {

    /** 精确匹配的系统层包名（桌面 / 负一屏 / 搜索框 / 通知栏 / 系统对话框）。 */
    val EXACT: Set<String> = setOf(
        // 通知栏、状态栏、系统级对话框与多任务（部分 ROM 的多任务在 systemui 里）
        "com.android.systemui",
        // 桌面：小米 / MIUI / AOSP / Pixel
        "com.miui.home",
        "com.miui.newhome",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        // 负一屏（小米左滑）
        "com.miui.personalassistant",
        // 搜索框（全局搜索）
        "com.android.quicksearchbox",
        "com.google.android.googlequicksearchbox",
        // 权限弹窗 / 安装确认（不是「离开」，只是系统弹了个框）
        "com.android.permissioncontroller",
        "com.android.packageinstaller",
        // 语音助手 / 小爱同学
        "com.miui.voiceassistant"
    )

    /**
     * **「真离开」的系统层包名**：这些窗口出现 = 用户**确实离开了**被管控 App。
     *
     * * 2026-12-12 真机 P0：按 HOME 回桌面时，HyperOS **只派发负一屏
     *   （com.android.quicksearchbox）的事件**，**根本不派发 com.miui.home 自己的窗口事件**：
     *
     *       按 HOME -> mCurrentFocus=com.miui.home
     *               -> 但 a11y event 只有 pkg=com.android.quicksearchbox
     *
     *   若把所有系统层包名一律忽略，前台包名就永远停在被管控 App 上，
     *   用户「退出再回来」会被误判成「同一 App 内窗口变化」-> **小票再也不弹**。
     *
     * 所以：桌面这一类「真离开」的窗口**要重置前台状态**，
     * 而负一屏 / 搜索框 / 通知栏 / 输入法这类「仍浮在被管控 App 上方」的**不能重置**。
     */
    val LEAVES_APP: Set<String> = setOf(
        // 桌面（HyperOS 的多任务也在这个进程里）
        "com.miui.home",
        "com.miui.newhome",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher"
    )

    /** 前缀匹配的系统层包名（输入法等一族一个包名的场景）。 */
    val PREFIXES: List<String> = listOf(
        // AOSP 输入法（含 com.android.inputmethod.latin）
        "com.android.inputmethod",
        // Gboard
        "com.google.android.inputmethod",
        // 小米输入法
        "com.miui.inputmethod"
    )

    /**
     * 这个包名是不是系统层窗口（既不算「进入」也不算「离开」）。
     *
     * 前缀匹配**按包名边界**：前缀之后必须正好是「.」或没有别的字符，
     * 这样 `com.android.inputmethod` 不会误伤 `com.android.inputmethodx`。
     *
     * @param packageName 窗口事件里的包名；null / 空 → false（调用方自己决定怎么处理）。
     * @param ownPackage 本应用自己的包名（运行时给出）。**自身窗口必须忽略**：
     *   浮窗挂上时，系统会给本应用的无障碍服务派发一条
     *   `TYPE_WINDOW_STATE_CHANGED`、`packageName = 本应用包名` 的事件。
     *   不忽略的话 → 被当成「用户离开了被管控 App」→ 浮窗约 170ms 就被撤掉（真机实测）。
     *   形态 1 的 `SystemUiWindows` 早就有同款实现（`ownPackage` 形参 + 清单含自身包名）。
     */
    /**
     * 这个包名是不是「真离开」被管控 App 的系统窗口（桌面等）。
     *
     * 命中时：应重置服务侧记录的前台包名（用户在桌面，不在 App 里）。
     * 不命中时（负一屏 / 搜索框 / 通知栏 / 输入法等）：用户仍「浮在被管控 App 上方」，
     * 小票必须留在屏幕上。
     */
    fun leavesApp(packageName: String?): Boolean =
        packageName != null && packageName in LEAVES_APP

    fun isSystemUi(packageName: String?, ownPackage: String? = null): Boolean {
        if (packageName.isNullOrEmpty()) return false
        if (ownPackage != null && packageName == ownPackage) return true
        if (packageName in EXACT) return true
        return PREFIXES.any { prefix ->
            packageName == prefix ||
                (
                    packageName.length > prefix.length &&
                        packageName.startsWith(prefix) &&
                        packageName[prefix.length] == '.'
                    )
        }
    }
}
