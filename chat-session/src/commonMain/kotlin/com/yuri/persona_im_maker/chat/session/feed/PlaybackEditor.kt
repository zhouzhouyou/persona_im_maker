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
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.yuri.im.json.PimListFile
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.*
import com.yuri.persona_im_maker.chat.session.editor.ui.*
import com.yuri.persona_im_maker.chat.session.play.SpeedSlider
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

private data class CardStep(val step: PlaybackStep, val id: String = Uuid.random().toHexString())
private data class Editing(val index: Int, val open: Boolean, val findReply: Boolean = false)

@Composable
internal fun PlaybackEditor(
    feed: Feed, session: ChatSession, speed: Float, onSpeed: (Float) -> Unit,
    dismiss: () -> Unit, render: (MediaRequest) -> Unit, update: (List<PlaybackStep>) -> Unit,
) {
    val resolver = remember { StepResolver(feed) }
    var cards by remember { mutableStateOf(feed.playbackSteps().map { CardStep(it) }) }
    // LazyColumn can remeasure during an append. Keep its rows and resolved paths in one snapshot.
    val rows = cards
    val paths = remember(rows) { rows.map { resolver.visits(it.step) } }
    // Editing a step does not require expanding all the browse ranges.
    val visits by remember(rows) { lazy { paths.flatten() } }
    val valid = remember(rows) { paths.isNotEmpty() && paths.none { it.isEmpty() } }
    val blocked = remember(rows) {
        paths.indexOfFirst { path ->
            path.singleOrNull()?.chat?.messages?.any { it is ReplyOptions && it.options.none(String::isNotBlank) } == true
        }
    }
    val missing = remember(rows) {
        if (blocked >= 0) blocked else paths.indexOfFirst { path ->
            path.singleOrNull()?.let { it.chat?.hasAllReplies(it.replies, hold = it.hold) } == false
        }
    }
    val steps = remember(rows) { rows.map { it.step } }
    var editing by remember { mutableStateOf<Editing?>(null) }
    var firstSelection by remember { mutableStateOf<Int?>(null) }
    var preview by remember { mutableStateOf(false) }
    var exporting by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(VideoSize.Default) }
    val list = rememberLazyListState()
    var reveal by remember { mutableIntStateOf(-1) }
    LaunchedEffect(reveal, rows.size) {
        if (reveal in rows.indices) {
            val info = list.layoutInfo
            val row = info.visibleItemsInfo.find { it.index == reveal }
            if (row == null || row.offset + row.size > info.viewportEndOffset) list.scrollToItem(reveal)
            reveal = -1
        }
    }
    fun commit(next: List<CardStep>) {
        cards = next
        update(next.map { it.step })
    }
    fun append(steps: List<PlaybackStep>) {
        val first = cards.size
        commit(cards + steps.map { CardStep(it) })
        reveal = first
    }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        val a = cards.indexOfFirst { it.id == from.key }
        val b = cards.indexOfFirst { it.id == to.key }
        if (a >= 0 && b >= 0) commit(cards.toMutableList().apply { add(b, removeAt(a)) })
    }
    if (preview) {
        ScriptPreview(feed, visits, speed) { preview = false }
        return
    }
    EditorWindow(dismiss) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(ChatSessionRes.string.feed_script), Modifier.weight(1f),
                style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            StepFiles(feed, steps, resolver) { commit(it.map { step -> CardStep(step) }) }
            EditorAction(MyIconPack.Close, stringResource(ChatSessionRes.string.feed_back), onClick = dismiss)
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton({ editing = Editing(cards.size, false) }, Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(MyIconPack.Add, null)
                Text(stringResource(ChatSessionRes.string.move_step))
            }
            Button({ editing = Editing(cards.size, true) }, Modifier.weight(1f),
                enabled = feed.items.any { it.session.messages.isNotEmpty() }, contentPadding = PaddingValues(horizontal = 6.dp)) {
                Icon(MyIconPack.Add, null)
                Text(stringResource(ChatSessionRes.string.chat_step))
            }
        }
        if (cards.isEmpty()) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(ChatSessionRes.string.start_chat), Modifier.padding(vertical = 10.dp),
                    style = MaterialTheme.typography.titleMedium)
                ChatPicker(feed, false) { index ->
                    editing = Editing(0, true)
                    firstSelection = index
                }
            }
        } else {
            LazyColumn(Modifier.weight(1f), state = list, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(rows, key = { _, it -> it.id }) { index, card ->
                    ReorderableItem(reorder, card.id) {
                        val item = resolver.item(card.step.sessionId)
                        val from = resolver.item(card.step.fromId)
                        val path = paths[index]
                        val visit = path.firstOrNull()
                        val chat = visit?.chat
                        val questions = chat?.messages?.count { it is ReplyOptions } ?: 0
                        val answered = visit?.replies?.size ?: 0
                        Card(onClick = { editing = Editing(index, card.step.open) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                DraggableIndicator(this@ReorderableItem)
                                if (card.step.open) item?.let { SenderImage(it.sender, Modifier.size(40.dp)) }
                                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    Text("${index + 1}  " + stringResource(if (card.step.open) ChatSessionRes.string.chat_step
                                        else ChatSessionRes.string.move_step), style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary)
                                    Text((if (from == null) "" else from.title() + " → ") + item?.title().orEmpty(),
                                        style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    if (path.isEmpty()) Text(stringResource(ChatSessionRes.string.repair_step), color = MaterialTheme.colorScheme.error)
                                    else if (chat != null) {
                                        Text(stringResource(ChatSessionRes.string.message_span, visit.start + 1, visit.start + chat.messages.size),
                                            style = MaterialTheme.typography.bodySmall)
                                        if (visit.hold) Text(stringResource(ChatSessionRes.string.hold_reply))
                                        if (answered + (if (visit.hold) 1 else 0) < questions) {
                                            Text(stringResource(ChatSessionRes.string.reply_count, answered, questions),
                                                style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                                        }
                                        if (answered > 0) {
                                            val answers = visit.replies.keys.sorted().joinToString(" / ") { position ->
                                                val prompt = chat.messages[position] as ReplyOptions
                                                prompt.options[visit.replies.getValue(position)]
                                            }
                                            Text("↳ $answers", style = MaterialTheme.typography.labelLarge,
                                                maxLines = 2, overflow = TextOverflow.Ellipsis)
                                        }
                                    } else Text(stringResource(if (card.step.through && from != null) ChatSessionRes.string.move_through
                                        else ChatSessionRes.string.move_jump), style = MaterialTheme.typography.bodySmall)
                                }
                                EditorAction(MyIconPack.Edit, stringResource(ChatSessionRes.string.btn_edit)) {
                                    editing = Editing(index, card.step.open)
                                }
                                EditorAction(MyIconPack.Delete, stringResource(ChatSessionRes.string.btn_delete)) {
                                    commit(cards.filterNot { it.id == card.id })
                                }
                            }
                            if (chat != null && (index < rows.lastIndex || card.step.back)) {
                                Text(stringResource(ChatSessionRes.string.after_chat), Modifier.padding(start = 16.dp, bottom = 8.dp),
                                    style = MaterialTheme.typography.labelMedium)
                            }
                        }
                    }
                }
            }
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(stringResource(ChatSessionRes.string.play_speed), style = MaterialTheme.typography.labelMedium)
            SpeedSlider(speed, onSpeed, Modifier.weight(1f).padding(start = 12.dp))
        }
        if (missing >= 0) TextButton(onClick = { editing = Editing(missing, true, findReply = true) }) {
            Text(if (blocked >= 0) stringResource(ChatSessionRes.string.blocked_step, blocked + 1)
                else stringResource(ChatSessionRes.string.pending_step, missing + 1))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { preview = true }, enabled = valid && blocked < 0, modifier = Modifier.weight(1f)) {
                Text(stringResource(ChatSessionRes.string.script_preview))
            }
            Button(onClick = { exporting = true }, enabled = valid && missing < 0, modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(horizontal = 6.dp)) {
                Text(stringResource(ChatSessionRes.string.render_video))
            }
        }
    }
    editing?.let { action ->
        val original = cards.getOrNull(action.index)
        fun close() { editing = null; firstSelection = null }
        fun save(step: PlaybackStep) {
            if (original == null) append(listOf(step))
            else commit(cards.toMutableList().apply { set(action.index, original.copy(step = step)) })
            close()
        }
        if (action.open) ChatStepEditor(feed, original?.step, firstSelection, action.index >= cards.lastIndex, action.findReply,
            ::close, ::save, onAll = {
                append(feed.items.filter { it.session.messages.isNotEmpty() }.map { PlaybackStep(it.session.sessionID) })
                close()
            })
        else MoveStepEditor(feed, original?.step, ::close, ::save)
    }
    if (exporting) AlertDialog(onDismissRequest = { exporting = false },
        title = { Text(stringResource(ChatSessionRes.string.export_mov)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) {
            ResolutionPicker(size) { size = it }
            Text(stringResource(ChatSessionRes.string.video_hint))
        } },
        dismissButton = { TextButton(onClick = { exporting = false }) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
        confirmButton = { Button(enabled = size.valid, onClick = {
            render(MediaRequest(session, true, speed, visits.movieReplies(), feed = feed, visits = visits, resolution = size))
        }) { Text(stringResource(ChatSessionRes.string.render_video)) } })
}

