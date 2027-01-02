package com.yuri.persona_im_maker.chat.session.editor

import androidx.lifecycle.viewModelScope
import com.russhwolf.settings.ExperimentalSettingsApi
import com.russhwolf.settings.Settings
import com.yuri.im.json.JsonSerialUtil
import com.yuri.im.schema.*
import com.yuri.persona.im.task.state.*
import com.yuri.persona.mvi.*
import com.yuri.persona_im_maker.chat.session.*
import kotlinx.coroutines.launch
import kotlinx.serialization.ExperimentalSerializationApi
import org.jetbrains.compose.resources.getString
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid

data class ChatSessionEntry(
    val id: Int,
    val chatMessage: ChatMessage,
)

@OptIn(ExperimentalUuidApi::class)
data class SnackbarMessage(
    val message: String,
    val id: String = Uuid.random().toHexString(),
)


data class ChatSessionEditorViewState(
    val id: String,
    val name: String,
    val initializing: Boolean = false,
    val linkedId: String? = null,
    val backgroundParticle: BackgroundParticle = BackgroundParticle.NONE,
    val entries: List<ChatSessionEntry> = emptyList(),
    val favoriteSenders: List<MessageSender> = emptyList(),
    val snackbarMessage: SnackbarMessage? = null,
    val images: Map<String, ImageAsset> = emptyMap(),
) : ViewState

internal fun ChatSessionEditorViewState.toSession() =
    ChatSession(id, name, entries.map { it.chatMessage }, backgroundParticle, images)

internal fun ChatSession.editorState() = ChatSessionEditorViewState(
    id = sessionID, name = alias, backgroundParticle = backgroundParticle, images = images,
    entries = messages.mapIndexed { index, message -> ChatSessionEntry(index, message) },
)

sealed interface ChatSessionEditorViewEvent : ViewEvent {
    data class UpdateInitializing(
        val initializing: Boolean
    ) : ChatSessionEditorViewEvent

    data class UpdateEntries(
        val entries: List<ChatSessionEntry>,
        val images: Map<String, ImageAsset>,
    ) : ChatSessionEditorViewEvent

    data class UpdateName(
        val name: String
    ) : ChatSessionEditorViewEvent

    data class UpdateBackgroundParticle(
        val backgroundParticle: BackgroundParticle
    ) : ChatSessionEditorViewEvent

    data class UpdateFavoriteSenders(
        val senders: List<MessageSender>
    ) : ChatSessionEditorViewEvent

    data class UpdateSnackbar(
        val message: SnackbarMessage?
    ) : ChatSessionEditorViewEvent

    data object Unlink : ChatSessionEditorViewEvent

    data class ReplaceSession(val session: ChatSession, val entries: List<ChatSessionEntry>, val linking: Boolean) : ChatSessionEditorViewEvent

}

sealed interface ChatSessionEditorUIEvent : UIEvent {

    data class UpdateName(
        val name: String
    ) : ChatSessionEditorUIEvent

    data class AddEntry(
        val chatMessage: ChatMessage,
        val image: ImageAsset? = null,
    ) : ChatSessionEditorUIEvent

    data class ModifyEntry(
        val id: Int,
        val chatMessage: ChatMessage,
        val image: ImageAsset? = null,
    ) : ChatSessionEditorUIEvent

    data class DeleteEntry(
        val id: Int
    ) : ChatSessionEditorUIEvent

    data class MoveEntry(
        val id: Int,
        val targetId: Int
    ) : ChatSessionEditorUIEvent

    data class Append(val messages: List<ChatMessage>) : ChatSessionEditorUIEvent

    data class UpdateFavoriteSender(val senders: List<MessageSender>) : ChatSessionEditorUIEvent

    data object ClearSnackbar : ChatSessionEditorUIEvent

    data class UpdateBackgroundParticle(
        val backgroundParticle: BackgroundParticle
    ) : ChatSessionEditorUIEvent

    data object DeleteAll : ChatSessionEditorUIEvent
}

private val myReducer = Reducer<ChatSessionEditorViewState, ChatSessionEditorViewEvent> { previousState, event ->
    when (event) {
        is ChatSessionEditorViewEvent.UpdateInitializing -> {
            previousState.copy(initializing = event.initializing)
        }

        is ChatSessionEditorViewEvent.UpdateEntries -> {
            previousState.copy(entries = event.entries, images = event.images)
        }

        is ChatSessionEditorViewEvent.UpdateName -> {
            previousState.copy(name = event.name)
        }

        is ChatSessionEditorViewEvent.UpdateFavoriteSenders -> {
            previousState.copy(favoriteSenders = event.senders)
        }

        is ChatSessionEditorViewEvent.UpdateSnackbar -> {
            previousState.copy(snackbarMessage = event.message)
        }

        ChatSessionEditorViewEvent.Unlink -> ChatSessionEditorViewState(
            id = previousState.id, name = "", favoriteSenders = previousState.favoriteSenders,
        )

        is ChatSessionEditorViewEvent.ReplaceSession -> previousState.copy(
            linkedId = if (event.linking) event.session.sessionID else previousState.linkedId,
            name = event.session.alias,
            backgroundParticle = event.session.backgroundParticle,
            entries = event.entries,
            images = event.session.images,
        )

        is ChatSessionEditorViewEvent.UpdateBackgroundParticle -> {
            previousState.copy(backgroundParticle = event.backgroundParticle)
        }
    }
}

