package com.timereceipt.app.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * 应用图标（平台接缝 · K4c）。
 *
 * 平台两端的图标来源完全不同（Android = Drawable，iOS = 拿不到），
 * 这里统一成 Compose 的 [ImageBitmap]，commonMain 直接就能画。
 */
interface IconPort {

    /** 取应用图标；取不到返回 null（界面画一个占位圆）。 */
    fun iconOf(id: String): ImageBitmap?
}
