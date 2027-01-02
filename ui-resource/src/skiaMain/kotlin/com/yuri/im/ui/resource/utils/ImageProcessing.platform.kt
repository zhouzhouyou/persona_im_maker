package com.yuri.im.ui.resource.utils

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asSkiaBitmap
import androidx.compose.ui.unit.IntSize
import com.yuri.im.schema.ImageAsset
import com.yuri.im.schema.ImageInfo
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.skia.*

// Decode into the destination without retaining another full-sized bitmap for validation.
private fun Image.scaleInto(target: Bitmap) {
    val pixels = requireNotNull(target.peekPixels())
    try {
        require(scalePixels(pixels, SamplingMode.LINEAR, false)) { "Cannot decode image" }
    } finally { pixels.close() }
}

internal actual suspend fun processImage(bytes: ByteArray, info: ImageInfo): ByteArray {
    val image = Image.makeFromEncoded(bytes)
    try {
        if (info.orientation == 1 && maxOf(info.width, info.height) <= ImageAsset.DISPLAY_EDGE) {
            Bitmap.makeFromImage(image).close()
            return bytes
        }
        val (width, height) = displayDimensions(info)
        val target = Bitmap()
        try {
            check(target.allocN32Pixels(width, height, false))
            image.scaleInto(target)
            target.setImmutable()
            val result = Image.makeFromBitmap(target)
            try {
                val format = if (info.mimeType == "image/png") EncodedImageFormat.PNG else EncodedImageFormat.JPEG
                val encoded = requireNotNull(result.encodeToData(format, 85)) { "Cannot encode image" }
                try { return encoded.bytes } finally { encoded.close() }
            } finally { result.close() }
        } finally { target.close() }
    } finally { image.close() }
}

internal actual fun ImageAsset.decodeSampled(size: IntSize): ImageBitmap {
    if (size.width == width && size.height == height) return bytes.decodeToImageBitmap()
    val image = Image.makeFromEncoded(bytes)
    try {
        return ImageBitmap(size.width, size.height).also { image.scaleInto(it.asSkiaBitmap()) }
    } finally { image.close() }
}
