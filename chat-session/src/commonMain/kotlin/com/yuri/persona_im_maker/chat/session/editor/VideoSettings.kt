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

internal fun ChatSession.hasAllReplies(choices: Map<Int, Int>, offset: Int = 0): Boolean =
    messages.withIndex().all { (index, message) ->
        message !is ReplyOptions || message.options.getOrNull(choices[offset + index] ?: -1)?.isNotBlank() == true
    }

internal fun MediaRequest.hasAllReplies(): Boolean {
    if (feed == null) return session.hasAllReplies(replyChoices)
    var offset = 0
    return visits.isNotEmpty() && visits.all { visit ->
        val chat = visit.chat ?: return@all true
        chat.hasAllReplies(replyChoices, offset).also { offset += chat.messages.size }
    }
}

private data class Prompt(val key: Int, val chat: ChatSession, val index: Int, val step: Int)

private fun prompts(session: ChatSession, visits: List<Visit>) = buildList {
    var offset = 0
    fun collect(chat: ChatSession, step: Int) {
        chat.messages.forEachIndexed { index, message ->
            if (message is ReplyOptions) add(Prompt(offset + index, chat, index, step))
        }
        offset += chat.messages.size
    }
    if (visits.isEmpty()) collect(session, -1)
    else visits.forEachIndexed { step, visit -> visit.chat?.let { collect(it, step) } }
}

@Composable
internal fun VideoSettings(
    session: ChatSession,
    speed: Float,
    onSpeed: (Float) -> Unit,
    dismiss: () -> Unit,
    render: (MediaRequest) -> Unit,
    feed: Feed? = null,
    updateScript: (String) -> Unit = {},
) {
    var script by remember { mutableStateOf(feed?.script.orEmpty()) }
    val plan = remember(script) { feed?.compileScript(script) ?: FeedPlan() }
    val visits = plan.visits
    val prompts = remember(plan) { prompts(session, visits) }
    var choices by remember(plan) { mutableStateOf(emptyMap<Int, Int>()) }
    var preview by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(VideoSize.Default) }
    val valid = feed == null || visits.isNotEmpty()
    if (preview && feed != null) {
        ScriptPreview(feed, visits, speed) { preview = false }
        return
    }
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (feed == null) ChatSessionRes.string.export_mov else ChatSessionRes.string.feed_script)) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                if (feed != null) item {
                    ScriptInput(feed, script, plan) {
                        script = it
                        updateScript(it)
                    }
                }
                item {
                    SpeedSlider(speed, onSpeed, Modifier.fillMaxWidth())
                    ResolutionPicker(size) { size = it }
                    Text(stringResource(ChatSessionRes.string.video_hint), style = MaterialTheme.typography.bodySmall)
                    if (prompts.isNotEmpty()) {
                        Text(stringResource(ChatSessionRes.string.video_choices, choices.size, prompts.size))
                    }
                }
                items(prompts) { prompt ->
                    val index = prompt.index
                    val options = (prompt.chat.messages[index] as ReplyOptions).options
                    HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    val visit = visits.getOrNull(prompt.step)
                    if (visit != null && feed != null) {
                        Text(stringResource(ChatSessionRes.string.feed_prompt, prompt.step + 1,
                            visit.row + 1, feed.items[visit.row].previewText()), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Text(stringResource(ChatSessionRes.string.video_reply, (visit?.start ?: 0) + index + 1),
                        style = MaterialTheme.typography.labelLarge)
                    if (index > 0) prompt.chat.messages[index - 1].text?.let {
                        Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    Column(Modifier.selectableGroup()) {
                        options.forEachIndexed { option, text ->
                            val selected = choices[prompt.key] == option
                            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .selectable(selected, enabled = text.isNotBlank(), role = Role.RadioButton) {
                                    choices = choices + (prompt.key to option)
                                }, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                RadioButton(selected, onClick = null, enabled = text.isNotBlank())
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (feed != null) TextButton(enabled = valid, onClick = { preview = true }) {
                    Text(stringResource(ChatSessionRes.string.script_preview))
                }
                Button(enabled = valid && size.valid && choices.size == prompts.size, onClick = {
                    render(MediaRequest(session, true, speed, choices, feed = feed, visits = visits, resolution = size))
                }) { Text(stringResource(ChatSessionRes.string.render_video)) }
            }
        },
    )
}

@Composable
@OptIn(ExperimentalMaterial3Api::class)
private fun ResolutionPicker(size: VideoSize, change: (VideoSize) -> Unit) {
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
