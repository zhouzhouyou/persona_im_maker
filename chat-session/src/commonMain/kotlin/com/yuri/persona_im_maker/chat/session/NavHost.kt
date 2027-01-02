package com.yuri.persona_im_maker.chat.session

import kotlinx.coroutines.flow.distinctUntilChanged
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.*
import androidx.navigation3.scene.Scene
import androidx.navigation3.scene.SceneStrategy
import androidx.navigation3.scene.SceneStrategyScope
import androidx.navigation3.ui.NavDisplay
import androidx.savedstate.serialization.SavedStateConfiguration
import androidx.window.core.layout.WindowSizeClass
import androidx.window.core.layout.WindowSizeClass.Companion.WIDTH_DP_MEDIUM_LOWER_BOUND
import com.russhwolf.settings.Settings
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.feed.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.key.*
import com.yuri.persona.im.task.state.Cancelled
import com.yuri.persona.im.task.state.DataOf
import com.yuri.persona.im.task.state.ErrorOf
import com.yuri.persona.im.task.state.Idle
import com.yuri.persona.im.task.state.ProgressOf
import com.yuri.persona.im.task.state.TaskState
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEditorView
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEditorViewModel
import com.yuri.persona_im_maker.chat.session.editor.toSession
import com.yuri.persona_im_maker.chat.session.editor.editorState
import com.yuri.persona_im_maker.chat.session.play.ChatSessionView
import kotlinx.serialization.Serializable
import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic

sealed interface ChatSessionNavRoute: NavKey

@Serializable
private data object Home : ChatSessionNavRoute

@Serializable
data object ChatSessionManage : ChatSessionNavRoute

@Serializable
private data class EditFeedChat(val index: Int) : ChatSessionNavRoute

@Serializable
private data object PreviewFeed : ChatSessionNavRoute

@Serializable
private data class PlayFeedChat(val index: Int) : ChatSessionNavRoute

@Serializable
data object ChatSessionCreate : ChatSessionNavRoute

@Serializable
data class ChatSessionEdit(
    val sessionID: String
) : ChatSessionNavRoute



@Serializable
enum class PlaybackLayout { AUTO, FULL_SCREEN }

@Serializable
data class ChatSessionDisplay(
    val sessionID: String,
    val layout: PlaybackLayout = PlaybackLayout.AUTO,
    val startIndex: Int = 0,
) : ChatSessionNavRoute

