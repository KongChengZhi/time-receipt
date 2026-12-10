package com.timereceipt.app.data

/**
 * 归档互斥标志（KMP 移植版）。
 *
 * 正式版用的是 `java.util.concurrent.atomic.AtomicBoolean`——JVM 专属，commonMain 用不了。
 * 这里抽象出最小 CAS 语义（规格 §7 的 W3 增补：归档互斥必须 compareAndSet，不可重入 + 并发安全）：
 * - Android：包 `java.util.concurrent.atomic.AtomicBoolean`
 * - iOS：包 `kotlin.concurrent.atomics.AtomicBoolean`
 *
 * 只暴露 [compareAndSet] 与 [set] 两个方法，语义与 `AtomicBoolean` 一一对应。
 *
 * 为什么是「接口 + expect 工厂函数」而不是 `expect class`：
 * `expect/actual class` 目前是 Beta（编译器会告警 KT-61573），
 * 而 `expect/actual` **函数**是稳定特性，所以平台差异只放在工厂函数上。
 */
internal interface AtomicFlag {
    /** 原子地把当前值从 [expected] 改成 [newValue]；成功返回 true。 */
    fun compareAndSet(expected: Boolean, newValue: Boolean): Boolean

    /** 直接置值（不做 CAS）。 */
    fun set(newValue: Boolean)
}

/** 创建平台对应的原子标志实现。 */
internal expect fun newAtomicFlag(): AtomicFlag
