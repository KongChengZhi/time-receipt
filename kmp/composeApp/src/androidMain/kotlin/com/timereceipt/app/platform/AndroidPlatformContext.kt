package com.timereceipt.app.platform

import android.content.Context

/**
 * Android 宿主上下文持有者（K5 androidMain）。
 *
 * commonMain 的 `Platform.services()` 是**无参**的（顶层 expect 函数），
 * Android 侧需要 Context 才能拿到 PackageManager / NotificationManager，
 * 因此由宿主（MainActivity.onCreate）在 `setContent` 之前调 [init] 注入。
 *
 * 注入的是 applicationContext，避免 Activity 泄漏。
 */
object AndroidPlatformContext {

    @Volatile
    private var appContext: Context? = null

    /** 由宿主 Activity 在 onCreate 里调用（applicationContext 会被取走，Activity 不被持有）。 */
    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** 取 applicationContext；未初始化时抛错（提示宿主接线漏了）。 */
    fun requireContext(): Context =
        appContext ?: error(
            "AndroidPlatformContext 未初始化：宿主需在 Activity.onCreate 里先调 " +
                "AndroidPlatformContext.init(this)，再调 PlatformInit.initialize()。"
        )

    /** 是否已初始化（给不需要 Context 的调用点做降级判断）。 */
    val isInitialized: Boolean get() = appContext != null
}
