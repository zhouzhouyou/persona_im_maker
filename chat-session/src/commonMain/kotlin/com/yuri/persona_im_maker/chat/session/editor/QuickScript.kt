package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.editor.ui.getEmotionMarker
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.stringResource

internal data class ScriptResult(val messages: List<ChatMessage>, val errorLine: Int? = null)

internal fun parseScript(text: String, names: Map<String, MessageSender>): ScriptResult {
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
            split < 0 || name in listOf("我", "自己", "me") -> MessageSenderSelf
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

@Composable
internal fun QuickScript(senders: List<MessageSender>, dismiss: () -> Unit, append: (List<ChatMessage>) -> Unit) {
    var input by remember { mutableStateOf(TextFieldValue()) }
    val labels = senders.distinct().associateWith {
        val name = ResourceUtil.getSenderStringResource(it)
        if (it == BuildInCustomMessageSender.CUSTOM_SENDER_MOROGAN_HUMAN) "$name (2)" else name
    }
    val names = remember(labels) {
        buildMap {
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
    val result = remember(input.text, names) { parseScript(input.text, names) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(ChatSessionRes.string.script_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(stringResource(ChatSessionRes.string.script_hint))
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    labels.values.forEach { name ->
                        AssistChip(onClick = {
                            val start = input.text.lastIndexOf('\n', input.selection.min - 1) + 1
                            val end = input.text.indexOf('\n', start).let { if (it < 0) input.text.length else it }
                            val colon = input.text.indexOfAny(charArrayOf(':', '：'), start)
                            val prefix = "$name:"
                            val oldName = if (colon in start until end) input.text.substring(start, colon).trim().lowercase() else ""
                            val rest = if (oldName in names || oldName in listOf("我", "自己", "me")) colon + 1 else start
                            input = TextFieldValue(input.text.replaceRange(start, rest, prefix), TextRange(start + prefix.length))
                        }, label = { Text(name) })
                    }
                }
                OutlinedTextField(
                    input, { input = it }, Modifier.fillMaxWidth(), minLines = 4, maxLines = 10,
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
}
