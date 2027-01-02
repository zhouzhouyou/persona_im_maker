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
import codes.chrishorner.personasns.TranscriptSizes
import codes.chrishorner.personasns.TranscriptState
import codes.chrishorner.personasns.rememberTranscriptState
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.utils.LocalPreparedImages
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.feed.FeedScene
import com.yuri.persona_im_maker.chat.session.feed.FeedPlayback
import com.yuri.persona_im_maker.chat.session.feed.Visit
import com.yuri.persona_im_maker.chat.session.feed.runScript
import com.yuri.persona_im_maker.chat.session.play.PlaybackScene
import com.yuri.persona_im_maker.chat.session.play.messageDuration
import kotlinx.coroutines.*
import com.yuri.im.ui.resource.utils.decodeForDisplay
import com.yuri.im.ui.resource.utils.displaySize
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal data class MediaRequest(
    val session: ChatSession,
    val video: Boolean,
    val speed: Float,
    val replyChoices: Map<Int, Int> = emptyMap(),
    val destination: MovieDestination? = null,
    val feed: Feed? = null,
    val visits: List<Visit> = emptyList(),
    val resolution: VideoSize = VideoSize.Default,
) {
    // Compose hashes movable keys. Keep image byte arrays out of that per-frame work.
    val captureKey = Any()
}

private const val WIDTH = 720
private const val MAX_HEIGHT = 32000
internal data class VideoSize(val width: Int, val height: Int) {
    val valid get() = width in 128..8192 && height in 128..8192 && width.toLong() * height <= 16_000_000
    val photoEdge get() = minOf(width, with(density) { TranscriptSizes.MaxPhotoWidth.roundToPx() })
    val density get() = Density(minOf(width / 360f, height / 480f))
    override fun toString() = "$width × $height"

    companion object {
        val Default = VideoSize(720, 1280)
        val presets = listOf(Default, VideoSize(540, 960), VideoSize(1080, 1920), VideoSize(1440, 2560),
            VideoSize(1080, 1080), VideoSize(1280, 720), VideoSize(1920, 1080))
    }
}

@Composable
internal fun MediaExport(
    request: MediaRequest,
    cancel: () -> Unit,
    failed: (String) -> Unit,
    videoSaved: () -> Unit,
    imageReady: (ByteArray) -> Unit,
) {
    var count by remember { mutableIntStateOf(0) }
    val total = if (request.feed != null && request.video) request.visits.size else request.feed?.items?.size ?: request.session.messages.size
    val playerTextStyle = LocalTextStyle.current
    AlertDialog(
        onDismissRequest = cancel,
        title = { Text(stringResource(if (request.video) ChatSessionRes.string.export_mov else ChatSessionRes.string.export_png)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                LinearProgressIndicator(progress = { count.toFloat() / total.coerceAtLeast(1) }, modifier = Modifier.fillMaxWidth())
                if (request.video && request.feed != null) {
                    Text(stringResource(ChatSessionRes.string.recording_progress, count, total))
                    Text(stringResource(ChatSessionRes.string.video_hint))
                } else Text("$count / $total")
                // Keep the recording node inside the visible dialog even in a two-pane editor.
                CompositionLocalProvider(LocalTextStyle provides playerTextStyle) {
                    MediaCapture(request, { count = it }, failed, videoSaved, imageReady)
                }
            }
        },
        confirmButton = { TextButton(onClick = cancel) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } }
    )
}

internal suspend fun preparePhotos(
    session: ChatSession,
    messages: List<ChatMessage> = session.messages,
    cached: Map<String, ImageBitmap> = emptyMap(),
    targetWidth: Int = WIDTH,
): Map<String, ImageBitmap> = withContext(Dispatchers.Default) {
    var pixels = 0L
    val prepared = mutableMapOf<String, ImageBitmap>()
    for (message in messages) {
        if (message !is ImageMessage || message.imageId in prepared) continue
        ensureActive()
        val id = message.imageId
        val asset = session.images.getValue(id)
        val bitmap = cached[id]
        val size = if (bitmap != null) IntSize(bitmap.width, bitmap.height) else asset.displaySize(targetWidth)
        pixels += size.width.toLong() * size.height
        if (pixels > 16_000_000) throw MediaTooLarge()
        prepared[id] = bitmap ?: asset.decodeForDisplay(size)
    }
    prepared
}

