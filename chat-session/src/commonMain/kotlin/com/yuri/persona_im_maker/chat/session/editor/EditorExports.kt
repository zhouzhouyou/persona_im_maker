package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.Feed
import com.yuri.persona_im_maker.chat.session.*
import com.yuri.persona_im_maker.chat.session.editor.ui.*
import kotlinx.coroutines.*
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.stringResource

internal class EditorExports {
    var exportBytes by mutableStateOf<ByteArray?>(null)
    private var exportFilename by mutableStateOf("")
    private var extension by mutableStateOf("pim")
    private var videoSettings by mutableStateOf<ChatSession?>(null)
    private var choices by mutableStateOf(emptyMap<Int, Int>())
    private var videoSpeed by mutableFloatStateOf(1f)
    private var pendingVideo by mutableStateOf<MediaRequest?>(null)
    var rendering by mutableStateOf<MediaRequest?>(null)
    private var fileBusy by mutableStateOf(false)
    private var feed: Feed? = null
    private var includeChats = false

    fun save(bytes: ByteArray, name: String, type: String) {
        extension = type
        exportFilename = safeName(name)
        exportBytes = bytes
    }

    fun video(session: ChatSession, list: Feed? = null, full: Boolean = false) {
        if (session != previousSession || list != feed) choices = emptyMap()
        previousSession = session
        feed = list
        includeChats = full
        videoSettings = session
    }

    private var previousSession: ChatSession? = null

    @Composable
    fun Dialogs(notify: (String) -> Unit) {
        val coroutineScope = rememberCoroutineScope()
        videoSettings?.let { session ->
            VideoSettings(
                session, videoSpeed, choices,
                feed = feed, includeChats = includeChats,
                onSpeed = { videoSpeed = it },
                onChoice = { index, option -> choices = choices + (index to option) },
                dismiss = { videoSettings = null },
                render = {
                    videoSettings = null
                    extension = "mov"
                    exportFilename = safeName(it.session.alias)
                    pendingVideo = it.copy(feed = feed, includeChats = includeChats)
                },
            )
        }
        rendering?.let { request ->
            MediaExport(request, cancel = { rendering = null }, failed = {
                rendering = null
                notify(it)
            }, videoSaved = {
                rendering = null
                coroutineScope.launch { notify(getString(ChatSessionRes.string.media_saved)) }
            }) {
                rendering = null
                extension = "png"
                exportFilename = safeName(request.session.alias)
                exportBytes = it
            }
        }

        if (exportBytes != null || pendingVideo != null) {
            val bytes = exportBytes
            val video = pendingVideo
            fun dismissSave() {
                exportBytes = null
                pendingVideo = null
            }
            val name = exportFilename.trim().removeSuffix(".$extension").trim()
            val validName = name.isNotEmpty() && name.length <= 80 && name.none { it < ' ' || it in "\\/:*?\"<>|" }
            AlertDialog(
                onDismissRequest = ::dismissSave,
                title = { Text(stringResource(ChatSessionRes.string.media_title)) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = exportFilename,
                            onValueChange = { exportFilename = it },
                            label = { Text(stringResource(ChatSessionRes.string.export_file_name)) },
                            suffix = { Text(".$extension") },
                            singleLine = true,
                            isError = !validName,
                        )
                        Text(stringResource(when {
                            !sessionSaveUsesDownload() -> ChatSessionRes.string.export_save_notice
                            video != null -> ChatSessionRes.string.video_download_notice
                            else -> ChatSessionRes.string.export_download_notice
                        }))
                    }
                },
                dismissButton = { TextButton(onClick = ::dismissSave) { Text(stringResource(ChatSessionRes.string.export_cancel)) } },
                confirmButton = {
                    TextButton(enabled = validName, onClick = {
                        dismissSave()
                        fileBusy = true
                        // Invoke the browser picker in this click's user-activation scope.
                        coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                            try {
                                if (video != null) {
                                    val destination = pickMovieDestination(name)
                                    if (destination != null) rendering = video.copy(destination = destination)
                                } else if (saveSessionFile(checkNotNull(bytes), name, extension)) {
                                    notify(getString(ChatSessionRes.string.media_saved))
                                }
                            } catch (e: CancellationException) { throw e }
                            catch (e: Exception) { notify(getString(ChatSessionRes.string.media_failed, e.message ?: "")) }
                            finally { fileBusy = false }
                        }
                    }) { Text(stringResource(if (sessionSaveUsesDownload()) ChatSessionRes.string.export_download_confirm else ChatSessionRes.string.export_save_confirm)) }
                },
            )
        }

        if (fileBusy) FileProgress()
    }
}

@Composable
internal fun FileProgress() {
    AlertDialog(
        onDismissRequest = {},
        confirmButton = {},
        title = { Text(stringResource(ChatSessionRes.string.session_file_processing)) },
        text = { LinearProgressIndicator(Modifier.fillMaxWidth()) },
    )
}
