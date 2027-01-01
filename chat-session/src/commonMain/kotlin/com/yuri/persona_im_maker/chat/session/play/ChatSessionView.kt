package com.yuri.persona_im_maker.chat.session.play

import Sns
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.material3.*
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.shape.RoundedCornerShape
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.stringResource
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.*
import kotlin.math.roundToInt
import codes.chrishorner.personasns.BackgroundParticles
import codes.chrishorner.personasns.PersonaRed
import codes.chrishorner.personasns.Portraits
import codes.chrishorner.personasns.Transcript
import codes.chrishorner.personasns.Entry
import codes.chrishorner.personasns.rememberTranscriptState
import com.yuri.im.schema.ImageMessage
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.ChatMessage
import com.yuri.im.schema.ReplyOptions
import com.yuri.im.schema.ReceivedMessageSender
import com.yuri.im.ui.resource.MyResourcePack

@Composable
fun ChatSessionView(
    chatSession: ChatSession,
    navBack: () -> Unit,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    transcriptState: codes.chrishorner.personasns.TranscriptState = rememberTranscriptState(chatSession),
) {

    val focusRequester = remember { FocusRequester() }
    var controls by remember(chatSession) { mutableStateOf(false) }
    var auto by remember(chatSession) { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(1f) }
    val last = transcriptState.entries.lastOrNull()
    val finished = transcriptState.entries.size == chatSession.messages.size
    LaunchedEffect(auto, speed, last) {
        if (!auto || last?.message is ReplyOptions) return@LaunchedEffect
        if (finished) {
            controls = false
            auto = false
            return@LaunchedEffect
        }
        if (last != null) {
            delay(messageDuration(last.message, speed).toLong())
            if (last.message is ImageMessage) snapshotFlow { last.imageProgress.value }.first { it >= 1f }
        }
        transcriptState.advance()
    }

    fun advance() {
        if (!auto) controls = false
        if (transcriptState.entries.lastOrNull()?.message !is ReplyOptions) transcriptState.advance()
    }

    val modifier = Modifier.onPlaybackKey(
        hasReplyOptions = { transcriptState.entries.lastOrNull()?.message is ReplyOptions },
        advance = ::advance,
    )

    LaunchedEffect(transcriptState) {
        if (transcriptState.entries.isEmpty()) transcriptState.advance()
    }

    // Removing a focused pause button must not disable playback shortcuts.
    LaunchedEffect(controls, last?.message is ReplyOptions) {
        if (!controls && transcriptState.entries.lastOrNull()?.message !is ReplyOptions) focusRequester.requestFocus()
    }

    Box(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        if (event.key != Key.P || event.isCtrlPressed || event.isMetaPressed || event.isAltPressed) false
        else {
            if (event.type == KeyEventType.KeyUp) controls = !controls
            true
        }
    }) {
        PlaybackScene(
            chatSession, transcriptState.entries,
            selectOption = transcriptState::selectOption,
            navBack = navBack,
            modifier = Modifier.fillMaxSize().then(modifier)
                .focusRequester(focusRequester)
                .combinedClickable(
                    onClick = ::advance,
                    onLongClick = { controls = !controls },
                    onLongClickLabel = stringResource(ChatSessionRes.string.playback_controls),
                    indication = null,
                    interactionSource = interactionSource,
                ),
        )
        if (controls) Surface(
            modifier = Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(12.dp),
            shape = RoundedCornerShape(24.dp),
            color = Color.Black.copy(alpha = .86f),
            contentColor = Color.White,
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    if (!auto && finished && last?.message !is ReplyOptions) transcriptState.advance()
                    if (auto) controls = false
                    auto = !auto
                }) {
                    Text(stringResource(if (auto) ChatSessionRes.string.pause_auto else ChatSessionRes.string.start_auto), color = Color.White)
                }
                if (auto) {
                    SpeedSlider(speed, { speed = it }, Modifier.width(174.dp).padding(end = 12.dp), dark = true)
                }
            }
        }
    }
}

// A held prompt shows the default cursor without committing an answer.
internal fun ChatSession.replyHighlights(choices: Map<Int, Int>, hold: Boolean): Map<Int, Int> =
    if (hold && messages.lastOrNull() is ReplyOptions) choices + (messages.lastIndex to 0) else choices

/** The visual player, shared by interactive playback and both media exports. */
@Composable
internal fun PlaybackScene(
    chatSession: ChatSession,
    entries: List<Entry>,
    modifier: Modifier = Modifier,
    selectOption: ((Int) -> Unit)? = null,
    replyChoices: Map<Int, Int> = emptyMap(),
    navBack: (() -> Unit)? = null,
    fullWidthPx: Int? = null,
    hold: Boolean = false,
) {
    val interactive = navBack != null
    Box(modifier.background(PersonaRed)) {
        BackgroundParticles(chatSession.backgroundParticle, Modifier.matchParentSize())
        Transcript(entries, fullWidthPx = fullWidthPx, includeInsets = interactive, replyChoices = chatSession.replyHighlights(replyChoices, hold), selectOption = selectOption)
        Row(if (interactive) Modifier.statusBarsPadding() else Modifier) {
            Image(
                painter = rememberVectorPainter(MyResourcePack.Sns),
                contentDescription = null,
                modifier = Modifier.height(100.dp).offset(x = 8.dp, y = (-4).dp)
                    .then(if (navBack != null) Modifier.clickable(onClick = navBack) else Modifier)
            )
            Portraits(
                senders = remember(chatSession) {
                    chatSession.messages.filterNot { it === com.yuri.im.schema.EditingMessage }
                        .mapNotNull { it.sender as? ReceivedMessageSender }.distinct()
                },
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
internal fun SpeedSlider(speed: Float, change: (Float) -> Unit, modifier: Modifier = Modifier, dark: Boolean = false) {
    val label = stringResource(ChatSessionRes.string.play_speed)
    val value = "${(speed * 10).roundToInt() / 10f}×"
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Slider(
            value = speed, onValueChange = { change((it * 10).roundToInt() / 10f) },
            valueRange = .5f..2f, steps = 14,
            modifier = Modifier.weight(1f).semantics { contentDescription = label; stateDescription = value },
            colors = if (dark) SliderDefaults.colors(thumbColor = Color.White,
                activeTrackColor = Color.White, inactiveTrackColor = Color.DarkGray) else SliderDefaults.colors(),
        )
        Text(value, Modifier.padding(start = 8.dp).width(42.dp), maxLines = 1)
    }
}

internal fun messageDuration(message: ChatMessage, speed: Float): Int {
    val base = when (message) {
        is ImageMessage -> 2600
        is ReplyOptions -> 3000
        else -> 1500 + (message.text?.length ?: 0).coerceAtMost(140) * 55
    }
    return (base / speed).toInt()
}
