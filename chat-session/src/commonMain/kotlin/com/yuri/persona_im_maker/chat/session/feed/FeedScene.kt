package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.input.key.*
import androidx.compose.ui.input.pointer.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.*
import codes.chrishorner.personasns.BackgroundParticles
import codes.chrishorner.personasns.PersonaRed
import codes.chrishorner.personasns.SenderAvatar
import codes.chrishorner.personasns.TranscriptState
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.MyResourcePack
import com.yuri.im.ui.resource.drawable.LogoIm
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

internal class FeedPlayback(val feed: Feed) {
    var selected by mutableIntStateOf(0)
    val statuses = feed.items.map { it.status }.toMutableStateList()
    val list = LazyListState()
    val transcripts = mutableMapOf<Int, TranscriptState>()

    fun open(index: Int, density: Density, scope: CoroutineScope) {
        transcripts.keys.filter { statuses[it] == FeedStatus.READ }.forEach { transcripts.remove(it) }
        val previous = transcripts[index]
        if (previous?.entries?.lastOrNull()?.message !is ReplyOptions) {
            transcripts[index] = TranscriptState(feed.items[index].session, density, scope)
            statuses[index] = FeedStatus.READ
        }
    }
}

@Composable
internal fun FeedItem.previewText(): String {
    if (summary.isNotBlank()) return summary
    return when (val message = session.messages.lastOrNull()) {
        is ImageMessage -> stringResource(ChatSessionRes.string.image_message)
        is ReplyOptions -> stringResource(ChatSessionRes.string.label_message_options)
        else -> message?.text ?: session.alias.ifBlank { ResourceUtil.getSenderStringResource(sender) }
    }
}

private val highlight = Color(0xFFFF2413)
private val rowHeight = 87.dp

@Composable
internal fun FeedScene(
    playback: FeedPlayback,
    modifier: Modifier = Modifier,
    animate: Boolean = true,
    open: ((Int) -> Unit)? = null,
    close: (() -> Unit)? = null,
) {
    val feed = playback.feed
    val list = playback.list
    val focus = remember { FocusRequester() }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val emptyMessage = stringResource(ChatSessionRes.string.feed_no_chat)
    fun activate(index: Int) {
        playback.selected = index
        if (feed.items[index].session.messages.isEmpty()) {
            scope.launch { snackbar.showSnackbar(emptyMessage) }
        } else open?.invoke(index)
    }
    var reveal by remember { mutableIntStateOf(-1) }
    LaunchedEffect(reveal) {
        if (reveal < 0) return@LaunchedEffect
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.find { it.index == reveal }
        if (row == null || row.offset < 0 || row.offset + row.size > layout.viewportEndOffset) {
            list.animateScrollToItem(reveal, -layout.viewportSize.height / 3)
        }
    }
    val keys = if (open == null) Modifier else Modifier.focusRequester(focus).onPreviewKeyEvent { event ->
        if (event.key == Key.Enter || event.key == Key.NumPadEnter) {
            if (event.type == KeyEventType.KeyUp) activate(playback.selected)
            return@onPreviewKeyEvent true
        }
        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
        when (event.key) {
            Key.DirectionUp, Key.DirectionDown -> {
                val step = if (event.key == Key.DirectionDown) 1 else -1
                playback.selected = (playback.selected + step).coerceIn(feed.items.indices)
                reveal = playback.selected
            }
            Key.Escape -> close?.invoke()
            else -> return@onPreviewKeyEvent false
        }
        true
    }.focusable()
    LaunchedEffect(open != null) { if (open != null) focus.requestFocus() }
    Box(modifier.background(PersonaRed).then(keys), contentAlignment = Alignment.TopCenter) {
        BackgroundParticles(feed.background, Modifier.matchParentSize())
        BoxWithConstraints(Modifier.widthIn(max = 420.dp).fillMaxSize()
            .then(if (open != null) Modifier.systemBarsPadding() else Modifier)) {
            val heightPx = constraints.maxHeight.coerceAtLeast(1)
            val first = remember { list.firstVisibleItemIndex }
            val entrance = remember { Animatable(if (animate) 0f else 1f) }
            LaunchedEffect(Unit) { if (animate) entrance.animateTo(1f, tween(450, easing = LinearEasing)) }
            LazyColumn(
                Modifier.fillMaxSize().padding(top = 65.dp),
                state = list,
                userScrollEnabled = open != null,
                contentPadding = PaddingValues(bottom = 16.dp)
            ) {
                itemsIndexed(feed.items) { index, item ->
                    val hovered = if (open == null) Modifier else Modifier
                        .pointerInput(index, playback) {
                            awaitPointerEventScope {
                                while (true) {
                                    val event = awaitPointerEvent()
                                    if (event.type == PointerEventType.Enter && !list.isScrollInProgress &&
                                        event.changes.firstOrNull()?.type == PointerType.Mouse) {
                                        playback.selected = index
                                    }
                                }
                            }
                        }
                        .clickable(interactionSource = null, indication = null) { activate(index) }
                    Box(Modifier.fillMaxWidth().height(rowHeight).then(hovered)) {
                        val shift = 3 + (index * 13 % 9)
                        val placement = Modifier.offset {
                            val position = list.layoutInfo.visibleItemsInfo.firstOrNull { it.index == index }?.offset ?: 0
                            val slant = (1f - position.toFloat() / heightPx).coerceIn(0f, 1f)
                            IntOffset((shift.dp + 24.dp * slant).roundToPx(), 0)
                        }.graphicsLayer {
                            val phase = ((entrance.value * 2 - (index - first).coerceIn(0, 8) * .12f)).coerceIn(0f, 1f)
                            translationX = (1 - FastOutSlowInEasing.transform(phase)) * size.width
                            alpha = phase
                        }
                        FeedRow(item, index, playback.statuses[index], playback.selected == index,
                            placement.padding(end = 38.dp), animate)
                    }
                }
            }
            Image(
                rememberVectorPainter(MyResourcePack.LogoIm),
                contentDescription = if (close == null) null else stringResource(ChatSessionRes.string.feed_back),
                modifier = Modifier.offset(x = 10.dp, y = (-9).dp).width(109.dp)
                    .then(if (close == null) Modifier else Modifier.clickable(onClick = close))
            )
            Canvas(Modifier.padding(top = 84.dp, bottom = 18.dp).width(24.dp).fillMaxHeight()) {
                val info = list.layoutInfo
                if (!list.canScrollForward && !list.canScrollBackward) return@Canvas
                val stride = rowHeight.toPx()
                val total = stride * feed.items.size + info.afterContentPadding
                val thumb = (info.viewportSize.height / total).coerceIn(.06f, 1f)
                val progress = (list.firstVisibleItemIndex * stride + list.firstVisibleItemScrollOffset) /
                    (total - info.viewportSize.height).coerceAtLeast(1f)
                val y = (1 - thumb) * progress.coerceIn(0f, 1f)
                fun point(t: Float) = androidx.compose.ui.geometry.Offset(size.width * (.92f - .7f * t), size.height * t)
                drawLine(Color.White, point(y), point(y + thumb), 6.dp.toPx())
                drawLine(Color.Black, point(y), point(y + thumb), 2.8.dp.toPx())
            }
        }
        if (open != null) SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).navigationBarsPadding())
    }
}

