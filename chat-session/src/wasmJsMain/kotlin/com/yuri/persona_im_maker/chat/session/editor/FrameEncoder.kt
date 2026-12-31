package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import org.jetbrains.skia.EncodedImageFormat
import org.jetbrains.skia.Image

internal actual fun ImageBitmap.compressFrame(video: Boolean): ByteArray {
    val format = if (video) EncodedImageFormat.JPEG else EncodedImageFormat.PNG
    val image = Image.makeFromBitmap(asSkiaBitmap())
    try {
        val data = checkNotNull(image.encodeToData(format, 88))
        try { return data.bytes } finally { data.close() }
    } finally { image.close() }
}
