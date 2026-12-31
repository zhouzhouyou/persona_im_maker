package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.*
import codes.chrishorner.personasns.TranscriptState
import codes.chrishorner.personasns.rememberTranscriptState
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.utils.LocalPreparedImages
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.play.PlaybackScene
import com.yuri.persona_im_maker.chat.session.play.messageDuration
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.decodeToImageBitmap
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal data class MediaRequest(
    val session: ChatSession,
    val video: Boolean,
    val speed: Float,
    val replyChoices: Map<Int, Int> = emptyMap(),
    val destination: MovieDestination? = null,
)

private const val WIDTH = 720
private const val HEIGHT = 1280
private const val MAX_HEIGHT = 32000
private val exportDensity = Density(2f)

@Composable
internal fun MediaExport(
    request: MediaRequest,
    cancel: () -> Unit,
    failed: (String) -> Unit,
    videoSaved: () -> Unit,
    imageReady: (ByteArray) -> Unit,
) {
    var count by remember { mutableIntStateOf(0) }
    val total = request.session.messages.size
    val playerTextStyle = LocalTextStyle.current
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(if (request.video) ChatSessionRes.string.export_mov else ChatSessionRes.string.export_png)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { count.toFloat() / total }, modifier = Modifier.fillMaxWidth())
                Text("$count / $total")
                // Keep the recording node inside the visible dialog even in a two-pane editor.
                CompositionLocalProvider(LocalTextStyle provides playerTextStyle) {
                    MediaCapture(request, { count = it }, failed, videoSaved, imageReady)
                }
            }
        },
        confirmButton = { TextButton(onClick = cancel) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } }
    )
}

private suspend fun preparePhotos(
    session: ChatSession,
    messages: List<ChatMessage> = session.messages,
    cached: Map<String, ImageBitmap> = emptyMap(),
): Map<String, ImageBitmap> = withContext(Dispatchers.Default) {
    var pixels = 0L
    messages.filterIsInstance<ImageMessage>().map { it.imageId }.distinct().associateWith { id ->
        ensureActive()
        cached[id]?.let { return@associateWith it }
        val asset = session.images.getValue(id)
        val ratio = minOf(1f, WIDTH.toFloat() / maxOf(asset.width, asset.height))
        val size = IntSize((asset.width * ratio).toInt().coerceAtLeast(1), (asset.height * ratio).toInt().coerceAtLeast(1))
        pixels += size.width.toLong() * size.height
        if (pixels > 16_000_000) throw MediaTooLarge()
        val source = asset.bytes.decodeToImageBitmap()
        if (ratio == 1f) source else ImageBitmap(size.width, size.height).also {
            Canvas(it).drawImageRect(source, dstSize = size, paint = Paint().apply { filterQuality = FilterQuality.Medium })
        }
    }
}

/** Record the actual Compose subtree without displaying its pixels or capturing editor controls. */
@Composable
private fun MediaCapture(
    request: MediaRequest,
    progress: (Int) -> Unit,
    failed: (String) -> Unit,
    videoSaved: () -> Unit,
    imageReady: (ByteArray) -> Unit,
) = key(request) {
    CompositionLocalProvider(LocalDensity provides exportDensity) {
        val session = request.session
        val state = rememberTranscriptState(session)
        val layer = rememberGraphicsLayer()
        var photos by remember { mutableStateOf<Map<String, ImageBitmap>?>(null) }
        var pending by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }

        photos?.let { prepared ->
            CompositionLocalProvider(LocalPreparedImages provides prepared) {
                Layout(content = {
                    val entries = if (request.video) state.entries else remember(state) { state.settledEntries() }
                    PlaybackScene(
                        session, entries,
                        replyChoices = request.replyChoices,
                        fullWidthPx = if (request.video) null else WIDTH,
                        modifier = Modifier.clearAndSetSemantics { }.drawWithContent {
                            val signal = pending ?: return@drawWithContent
                            if (signal.isCompleted) return@drawWithContent
                            if (size.height > MAX_HEIGHT) {
                                signal.completeExceptionally(MediaTooLarge())
                                return@drawWithContent
                            }
                            layer.record { this@drawWithContent.drawContent() }
                            signal.complete(Unit)
                        }
                    )
                }) { children, constraints ->
                    val bounds = if (request.video) Constraints.fixed(WIDTH, HEIGHT)
                        else Constraints(minWidth = WIDTH, maxWidth = WIDTH, maxHeight = MAX_HEIGHT + 1)
                    val scene = children.single().measure(bounds)
                    layout(constraints.minWidth, constraints.minHeight) { scene.place(0, 0) }
                }
            }
        }

        LaunchedEffect(request) {
            try {
                if (!request.video && session.messages.size > MAX_HEIGHT / 32) throw MediaTooLarge()
                if (request.video && !session.hasAllReplies(request.replyChoices)) {
                    failed(getString(ChatSessionRes.string.video_missing_reply))
                    return@LaunchedEffect
                }
                suspend fun capture(): ByteArray {
                    val signal = CompletableDeferred<Unit>()
                    pending = signal
                    if (withTimeoutOrNull(10_000) { signal.await() } == null) error("Frame capture timed out")
                    val bitmap = layer.toImageBitmap()
                    return withContext(Dispatchers.Default) { bitmap.compressFrame(request.video) }
                }
                if (request.video) {
                    checkNotNull(request.destination).record { sink ->
                        photos = emptyMap()
                        recordPlayback(request, state, progress, sink, ::capture) { index ->
                            // Each photo occupies at least 90dp. Retain the viewport plus two rows
                            // during scrolling, instead of decoding the entire script up front.
                            val first = (index - HEIGHT / 180 - 2).coerceAtLeast(0)
                            photos = preparePhotos(session, session.messages.subList(first, index + 1), photos.orEmpty())
                        }
                    }
                    videoSaved()
                } else {
                    photos = preparePhotos(session)
                    // Allow layout, vector painters and the typing indicator to settle.
                    withFrameMillis { }
                    delay(350)
                    imageReady(capture())
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: MediaTooLarge) {
                failed(getString(ChatSessionRes.string.render_limit))
            } catch (e: Exception) {
                failed(getString(ChatSessionRes.string.media_failed, e.message.orEmpty()))
            }
        }
    }
}

/** Advance the real player on its frame clock. Sample durations include time spent encoding. */
private suspend fun recordPlayback(
    request: MediaRequest,
    state: TranscriptState,
    progress: (Int) -> Unit,
    sink: MovieSink,
    capture: suspend () -> ByteArray,
    prepareImageAt: suspend (Int) -> Unit,
) {
    val movie = JpegMovie(WIDTH, HEIGHT, sink)
    var lastTime = 0L
    var previous: ByteArray? = null
    var deadline = 0L
    var index = 0
    while (true) {
        val now = withFrameMillis { it }
        if (previous != null && now - lastTime < 50L) continue
        previous?.let { movie.add(it, (now - lastTime).toInt()) }
        lastTime = now
        val last = state.entries.lastOrNull()
        if (now >= deadline && (last == null || last.imageProgress.value >= 1f)) {
            if (last?.message is ReplyOptions) {
                state.selectOption(request.replyChoices.getValue(state.entries.lastIndex))
            } else {
                if (index == request.session.messages.size) break
                if (request.session.messages[index] is ImageMessage) prepareImageAt(index)
                state.advance()
                progress(++index)
            }
            deadline = now + messageDuration(state.entries.last().message, request.speed)
        }
        previous = capture()
    }
    movie.finish()
}