@Composable
internal fun EditorWindow(dismiss: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    Dialog(dismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.safeDrawingPadding().widthIn(max = 600.dp).fillMaxWidth().fillMaxHeight(.96f),
            shape = MaterialTheme.shapes.extraLarge) {
            Column(Modifier.padding(16.dp), content = content)
        }
    }
}

@Composable
private fun StepFiles(feed: Feed, steps: List<PlaybackStep>, resolver: StepResolver, load: (List<PlaybackStep>) -> Unit) {
    val scope = rememberCoroutineScope()
    var failed by remember { mutableStateOf(false) }
    var imported by remember { mutableStateOf<List<PlaybackStep>?>(null) }
    fun process(block: suspend () -> Unit) {
        scope.launch(start = CoroutineStart.UNDISPATCHED) {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { failed = true }
        }
    }
    val picker = rememberFilePickerLauncher(type = FileKitType.File(listOf("json"))) { file ->
        if (file != null) process {
            require(file.size() <= 1024 * 1024)
            val next = PimListFile.decodeSteps(feed, file.readBytes())
            require(next.isNotEmpty() && next.all { resolver.visits(it).isNotEmpty() })
            imported = next
        }
    }
    EditorAction(MyIconPack.Import, stringResource(ChatSessionRes.string.steps_import)) { picker.launch() }
    EditorAction(MyIconPack.Export, stringResource(ChatSessionRes.string.steps_export), enabled = steps.isNotEmpty()) {
        process { saveSessionFile(PimListFile.encodeSteps(feed, steps), safeName(feed.name) + "-steps", "json") }
    }
    if (failed) AlertDialog(onDismissRequest = { failed = false },
        text = { Text(stringResource(ChatSessionRes.string.steps_file_error)) },
        confirmButton = { TextButton(onClick = { failed = false }) { Text(stringResource(ChatSessionRes.string.feed_back)) } })
    imported?.let { next ->
        AlertDialog(onDismissRequest = { imported = null },
            text = { Text(stringResource(ChatSessionRes.string.steps_replace, next.size)) },
            dismissButton = { TextButton(onClick = { imported = null }) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
            confirmButton = { TextButton(onClick = { load(next); imported = null }) { Text(stringResource(ChatSessionRes.string.btn_import)) } })
    }
}
