package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import android.graphics.Bitmap
import java.io.ByteArrayOutputStream

internal actual fun ImageBitmap.compressFrame(video: Boolean): ByteArray {
    val format = if (video) Bitmap.CompressFormat.JPEG else Bitmap.CompressFormat.PNG
    return ByteArrayOutputStream().use {
        check(asAndroidBitmap().compress(format, 88, it))
        it.toByteArray()
    }
}
