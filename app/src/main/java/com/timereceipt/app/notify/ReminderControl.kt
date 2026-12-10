package com.timereceipt.app.notify

/**
 * 提醒处理信号（T4 内部契约，服务 ↔ CreditActivity / RefundReceiver）。
 *
 * 用户点「撕票」（进入 CreditActivity）或「退货」（RefundReceiver 收到广播）时调用
 * [notifyHandled]，服务据此**立刻停止强提醒的 30 秒重发**。
 *
 * 注意：本信号只停重发，**不取消通知**——通知的取消由提交赊账 / 退货的一方显式执行；
 * 用户在 CreditActivity 按返回键时通知必须保留（规格 §2「不点按钮」）。
 *
 * 服务在 onServiceConnected 注册监听、断开时注销。监听器可能在主线程被调用，
 * 实现方（服务）只做线程安全的 Job.cancel()。
 */
object ReminderControl {

    @Volatile
    private var listener: ((Int) -> Unit)? = null

    /** 服务注册 / 注销（传 null）监听。 */
    fun register(listener: ((Int) -> Unit)?) {
        this.listener = listener
    }

    /** 通知 ID 对应的提醒已被用户点击处理（撕票或退货）。 */
    fun notifyHandled(notifId: Int) {
        listener?.invoke(notifId)
    }
}
