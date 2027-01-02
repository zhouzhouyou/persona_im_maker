package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.*
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yuri.im.json.PimListFile
import com.yuri.im.json.PimSessionFile
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEditorViewState
import com.yuri.persona_im_maker.chat.session.feed.FeedPlayback
import com.yuri.persona_im_maker.chat.session.feed.bindLegacySteps
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.Channel

internal interface DraftStore {
    suspend fun read(key: String): ByteArray?
    suspend fun write(key: String, bytes: ByteArray)
}

@Composable
internal expect fun rememberDraftStore(): DraftStore

internal enum class SaveStatus { EMPTY, SAVING, SAVED, FAILED, UNREADABLE }

/** One writer per project. Coalesce rapid edits without interrupting a write in progress. */
internal class Draft<T : Any>(
    private val key: String,
    initial: T,
    private val store: DraftStore,
    private val decode: (ByteArray) -> T,
    private val encode: (T) -> ByteArray,
) {
    var ready by mutableStateOf(false)
        private set
    var value by mutableStateOf(initial)
        private set
    var status by mutableStateOf(SaveStatus.EMPTY)
        private set
    private val changes = Channel<Boolean>(Channel.CONFLATED)

    suspend fun load() {
        try {
            val bytes = store.read(key)
            if (bytes != null) {
                value = withContext(Dispatchers.Default) { decode(bytes) }
                status = SaveStatus.SAVED
            }
        } catch (e: CancellationException) { throw e }
        catch (_: Throwable) { status = SaveStatus.UNREADABLE }
        ready = true
    }

    fun update(next: T) {
        if (next == value) return
        value = next
        if (status != SaveStatus.UNREADABLE) requestWrite(immediate = false)
    }

    fun save() = requestWrite(immediate = true)

    private fun requestWrite(immediate: Boolean) {
        status = SaveStatus.SAVING
        changes.trySend(immediate)
    }

    suspend fun writeChanges() {
        for (change in changes) {
            // Wait for a typing pause, but checkpoint sustained edits once a second.
            // Explicit saves bypass the wait and writes already in progress always finish.
            if (!change) withTimeoutOrNull(1000) {
                while (true) {
                    val immediate = withTimeoutOrNull(200) { changes.receive() } ?: break
                    if (immediate) break
                }
            }
            val snapshot = value
            try {
                val bytes = withContext(Dispatchers.Default) { encode(snapshot) }
                store.write(key, bytes)
                if (snapshot === value) status = SaveStatus.SAVED
            } catch (e: CancellationException) { throw e }
            catch (_: Throwable) { if (snapshot === value) status = SaveStatus.FAILED }
        }
    }
}

// Ignore transient UI changes before rebuilding message lists and linked playback steps.
internal fun sameDraft(a: ChatSessionEditorViewState, b: ChatSessionEditorViewState) =
    a.entries === b.entries && a.images === b.images && a.linkedId == b.linkedId &&
        a.id == b.id && a.name == b.name && a.backgroundParticle == b.backgroundParticle

/** Keep answers bound to the original question and position for this editor visit.
 * Restoring the entry via undo reinstates its choices, including different answers on repeat visits. */
internal class LinkedReplies(
    val id: String, entries: List<ChatSessionEntry>, private val original: List<PlaybackStep>,
) {
    private val prompts = entries.withIndex().filter { it.value.chatMessage is ReplyOptions }
        .associate { it.index to it.value }

    private val hasAnswers = original.any { it.sessionId == id && it.replies.isNotEmpty() }

    fun stepsFor(entries: List<ChatSessionEntry>): List<PlaybackStep> = if (!hasAnswers) original else original.map { step ->
        if (step.sessionId != id || step.replies.isEmpty()) step
        else step.copy(replies = step.replies.filterKeys { position ->
            prompts[position]?.let { it == entries.getOrNull(position) } == true
        })
    }
}

internal fun listDraft(store: DraftStore) = Draft(
    "feed.piml", newYearFeed(), store, { PimListFile.decode(it).bindLegacySteps() }, PimListFile::encode,
)

internal class Projects(store: DraftStore, sample: ChatSession) : ViewModel() {
    val playback = TemporaryMemoryCache()
    val single = Draft("chat.pim", sample, store, PimSessionFile::decode, PimSessionFile::encode)
    val list = listDraft(store)
    var preview by mutableStateOf<FeedPlayback?>(null)
    var linked: LinkedReplies? = null

    init {
        for (draft in listOf(single, list)) viewModelScope.launch {
            draft.load()
            draft.writeChanges()
        }
    }

    fun updateLinked(chat: ChatSession, entries: List<ChatSessionEntry>) {
        val binding = linked ?: return
        val feed = list.value
        val index = feed.items.indexOfFirst { it.session.sessionID == binding.id }
        if (index < 0) return
        val row = feed.items[index]
        val steps = binding.stepsFor(entries)
        list.update(feed.copy(steps = steps, items = feed.items.toMutableList().apply {
            set(index, row.copy(session = chat.copy(sessionID = row.session.sessionID)))
        }))
    }
}
