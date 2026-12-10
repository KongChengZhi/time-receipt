package com.timereceipt.app

/**
 * K1 脚手架占位对象。
 *
 * 包名刻意与正式版 Android 工程保持一致（com.timereceipt.app），
 * 便于后续 K2/K3/K4 把 domain / data / ui 搬进 commonMain 时无需改包路径。
 *
 * 本文件不含任何业务逻辑，仅用于验证 commonMain 编译与 commonTest 可跑通。
 */
object Placeholder {
    const val APP_NAME: String = "时间小票"

    /** 占位文案，Android 宿主与后续 iOS 主 App 共用同一来源。 */
    const val PLACEHOLDER_TEXT: String = "时间小票 KMP 脚手架"

    fun describe(): String = "$APP_NAME · $PLACEHOLDER_TEXT"
}
