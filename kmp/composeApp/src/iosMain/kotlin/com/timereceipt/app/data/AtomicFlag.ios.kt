package com.timereceipt.app.data

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

/**
 * iOS 侧归档互斥标志：包 `kotlin.concurrent.atomics.AtomicBoolean`（Kotlin/Native 的标准库原子类型）。
 *
 * 与 Android 侧语义一致：`compareAndSet` 原子置位、失败者立即返回；
 * `set` 用 CAS 实现（`AtomicBoolean` 只暴露 CAS）。
 *
 * ⚠️ 本文件在 Windows 上**不会被编译**（iOS target 由 `hostIsMac` 守卫），
 * 需在 macOS 上跑一次构建才算验证过。
 */
internal actual fun newAtomicFlag(): AtomicFlag = IosAtomicFlag()

@OptIn(ExperimentalAtomicApi::class)
private class IosAtomicFlag : AtomicFlag {

    private val delegate = AtomicBoolean(false)

    override fun compareAndSet(expected: Boolean, newValue: Boolean): Boolean =
        delegate.compareAndSet(expected, newValue)

    override fun set(newValue: Boolean) {
        // AtomicBoolean 只暴露 CAS：置 true 用 CAS(false,true)，置 false 用 CAS(true,false)；
        // 当前值已经等于目标值时 CAS 失败但值本来就对，结果依旧正确。
        if (newValue) delegate.compareAndSet(false, true) else delegate.compareAndSet(true, false)
    }
}
