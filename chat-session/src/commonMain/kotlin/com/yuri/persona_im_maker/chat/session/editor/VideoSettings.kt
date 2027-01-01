package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.feed.*
import com.yuri.persona_im_maker.chat.session.play.SpeedSlider
import org.jetbrains.compose.resources.stringResource

internal fun ChatSession.hasAllReplies(choices: Map<Int, Int>, offset: Int = 0, hold: Boolean = false): Boolean =
    messages.withIndex().all { (index, message) ->
        message !is ReplyOptions || (hold && index == messages.lastIndex) || message.options.getOrNull(choices[offset + index] ?: -1)?.isNotBlank() == true
    }

internal fun MediaRequest.hasAllReplies(): Boolean {
    if (feed == null) return session.hasAllReplies(replyChoices)
    var offset = 0
    return visits.isNotEmpty() && visits.all { visit ->
        val chat = visit.chat ?: return@all true
        chat.hasAllReplies(replyChoices, offset, visit.hold).also { offset += chat.messages.size }
    }
}

@Composable
internal fun VideoSettings(
    session: ChatSession,
    speed: Float,
    onSpeed: (Float) -> Unit,
    dismiss: () -> Unit,
    render: (MediaRequest) -> Unit,
    feed: Feed? = null,
    updateSteps: (List<PlaybackStep>) -> Unit = {},
) {
    if (feed != null) {
        PlaybackEditor(feed, session, speed, onSpeed, dismiss, render, updateSteps)
        return
    }
    var choices by remember { mutableStateOf(emptyMap<Int, Int>()) }
    val prompts = remember(session) { session.messages.indices.filter { session.messages[it] is ReplyOptions } }
    var size by remember { mutableStateOf(VideoSize.Default) }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(ChatSessionRes.string.export_mov)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                item {
                    SpeedSlider(speed, onSpeed, Modifier.fillMaxWidth())
                    ResolutionPicker(size) { size = it }
                    Text(stringResource(ChatSessionRes.string.video_hint), style = MaterialTheme.typography.bodySmall)
                    if (prompts.isNotEmpty()) Text(stringResource(ChatSessionRes.string.video_choices, choices.size, prompts.size))
                }
                items(prompts) { index ->
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    Text(stringResource(ChatSessionRes.string.video_reply, index + 1), style = MaterialTheme.typography.labelLarge)
                    if (index > 0) session.messages[index - 1].text?.let {
                        Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    ReplyPicker(session.messages[index] as ReplyOptions, choices[index]) {
                        choices = choices + (index to it)
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
        confirmButton = {
            Button(enabled = size.valid && session.hasAllReplies(choices), onClick = {
                render(MediaRequest(session, true, speed, choices, resolution = size))
            }) { Text(stringResource(ChatSessionRes.string.render_video)) }
        },
    )
}

@Composable
internal fun ReplyPicker(message: ReplyOptions, choice: Int?, choose: (Int) -> Unit) {
    Column(Modifier.selectableGroup()) {
        message.options.forEachIndexed { option, text ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                .selectable(choice == option, enabled = text.isNotBlank(), role = Role.RadioButton) { choose(option) },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                RadioButton(choice == option, onClick = null, enabled = text.isNotBlank())
                Text(text)
            }
        }
    }
    if (message.options.none { it.isNotBlank() }) {
        Text(stringResource(ChatSessionRes.string.video_empty_reply), color = MaterialTheme.colorScheme.error)
    }
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
internal fun ResolutionPicker(size: VideoSize, change: (VideoSize) -> Unit) {
    var custom by remember { mutableStateOf(size !in VideoSize.presets) }
    var expanded by remember { mutableStateOf(false) }
    var width by remember { mutableStateOf(size.width.toString()) }
    var height by remember { mutableStateOf(size.height.toString()) }
    val customLabel = stringResource(ChatSessionRes.string.size_custom)
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(stringResource(ChatSessionRes.string.video_size))
        Box {
            OutlinedButton(onClick = { expanded = true }) {
                Text(if (custom) customLabel else size.toString())
                ExposedDropdownMenuDefaults.TrailingIcon(expanded)
            }
            DropdownMenu(expanded, { expanded = false }) {
                VideoSize.presets.forEach { preset ->
                    DropdownMenuItem({ Text(preset.toString()) }, {
                        expanded = false
                        custom = false
                        change(preset)
                    })
                }
                DropdownMenuItem({ Text(customLabel) }, {
                    width = size.width.toString()
                    height = size.height.toString()
                    custom = true
                    expanded = false
                })
            }
        }
    }
    if (custom) {
        fun update() = change(VideoSize(width.toIntOrNull() ?: 0, height.toIntOrNull() ?: 0))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
            OutlinedTextField(width, { width = it.filter(Char::isDigit); update() }, Modifier.weight(1f),
                singleLine = true, keyboardOptions = keyboard, isError = !size.valid,
                label = { Text(stringResource(ChatSessionRes.string.video_width)) })
            OutlinedTextField(height, { height = it.filter(Char::isDigit); update() }, Modifier.weight(1f),
                singleLine = true, keyboardOptions = keyboard, isError = !size.valid,
                label = { Text(stringResource(ChatSessionRes.string.video_height)) })
        }
        if (!size.valid) Text(stringResource(ChatSessionRes.string.size_error), color = MaterialTheme.colorScheme.error)
    }
}
