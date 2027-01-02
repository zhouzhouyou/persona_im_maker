package com.yuri.im.ui.resource.utils

import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.IntSize
import com.yuri.im.schema.ImageAsset
import com.yuri.im.schema.ImageInfo
import kotlin.math.roundToInt

/** Limit dimensions before platform decoding. Small, correctly oriented files keep original bytes. */
suspend fun prepareImage(id: String, bytes: ByteArray): ImageAsset {
    val info = ImageAsset.inspect(bytes)
    val normalized = processImage(bytes, info)
    return ImageAsset.fromBytes(id, normalized)
}
internal expect suspend fun processImage(bytes: ByteArray, info: ImageInfo): ByteArray
internal fun displayDimensions(info: ImageInfo): Pair<Int, Int> {
    val width = if (info.orientation >= 5) info.height else info.width
    val height = if (info.orientation >= 5) info.width else info.height
    val scale = (ImageAsset.DISPLAY_EDGE.toFloat() / maxOf(width, height)).coerceAtMost(1f)
    return (width * scale).roundToInt().coerceAtLeast(1) to (height * scale).roundToInt().coerceAtLeast(1)
}

fun ImageAsset.displaySize(maxEdge: Int): IntSize {
    val scale = minOf(1f, maxEdge.toFloat() / maxOf(width, height))
    return IntSize((width * scale).toInt().coerceAtLeast(1), (height * scale).toInt().coerceAtLeast(1))
}

fun ImageAsset.decodeForDisplay(size: IntSize): ImageBitmap {
    val source = decodeSampled(size)
    if (source.width == size.width && source.height == size.height) return source
    return ImageBitmap(size.width, size.height).also {
        Canvas(it).drawImageRect(source, dstSize = size, paint = Paint().apply { filterQuality = FilterQuality.Medium })
    }
}

internal expect fun ImageAsset.decodeSampled(size: IntSize): ImageBitmap

internal fun sampleSize(edge: Int, target: Int): Int {
    require(target > 0)
    var sample = 1
    while (edge / sample / 2 >= target) sample *= 2
    return sample
}
