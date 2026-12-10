package com.timereceipt.app.service

/**
 * 无障碍服务的连接状态。
 *
 * 这是 T4（服务）与 T6（界面）之间的共享契约：**T4 只负责写入，T6 只读**。
 * 用途：界面需要区分「系统设置里已开启但服务被系统回收」与「根本没开启」两种情况，
 * 前者要提示用户重新开启。
 *
 * ★ 实例归属（2026-12-06，root 已批准；审计 B6）
 *
 * 系统在「关 → 开」无障碍开关时可能同时存在新旧两个服务实例，旧实例的 onDestroy
 * 可能**晚于**新实例的 onServiceConnected 执行。若断开时无条件清全局状态，
 * 新连接会被旧实例抹掉：服务明明连着，界面却一直显示「未获取权限」，
 * 强提醒的「用户已处理」监听也会被误注销。
 *
 * 因此这里引入 **generation token**：每个实例连接时登记自己的令牌，
 * 只有令牌仍然匹配的实例才能清自己的状态。
 * **对外读 API [accessibilityConnected] 的语义不变**（T6 仍然照旧读这个布尔）。
 *
 * 不要在此文件里加任何别的逻辑。
 */
object ServiceState {

    /**
     * 服务是否已与系统建立连接（onServiceConnected 之后为 true，onDestroy / onUnbind 之后为 false）。
     *
     * 写入请走 [onInstanceConnected] / [onInstanceDisconnected]，别直接赋值，
     * 否则会绕过实例归属校验。
     */
    @Volatile
    var accessibilityConnected: Boolean = false

    private val lock = Any()

    /** 当前生效实例的令牌：谁最后登记谁生效。 */
    private var currentOwner: Any? = null

    /** 递增的实例代号，便于日志排查「这是第几代实例」。 */
    private var generation: Long = 0L

    /**
     * 服务实例连接时登记：把自己设为当前 owner，并把 [accessibilityConnected] 置 true。
     *
     * @param ownerToken 实例自己的身份对象（每个实例一个，不可复用）
     * @return 本次的 generation token，实例自己留着，断开时用来校验归属
     */
    fun onInstanceConnected(ownerToken: Any): Long = synchronized(lock) {
        generation += 1L
        currentOwner = ownerToken
        accessibilityConnected = true
        generation
    }

    /**
     * 服务实例断开时注销：**只有 owner 与 generation 都匹配**才清状态。
     *
     * @return true = 确实清掉了全局状态（本实例仍是当前实例）；
     *         false = 已经有更新的实例接管，本实例无权清理（直接返回即可）。
     */
    fun onInstanceDisconnected(ownerToken: Any, gen: Long): Boolean = synchronized(lock) {
        if (currentOwner !== ownerToken || generation != gen) return false
        currentOwner = null
        accessibilityConnected = false
        true
    }

    /** 当前登记的实例令牌；仅供日志与测试观察，不参与业务判定。 */
    fun currentOwner(): Any? = synchronized(lock) { currentOwner }
}
