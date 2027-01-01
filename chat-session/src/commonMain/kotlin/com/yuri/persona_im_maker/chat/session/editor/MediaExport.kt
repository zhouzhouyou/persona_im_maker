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
import com.yuri.persona_im_maker.chat.session.feed.FeedScene
import com.yuri.persona_im_maker.chat.session.feed.FeedPlayback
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
    val feed: Feed? = null,
    val includeChats: Boolean = false,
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
    val total = request.feed?.items?.size ?: request.session.messages.size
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
        val feed = remember { request.feed?.let(::FeedPlayback) }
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
                            fullWidthPx = if (request.video) null else WIDTH,
                        )
                    }
                }) { children, constraints ->
                    val bounds = if (request.video || feed != null) Constraints.fixed(WIDTH, HEIGHT)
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
                        val movie = JpegMovie(WIDTH, HEIGHT, sink)
                        photos = emptyMap()
                        suspend fun recordChat(chat: RecordedChat, onMessage: (Int) -> Unit) {
                            val messages = chat.session.messages
                            recordPlayback(chat, request.speed, onMessage, movie, ::capture) { index ->
                                // Retain the viewport plus two rows, including for very long feeds.
                                val first = (index - HEIGHT / 180 - 2).coerceAtLeast(0)
                                photos = preparePhotos(chat.session, messages.subList(first, index + 1), photos.orEmpty())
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
)

internal fun ChatSession.localReplies(offset: Int, choices: Map<Int, Int>): Map<Int, Int> = buildMap {
    messages.forEachIndexed { position, message ->
        if (message is ReplyOptions) put(position, choices.getValue(offset + position))
    }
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
        val start = withFrameMillis { it }
        var time = start
        do {
            val frame = capture()
            var next = withFrameMillis { it }
            while (next - time < 50) next = withFrameMillis { it }
            movie.add(frame, (next - time).toInt())
            time = next
        } while (time - start < millis)
    }

    var offset = 0
    playback.feed.items.forEachIndexed { index, item ->
        playback.selected = index
        if (index > 0) {
            val list = playback.list
            val layout = list.layoutInfo
            val row = layout.visibleItemsInfo.firstOrNull { it.index == index }
            if (row == null || row.offset + row.size > layout.viewportEndOffset) {
                launch { list.animateScrollToItem(index, -layout.viewportSize.height / 3) }
            }
        }
        showList((1100 / request.speed).toInt() + if (index == 0) 450 else 0)
        val chat = item.session
        if (request.includeChats && chat.messages.isNotEmpty()) {
            val answers = chat.localReplies(offset, request.replyChoices)
            playback.statuses[index] = FeedStatus.READ
            coroutineScope {
                display(RecordedChat(chat, TranscriptState(chat, exportDensity, this), answers))
            }
            offset += chat.messages.size
            display(null)
            showList(850)
        }
        progress(index + 1)
    }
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
