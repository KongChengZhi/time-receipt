package com.timereceipt.app.data

import java.util.concurrent.atomic.AtomicBoolean

/**
 * Android 侧归档互斥标志：包 `java.util.concurrent.atomic.AtomicBoolean`。
 *
 * 正式版直接用 `AtomicBoolean.compareAndSet(false, true)` + `set(false)`，
 * 这里只是把它包成平台无关的最小接口，语义完全一致。
 */
internal actual fun newAtomicFlag(): AtomicFlag = JvmAtomicFlag()

private class JvmAtomicFlag : AtomicFlag {

    private val delegate = AtomicBoolean(false)

    override fun compareAndSet(expected: Boolean, newValue: Boolean): Boolean =
        delegate.compareAndSet(expected, newValue)

    override fun set(newValue: Boolean) {
        delegate.set(newValue)
    }
}
