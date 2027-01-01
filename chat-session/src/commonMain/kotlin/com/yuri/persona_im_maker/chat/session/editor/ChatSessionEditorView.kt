package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yuri.im.schema.BackgroundParticle
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.BuildInCustomMessageSender
import com.yuri.im.schema.MessageSenderSelf
import com.yuri.im.schema.MessageSender
import com.yuri.im.schema.StandardMessageSender
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.persona.im.task.state.*
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.ui.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.CancellationException
import io.github.vinceglb.filekit.dialogs.FileKitType
import io.github.vinceglb.filekit.dialogs.compose.rememberFilePickerLauncher
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.size
import com.yuri.im.json.PimSessionFile
import com.yuri.im.schema.ImageAsset
import com.yuri.im.ui.resource.utils.prepareImage
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun ChatSessionEditorView(
    model: ChatSessionEditorViewModel,
    draft: Draft<*>,
    preferred: MessageSender? = null,
    navToPlay: (id: String, layout: PlaybackLayout, startIndex: Int) -> Unit,
    back: () -> Unit,
    openFeed: (() -> Unit)? = null,
) {
    val coroutineScope = rememberCoroutineScope()
    val state by model.state.collectAsStateWithLifecycle()
    val speaker = defaultSpeaker(preferred)
    val favorites = remember(speaker, state.favoriteSenders) {
        if (speaker == MessageSenderSelf) state.favoriteSenders
        else (listOf(speaker) + state.favoriteSenders).distinct()
    }
    // The standalone and linked editors share favorites but have different view models.
    LaunchedEffect(model) { model.refreshFavoriteSenders() }
    var isManagementMode by remember {
        mutableStateOf(false)
    }

    var dialogState: ChatMessageEditScreenState by remember {
        mutableStateOf(ChatMessageEditScreenState.None)
    }

    var favoriteSenderEditDialogState: FavoriteSenderEditDialogState by remember {
        mutableStateOf(FavoriteSenderEditDialogState.None)
    }

    var fileBusy by remember { mutableStateOf(false) }
    val exports = remember { EditorExports() }
    var quick by remember { mutableStateOf(false) }
    fun play(layout: PlaybackLayout, index: Int) {
        if (index !in state.entries.indices) return
        coroutineScope.launch {
            when (val saved = model.saveForPlayback()) {
                is DataOf -> navToPlay(state.id, layout, index)
                is ErrorOf -> model.showFileResult(saved.error.message.orEmpty())
            }
        }
    }
    val filePicker = rememberFilePickerLauncher(type = FileKitType.File(listOf("pim"))) { file ->
        if (file != null && !fileBusy) coroutineScope.launch {
            fileBusy = true
            try {
                val session = withContext(Dispatchers.Default) {
                    require(file.size() <= PimSessionFile.MAX_BYTES) { "Session exceeds 100 MB" }
                    val parsed = PimSessionFile.decode(file.readBytes())
                    parsed.prepareImportedImages()
                }
                model.replaceSession(session)
                model.showFileResult(getString(ChatSessionRes.string.import_session_success))
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { model.showFileResult(getString(ChatSessionRes.string.file_import_failed, e.message ?: "")) }
            finally { fileBusy = false }
        }
    }
    val exportSession: () -> Unit = {
        if (!fileBusy && exports.exportBytes == null) coroutineScope.launch {
            fileBusy = true
            try {
                val session = model.buildChatSession()
                val bytes = withContext(Dispatchers.Default) { PimSessionFile.encode(session) }
                exports.save(bytes, session.alias, "pim")
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) { model.showFileResult(getString(ChatSessionRes.string.media_failed, e.message ?: "")) }
            finally { fileBusy = false }
        }
    }

    val entriesLazyListState = rememberLazyListState()
    val fabVisible by remember {
        derivedStateOf {
            !isManagementMode && (entriesLazyListState.firstVisibleItemIndex == 0 || entriesLazyListState.canScrollForward)
        }
    }

    val focusRequester = remember { FocusRequester() }

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(state.snackbarMessage) {
        state.snackbarMessage?.let {
            snackbarHostState.showSnackbar(it.message)
            model.sendUIEvent(ChatSessionEditorUIEvent.ClearSnackbar)
        }
    }

    if (state.initializing) {
        ContainedLoadingIndicator(modifier = Modifier.fillMaxSize(0.8f))
    } else {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = {},
                    navigationIcon = {
                        if (openFeed == null) EditorAction(MyIconPack.Back, stringResource(ChatSessionRes.string.feed_done), onClick = back)
                        else EditorAction(MyIconPack.Home, stringResource(ChatSessionRes.string.home_back), onClick = back)
                    },
                    actions = {
                        ChatSessionEditorMenuActions(
                            rowScope = this,
                            speaker = speaker,
                            openFeed = openFeed,
                            isManagementMode = isManagementMode,
                            updateManagementMode = { isManagementMode = it },
                            sendUIEvent = model::sendUIEvent,
                            updateChatMessageEditScreenState = { dialogState = it },
                            importSessionFile = { if (!fileBusy) filePicker.launch() },
                            exportSessionFile = exportSession,
                            onPlay = { play(it, 0) },
                            onPng = { exports.rendering = MediaRequest(model.buildChatSession(), false, 1f) },
                            onVideo = { exports.video(model.buildChatSession()) },
                            saveEnabled = state.entries.isNotEmpty(),
                        )
                    }
                )
            },
            snackbarHost = {
                SnackbarHost(hostState = snackbarHostState)
            },
            floatingActionButton = {
                FloatingActionButton(
                    senders = favorites,
                    fabVisible = fabVisible,
                    focusRequester = focusRequester,
                    onClickManage = {
                        favoriteSenderEditDialogState = FavoriteSenderEditDialogState.Modify(state.favoriteSenders)
                    },
                    onClick = {
                        dialogState = ChatMessageEditScreenState.New(it)
                    }
                )
            }
        ) { paddingValues ->
            ChatSessionEditorContent(
                history = model.history,
                restore = model::restoreMessages,
                paddingValues = paddingValues,
                draft = draft,
                quick = { quick = true },
                playHere = { play(PlaybackLayout.AUTO, state.entries.indexOf(it)) },
                name = state.name,
                backgroundParticle = state.backgroundParticle,
                sendUIEvent = model::sendUIEvent,
                getEntriesLazyListState = { entriesLazyListState },
                entries = state.entries,
                images = state.images,
                isManagementMode = isManagementMode,
                updateChatMessageEditDialogState = { dialogState = it },
            )
        }
    }

    ChatMessageEditScreenWrapper(
        dialogState = dialogState,
        allSenders = (listOf(speaker) + allSenders).distinct(),
        images = state.images,
        closeEntryDialog = { dialogState = ChatMessageEditScreenState.None },
        sendUIEvent = model::sendUIEvent
    )

    FavoriteSenderEditDialog(
        dialogState = favoriteSenderEditDialogState,
        allSenders = allSenders,
        onDismiss = { favoriteSenderEditDialogState = FavoriteSenderEditDialogState.None },
        onUpdate = {
            model.sendUIEvent(ChatSessionEditorUIEvent.UpdateFavoriteSender(it))
        }
    )

    if (quick) QuickScript(speaker, listOf(speaker, MessageSenderSelf) + favorites + allSenders, { quick = false }) {
        val last = state.entries.lastIndex + it.size
        model.sendUIEvent(ChatSessionEditorUIEvent.Append(it))
        quick = false
        coroutineScope.launch {
            snapshotFlow { entriesLazyListState.layoutInfo.totalItemsCount }.first { it > last }
            entriesLazyListState.scrollToItem(last)
        }
    }
    exports.Dialogs(model::showFileResult)

    if (fileBusy) FileProgress()

}

