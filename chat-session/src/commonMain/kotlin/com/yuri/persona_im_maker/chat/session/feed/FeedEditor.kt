package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.json.PimListFile
import com.yuri.im.json.PimSessionFile
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.*
import com.yuri.persona_im_maker.chat.session.editor.ui.*
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.uuid.Uuid

private fun ChatSession.asItem() = FeedItem(
    copy(sessionID = Uuid.random().toHexString()),
    messages.lastOrNull { !it.fromSelf }?.sender ?: StandardMessageSender.SENDER_RYUJI,
)

internal fun Feed.exportSession(full: Boolean) = ChatSession(
    "feed", name.ifBlank { "Feed" }, if (full) items.flatMap { it.session.messages } else emptyList(), background,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedEditor(
    feed: Feed,
    current: ChatSession?,
    project: Draft<*>,
    update: (Feed) -> Unit,
    edit: (Int) -> Unit,
    play: () -> Unit,
    back: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    val exports = remember { EditorExports() }
    val list = rememberLazyListState()
    var draft by remember { mutableStateOf<FeedItem?>(null) }
    var remove by remember { mutableStateOf<FeedItem?>(null) }
    var replace by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    fun notify(message: String) { scope.launch { snackbar.showSnackbar(message) } }
    fun process(block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notify(getString(ChatSessionRes.string.media_failed, e.message.orEmpty()))
            } finally {
                busy = false
            }
        }
    }
    fun append(row: FeedItem) {
        update(feed.copy(items = feed.items + row))
        scope.launch { list.scrollToItem(feed.items.size) }
    }
    val chatPicker = rememberFilePickerLauncher(type = FileKitType.File(listOf("pim"))) { file ->
        if (file != null) process {
            val chat = withContext(Dispatchers.Default) {
                require(file.size() <= PimSessionFile.MAX_BYTES) { "Session exceeds 100 MB" }
                PimSessionFile.decode(file.readBytes()).prepareImportedImages()
            }
            append(chat.asItem())
        }
    }
    val feedPicker = rememberFilePickerLauncher(type = FileKitType.File(listOf("piml"))) { file ->
        if (file != null) process {
            val imported = withContext(Dispatchers.Default) {
                require(file.size() <= PimSessionFile.MAX_BYTES) { "Feed exceeds 100 MB" }
                val parsed = PimListFile.decode(file.readBytes())
                require(parsed.items.none { it.sender is CustomMessageSender }) { "Unsupported custom avatar" }
                val ids = mutableSetOf<String>()
                parsed.copy(items = parsed.items.map { item ->
                    val chat = item.session.prepareImportedImages()
                    val unique = if (ids.add(chat.sessionID)) chat else chat.copy(sessionID = Uuid.random().toHexString())
                    item.copy(session = unique)
                })
            }
            update(imported)
            list.scrollToItem(0)
        }
    }
    val reorder = rememberReorderableLazyListState(list) { from, to ->
        val rows = feed.items.toMutableList()
        val start = rows.indexOfFirst { it.session.sessionID == from.key }
        val end = rows.indexOfFirst { it.session.sessionID == to.key }
        if (start >= 0 && end >= 0) {
            rows.add(end, rows.removeAt(start))
            update(feed.copy(items = rows))
        }
    }
    val populated = feed.items.isNotEmpty()
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(
                title = { Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = back) { Text(stringResource(ChatSessionRes.string.home_back)) }
                    DraftButton(project)
                } },
                actions = {
                    IconButton(enabled = populated, onClick = play) {
                        Icon(MyIconPack.Play, stringResource(ChatSessionRes.string.feed_play))
                    }
                    IconButton(onClick = {
                        val previous = feed.items.lastOrNull()
                        val blank = ChatSession("", "", emptyList(), BackgroundParticle.NONE).asItem()
                        draft = if (previous == null) blank else blank.copy(
                            month = previous.month, day = previous.day, weekday = previous.weekday,
                        )
                    }) { Icon(MyIconPack.Add, stringResource(ChatSessionRes.string.feed_add)) }
                    MoreMenuActions(buildList {
                        if (current != null) add(MoreMenuAction.Action(ChatSessionRes.string.feed_copy) { append(current.asItem()) })
                        add(MoreMenuAction.Action(ChatSessionRes.string.feed_load_chat) { chatPicker.launch() })
                        add(MoreMenuAction.Action(ChatSessionRes.string.feed_load) {
                            if (populated) replace = true else feedPicker.launch()
                        })
                        add(MoreMenuAction.Action(ChatSessionRes.string.feed_save) {
                            process {
                                val bytes = withContext(Dispatchers.Default) { PimListFile.encode(feed) }
                                exports.save(bytes, feed.name.ifBlank { "Feed" }, "piml")
                            }
                        })
                        if (populated) {
                            add(MoreMenuAction.HorizontalDivider)
                            add(MoreMenuAction.Action(ChatSessionRes.string.feed_image) {
                                exports.rendering = MediaRequest(feed.exportSession(false), false, 1f, feed = feed)
                            })
                            add(MoreMenuAction.Action(ChatSessionRes.string.feed_movie) {
                                exports.video(feed.exportSession(false), feed)
                            })
                            add(MoreMenuAction.Action(ChatSessionRes.string.feed_full) {
                                exports.video(feed.exportSession(true), feed, full = true)
                            })
                        }
                    })
                }
            )
        },
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 12.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(feed.name, { update(feed.copy(name = it)) }, Modifier.weight(1f), singleLine = true,
                    label = { Text(stringResource(ChatSessionRes.string.feed_name)) })
                BackgroundParticleSelector(Modifier.weight(1f), feed.background) { update(feed.copy(background = it)) }
            }
            if (!populated) {
                Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(stringResource(ChatSessionRes.string.feed_empty), style = MaterialTheme.typography.bodyMedium)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { draft = ChatSession("", "", emptyList(), BackgroundParticle.NONE).asItem() }) {
                        Text(stringResource(ChatSessionRes.string.feed_add))
                    }
                    TextButton(onClick = { feedPicker.launch() }) { Text(stringResource(ChatSessionRes.string.feed_load)) }
                }
            }
            LazyColumn(Modifier.fillMaxSize(), state = list, contentPadding = PaddingValues(vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                itemsIndexed(feed.items, key = { _, item -> item.session.sessionID }) { index, item ->
                    ReorderableItem(reorder, item.session.sessionID) {
                        Card(onClick = { draft = item }) {
                            Row(Modifier.fillMaxWidth().padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                DraggableIndicator(this@ReorderableItem)
                                SenderImage(item.sender)
                                Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                                    Text("${item.month}/${item.day}  ${item.weekday}  ·  ${statusTitle(item.status)}",
                                        style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                    Text(item.previewText(), maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(item.session.alias.ifBlank { ResourceUtil.getSenderStringResource(item.sender) },
                                        style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                                IconButton(onClick = { edit(index) }) {
                                    Icon(MyIconPack.Edit, stringResource(ChatSessionRes.string.feed_chat))
                                }
                                IconButton(onClick = { remove = item }) {
                                    Icon(MyIconPack.Delete, stringResource(ChatSessionRes.string.btn_delete))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    draft?.let { row ->
        val index = feed.items.indexOfFirst { it.session.sessionID == row.session.sessionID }
        EditFeedItem(row, index < 0, { draft = null }) { changed ->
            draft = null
            if (index < 0) {
                append(changed)
                edit(feed.items.size)
            } else {
                update(feed.copy(items = feed.items.toMutableList().apply { set(index, changed) }))
            }
        }
    }
    if (replace || remove != null) {
        fun dismiss() { replace = false; remove = null }
        AlertDialog(onDismissRequest = ::dismiss,
            text = { Text(stringResource(if (replace) ChatSessionRes.string.feed_confirm else ChatSessionRes.string.feed_remove)) },
            dismissButton = { TextButton(onClick = ::dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
            confirmButton = {
                TextButton(onClick = {
                    if (replace) feedPicker.launch()
                    else update(feed.copy(items = feed.items.filterNot { it == remove }))
                    dismiss()
                }) { Text(stringResource(if (replace) ChatSessionRes.string.feed_replace else ChatSessionRes.string.btn_delete)) }
            })
    }
    exports.Dialogs(::notify)
    if (busy) FileProgress()
}

@Composable
private fun statusTitle(status: FeedStatus) = if (status == FeedStatus.READ)
    stringResource(ChatSessionRes.string.feed_read) else status.name

@Composable
private fun EditFeedItem(item: FeedItem, adding: Boolean, dismiss: () -> Unit, save: (FeedItem) -> Unit) {
    var draft by remember { mutableStateOf(item) }
    var month by remember { mutableStateOf(item.month.toString()) }
    var day by remember { mutableStateOf(item.day.toString()) }
    var picking by remember { mutableStateOf(false) }
    val valid = FeedItem.validDate(month.toIntOrNull() ?: 0, day.toIntOrNull() ?: 0)
    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text(stringResource(if (adding) ChatSessionRes.string.feed_add else ChatSessionRes.string.btn_edit)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth().clickable { picking = true }, verticalAlignment = Alignment.CenterVertically) {
                    SenderImage(draft.sender)
                    Text(ResourceUtil.getSenderStringResource(draft.sender), Modifier.weight(1f).padding(start = 8.dp))
                    Text(stringResource(ChatSessionRes.string.script_roles), color = MaterialTheme.colorScheme.primary)
                }
                OutlinedTextField(draft.summary, { draft = draft.copy(summary = it) }, Modifier.fillMaxWidth(), singleLine = true,
                    label = { Text(stringResource(ChatSessionRes.string.feed_summary)) })
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val keyboard = KeyboardOptions(keyboardType = KeyboardType.Number)
                    OutlinedTextField(month, { month = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f),
                        keyboardOptions = keyboard, singleLine = true, isError = !valid,
                        label = { Text(stringResource(ChatSessionRes.string.feed_month)) })
                    OutlinedTextField(day, { day = it.filter(Char::isDigit).take(2) }, Modifier.weight(1f),
                        keyboardOptions = keyboard, singleLine = true, isError = !valid,
                        label = { Text(stringResource(ChatSessionRes.string.feed_day)) })
                    var expanded by remember { mutableStateOf(false) }
                    Box {
                        OutlinedButton(onClick = { expanded = true }) { Text(draft.weekday.name) }
                        DropdownMenu(expanded, { expanded = false }) {
                            Weekday.entries.forEach { weekday ->
                                DropdownMenuItem({ Text(weekday.name) }, {
                                    draft = draft.copy(weekday = weekday)
                                    expanded = false
                                })
                            }
                        }
                    }
                }
                Text(stringResource(ChatSessionRes.string.feed_status))
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    FeedStatus.entries.forEach { status ->
                        FilterChip(draft.status == status, { draft = draft.copy(status = status) }, { Text(statusTitle(status)) })
                    }
                }
            }
        },
        dismissButton = { TextButton(onClick = dismiss) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } },
        confirmButton = {
            TextButton(enabled = valid, onClick = { save(draft.copy(month = month.toInt(), day = day.toInt())) }) {
                Text(stringResource(if (adding) ChatSessionRes.string.feed_chat else ChatSessionRes.string.btn_save))
            }
        }
    )
    if (picking) {
        val (labels, names) = senderDirectory(allSenders)
        SenderSearch(labels, names, { picking = false }) {
            draft = draft.copy(sender = it)
            picking = false
        }
    }
}
