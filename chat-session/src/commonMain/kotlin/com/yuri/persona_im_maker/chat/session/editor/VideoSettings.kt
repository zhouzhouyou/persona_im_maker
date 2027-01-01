package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.Feed
import com.yuri.persona_im_maker.chat.session.feed.previewText
import com.yuri.im.schema.ReplyOptions
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.play.nextSpeed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

/** Keys are message positions in the immutable export snapshot, including repeated identical prompts. */
internal fun ChatSession.hasAllReplies(choices: Map<Int, Int>): Boolean =
    messages.withIndex().all { (index, message) ->
        message !is ReplyOptions || message.options.getOrNull(choices[index] ?: -1)?.isNotBlank() == true
    }

@Composable
internal fun VideoSettings(
    session: ChatSession,
    speed: Float,
    choices: Map<Int, Int>,
    onSpeed: (Float) -> Unit,
    onChoice: (Int, Int) -> Unit,
    dismiss: () -> Unit,
    render: (MediaRequest) -> Unit,
    feed: Feed? = null,
    includeChats: Boolean = false,
) {
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var loadFailed by remember { mutableStateOf(false) }
    val download = remember { needsMovieDownload() }
    val prompts = remember(session) { session.messages.indices.filter { session.messages[it] is ReplyOptions } }
    val chatStarts = remember(feed) {
        feed?.items?.runningFold(0) { start, item -> start + item.session.messages.size }.orEmpty()
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(ChatSessionRes.string.export_mov)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 420.dp)) {
                item {
                    if (download) {
                        Text(stringResource(ChatSessionRes.string.movie_download_notice), color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(8.dp))
                    }
                    if (feed != null) Text(stringResource(
                        if (includeChats) ChatSessionRes.string.feed_movie_hint else ChatSessionRes.string.feed_list_hint
                    ))
                    Text(stringResource(ChatSessionRes.string.video_hint))
                    OutlinedButton(enabled = !loading, onClick = { onSpeed(nextSpeed(speed)) }) { Text("${speed}×") }
                    if (prompts.isNotEmpty()) {
                        Text(stringResource(ChatSessionRes.string.video_choices, choices.size, prompts.size))
                    }
                }
                items(prompts) { index ->
                    val options = (session.messages[index] as ReplyOptions).options
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    val row = chatStarts.indexOfLast { it <= index }
                    val start = chatStarts.getOrNull(row) ?: 0
                    if (feed != null && row >= 0) {
                        Text(stringResource(ChatSessionRes.string.feed_prompt, row + 1, feed.items[row].previewText()),
                            maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(stringResource(ChatSessionRes.string.video_reply, index - start + 1), style = MaterialTheme.typography.labelLarge)
                    if (index > start) session.messages[index - 1].text?.let {
                        Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Column(Modifier.selectableGroup()) {
                        options.forEachIndexed { option, text ->
                            val selected = choices[index] == option
                            Row(
                                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                    .selectable(selected, enabled = !loading && text.isNotBlank(), role = Role.RadioButton) {
                                        onChoice(index, option)
                                    },
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                RadioButton(selected, onClick = null, enabled = !loading && text.isNotBlank())
                                Text(text)
                            }
                        }
                    }
                    if (options.none { it.isNotBlank() }) {
                        Text(stringResource(ChatSessionRes.string.video_empty_reply), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (loadFailed) Text(stringResource(ChatSessionRes.string.movie_download_failed), color = MaterialTheme.colorScheme.error)
                if (loading) LinearProgressIndicator(Modifier.fillMaxWidth())
                Button(
                    enabled = !loading && session.hasAllReplies(choices),
                    onClick = {
                        val request = MediaRequest(session, true, speed, choices.toMap())
                        if (!download) render(request)
                        else {
                            loading = true
                            loadFailed = false
                            scope.launch {
                                try {
                                    loadMovieSupport()
                                } catch (e: CancellationException) {
                                    throw e
                                } catch (_: Throwable) {
                                    loadFailed = true
                                    return@launch
                                } finally {
                                    loading = false
                                }
                                render(request)
                            }
                        }
                    },
                ) {
                    Text(stringResource(when {
                        loading -> ChatSessionRes.string.movie_downloading
                        download -> ChatSessionRes.string.movie_download_confirm
                        else -> ChatSessionRes.string.render_video
                    }))
                }
            }
        },
    )
}