@Composable
private fun ChatSessionEditorMenuActions(
    rowScope: RowScope,
    speaker: MessageSender,
    openFeed: (() -> Unit)?,
    isManagementMode: Boolean,
    updateManagementMode: (Boolean) -> Unit,
    sendUIEvent: (ChatSessionEditorUIEvent) -> Unit,
    updateChatMessageEditScreenState: (ChatMessageEditScreenState) -> Unit,
    importSessionFile: () -> Unit,
    exportSessionFile: () -> Unit,
    saveEnabled: Boolean,
    onPlay: (PlaybackLayout) -> Unit,
    onPng: () -> Unit,
    onVideo: () -> Unit,
) {
    var confirmation by remember { mutableStateOf<StringResource?>(null) }
    confirmation?.let { prompt ->
        val clear = prompt == ChatSessionRes.string.clear_confirm
        AlertDialog(onDismissRequest = { confirmation = null },
            text = { Text(stringResource(prompt)) },
            dismissButton = { TextButton(onClick = { confirmation = null }) {
                Text(stringResource(ChatSessionRes.string.btn_cancel))
            } },
            confirmButton = { TextButton(onClick = {
                confirmation = null
                if (clear) sendUIEvent(ChatSessionEditorUIEvent.DeleteAll) else importSessionFile()
            }) { Text(stringResource(if (clear) ChatSessionRes.string.btn_delete_all else ChatSessionRes.string.btn_import)) } })
    }
    with(rowScope) {
        PlaybackButton(
            enabled = saveEnabled,
            onPlay = onPlay,
        )
        EditorAction(MyIconPack.Add, stringResource(ChatSessionRes.string.btn_new)) {
            updateChatMessageEditScreenState(ChatMessageEditScreenState.New(speaker))
        }
        IconButton(onClick = { updateManagementMode(!isManagementMode) }) {
            Icon(
                if (isManagementMode) MyIconPack.Check else MyIconPack.Reorder,
                contentDescription = if (isManagementMode) stringResource(ChatSessionRes.string.btn_exit_management_mode) else stringResource(
                    ChatSessionRes.string.btn_management_mode
                )
            )
        }

        MoreMenuActions(
            buildList {
                if (openFeed != null) add(MoreMenuAction.Action(ChatSessionRes.string.feed_editor, onClick = openFeed))
                if (saveEnabled) {
                    add(MoreMenuAction.Action(ChatSessionRes.string.export_png, onClick = onPng))
                    add(MoreMenuAction.Action(ChatSessionRes.string.export_mov, onClick = onVideo))
                }
            } + listOf(
                MoreMenuAction.Action(
                    text = ChatSessionRes.string.btn_export,
                    leadingIcon = MyIconPack.Export,
                    onClick = {
                        exportSessionFile()
                    }
                ),
                MoreMenuAction.Action(
                    text = ChatSessionRes.string.btn_import,
                    leadingIcon = MyIconPack.Import,
                    onClick = {
                        if (saveEnabled) confirmation = ChatSessionRes.string.import_confirm else importSessionFile()
                    }
                ),
                MoreMenuAction.HorizontalDivider,
                MoreMenuAction.Action(
                    text = ChatSessionRes.string.btn_delete_all,
                    leadingIcon = MyIconPack.Delete,
                    onClick = {
                        if (saveEnabled) confirmation = ChatSessionRes.string.clear_confirm
                    }
                )
            )
        )
    }
}

