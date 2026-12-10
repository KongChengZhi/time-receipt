package com.timereceipt.app.domain

/** 单据类型：赊账（撕票继续刷）/ 退货（放弃这次刷） */
enum class ReceiptKind { CREDIT, REFUND }

/** 提醒的触发源 */
enum class TriggerType { OPEN_APP, DAILY_LIMIT, SESSION_LIMIT }

/**
 * 一张单 = 一次「提醒被处理」的决策记录。
 *
 * 字段含义见 docs/设计规格.md §4.2。此结构是 T2/T3/T4/T5/T6 的共享契约，
 * **任何任务不得重命名字段或改变类型**；需要新增字段时只能追加，且必须保持向后兼容。
 */
data class Receipt(
    val id: Long,
    val timestamp: Long,
    val pkg: String,
    val appLabel: String,
    val minutes: Int,
    val dueUnits: Int,
    val note: String,
    val kind: ReceiptKind,
    val trigger: TriggerType
)
