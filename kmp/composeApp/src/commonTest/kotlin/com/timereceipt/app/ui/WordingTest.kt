package com.timereceipt.app.ui

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * 1.0.0 正式版 · 用户可见措辞的回归防线。
 *
 * 背景：正式版要求用户可见文案里**不得出现内部术语**（拦截页 / 硬拦截 / 浮窗 /
 * 悬浮窗 / 心跳 / 解绑 / 真机实测 / 手动确认 / 被管控 …），也不该暴露 pkg 这类
 * 实现细节。这里把「纯函数产出的用户可见文案」逐条扫一遍——
 *
 * - [ServiceHealth]：统计状态与恢复指引；
 * - [ReminderDelivery]：提醒方式的标题 / 说明 / 引导 / 横幅；
 * - [PermissionParse]：引导卡里三项手动设置的提示。
 *
 * K4c 移植说明：断言从 org.junit 换成 kotlin.test，**期望值一条未改**；
 * kotlin.test 的 assertFalse(actual, message) 参数顺序与 JUnit 相反，按此调整。
 */
class WordingTest {

    /** 正式版禁止出现在用户可见文案里的内部术语。 */
    private val banned = listOf(
        "拦截页",
        "硬拦截",
        "浮窗",
        "悬浮窗",
        "心跳",
        "解绑",
        "真机实测",
        "手动确认",
        "被管控",
        "pkg",
        "测试期",
        "临时",
        "实验",
        "待定",
        "TODO"
    )

    private fun assertNoBanned(label: String, text: String) {
        banned.forEach { word ->
            assertFalse(
                text.contains(word),
                label + " 里出现了内部术语「" + word + "」：" + text
            )
        }
    }

    @Test
    fun `统计状态文案不含内部术语`() {
        ServiceHealthStatus.values().forEach { status ->
            assertNoBanned("title", ServiceHealth.title(status))
            assertNoBanned("statusText", ServiceHealth.statusText(status, 0L, 0L))
            assertNoBanned("recoveryHint", ServiceHealth.recoveryHint(status))
        }
    }

    @Test
    fun `统计状态详情行不含内部术语且仍带更新时间`() {
        val now = 1_000_000_000L
        val detail = ServiceHealth.detail(ServiceHealthStatus.DISCONNECTED, now - 3_000L, now)
        assertNoBanned("detail", detail)
        // 时间信息保留在详情行里（不丢信息，只是不再用「心跳」这种内部说法）
        assertTrue(detail.contains("3 秒前"))
    }

    @Test
    fun `提醒方式文案不含内部术语`() {
        listOf(ReminderDelivery.OVERLAY, ReminderDelivery.NOTIFY, null, "").forEach { value ->
            assertNoBanned("title", ReminderDelivery.title(value))
            assertNoBanned("description", ReminderDelivery.description(value))
            assertNoBanned("onboardingHint", ReminderDelivery.onboardingHint(value))
            assertNoBanned("notifyModeNotice", ReminderDelivery.notifyModeNotice())
            assertNoBanned("notifyModeNotice(未授权)", ReminderDelivery.notifyModeNotice(false))
            ReminderDelivery.notificationPermissionHint(false)?.let {
                assertNoBanned("notificationPermissionHint", it)
            }
            listOf(true, false).forEach { denied ->
                ReminderDelivery.notificationBannerText(value, false, denied)?.let {
                    assertNoBanned("notificationBannerText", it)
                }
            }
        }
    }

    @Test
    fun `引导卡设置提示不含内部术语`() {
        listOf(true, false).forEach { xiaomi ->
            PermissionParse.manualGuideItems(xiaomi).forEach { item ->
                assertNoBanned("manualGuideItem(" + item.key + ")", item.hint)
                assertNoBanned("manualGuideItem(" + item.key + ").title", item.title)
            }
        }
    }
}
