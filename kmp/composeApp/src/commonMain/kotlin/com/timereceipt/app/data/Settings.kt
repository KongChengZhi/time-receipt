package com.timereceipt.app.data

/** 提醒强度：轻（小票通知）/ 强（打印催缴）。定义在 data 包，供 T4/T6 使用。 */
enum class ReminderLevel { LIGHT, STRONG }

/**
 * 应用设置（T3 实现，签名按 docs/设计规格.md §7，T4/T6 依赖，不得改动）。
 *
 * 构造函数：
 * - `Settings(store)`：接受 [KeyValueStore] 接口（规格 §7 要求的可测性入口），
 *   单元测试用 [InMemoryStore]，生产环境用平台实现
 *   （Android：`androidMain` 的 `SharedPrefsStore`；iOS：`iosMain` 的 `AppGroupStore`）。
 *
 * **KMP 移植说明**：正式版的 `Settings(context: Context)` 便利构造函数依赖
 * `android.content.Context`，不能放在 commonMain；它已移到 `androidMain`
 * （工厂函数 `settingsOf(context)`）。
 *
 * 所有 setter 写入立即落盘（SharedPreferences 用 apply()，内存实现直接写 Map）；
 * 用户决策类数据（宽限）额外走 commit 通道，见 [setGrace]。
 */
class Settings {

    private val store: KeyValueStore

    constructor(store: KeyValueStore) {
        this.store = store
    }

    /** 总开关，默认 false */
    var enabled: Boolean
        get() = store.getBoolean(KEY_ENABLED, false)
        set(value) = store.putBoolean(KEY_ENABLED, value)

    /** 被管控 App 的包名集合，默认空集 */
    var managedPackages: Set<String>
        get() = store.getStringSet(KEY_MANAGED_PACKAGES)
        set(value) = store.putStringSet(KEY_MANAGED_PACKAGES, value)

    /** 今日额度（分钟），默认 90 */
    var dailyLimitMinutes: Int
        get() = store.getInt(KEY_DAILY_LIMIT_MINUTES, DEFAULT_DAILY_LIMIT_MINUTES)
        set(value) = store.putInt(KEY_DAILY_LIMIT_MINUTES, value)

    /** 单笔限额（分钟），默认 20；0 表示关闭单笔规则 */
    var sessionLimitMinutes: Int
        get() = store.getInt(KEY_SESSION_LIMIT_MINUTES, DEFAULT_SESSION_LIMIT_MINUTES)
        set(value) = store.putInt(KEY_SESSION_LIMIT_MINUTES, value)

    /** 提醒强度，默认 LIGHT */
    var reminderLevel: ReminderLevel
        get() = store.getString(KEY_REMINDER_LEVEL)
            ?.let { name -> ReminderLevel.entries.firstOrNull { it.name == name } }
            ?: ReminderLevel.LIGHT
        set(value) = store.putString(KEY_REMINDER_LEVEL, value.name)

    /** 科目名，默认「背单词」 */
    var subjectName: String
        get() = store.getString(KEY_SUBJECT_NAME) ?: DEFAULT_SUBJECT_NAME
        set(value) = store.putString(KEY_SUBJECT_NAME, value)

    /** 应付单位名，默认「个单词」 */
    var unitName: String
        get() = store.getString(KEY_UNIT_NAME) ?: DEFAULT_UNIT_NAME
        set(value) = store.putString(KEY_UNIT_NAME, value)

    /** 每小时折算多少单位，默认 40 */
    var unitsPerHour: Int
        get() = store.getInt(KEY_UNITS_PER_HOUR, DEFAULT_UNITS_PER_HOUR)
        set(value) = store.putInt(KEY_UNITS_PER_HOUR, value)

    /** 该包名的赊账宽限截止时间（毫秒时间戳）；未设置返回 0 */
    fun graceUntil(pkg: String): Long = store.getLong(graceKey(pkg), 0L)

    /**
     * 设置该包名的赊账宽限截止时间。
     *
     * 审计 B4：宽限是用户的决策记录，走 commit 通道同步落盘，
     * 否则进程被 OEM 杀掉时宽限可能丢失，用户被重复催缴。
     */
    fun setGrace(pkg: String, untilMillis: Long) = store.putLongCommit(graceKey(pkg), untilMillis)

    /**
     * 提醒方式（2026-12-06 波次 2，root 代改追加）：
     * - [DELIVERY_OVERLAY] = 硬拦截：弹无障碍悬浮窗拦截页，不发通知（默认）
     * - [DELIVERY_NOTIFY] = 仅通知：保持 v1 行为，只发通知不弹窗
     * 值以字符串落盘（便于将来加第三种而不破坏既有数据）。
     */
    var reminderDelivery: String
        get() = store.getString(KEY_REMINDER_DELIVERY) ?: DELIVERY_OVERLAY
        set(value) = store.putString(KEY_REMINDER_DELIVERY, value)

    /** 该包名上次提醒的时间（毫秒时间戳）；未设置返回 0 */
    fun lastRemindedAt(pkg: String): Long = store.getLong(lastRemindedKey(pkg), 0L)

    /** 设置该包名上次提醒的时间 */
    fun setLastRemindedAt(pkg: String, atMillis: Long) = store.putLong(lastRemindedKey(pkg), atMillis)

    private fun graceKey(pkg: String) = "$KEY_GRACE_PREFIX$pkg"

    private fun lastRemindedKey(pkg: String) = "$KEY_LAST_REMINDED_PREFIX$pkg"

    companion object {
        const val DEFAULT_DAILY_LIMIT_MINUTES = 90
        const val DEFAULT_SESSION_LIMIT_MINUTES = 20
        const val DEFAULT_SUBJECT_NAME = "背单词"
        const val DEFAULT_UNIT_NAME = "个单词"
        const val DEFAULT_UNITS_PER_HOUR = 40

        private const val KEY_ENABLED = "enabled"
        private const val KEY_MANAGED_PACKAGES = "managed_packages"
        private const val KEY_DAILY_LIMIT_MINUTES = "daily_limit_minutes"
        private const val KEY_SESSION_LIMIT_MINUTES = "session_limit_minutes"
        private const val KEY_REMINDER_LEVEL = "reminder_level"
        private const val KEY_SUBJECT_NAME = "subject_name"
        private const val KEY_UNIT_NAME = "unit_name"
        private const val KEY_UNITS_PER_HOUR = "units_per_hour"
        /** 提醒方式：硬拦截悬浮窗（默认）。 */
        const val DELIVERY_OVERLAY = "overlay"

        /** 提醒方式：仅通知（v1 行为）。 */
        const val DELIVERY_NOTIFY = "notify"

        private const val KEY_REMINDER_DELIVERY = "reminder_delivery"
        private const val KEY_GRACE_PREFIX = "grace_until_"
        private const val KEY_LAST_REMINDED_PREFIX = "last_reminded_at_"
    }
}
