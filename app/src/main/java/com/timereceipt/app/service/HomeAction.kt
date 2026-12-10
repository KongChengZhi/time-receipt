package com.timereceipt.app.service

/**
 * 回桌面通道（审计 A4.4 / E 段；AGENTS 第五轮决定）。
 *
 * 背景：退货的回桌面原来由 [RefundReceiver] 在**后台**
 * 发 ACTION_MAIN + CATEGORY_HOME 实现。MIUI / HyperOS 的「后台弹出界面」
 * （MIUIOP 10021）会**静默拦截**后台 Activity 启动
 * （logcat：ActivityTaskManager: Abort background activity starts），
 * 表现为「退货单已写入、通知已取消，但人还留在被刷的 App 里」。
 *
 * 通用解：让**无障碍服务**走 [android.accessibilityservice.AccessibilityService.performGlobalAction]
 * 的 GLOBAL_ACTION_HOME。无障碍服务拥有全局动作能力：
 * - 零**新增权限**（不需要 SYSTEM_ALERT_WINDOW 或任何特殊权限）；
 * - 不受 Android 10+ 后台启动限制（BAL）限制；
 * - 不受 MIUI / HyperOS 「后台弹出界面」（10021）拦截。
 *
 * 本文件只是一个轻量注册表（**零 Android import**，可 JVM 单测）：
 * 服务在 [ReceiptAccessibilityService.onServiceConnected] 里注册一个回调，
 * 回调负责真正执行 performGlobalAction；消费者（[RefundReceiver]）
 * 只需调 [request]，并根据返回值决定是否走回退路径（见 [HomeRules]）。
 *
 * 实例归属（B6 同类问题）：系统在「关 → 开」无障碍开关时可能同时存在新旧两个服务实例，
 * 旧实例的 onDestroy 可能晚于新实例的 onServiceConnected 执行。
 * 因此注册/注销都带**实例令牌**：只有令牌仍是当前持有者的实例才能注销，
 * 旧实例不会抹掉新实例的回调。
 */
object HomeAction {

    /** 当前持有回调的实例令牌（注册时记下，注销时校验）。 */
    @Volatile
    private var currentToken: Any? = null

    /** 实际执行回桌面的回调：返回 true 表示已成功执行。 */
    @Volatile
    private var handler: (() -> Boolean)? = null

    /**
     * 服务连接时注册回桌面回调。
     *
     * @param token 实例令牌（每个服务实例一个，不可复用）
     * @param handler 回调：负责调用 performGlobalAction(GLOBAL_ACTION_HOME)
     */
    fun register(token: Any, handler: () -> Boolean) {
        synchronized(this) {
            currentToken = token
            this.handler = handler
        }
    }

    /**
     * 服务断开时注销回调。
     *
     * 令牌不匹配（已被新实例接管）时**不做任何事**，
     * 避免旧实例抹掉新实例的回调。
     */
    fun unregister(token: Any) {
        synchronized(this) {
            if (currentToken !== token) return
            currentToken = null
            handler = null
        }
    }

    /** 回桌面通道是否可用（服务已连接且回调已注册）。 */
    fun isAvailable(): Boolean = handler != null

    /**
     * 请求回桌面。
     *
     * 返回 true = 服务通道已成功执行；false = 通道不可用或本次执行失败。
     * 本方法**不捕获异常**：调用方（[RefundReceiver]）用 runCatching 包一层，
     * 异常被归类为「通道失败」，供 [HomeRules.afterService] 决策是否降级。
     */
    fun request(): Boolean {
        val h = handler ?: return false
        return h()
    }
}
