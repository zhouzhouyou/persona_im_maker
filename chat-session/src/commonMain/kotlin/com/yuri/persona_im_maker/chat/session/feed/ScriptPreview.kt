package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import codes.chrishorner.personasns.TranscriptState
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.Close
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.play.PlaybackScene
import com.yuri.persona_im_maker.chat.session.play.messageDuration
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ScriptPreview(feed: Feed, visits: List<Visit>, speed: Float, close: () -> Unit) {
    Dialog(close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val playback = remember { FeedPlayback(feed, visits.first().row) }
        val density = LocalDensity.current
        var active by remember { mutableStateOf<Pair<Visit, TranscriptState>?>(null) }
        Box(Modifier.fillMaxSize()) {
            val chat = active
            if (chat == null) FeedScene(playback, Modifier.fillMaxSize())
            else {
                val preset = chat.second.entries.lastIndex in chat.first.replies
                PlaybackScene(checkNotNull(chat.first.chat), chat.second.entries, Modifier.fillMaxSize(),
                    replyChoices = chat.first.replies, hold = chat.first.hold,
                    selectOption = if (preset || (chat.first.hold && chat.second.entries.lastIndex == chat.first.chat?.messages?.lastIndex)) null else chat.second::selectOption, navBack = close)
            }
            Surface(Modifier.align(Alignment.TopEnd).safeDrawingPadding().padding(8.dp),
                color = Color.Black, contentColor = Color.White, shape = MaterialTheme.shapes.large) {
                EditorAction(MyIconPack.Close, stringResource(ChatSessionRes.string.feed_back), onClick = close)
            }
        }
        LaunchedEffect(Unit) {
            playback.runScript(visits, speed, showList = { delay(it.toLong()) }, showChat = { visit ->
                if (visit == null) active = null
                else {
                    val session = checkNotNull(visit.chat)
                    val state = TranscriptState(session, density, this)
                    active = visit to state
                    for ((index, message) in session.messages.withIndex()) {
                        state.advance()
                        if (message is ReplyOptions && !(visit.hold && index == session.messages.lastIndex)) {
                            val answer = visit.replies[index]
                            if (answer == null) snapshotFlow { state.entries.last().message }.first { it !is ReplyOptions }
                            else {
                                delay(messageDuration(message, speed).toLong())
                                state.selectOption(answer)
                            }
                        }
                        val last = state.entries.last()
                        delay(messageDuration(last.message, speed).toLong())
                        snapshotFlow { last.imageProgress.value }.first { it >= 1f }
                    }
                }
            })
            close()
        }
    }
}
