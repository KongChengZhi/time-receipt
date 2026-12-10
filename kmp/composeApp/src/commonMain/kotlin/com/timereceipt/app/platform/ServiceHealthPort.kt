package com.timereceipt.app.platform

/**
 * 服务健康状态来源（平台接缝 · K4c）。
 *
 * 「服务是否还活着」是两件事的合看：
 * - 连接标志：进程内的易失布尔（进程被冻结再拉起后可能仍是 true）；
 * - 最后一次心跳时间戳：落盘的（进程死了就不会再更新）。
 *
 * 判定逻辑在纯函数 [com.timereceipt.app.ui.ServiceHealth] 里，本端口只提供读数。
 */
interface ServiceHealthPort {

    /** 服务当前是否已连接。 */
    fun serviceConnected(): Boolean

    /** 服务最后一次心跳时间戳（毫秒）；0 = 从未写过。 */
    fun lastHeartbeatMs(): Long

    /** 是否厂商家族（小米 / 红米 / POCO）：决定恢复指引里给不给「自启动」入口。 */
    fun isXiaomiDevice(): Boolean
}
