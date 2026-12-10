package com.timereceipt.app.platform

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap

/**
 * Android 应用图标端口实现（K4c androidMain）。
 *
 * 图标字节来自 K5 的 [AppCatalogPort.iconBytesOf]（Drawable → PNG），
 * 这里再解码成 Compose 的 [ImageBitmap]，commonMain 直接就能画。
 *
 * 解码后的位图统一缩到 [TARGET_PX]，与正式版 rememberIconPainter(Drawable) 的 96px 一致。
 */
class AndroidIconPort(
    private val catalog: AppCatalogPort
) : IconPort {

    override fun iconOf(id: String): ImageBitmap? {
        val bytes = catalog.iconBytesOf(id) ?: return null
        val bitmap = runCatching {
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
        }.getOrNull() ?: return null
        val scaled = if (bitmap.width > TARGET_PX || bitmap.height > TARGET_PX) {
            Bitmap.createScaledBitmap(bitmap, TARGET_PX, TARGET_PX, true)
        } else {
            bitmap
        }
        return scaled.asImageBitmap()
    }

    private companion object {
        const val TARGET_PX = 96
    }
}