private val config = SavedStateConfiguration {
    serializersModule = SerializersModule {
        polymorphic(NavKey::class) {
            subclass(Home::class, Home.serializer())
            subclass(EditFeedChat::class, EditFeedChat.serializer())
            subclass(PreviewFeed::class, PreviewFeed.serializer())
            subclass(PlayFeedChat::class, PlayFeedChat.serializer())
            subclass(ChatSessionManage::class, ChatSessionManage.serializer())
            subclass(ChatSessionCreate::class, ChatSessionCreate.serializer())
            subclass(ChatSessionEdit::class, ChatSessionEdit.serializer())
            subclass(ChatSessionDisplay::class, ChatSessionDisplay.serializer())
        }
    }
}

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun ChatSessionNavHost(settings: Settings, sample: ChatSession) {
    val store = rememberDraftStore()
    val projects = viewModel { Projects(store, sample) }
    val chatSessionRepo = projects.playback
    var revision by remember { mutableIntStateOf(0) }
    val backStack = rememberNavBackStack(config, Home)
    SideEffect { chatSessionRepo.retainPlayback(backStack) }
    val feed = projects.list.value
    // Never seed the editor with example messages while the real draft is loading.
    val editor = if (!projects.single.ready) null else viewModel(key = "single-chat") {
        ChatSessionEditorViewModel(settings, chatSessionRepo, initialState = projects.single.value.editorState())
    }
    val linkedEditor = viewModel(key = "feed-chat") { ChatSessionEditorViewModel(settings, chatSessionRepo) }
    LaunchedEffect(editor) {
        editor?.state?.distinctUntilChanged(::sameDraft)?.collect { projects.single.update(it.toSession()) }
    }
    LaunchedEffect(linkedEditor) {
        linkedEditor.state.distinctUntilChanged(::sameDraft).collect {
            if (it.linkedId != null && it.linkedId == projects.linked?.id) projects.updateLinked(it.toSession(), it.entries)
        }
    }
    LaunchedEffect(backStack.lastOrNull(), projects.list.ready) {
        if (backStack.lastOrNull() == ChatSessionManage) {
            projects.preview = null
            projects.linked?.let { binding ->
                // A back action can occur before the collector observes the final edit.
                val last = linkedEditor.state.value
                if (last.linkedId == binding.id) projects.updateLinked(last.toSession(), last.entries)
                linkedEditor.unlink()
            }
            projects.linked = null
        }
        // A restored navigation stack can outlive the in-memory project after process death.
        while ((backStack.lastOrNull() is PlayFeedChat || backStack.lastOrNull() == PreviewFeed) && projects.preview == null) {
            backStack.removeLastOrNull()
        }
        if (projects.list.ready && (backStack.lastOrNull() as? EditFeedChat)?.index?.let { it !in feed.items.indices } == true) {
            backStack.removeLastOrNull()
        }
    }
    val playbackScope = rememberCoroutineScope()
    val density = LocalDensity.current
    fun goBack() {
        if (backStack.size > 1) backStack.removeLastOrNull()
    }
    fun home() {
        while (backStack.size > 1) backStack.removeLastOrNull()
    }
    fun link(index: Int) {
        val session = projects.list.value.items[index].session
        val entries = linkedEditor.replaceSession(session, linking = true)
        projects.linked = LinkedReplies(session.sessionID, entries, projects.list.value.steps)
    }
    val twoPaneStrategy = rememberTwoPaneSceneStrategy<NavKey>(
        allowTwoPane = (backStack.lastOrNull() as? ChatSessionDisplay)?.layout != PlaybackLayout.FULL_SCREEN
    )

    NavDisplay(
        backStack = backStack,
        onBack = ::goBack,
        sceneStrategies = listOf(twoPaneStrategy),
        entryProvider = entryProvider {
            entry<Home> {
                ProjectHome(projects, openFeed = { backStack.add(ChatSessionManage) },
                    openSingle = { backStack.add(ChatSessionEdit(projects.single.value.sessionID)) })
            }
            entry<ChatSessionManage> {
                if (!projects.list.ready) return@entry LinearProgressIndicator()
                FeedEditor(feed, projects.list, update = projects.list::update,
                    edit = { index ->
                        link(index)
                        backStack.add(EditFeedChat(index))
                    },
                    play = {
                        projects.preview = FeedPlayback(feed)
                        backStack.add(PreviewFeed)
                    },
                    back = ::home,
                )
            }

            entry<EditFeedChat>(metadata = TwoPaneScene.twoPane()) { route ->
                if (!projects.list.ready) return@entry LinearProgressIndicator()
                val row = feed.items.getOrNull(route.index) ?: return@entry
                LaunchedEffect(row.session.sessionID) {
                    if (projects.linked?.id != row.session.sessionID) link(route.index)
                }
                ChatSessionEditorView(linkedEditor,
                    preferred = row.sender,
                    draft = projects.list,
                    navToPlay = { id, layout, start ->
                        revision++
                        backStack.addSessionDisplayRoute(id, layout, start)
                    },
                    back = {
                        if (backStack.lastOrNull() is ChatSessionDisplay) goBack()
                        goBack()
                    },
                )
            }

            entry<PreviewFeed> {
                projects.preview?.let { state ->
                    FeedScene(state, Modifier.fillMaxSize(), open = { index ->
                        if (backStack.lastOrNull() == PreviewFeed) {
                            state.open(index, density, playbackScope)
                            backStack.add(PlayFeedChat(index))
                        }
                    }, close = ::goBack)
                }
            }

            entry<PlayFeedChat> { route ->
                projects.preview?.let { state ->
                    val chat = state.feed.items[route.index].session
                    val transcript = remember(state, route.index, density, playbackScope) {
                        state.transcripts.getValue(route.index).forHost(density, playbackScope)
                    }
                    SideEffect { state.transcripts[route.index] = transcript }
                    val pending = transcript.entries.lastOrNull()?.message is ReplyOptions
                    SideEffect { state.statuses[route.index] = if (pending) FeedStatus.HOLD else FeedStatus.READ }
                    Box(Modifier.fillMaxSize().onPreviewKeyEvent {
                        if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) {
                            goBack()
                            true
                        } else false
                    }) {
                        ChatSessionView(chat, ::goBack, transcriptState = transcript)
                    }
                }
            }

            entry<ChatSessionDisplay>(
                metadata = TwoPaneScene.twoPane()
            ) {
                val chatSessionDisplay: ChatSessionDisplay = it

                key(chatSessionDisplay, revision) {
                    ChatDisplayWrapper(chatSessionRepo, chatSessionDisplay.sessionID, chatSessionDisplay.startIndex) {
                        backStack.removeLastOrNull()
                    }
                }
            }

            entry<ChatSessionEdit>(
                metadata = TwoPaneScene.twoPane()
            ) {
                if (editor == null) return@entry LinearProgressIndicator()
                ChatSessionEditorView(
                    editor, draft = projects.single,
                    openFeed = {
                        if (backStack.lastOrNull() is ChatSessionDisplay) goBack()
                        backStack.add(ChatSessionManage)
                    },
                    navToPlay = { id, layout, start ->
                        revision++
                        backStack.addSessionDisplayRoute(id, layout, start)
                    },
                    back = ::home
                )
            }
        }
    )
}
internal fun NavBackStack<NavKey>.addSessionDisplayRoute(sessionID: String, layout: PlaybackLayout, startIndex: Int = 0) {
    val chatSessionDisplayRoute = ChatSessionDisplay(sessionID, layout, startIndex)
    // Switching modes from the visible editor replaces playback so Back returns to editing.
    val currentPlayback = lastOrNull() as? ChatSessionDisplay
    if (currentPlayback?.sessionID == sessionID) {
        if (currentPlayback == chatSessionDisplayRoute) return
        removeLastOrNull()
    }
    if (!contains(chatSessionDisplayRoute)) {
        add(chatSessionDisplayRoute)
    }
}


