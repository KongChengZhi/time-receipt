package com.timereceipt.app.overlay

/**
 * 软拦截浮窗的窗口参数（**纯 Kotlin，零 Android 依赖** → 可 JVM 单测）。
 *
 * 这里刻意**不 import android.view.WindowManager**：常量写成字面量，
 * 这样参数能在 JVM 单测里直接断言（android.jar 的常量在单测里不可靠）。
 * 每个常量后面都注明了它对应的 framework 常量，
 * 宿主（[SoftOverlayHost]）在启动时会做一次**自检**，常量漂移会打日志报警。
 *
 * ## 硬指标（规格 §3）
 *
 * - 尺寸 = `WRAP_CONTENT`（**不是** MATCH_PARENT）：卡只占自己那么大。
 * - `FLAG_NOT_TOUCH_MODAL`：卡外点击**穿透**到下面的 App（= 划走）。
 * - `FLAG_WATCH_OUTSIDE_TOUCH`：卡外点击**本窗口也要收到**（ACTION_OUTSIDE），
 *   才能把「卡外点击」判定为「划走」。
 * - **不设** `FLAG_NOT_FOCUSABLE`：窗口要能显示可点击的按钮。
 * - 高度 ≤ 屏幕的 40%（见 [MAX_SCREEN_HEIGHT_RATIO]）。
 */
object SoftOverlaySpec {

    /** = `WindowManager.LayoutParams.WRAP_CONTENT`（-2）。 */
    const val WRAP_CONTENT: Int = -2

    /**
     * = `WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY`（2032，API 22+）。
     *
     * ★ 2026-12-10 真机 P0 修正：这里原来写的是 **2038**，那是
     *   `TYPE_APPLICATION_OVERLAY`（= FIRST_SYSTEM_WINDOW + 38），**不是**无障碍悬浮窗。
     *   2038 属于「alert window」，系统会要求 `SYSTEM_ALERT_WINDOW` 权限 →
     *   本应用零新增权限 → 直接被拒：
     *     BadTokenException: permission denied for window type 2038
     *   正确的无障碍悬浮窗类型是 **FIRST_SYSTEM_WINDOW + 32 = 2032**。
     *   （对照 AOSP：`WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY`。）
     */
    const val TYPE_ACCESSIBILITY_OVERLAY: Int = 2032

    /** = `WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL`（0x20）：卡外点击穿透。 */
    const val FLAG_NOT_TOUCH_MODAL: Int = 0x00000020

    /**
     * = `WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH`（0x40000）：收到卡外点击。
     *
     * ★ 2026-12-10 修正：这里原来写的是 **0x40**，那是 `FLAG_TOUCHABLE_WHEN_WAKING`，
     *   真正的 `FLAG_WATCH_OUTSIDE_TOUCH` 是 **0x40000**。
     *   写错的后果：不设这个标志位就**收不到 ACTION_OUTSIDE**，
     *   「点卡外 → 划走」永远判定不出来。
     */
    const val FLAG_WATCH_OUTSIDE_TOUCH: Int = 0x00040000

    /** = `WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE`（0x08）：**禁止设**。 */
    const val FLAG_NOT_FOCUSABLE: Int = 0x00000008

    /**
     * = `WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN`（0x100）。
     *
     * ★ 2026-12-10 修正：这里原来写的是 **0x10000000**，那是 `FLAG_LOCAL_FOCUS_MODE`；
     *   真正的 `FLAG_LAYOUT_IN_SCREEN` 是 **0x100**。
     */
    const val FLAG_LAYOUT_IN_SCREEN: Int = 0x00000100

    /** = `PixelFormat.TRANSLUCENT`（-3）。 */
    const val PIXEL_FORMAT_TRANSLUCENT: Int = -3

    /** = `Gravity.TOP or Gravity.CENTER_HORIZONTAL`（48 | 1 = 49）：卡片顶部居中。 */
    const val GRAVITY_TOP_CENTER: Int = 49

    /** 卡片宽度上限（dp）：小票不该横跨整个屏幕。 */
    const val MAX_CARD_WIDTH_DP: Int = 320

    /** 卡片高度上限 = 屏幕高度的该比例（规格要求 ≤ 40%）。 */
    const val MAX_SCREEN_HEIGHT_RATIO: Float = 0.4f

    /** 卡片距屏幕顶部的偏移（dp）。 */
    const val TOP_OFFSET_DP: Int = 96

    /** 无人交互后自动淡出的等待时长（毫秒）。 */
    const val AUTO_FADE_MS: Long = 30_000L

    /** 自动淡出的动画时长（毫秒）。 */
    const val FADE_DURATION_MS: Long = 300L

    /** 浮窗标志位组合。 */
    val FLAGS: Int = FLAG_NOT_TOUCH_MODAL or FLAG_WATCH_OUTSIDE_TOUCH or FLAG_LAYOUT_IN_SCREEN

    /** 标志位里**没有** FLAG_NOT_FOCUSABLE（要能显示可点击的按钮）。 */
    fun isFocusable(flags: Int): Boolean = (flags and FLAG_NOT_FOCUSABLE) == 0

    /** 标志位里有 FLAG_NOT_TOUCH_MODAL（卡外点击穿透到下面的 App）。 */
    fun isTouchThroughModal(flags: Int): Boolean = (flags and FLAG_NOT_TOUCH_MODAL) != 0

    /** 标志位里有 FLAG_WATCH_OUTSIDE_TOUCH（卡外点击能被本窗口收到 → 判为划走）。 */
    fun watchesOutsideTouch(flags: Int): Boolean = (flags and FLAG_WATCH_OUTSIDE_TOUCH) != 0

    /** 卡片最大高度（dp）：屏幕高度的 40%，至少 1dp。 */
    fun maxCardHeightDp(screenHeightDp: Int): Int =
        (screenHeightDp * MAX_SCREEN_HEIGHT_RATIO).toInt().coerceAtLeast(1)
}
