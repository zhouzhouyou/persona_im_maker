package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.Back
import com.yuri.im.ui.resource.icon.myiconpack.Close
import com.yuri.im.ui.resource.utils.EmbeddedImage
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.ReplyPicker
import com.yuri.persona_im_maker.chat.session.editor.ui.SenderImage
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun FeedItem.title() = session.alias.ifBlank { ResourceUtil.getSenderStringResource(sender) }

@Composable
private fun StepHeader(title: String, back: () -> Unit, save: (() -> Unit)? = null) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        EditorAction(MyIconPack.Back, stringResource(ChatSessionRes.string.feed_back), onClick = back)
        Text(title, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        if (save != null) Button(onClick = save) { Text(stringResource(ChatSessionRes.string.btn_save)) }
    }
}

internal fun Feed.matchingChats(term: String, names: Map<MessageSender, String>): List<Int> =
    items.indices.filter { index ->
        val item = items[index]
        term.isEmpty() || item.session.alias.contains(term, ignoreCase = true) ||
            names[item.sender].orEmpty().contains(term, ignoreCase = true) ||
            item.summary.ifBlank { item.session.messages.lastOrNull()?.text.orEmpty() }.contains(term, ignoreCase = true)
    }

@Composable
internal fun ChatPicker(feed: Feed, allowEmpty: Boolean, select: (Int) -> Unit) {
    var query by remember { mutableStateOf("") }
    val term = query.trim()
    val names = if (term.isEmpty()) emptyMap() else {
        val senders = remember(feed) { feed.items.map { it.sender }.distinct() }
        senders.associateWith { ResourceUtil.getSenderStringResource(it) }
    }
    val matches = remember(feed, term, names) { feed.matchingChats(term, names) }
    Column(Modifier.fillMaxWidth()) {
        if (feed.items.size > 8) {
            OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth().padding(bottom = 6.dp),
                singleLine = true,
                label = { Text(stringResource(ChatSessionRes.string.chat_search)) },
                trailingIcon = if (query.isEmpty()) null else ({
                    EditorAction(MyIconPack.Close, stringResource(ChatSessionRes.string.clear_search)) { query = "" }
                }))
        }
        if (matches.isEmpty()) Text(stringResource(ChatSessionRes.string.no_chats_found), Modifier.padding(vertical = 12.dp))
        val state = rememberLazyListState()
        LaunchedEffect(term) { if (matches.isNotEmpty()) state.scrollToItem(0) }
        LazyColumn(Modifier.fillMaxWidth(), state = state) {
            items(matches, key = { it }) { index ->
                val item = feed.items[index]
                val enabled = allowEmpty || item.session.messages.isNotEmpty()
                Row(Modifier.fillMaxWidth().clickable(enabled = enabled) { select(index) }.padding(vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    SenderImage(item.sender)
                    Column(Modifier.weight(1f)) {
                        Text(item.title(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleMedium)
                        Text(item.previewText(), maxLines = 1, overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(if (enabled) "${item.month}/${item.day}" else stringResource(ChatSessionRes.string.empty_chat),
                        style = MaterialTheme.typography.labelMedium)
                }
                HorizontalDivider()
            }
        }
    }
}

@Composable
internal fun MoveStepEditor(feed: Feed, original: PlaybackStep?, dismiss: () -> Unit, save: (PlaybackStep) -> Unit) {
    var from by remember { mutableStateOf(feed.items.find { it.session.sessionID == (original?.fromId ?: original?.sessionId) }) }
    var to by remember { mutableStateOf(feed.items.find { it.session.sessionID == original?.sessionId }) }
    var first by remember { mutableStateOf(from == null) }
    var through by remember { mutableStateOf(original?.through ?: true) }
    EditorWindow(dismiss) {
        val start = from
        val destination = to
        val confirm: (() -> Unit)? = if (start == null || destination == null) null else {
            { save(PlaybackStep(destination.session.sessionID, open = false, fromId = start.session.sessionID, through = through)) }
        }
        StepHeader(stringResource(ChatSessionRes.string.move_step), dismiss, confirm)
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(first, { first = true }, { Text(from?.title() ?: stringResource(ChatSessionRes.string.pick_start),
                maxLines = 1, overflow = TextOverflow.Ellipsis) }, Modifier.weight(1f))
            Text("→")
            FilterChip(!first, { first = false }, { Text(to?.title() ?: stringResource(ChatSessionRes.string.pick_end),
                maxLines = 1, overflow = TextOverflow.Ellipsis) }, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(through, { through = true }, { Text(stringResource(ChatSessionRes.string.move_through)) })
            FilterChip(!through, { through = false }, { Text(stringResource(ChatSessionRes.string.move_jump)) })
        }
        Text(stringResource(if (first) ChatSessionRes.string.pick_start else ChatSessionRes.string.pick_end),
            color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        Box(Modifier.weight(1f)) {
            ChatPicker(feed, true) {
                if (first) { from = feed.items[it]; first = false }
                else to = feed.items[it]
            }
        }
        TextButton(onClick = {
            save(PlaybackStep(feed.items.last().session.sessionID, open = false, fromId = feed.items.first().session.sessionID))
        }) { Text(stringResource(ChatSessionRes.string.script_browse_all)) }
    }
}

internal fun PlaybackStep.pendingReply(messages: List<ChatMessage>): Int? {
    var first: Int? = null
    for (index in start..(end ?: messages.lastIndex)) {
        val prompt = messages.getOrNull(index) as? ReplyOptions ?: continue
        if (prompt.options.none(String::isNotBlank)) return index
        if (hold && index == (end ?: messages.lastIndex)) continue
        if (first == null && prompt.options.getOrNull(replies[index] ?: -1).isNullOrBlank()) first = index
    }
    return first
}

@Composable
internal fun ChatStepEditor(
    feed: Feed, original: PlaybackStep?, firstSelection: Int?, last: Boolean, findReply: Boolean,
    dismiss: () -> Unit, save: (PlaybackStep) -> Unit, onAll: () -> Unit,
) {
    var row by remember { mutableStateOf(firstSelection ?: feed.items.indices.find { feed.items[it].session.sessionID == original?.sessionId }) }
    EditorWindow(dismiss) {
        val item = row?.let { feed.items[it] }
        if (item == null || item.session.messages.isEmpty()) {
            StepHeader(stringResource(ChatSessionRes.string.chat_step), dismiss)
            if (original == null) TextButton(onClick = onAll) { Text(stringResource(ChatSessionRes.string.script_open_all)) }
            Box(Modifier.weight(1f)) { ChatPicker(feed, false) { row = it } }
        } else {
            val session = item.session
            val messages = session.messages
            var step by remember(session.sessionID) { mutableStateOf(
                original?.takeIf { it.sessionId == session.sessionID && it.resolve(row!!, session) != null }
                    ?: PlaybackStep(session.sessionID)
            ) }
            val end = step.end ?: messages.lastIndex
            StepHeader(item.title(), dismiss) { save(step) }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(stringResource(ChatSessionRes.string.message_span, step.start + 1, end + 1), Modifier.weight(1f),
                    color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                TextButton(onClick = { step = step.copy(start = 0, end = null, hold = false) }) { Text(stringResource(ChatSessionRes.string.whole_chat)) }
                TextButton(onClick = { row = null }) { Text(stringResource(ChatSessionRes.string.switch_chat)) }
            }
            val initial = remember(session.sessionID) {
                if (findReply) step.pendingReply(messages) ?: step.start else step.start
            }
            LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = rememberLazyListState(initial),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(messages) { index, message ->
                    val included = index in step.start..end
                    Card(colors = CardDefaults.cardColors(containerColor = if (included)
                        MaterialTheme.colorScheme.surfaceContainer else MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.fillMaxWidth().padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                SenderImage(message.sender, Modifier.size(32.dp))
                                Text("${index + 1} · " + ResourceUtil.getSenderStringResource(message.sender),
                                    Modifier.padding(start = 6.dp).weight(1f), style = MaterialTheme.typography.labelMedium)
                                if (!included) Text(stringResource(ChatSessionRes.string.skipped),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                            when (message) {
                                is ReplyOptions -> if (included) {
                                    val choice = step.replies[index]
                                    Text(stringResource(ChatSessionRes.string.pick_reply), fontWeight = FontWeight.Bold)
                                    ReplyPicker(message, choice) { option ->
                                        step = step.copy(replies = step.replies + (index to option), hold = step.hold && index != end)
                                    }
                                    FilterChip(step.hold && index == end, {
                                        step = step.copy(hold = !(step.hold && index == end), end = index,
                                            back = true, replies = step.replies - index)
                                    }, { Text(stringResource(ChatSessionRes.string.hold_reply)) })
                                    if (choice != null) TextButton(onClick = { step = step.copy(replies = step.replies - index) }) {
                                        Text(stringResource(ChatSessionRes.string.wait_reply))
                                    }
                                } else Text(stringResource(ChatSessionRes.string.label_message_options))
                                is ImageMessage -> session.images[message.imageId]?.let {
                                    EmbeddedImage(it, stringResource(ChatSessionRes.string.image_message), Modifier.height(96.dp), thumbnail = true)
                                }
                                else -> Text(message.text.orEmpty(), Modifier.padding(vertical = 6.dp))
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilterChip(step.start == index, {
                                    step = step.copy(start = index, end = step.end?.takeIf { it >= index })
                                }, { Text(stringResource(ChatSessionRes.string.from_here)) })
                                FilterChip(end == index, {
                                    step = step.copy(start = minOf(index, step.start), end = index, hold = step.hold && index == end)
                                }, { Text(stringResource(ChatSessionRes.string.until_here)) })
                            }
                        }
                    }
                }
            }
            if (last && !step.hold) Row(verticalAlignment = Alignment.CenterVertically) {
                Checkbox(step.back, { step = step.copy(back = it) })
                Text(stringResource(ChatSessionRes.string.after_chat))
            }
        }
    }
}