@Composable
private fun ChatDisplayWrapper(chatSessionRepo: ChatSessionRepo, chatSessionID: String, startIndex: Int, navBack: () -> Unit) {
    var chatSession: TaskState<ChatSession, Unit, Throwable> by remember(chatSessionID) {
        mutableStateOf(ProgressOf(Unit))
    }

    LaunchedEffect(chatSessionID) {
        chatSession = chatSessionRepo.get(chatSessionID)
    }

    when (val session = chatSession) {
        is ProgressOf -> {
            LinearProgressIndicator()
        }
        is DataOf -> {
            ChatSessionView(
                chatSession = remember(session.data, startIndex) {
                    session.data.copy(messages = session.data.messages.drop(startIndex))
                },
                navBack = navBack
            )
        }
        is ErrorOf -> {
            Text(session.error.message ?: "Unknown error")
        }
        Idle, Cancelled -> {
            // ignored
        }
    }
}

// --- TwoPaneScene ---
/**
 * A custom [Scene] that displays two [NavEntry]s side-by-side in a 50/50 split.
 */
class TwoPaneScene<T : Any>(
    override val key: Any,
    override val previousEntries: List<NavEntry<T>>,
    val firstEntry: NavEntry<T>,
    val secondEntry: NavEntry<T>
) : Scene<T> {
    override val entries: List<NavEntry<T>> = listOf(firstEntry, secondEntry)
    override val content: @Composable (() -> Unit) = {
        Row(modifier = Modifier.fillMaxSize()) {
            Column(modifier = Modifier.weight(0.5f)) {
                firstEntry.Content()
            }
            Column(modifier = Modifier.weight(0.5f)) {
                secondEntry.Content()
            }
        }
    }

    companion object {
        internal const val TWO_PANE_KEY = "TwoPane"
        /**
         * Helper function to add metadata to a [NavEntry] indicating it can be displayed
         * in a two-pane layout.
         */
        fun twoPane() = mapOf(TWO_PANE_KEY to true)
    }
}


@Composable
fun <T: Any> rememberTwoPaneSceneStrategy(allowTwoPane: Boolean = true) : TwoPaneSceneStrategy<T> {
    val windowSizeClass = currentWindowAdaptiveInfoV2().windowSizeClass

    return remember(windowSizeClass, allowTwoPane){
        TwoPaneSceneStrategy(windowSizeClass, allowTwoPane)
    }
}


// --- TwoPaneSceneStrategy ---
/**
 * A [SceneStrategy] that activates a [TwoPaneScene] if the window is wide enough
 * and the top two back stack entries declare support for two-pane display.
 */
class TwoPaneSceneStrategy<T : Any>(
    val windowSizeClass: WindowSizeClass,
    val allowTwoPane: Boolean = true,
) : SceneStrategy<T> {

    override fun SceneStrategyScope<T>.calculateScene(entries: List<NavEntry<T>>): Scene<T>? {

        if (!allowTwoPane) {
            return null
        }

        // Condition 1: Only return a Scene if the window is sufficiently wide to render two panes.
        // We use isWidthAtLeastBreakpoint with WIDTH_DP_MEDIUM_LOWER_BOUND (600dp).
        if (!windowSizeClass.isWidthAtLeastBreakpoint(WIDTH_DP_MEDIUM_LOWER_BOUND)) {
            return null
        }

        val lastTwoEntries = entries.takeLast(2)

        // Condition 2: Only return a Scene if there are two entries, and both have declared
        // they can be displayed in a two pane scene.
        return if (lastTwoEntries.size == 2
            && lastTwoEntries.all { it.metadata.containsKey(TwoPaneScene.TWO_PANE_KEY) }
        ) {
            val firstEntry = lastTwoEntries.first()
            val secondEntry = lastTwoEntries.last()

            // The scene key must uniquely represent the state of the scene.
            // A Pair of the first and second entry keys ensures uniqueness.
            val sceneKey = Pair(firstEntry.contentKey, secondEntry.contentKey)

            TwoPaneScene(
                key = sceneKey,
                // Where we go back to is a UX decision. In this case, we only remove the top
                // entry from the back stack, despite displaying two entries in this scene.
                // This is because in this app we only ever add one entry to the
                // back stack at a time. It would therefore be confusing to the user to add one
                // when navigating forward, but remove two when navigating back.
                previousEntries = entries.dropLast(1),
                firstEntry = firstEntry,
                secondEntry = secondEntry
            )

        } else {
            null
        }
    }


}
