package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.ui.SenderDisplay
import com.yuri.persona_im_maker.chat.session.editor.ui.getEmotionMarker
import org.jetbrains.compose.resources.stringResource

internal data class ScriptResult(val messages: List<ChatMessage>, val errorLine: Int? = null)

internal fun parseScript(text: String, names: Map<String, MessageSender>, default: MessageSender = MessageSenderSelf): ScriptResult {
    val messages = mutableListOf<ChatMessage>()
    text.lineSequence().forEachIndexed { index, raw ->
        val line = raw.trim()
        if (line.isEmpty()) return@forEachIndexed
        val split = line.indexOfAny(charArrayOf(':', '：')).let {
            // URLs and clock times at the start of an unlabelled message are ordinary text.
            if (it > 0 && (line.startsWith("://", it) || line.take(it).all(Char::isDigit))) -1 else it
        }
        val name = line.take(split.coerceAtLeast(0)).trim().lowercase()
        val sender = when {
            split < 0 -> default
            name in listOf("我", "自己", "me") -> MessageSenderSelf
            else -> names[name] ?: return ScriptResult(emptyList(), index + 1)
        }
        val content = line.substring(split + 1).trim()
        if (content.length !in 1..140) return ScriptResult(emptyList(), index + 1)
        messages += when (sender) {
            MessageSenderSelf -> PlainText(content)
            is ReceivedMessageSender -> ReceiveMessage(sender, emotionMarker = getEmotionMarker(content), content = content)
        }
    }
    return ScriptResult(messages)
}

internal fun matchingSenders(query: String, names: Map<String, MessageSender>): Set<MessageSender> {
    val term = query.trim().lowercase()
    return names.filterKeys { term in it }.values.toSet()
}

internal fun setLineSpeaker(input: TextFieldValue, name: String, names: Map<String, MessageSender>): TextFieldValue {
    val start = input.text.lastIndexOf('\n', input.selection.min - 1) + 1
    val end = input.text.indexOf('\n', start).let { if (it < 0) input.text.length else it }
    val colon = input.text.indexOfAny(charArrayOf(':', '：'), start)
    val oldName = if (colon in start until end) input.text.substring(start, colon).trim().lowercase() else ""
    val rest = if (oldName in names || oldName in listOf("我", "自己", "me")) colon + 1 else start
    val prefix = "$name:"
    return TextFieldValue(input.text.replaceRange(start, rest, prefix), TextRange(start + prefix.length))
}

@Composable
internal fun QuickScript(speaker: MessageSender, senders: List<MessageSender>, dismiss: () -> Unit, append: (List<ChatMessage>) -> Unit) {
    var input by remember { mutableStateOf(TextFieldValue()) }
    val (labels, names) = senderDirectory(senders)
    val result = remember(input.text, names, speaker) { parseScript(input.text, names, speaker) }
    val focus = remember { FocusRequester() }
    var picking by remember { mutableStateOf(false) }
    var shortcuts by remember { mutableStateOf(labels.keys.take(3)) }
    fun choose(sender: MessageSender) {
        input = setLineSpeaker(input, labels.getValue(sender), names)
        if (sender !in shortcuts) shortcuts = (listOf(speaker, MessageSenderSelf, sender) + shortcuts).distinct().take(3)
        if (picking) picking = false else focus.requestFocus()
    }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(ChatSessionRes.string.script_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(if (speaker == MessageSenderSelf) stringResource(ChatSessionRes.string.script_hint)
                    else stringResource(ChatSessionRes.string.script_preferred, labels.getValue(speaker)))
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    shortcuts.forEach { sender ->
                        SenderDisplay(sender, Modifier.weight(1f).clickable { choose(sender) }, PaddingValues(2.dp))
                    }
                    TextButton(onClick = { picking = true }) {
                        Text(stringResource(ChatSessionRes.string.script_roles))
                    }
                }
                LaunchedEffect(picking) { if (!picking) focus.requestFocus() }
                OutlinedTextField(
                    input, { input = it }, Modifier.fillMaxWidth().focusRequester(focus), minLines = 4, maxLines = 10,
                    placeholder = { Text(stringResource(ChatSessionRes.string.script_example)) },
                    isError = result.errorLine != null,
                    supportingText = { result.errorLine?.let { Text(stringResource(ChatSessionRes.string.script_error, it)) } }
                )
            }
        },
        confirmButton = {
            TextButton(enabled = result.messages.isNotEmpty(), onClick = { append(result.messages) }) {
                Text(stringResource(ChatSessionRes.string.append_script, result.messages.size))
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } }
    )
    if (picking) SenderSearch(labels, names, { picking = false }, ::choose)
}

@Composable
internal fun SenderSearch(
    labels: Map<MessageSender, String>,
    names: Map<String, MessageSender>,
    dismiss: () -> Unit,
    choose: (MessageSender) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val matches = remember(query, names) { matchingSenders(query, names) }
    val visible = labels.keys.filter { it in matches }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(ChatSessionRes.string.script_roles)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(ChatSessionRes.string.script_search)) }
                )
                Box(Modifier.fillMaxWidth().height(360.dp)) {
                    if (visible.isEmpty()) {
                        Text(stringResource(ChatSessionRes.string.script_no_results))
                    } else key(query) {
                        LazyVerticalGrid(GridCells.Adaptive(80.dp)) {
                            items(visible) { sender ->
                                SenderDisplay(sender, Modifier.clickable { choose(sender) }, PaddingValues(4.dp))
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) }
        }
    )
}

@Composable
internal fun senderDirectory(senders: List<MessageSender>): Pair<Map<MessageSender, String>, Map<String, MessageSender>> {
    val labels = senders.distinct().associateWith {
        val name = ResourceUtil.getSenderStringResource(it)
        if (it == BuildInCustomMessageSender.CUSTOM_SENDER_MOROGAN_HUMAN) "$name (2)" else name
    }
    val names = remember(labels) {
        buildMap {
            listOf("我", "自己", "me").forEach { put(it, MessageSenderSelf) }
            StandardMessageSender.entries.forEach { put(it.name.removePrefix("SENDER_").lowercase(), it) }
            put("坂本龙司", StandardMessageSender.SENDER_RYUJI)
            put("高卷杏", StandardMessageSender.SENDER_ANN)
            put("龙司", StandardMessageSender.SENDER_RYUJI)
            put("杏", StandardMessageSender.SENDER_ANN)
            put("双叶", StandardMessageSender.SENDER_FUTABA)
            put("佑介", StandardMessageSender.SENDER_YUSUKE)
            put("真", StandardMessageSender.SENDER_MAKOTO)
            put("春", StandardMessageSender.SENDER_HARU)
            put("摩尔加纳", BuildInCustomMessageSender.CUSTOM_SENDER_MOROGAN)
            labels.forEach { (sender, name) -> put(name.lowercase(), sender) }
        }
    }
    return labels to names
}