@Composable
private fun ChatSessionEditorContent(
    history: MessageHistory,
    restore: (Boolean) -> Int?,
    paddingValues: PaddingValues,
    draft: Draft<*>,
    quick: () -> Unit,
    playHere: (ChatSessionEntry) -> Unit,
    name: String,
    backgroundParticle: BackgroundParticle,
    sendUIEvent: (ChatSessionEditorUIEvent) -> Unit,
    getEntriesLazyListState: () -> LazyListState,
    entries: List<ChatSessionEntry>,
    images: Map<String, ImageAsset>,
    isManagementMode: Boolean,
    updateChatMessageEditDialogState: (ChatMessageEditScreenState) -> Unit,
) {
    var searching by remember { mutableStateOf(false) }
    var editingName by remember { mutableStateOf(false) }
    val keys = remember { FocusRequester() }
    var reveal by remember { mutableStateOf<Int?>(null) }
    fun restoreEdit(redo: Boolean) {
        reveal = restore(redo)
    }
    LaunchedEffect(searching, entries) {
        if (!searching && !editingName) keys.requestFocus()
        val index = reveal ?: return@LaunchedEffect
        reveal = null
        val list = getEntriesLazyListState()
        val item = list.layoutInfo.visibleItemsInfo.find { it.key == entries.getOrNull(index)?.id }
        if (item == null || item.offset < 0 || item.offset + item.size > list.layoutInfo.viewportEndOffset) {
            list.scrollToItem(index)
        }
    }
    Column(
        modifier = Modifier.fillMaxSize().padding(paddingValues).focusRequester(keys)
            .onPreviewKeyEvent { key ->
                if (editingName || searching || (!key.isCtrlPressed && !key.isMetaPressed) || key.isAltPressed ||
                    (key.key != Key.Z && key.key != Key.Y)) return@onPreviewKeyEvent false
                if (key.type == KeyEventType.KeyDown) restoreEdit(key.key == Key.Y || key.isShiftPressed)
                true
            }.focusable()
    ) {
        var selectedId by remember { mutableStateOf<Int?>(null) }
        if (searching) {
            MessageSearch(entries, getEntriesLazyListState(), { selectedId = it }) {
                searching = false
                selectedId = null
            }
        } else {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextField(
                    value = name,
                    onValueChange = { sendUIEvent(ChatSessionEditorUIEvent.UpdateName(it)) },
                    label = { Text(stringResource(ChatSessionRes.string.chat_session_name)) },
                    modifier = Modifier.weight(1f).onFocusChanged { editingName = it.isFocused },
                    singleLine = true
                )
                BackgroundParticleSelector(Modifier.weight(1f), backgroundParticle) {
                    sendUIEvent(ChatSessionEditorUIEvent.UpdateBackgroundParticle(it))
                }
            }
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp)) {
                val wide = maxWidth >= 416.dp
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    if (wide) Text(stringResource(ChatSessionRes.string.list_title_conversations),
                        Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    EditorAction(MyIconPack.Undo, stringResource(ChatSessionRes.string.undo_messages), history.canUndo) { restoreEdit(false) }
                    EditorAction(MyIconPack.Redo, stringResource(ChatSessionRes.string.redo_messages), history.canRedo) { restoreEdit(true) }
                    if (!wide) Spacer(Modifier.weight(1f))
                    EditorAction(MyIconPack.Search, stringResource(ChatSessionRes.string.search_messages),
                        enabled = entries.isNotEmpty()) { searching = true }
                    DraftButton(draft)
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = quick, contentPadding = PaddingValues(horizontal = if (wide) 20.dp else 10.dp)) {
                        Text(stringResource(ChatSessionRes.string.script_title))
                    }
                }
            }
        }
        ChatMessageList(
            onDrag = history::drag,
            selectedId = selectedId,
            onPlay = playHere,
            listState = getEntriesLazyListState,
            entries = entries,
            images = images,
            isManagementMode = isManagementMode,
            onDelete = { sendUIEvent(ChatSessionEditorUIEvent.DeleteEntry(it.id)) },
            onEdit = {
                updateChatMessageEditDialogState(ChatMessageEditScreenState.Modify(it))
            },
            onMove = { id, targetId ->
                sendUIEvent(ChatSessionEditorUIEvent.MoveEntry(id, targetId))
            }
        )
    }
}