@Composable
private fun FeedRow(item: FeedItem, index: Int, status: FeedStatus, selected: Boolean, modifier: Modifier, animate: Boolean) {
    val active by animateFloatAsState(if (selected) 1f else 0f, tween(if (animate) 110 else 0))
    val sender = item.sender
    val color = if (status == FeedStatus.NEW && sender is ReceivedMessageSender) {
        ResourceUtil.getSenderBackgroundColor(sender)
    } else Color(0xFF595959)
    val seed = item.summary.hashCode().xor(index * 31 + item.day)
    val cut = 26 + (seed and 3)
    val skew = 3 + ((seed ushr 3) and 3)
    Box(modifier.height(rowHeight)) {
        Text(
            item.previewText(),
            style = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.Black, letterSpacing = (-.25).sp),
            color = if (status == FeedStatus.READ && !selected) Color(0xFF959595) else Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.offset(y = 14.dp).padding(start = 27.dp)
                .height(65.dp).widthIn(min = 155.dp).drawBehind {
                    val w = size.width
                    val h = size.height
                    val tip = cut.dp.toPx()
                    val rise = skew.dp.toPx()
                    // The top-left corner sits beneath the date and the lower one beneath the portrait.
                    // Each layer has a single straight diagonal at its right edge.
                    val left = 45.dp.toPx()
                    drawPath(Path().apply {
                        moveTo(left, rise)
                        lineTo(w, 0f)
                        lineTo(w - tip, h)
                        lineTo(9.dp.toPx(), h - rise)
                        close()
                    }, Color.Black)
                    if (active > 0f) {
                        val bottom = h * .84f
                        val right = left + (w - tip * bottom / h - left) * active
                        drawPath(Path().apply {
                            moveTo(left, rise + 2.dp.toPx())
                            lineTo(right - tip * active, 2.dp.toPx())
                            lineTo(right, bottom)
                            lineTo(9.dp.toPx(), bottom + 1.dp.toPx())
                            close()
                        }, highlight)
                    }
                }.padding(start = 71.dp, end = 49.dp, top = 5.dp).wrapContentHeight()
        )
        Box(Modifier.offset(x = (-7).dp, y = 6.dp).requiredSize(110.dp, 90.dp).scale(.79f + .05f * active)) {
            SenderAvatar(item.sender, color)
        }
        Row(Modifier.offset(x = 67.dp, y = 4.dp).rotate(-5f), verticalAlignment = Alignment.CenterVertically) {
            val weekdayColor = when (item.weekday) {
                Weekday.Sa -> Color(0xFF008BBB)
                Weekday.Su -> highlight
                else -> Color.White
            }
            Label("${item.month}/${item.day}", Color.White, Color.Black, 18)
            Label(item.weekday.name, weekdayColor, if (weekdayColor == Color.White) Color.Black else Color.White,
                12, Modifier.offset(x = (-3).dp).rotate(8f))
        }
        if (status != FeedStatus.READ) {
            val fresh = status == FeedStatus.NEW
            Label(status.name, if (fresh) Color.White else highlight, if (fresh) highlight else Color.White,
                14, Modifier.offset(4.dp, 8.dp).rotate(-8f))
        }
    }
}

@Composable
private fun Label(text: String, fill: Color, ink: Color, fontSize: Int, modifier: Modifier = Modifier) {
    Text(text, color = ink, maxLines = 1, style = TextStyle(
        fontWeight = FontWeight.Black, fontStyle = FontStyle.Italic, fontSize = fontSize.sp,
        letterSpacing = (-.6).sp,
    ), modifier = modifier.drawBehind {
        val w = size.width
        val h = size.height
        fun panel(inset: Float) = Path().apply {
            moveTo(inset, inset)
            lineTo(w - inset, 1.dp.toPx() + inset)
            lineTo(w - inset - 3.dp.toPx(), h - inset)
            lineTo(4.dp.toPx() + inset, h - 1.dp.toPx() - inset)
            close()
        }
        drawPath(panel(0f), Color.Black)
        drawPath(panel(2.dp.toPx()), fill)
    }.padding(horizontal = 7.dp, vertical = 4.dp))
}
