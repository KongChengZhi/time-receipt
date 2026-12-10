package com.timereceipt.app.ui.receipt

/**
 * 动效常量与开关判定。纯 Kotlin，零 Compose 依赖，方便 JVM 单测。
 * （参照 QuotaLine.kt 的做法：需要单测的纯函数不要放进 Compose 文件类。）
 *
 * 时长主档（方案 §3.0）：90 / 120 / 160 / 180 / 220 / 240 / 280 / 320 / 360 / 380 / 400 / 500 / 580 ms；
 * 子段（stagger、勾线两段、纸屑等）按方案 §3.1 规格表取值。
 * Compose 侧读取系统动画缩放放调用方（MainActivity / CreditActivity 的 onResume），
 * 本文件不许出现 androidx.* / LocalContext / Settings.Global。
 */
internal object MotionSpec {
    const val PRESS_MS = 90
    const val PRESS_RELEASE_MS = 160
    const val SHORT_MS = 120
    const val COLOR_MS = 180
    const val BASE_MS = 220
    const val ENTER_MS = 320
    const val COUNT_UP_MS = 500
    const val TEAR_A_MS = 80
    const val TEAR_MS = 380
    const val TEAR_C_MS = 120
    const val TEAR_TOTAL_MS = 580
    const val STAMP_PAGE_MS = 180
    const val STAMP_MS = 220
    const val STAMP_TOTAL_MS = 400
    const val HOME_HERO_MS = 360
    const val HOME_SECONDARY_MS = 260
    const val HOME_STAGGER_MS = 70
    const val CHART_BAR_MS = 280
    const val CHART_STAGGER_MS = 12
    const val CHART_LABEL_MS = 160
    const val CHART_LABEL_DELAY_MS = 560
    const val CREDIT_ENTER_MS = 240
    const val CREDIT_TEAR_DELAY_MS = 120
    const val NOTE_CROSS_MS = 160
    const val CHECK_SEG1_MS = 60
    const val CHECK_SEG2_MS = 80
    const val CELL_MS = 150
    const val SHAKE_MS = 280
    const val DOT_MS = 240
    const val SCALE_PULSE_MS = 220
    const val ITEM_ENTER_MS = 320
    const val ITEM_HEIGHT_MS = 220
    const val COLLAPSE_MS = 220
    const val COLLAPSE_CROSS_MS = 180
    const val LOSS_CROSS_MS = 220

    const val TAB_DY_DP = 8
    const val HERO_DY_DP = 24
    const val SECONDARY_DY_DP = 12
    const val CREDIT_DY_DP = 40
    const val ITEM_DY_DP = -16
    const val TEAR_FOOTER_DY_DP = -36
    const val TEAR_UPPER_DY_DP = 10
    const val TEAR_ROT_DEG = -2.5f
    const val CONFETTI_COUNT = 6
    // M5 纸屑几何（第三轮修正，验收记录 §4.3：撕口钉在屏幕底边、向下没有空间，
    // 对方案 §3.1「下落 60~120dp」的授权偏离，改为向上抛起再回落，全程在屏内）
    const val CONFETTI_SPAWN_UP_DP = 6
    const val CONFETTI_W_DP = 6
    const val CONFETTI_H_DP = 9
    const val CONFETTI_RISE_BASE_DP = 26
    const val CONFETTI_RISE_STEP_DP = 5
    const val CONFETTI_DRIFT_BASE_DP = 10
    const val CONFETTI_DRIFT_STEP_DP = 6
    const val CONFETTI_ROT_DEG = 180f
    const val VIBRATE_TEAR_MS = 20L
    const val VIBRATE_STAMP_MS = 30L

    /** 系统动画缩放为 0（用户开了「减少动态效果」）或读不到时，整体关闭动效。 */
    internal fun motionEnabled(animatorDurationScale: Float): Boolean =
        animatorDurationScale > 0f

    /**
     * M5 纸屑纵向位移系数（抛物线 -4p(1-p)）：p=0/1 时为 0，p=0.5 时为 -1（峰值）。
     * 用法：dy = 上升幅度(dp→px) × confettiArc(p)，向上抛起再落回生成点，全程不低于生成点。
     */
    internal fun confettiArc(p: Float): Float = -4f * p * (1f - p)

    /** M5 纸屑 alpha（1-p²）：前段不透明、末段才淡出；钳制在 [0,1]。 */
    internal fun confettiAlpha(p: Float): Float = (1f - p * p).coerceIn(0f, 1f)
}