@OptIn(ExperimentalUuidApi::class)
class ChatSessionEditorViewModel(
    private val settings: Settings,
    private val chatSessionRepo: ChatSessionRepo,
    private val currentSessionID: String? = null,
    initialState: ChatSessionEditorViewState = ChatSessionEditorViewState(
        id = currentSessionID ?: Uuid.random().toHexString(), name = "", initializing = currentSessionID != null,
    ),
    reducer: Reducer<ChatSessionEditorViewState, ChatSessionEditorViewEvent> = myReducer
) : BaseViewModel<ChatSessionEditorViewState, ChatSessionEditorViewEvent, ChatSessionEditorUIEvent>(
    initialState,
    reducer
) {
    override suspend fun initialDataLoad() {
        initChatSession()
    }

    @OptIn(ExperimentalSerializationApi::class, ExperimentalSettingsApi::class)
    internal fun refreshFavoriteSenders() {
        val favoriteSendersJsonString = settings.getStringOrNull(key = FAVORITE_SENDERS_KEY)

        val favoriteSenders = when (favoriteSendersJsonString) {
            null -> defaultFavoriteSenders
            else -> runCatching {
                JsonSerialUtil.fromJsonToMessageSenderList(favoriteSendersJsonString).take(MAX_FAVORITE_SENDERS)
            }.getOrElse { defaultFavoriteSenders }
        }

        sendEvent(
            ChatSessionEditorViewEvent.UpdateFavoriteSenders(favoriteSenders)
        )
    }

    private suspend fun initChatSession() {
        if (currentSessionID == null) {
            return
        }

        when (val chatSessionResp = chatSessionRepo.get(currentSessionID)) {
            is DataOf -> {
                replaceSession(chatSessionResp.data)
                sendEvent(
                    ChatSessionEditorViewEvent.UpdateBackgroundParticle(chatSessionResp.data.backgroundParticle)
                )
                sendEvent(ChatSessionEditorViewEvent.UpdateName(chatSessionResp.data.alias))

                sendEvent(ChatSessionEditorViewEvent.UpdateInitializing(false))
            }

            else -> {
                // TODO: 处理错误和加载动画
            }
        }
    }

    private fun ChatSession.mapToChatSessionEntryList(): List<ChatSessionEntry> {
        return messages.map { it.mapToChatSessionEntry() }
    }

    private fun ChatMessage.mapToChatSessionEntry(): ChatSessionEntry {
        return ChatSessionEntry(
            id = entryID++,
            chatMessage = this,
        )
    }

    internal val history = MessageHistory()
    private var entryID = (initialState.entries.maxOfOrNull { it.id } ?: -1) + 1

    private fun snapshot() = ChatSessionEditorViewEvent.UpdateEntries(currentState.entries, currentState.images)

    private fun commit(edit: ChatSessionEditorViewEvent.UpdateEntries, move: Boolean = false) {
        history.record(snapshot(), edit, move)
        sendEvent(edit)
    }

    internal fun restoreMessages(redo: Boolean): Int? {
        val current = snapshot()
        val next = history.restore(current, redo) ?: return null
        val changed = next.entries.indices.firstOrNull { next.entries[it] != current.entries.getOrNull(it) }
            ?: next.entries.lastIndex.takeIf { it >= 0 }
        sendEvent(next)
        return changed
    }

    private fun updateEntries(entries: List<ChatSessionEntry>, image: ImageAsset? = null) {
        val resources = currentState.images
        if (image == null && resources.isEmpty()) {
            commit(ChatSessionEditorViewEvent.UpdateEntries(entries, resources))
            return
        }
        val existing = image?.let { asset -> resources.values.firstOrNull {
            it.mimeType == asset.mimeType && it.width == asset.width && it.height == asset.height && it.bytes.contentEquals(asset.bytes)
        } }
        val content = if (existing == null || existing.id == image.id) entries else entries.map { entry ->
            val message = entry.chatMessage
            if (message is ImageMessage && message.imageId == image.id)
                entry.copy(chatMessage = message.copy(imageId = existing.id)) else entry
        }
        val available = if (image != null && existing == null) resources + (image.id to image) else resources
        val used = content.mapNotNullTo(mutableSetOf()) { (it.chatMessage as? ImageMessage)?.imageId }
        val referenced = if (available.keys == used) available else available.filterKeys { it in used }
        if (referenced.size > ImageAsset.MAX_RESOURCES || referenced.values.sumOf { it.bytes.size.toLong() } > ImageAsset.MAX_SESSION_BYTES) {
            viewModelScope.launch { toast(getString(ChatSessionRes.string.image_session_limit)) }
            return
        }
        commit(ChatSessionEditorViewEvent.UpdateEntries(content, referenced))
    }

    internal fun unlink() {
        history.clear()
        sendEvent(ChatSessionEditorViewEvent.Unlink)
    }

    fun replaceSession(session: ChatSession, linking: Boolean = false): List<ChatSessionEntry> {
        history.clear()
        val entries = session.mapToChatSessionEntryList()
        sendEvent(ChatSessionEditorViewEvent.ReplaceSession(session, entries, linking))
        return entries
    }

    fun showFileResult(message: String) = toast(message)

    fun buildChatSession(): ChatSession = currentState.toSession()

    suspend fun saveForPlayback() = chatSessionRepo.add(buildChatSession())

    @OptIn(ExperimentalSerializationApi::class, ExperimentalSettingsApi::class)
    private fun updateFavoriteSenders(senders: List<MessageSender>) {
        sendEvent(
            ChatSessionEditorViewEvent.UpdateFavoriteSenders(senders)
        )

        settings.putString(
            key = FAVORITE_SENDERS_KEY,
            value = JsonSerialUtil.messageSenderListToJson(senders)
        )
    }

    private fun toast(message: String?) {
        sendEvent(
            ChatSessionEditorViewEvent.UpdateSnackbar(
                when (message) {
                    null -> null
                    else -> SnackbarMessage(message)
                }
            )
        )
    }

    override fun sendUIEvent(event: ChatSessionEditorUIEvent) {
        when (event) {
            is ChatSessionEditorUIEvent.UpdateName -> {
                sendEvent(
                    ChatSessionEditorViewEvent.UpdateName(event.name)
                )
            }

            is ChatSessionEditorUIEvent.AddEntry -> {
                updateEntries(
                    currentState.entries + ChatSessionEntry(
                        id = entryID++,
                        chatMessage = event.chatMessage
                    ),
                    event.image,
                )
            }

            is ChatSessionEditorUIEvent.DeleteEntry -> {
                updateEntries(
                    currentState.entries.filterNot { it.id == event.id }
                )
            }

            is ChatSessionEditorUIEvent.ModifyEntry -> {
                updateEntries(
                    currentState.entries.map {
                        if (it.id == event.id) {
                            it.copy(
                                chatMessage = event.chatMessage
                            )
                        } else {
                            it
                        }
                    },
                    event.image,
                )
            }

            is ChatSessionEditorUIEvent.MoveEntry -> {
                val current = currentState
                val reordered = current.entries.moveEntry(event.id, event.targetId)
                if (reordered !== current.entries) {
                    commit(ChatSessionEditorViewEvent.UpdateEntries(reordered, current.images), move = true)
                }
            }

            is ChatSessionEditorUIEvent.Append -> commit(
                ChatSessionEditorViewEvent.UpdateEntries(
                    currentState.entries + event.messages.map { it.mapToChatSessionEntry() }, currentState.images
                )
            )
            is ChatSessionEditorUIEvent.UpdateFavoriteSender -> {
                updateFavoriteSenders(event.senders)
            }

            ChatSessionEditorUIEvent.ClearSnackbar -> {
                toast(null)
            }

            is ChatSessionEditorUIEvent.UpdateBackgroundParticle -> {
                sendEvent(
                    ChatSessionEditorViewEvent.UpdateBackgroundParticle(event.backgroundParticle)
                )
            }

            ChatSessionEditorUIEvent.DeleteAll -> {
                updateEntries(emptyList())
            }
        }
    }

    companion object {
        private const val TAG = "ChatSessionEditorViewModel"
        private const val FAVORITE_SENDERS_KEY = "favorite_senders"

        private val defaultFavoriteSenders = listOf(
            MessageSenderSelf,
            StandardMessageSender.SENDER_ANN,
            StandardMessageSender.SENDER_RYUJI,
            StandardMessageSender.SENDER_MAKOTO
        )
        const val MAX_FAVORITE_SENDERS = 4
    }
}

/** A drag event may outlive a previous reorder or deletion. Resolve both keys against the current list. */
internal fun List<ChatSessionEntry>.moveEntry(id: Int, targetId: Int): List<ChatSessionEntry> {
    if (id == targetId) return this
    val from = indexOfFirst { it.id == id }
    val to = indexOfFirst { it.id == targetId }
    if (from < 0 || to < 0) return this
    return toMutableList().apply { add(to, removeAt(from)) }
}