sealed interface MoreMenuAction {
    data class Action(
        val text: StringResource,
        val leadingIcon: ImageVector? = null,
        val trailingIcon: ImageVector? = null,
        val onClick: () -> Unit,
    ) : MoreMenuAction

    data object HorizontalDivider : MoreMenuAction
}


@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun MoreMenuActions(menuActionList: List<MoreMenuAction>) {
    var expanded by remember { mutableStateOf(false) }

    Box(modifier = Modifier.wrapContentSize(Alignment.TopStart)) {
        EditorAction(MyIconPack.MoreVert, stringResource(ChatSessionRes.string.more_actions)) { expanded = true }

        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            menuActionList.forEach {
                when (it) {
                    is MoreMenuAction.Action -> {
                        DropdownMenuItem(
                            text = { Text(stringResource(it.text)) },
                            onClick = { expanded = false; it.onClick() },
                            leadingIcon = it.leadingIcon?.run {
                                {
                                    Icon(this, contentDescription = null)
                                }
                            },
                            trailingIcon = it.trailingIcon?.run {
                                {
                                    Icon(this, contentDescription = null)
                                }
                            }
                        )
                    }

                    MoreMenuAction.HorizontalDivider -> HorizontalDivider()
                }
            }
        }
    }
}

internal fun defaultSpeaker(preferred: MessageSender?): MessageSender =
    preferred?.takeUnless { it == StandardMessageSender.SENDER_PHANTOM_THIEVES } ?: MessageSenderSelf

internal val allSenders = buildList {
    add(MessageSenderSelf)
    addAll(StandardMessageSender.entries.filterNot { it == StandardMessageSender.SENDER_UNKNOWN })
    addAll(BuildInCustomMessageSender.entries.filterNot { it == BuildInCustomMessageSender.CUSTOM_SENDER_UNKNOWN })
}

internal fun safeName(alias: String) = alias.map { if (it < ' ' || it in "\\/:*?\"<>|") '_' else it }.joinToString("").trim().take(80).ifBlank { "persona-chat" }

internal suspend fun ChatSession.prepareImportedImages(): ChatSession {
    require(messages.none { it.sender is com.yuri.im.schema.CustomMessageSender }) { "Unsupported custom avatar" }
    return copy(images = images.mapValues { (id, asset) -> prepareImage(id, asset.bytes) })
}
