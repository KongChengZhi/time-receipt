package com.timereceipt.app.platform

import androidx.compose.ui.graphics.ImageBitmap

/**
 * iOS 应用图标端口（K4c iosMain · **stub**）。
 *
 * FamilyActivityPicker 返回的是不透明 token，拿不到图标，
 * 所以恒返回 null → 界面画占位圆。K6 若能拿到图标再补。
 */
class IosIconPort : IconPort {

    override fun iconOf(id: String): ImageBitmap? = null
}
