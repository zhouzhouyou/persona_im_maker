package com.yuri.im.ui.resource.utils

import androidx.compose.foundation.Image
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.IntSize
import com.yuri.im.schema.ImageAsset
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.jetbrains.compose.resources.stringResource
import com.yuri.im.ui.resource.*

/** Keep only decoded pixels. Separate imports may reuse an ID for different images. */
internal object ImageCache {
    private data class Key(val assetKey: Any, val size: IntSize)
    private val mutex = Mutex()
    private val cache = linkedMapOf<Key, ImageBitmap>()
    private var pixels = 0L

    suspend fun get(asset: ImageAsset, size: IntSize): ImageBitmap = mutex.withLock {
        val key = Key(asset.cacheKey, size)
        cache.remove(key)?.let {
            cache[key] = it
            return@withLock it
        }
        val bitmap = asset.decodeForDisplay(size)
        cache[key] = bitmap
        pixels += bitmap.width.toLong() * bitmap.height
        while (cache.size > 32 || pixels > 8_000_000) {
            val oldest = cache.entries.first()
            pixels -= oldest.value.width.toLong() * oldest.value.height
            cache.remove(oldest.key)
        }
        bitmap
    }
}

/** Export supplies decoded images before the first frame to avoid capturing a loading label. */
val LocalPreparedImages = staticCompositionLocalOf<Map<String, ImageBitmap>> { emptyMap() }

@Composable
fun EmbeddedImage(asset: ImageAsset, description: String?, modifier: Modifier = Modifier, thumbnail: Boolean = false) {
    LocalPreparedImages.current[asset.id]?.let {
        Image(it, description, modifier, contentScale = ContentScale.Fit)
        return
    }
    val size = asset.displaySize(if (thumbnail) 256 else ImageAsset.DISPLAY_EDGE)
    var bitmap by remember(asset.cacheKey, size) { mutableStateOf<Result<ImageBitmap>?>(null) }
    LaunchedEffect(asset.cacheKey, size) {
        bitmap = try {
            Result.success(withContext(Dispatchers.Default) { ImageCache.get(asset, size) })
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { Result.failure(e) }
    }
    bitmap?.getOrNull()?.let { Image(it, description, modifier, contentScale = ContentScale.Fit) }
        ?: BasicText(stringResource(if (bitmap == null) UiResources.string.image_loading else UiResources.string.image_unavailable), modifier = modifier)
}