/** Record the actual Compose subtree without displaying its pixels or capturing editor controls. */
@Composable
private fun MediaCapture(
    request: MediaRequest,
    progress: (Int) -> Unit,
    failed: (String) -> Unit,
    videoSaved: () -> Unit,
    imageReady: (ByteArray) -> Unit,
) = key(request.captureKey) {
    val resolution = request.resolution
    val exportDensity = resolution.density
    CompositionLocalProvider(LocalDensity provides exportDensity) {
        val session = request.session
        val state = rememberTranscriptState(session)
        val feed = remember { request.feed?.let { FeedPlayback(it, request.visits.firstOrNull()?.row ?: 0) } }
        var active by remember { mutableStateOf<RecordedChat?>(null) }
        val layer = rememberGraphicsLayer()
        var photos by remember { mutableStateOf<Map<String, ImageBitmap>?>(null) }
        var pending by remember { mutableStateOf<CompletableDeferred<Unit>?>(null) }

        photos?.let { prepared ->
            CompositionLocalProvider(LocalPreparedImages provides prepared) {
                Layout(content = {
                    val recorder = Modifier.clearAndSetSemantics { }.drawWithContent {
                        val signal = pending ?: return@drawWithContent
                        if (signal.isCompleted) return@drawWithContent
                        if (size.height > MAX_HEIGHT) {
                            signal.completeExceptionally(MediaTooLarge())
                            return@drawWithContent
                        }
                        layer.record { this@drawWithContent.drawContent() }
                        signal.complete(Unit)
                    }
                    val chat = active
                    if (feed != null && chat == null) {
                        FeedScene(feed, recorder, animate = request.video)
                    } else {
                        val player = chat?.state ?: state
                        val entries = if (request.video) player.entries else remember(player) { player.settledEntries() }
                        PlaybackScene(
                            chat?.session ?: session, entries, recorder,
                            replyChoices = chat?.choices ?: request.replyChoices,
                            hold = chat?.hold == true,
                            fullWidthPx = if (request.video) null else WIDTH,
                        )
                    }
                }) { children, constraints ->
                    val bounds = if (request.video || feed != null) Constraints.fixed(resolution.width, resolution.height)
                        else Constraints(minWidth = WIDTH, maxWidth = WIDTH, maxHeight = MAX_HEIGHT + 1)
                    val scene = children.single().measure(bounds)
                    layout(constraints.minWidth, constraints.minHeight) { scene.place(0, 0) }
                }
            }
        }

        LaunchedEffect(request) {
            try {
                if (!request.video && session.messages.size > MAX_HEIGHT / 32) throw MediaTooLarge()
                if (request.video && !request.hasAllReplies()) {
                    failed(getString(ChatSessionRes.string.video_missing_reply))
                    return@LaunchedEffect
                }
                suspend fun capture(): ByteArray {
                    // Background tabs can stop drawing while browser timers keep running.
                    // Wait for a real frame before retrying an invalidation that went unanswered.
                    var retries = 0
                    while (true) {
                        val signal = CompletableDeferred<Unit>()
                        pending = signal
                        if (withTimeoutOrNull(2_000) { signal.await() } != null) break
                        withFrameMillis { }
                        if (signal.isCompleted) {
                            signal.await()
                            break
                        }
                        if (++retries >= 6) error(getString(ChatSessionRes.string.capture_timeout))
                    }
                    val bitmap = layer.toImageBitmap()
                    return withContext(Dispatchers.Default) { bitmap.compressFrame(request.video) }
                }
                if (request.video) {
                    checkNotNull(request.destination).record { sink ->
                        val movie = JpegMovie(resolution.width, resolution.height, sink)
                        photos = emptyMap()
                        suspend fun recordChat(chat: RecordedChat, onMessage: (Int) -> Unit) {
                            val messages = chat.session.messages
                            val photoEdge = resolution.photoEdge
                            recordPlayback(chat, request.speed, onMessage, movie, ::capture) { index ->
                                // Retain the viewport plus two rows, including for very long feeds.
                                val first = (index - (resolution.height / (90 * exportDensity.density)).toInt() - 2).coerceAtLeast(0)
                                photos = preparePhotos(chat.session, messages.subList(first, index + 1), photos.orEmpty(), photoEdge)
                            }
                        }
                        if (feed == null) {
                            recordChat(RecordedChat(session, state, request.replyChoices), progress)
                        } else {
                            recordFeed(request, feed, movie, progress, ::capture) { chat ->
                                active = chat
                                photos = emptyMap()
                                if (chat != null) recordChat(chat) {}
                            }
                        }
                        movie.finish()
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

private data class RecordedChat(
    val session: ChatSession,
    val state: TranscriptState,
    val choices: Map<Int, Int>,
    val hold: Boolean = false,
)

internal fun ChatSession.localReplies(offset: Int, choices: Map<Int, Int>, hold: Boolean = false): Map<Int, Int> = buildMap {
    messages.forEachIndexed { position, message ->
        if (message is ReplyOptions && !(hold && position == messages.lastIndex)) put(position, choices.getValue(offset + position))
    }
}

/** Exclude long gaps in the browser frame clock from the encoded sample durations. */
internal class RecordingClock {
    private var previous: Long? = null
    private var elapsed = 0L

    fun tick(timestamp: Long): Long {
        previous?.let {
            val delta = (timestamp - it).coerceAtLeast(0L)
            elapsed += if (delta > 1_000L) 50L else delta
        }
        previous = timestamp
        return elapsed
    }

    suspend fun next() = withFrameMillis { tick(it) }
}

/** The settings dialog numbers prompts across the feed. Each player uses local message indices. */
private suspend fun recordFeed(
    request: MediaRequest,
    playback: FeedPlayback,
    movie: JpegMovie,
    progress: (Int) -> Unit,
    capture: suspend () -> ByteArray,
    display: suspend (RecordedChat?) -> Unit,
) = coroutineScope {
    suspend fun showList(millis: Int) {
        val clock = RecordingClock()
        val start = clock.next()
        var time = start
        do {
            val frame = capture()
            var next = clock.next()
            while (next - time < 50) next = clock.next()
            movie.add(frame, (next - time).toInt())
            time = next
        } while (time - start < millis)
    }

    var offset = 0
    playback.runScript(request.visits, request.speed, ::showList, showChat = { visit ->
        val chat = visit?.chat
        if (chat == null) display(null)
        else {
            val answers = chat.localReplies(offset, request.replyChoices, visit.hold)
            coroutineScope {
                display(RecordedChat(chat, TranscriptState(chat, request.resolution.density, this), answers, visit.hold))
            }
            offset += chat.messages.size
        }
    }, progress = progress)
}

/** Advance the real player on its frame clock. Sample durations include time spent encoding. */
private suspend fun recordPlayback(
    chat: RecordedChat,
    speed: Float,
    progress: (Int) -> Unit,
    movie: JpegMovie,
    capture: suspend () -> ByteArray,
    prepareImageAt: suspend (Int) -> Unit,
) {
    val state = chat.state
    val clock = RecordingClock()
    var lastTime = 0L
    var previous: ByteArray? = null
    var deadline = 0L
    var index = 0
    while (true) {
        val now = clock.next()
        if (previous != null && now - lastTime < 50L) continue
        previous?.let { movie.add(it, (now - lastTime).toInt()) }
        lastTime = now
        val last = state.entries.lastOrNull()
        if (now >= deadline && (last == null || last.imageProgress.value >= 1f)) {
            if (last?.message is ReplyOptions) {
                if (chat.hold && index == chat.session.messages.size) break
                state.selectOption(chat.choices.getValue(state.entries.lastIndex))
            } else {
                if (index == chat.session.messages.size) break
                if (chat.session.messages[index] is ImageMessage) prepareImageAt(index)
                state.advance()
                progress(++index)
            }
            deadline = now + messageDuration(state.entries.last().message, speed)
        }
        previous = capture()
    }
}
