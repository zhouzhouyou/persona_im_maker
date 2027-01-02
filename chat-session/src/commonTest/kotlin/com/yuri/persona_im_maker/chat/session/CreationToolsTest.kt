package com.yuri.persona_im_maker.chat.session

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.yuri.im.schema.*
import codes.chrishorner.personasns.MessagesState
import com.yuri.persona_im_maker.chat.session.editor.hasAllReplies
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import com.yuri.persona_im_maker.chat.session.editor.findMessages
import com.yuri.persona_im_maker.chat.session.editor.moveEntry
import com.yuri.persona_im_maker.chat.session.editor.parseScript
import com.yuri.persona_im_maker.chat.session.editor.matchingSenders
import com.yuri.persona_im_maker.chat.session.editor.setLineSpeaker
import com.yuri.persona_im_maker.chat.session.play.messageDuration
import com.yuri.persona_im_maker.chat.session.play.replyHighlights
import com.yuri.persona_im_maker.chat.session.feed.*
import com.yuri.persona_im_maker.chat.session.editor.VideoSize
import com.yuri.persona_im_maker.chat.session.editor.MediaRequest
import com.yuri.persona_im_maker.chat.session.editor.RecordingClock
import com.yuri.persona_im_maker.chat.session.editor.defaultSpeaker
import com.yuri.persona_im_maker.chat.session.feed.duplicateAt
import kotlin.test.*
import androidx.compose.ui.unit.Density
import codes.chrishorner.personasns.TranscriptState
import com.yuri.persona_im_maker.chat.session.editor.localReplies
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel

class CreationToolsTest {
    private val sender = StandardMessageSender.SENDER_RYUJI
    private val names = mapOf("龙司" to sender, "ryuji" to sender)

    @Test
    fun searchMatchesPartialNamesAndDeduplicatesAliases() {
        val aliases = names + ("坂本龙司" to sender)
        assertEquals(setOf(sender), matchingSenders("龙", aliases))
        assertEquals(setOf(sender), matchingSenders(" RYU ", aliases))
        assertTrue(matchingSenders("杏", aliases).isEmpty())
    }

    @Test
    fun pickingASpeakerPreservesTheCurrentMessageAndOtherLines() {
        val script = TextFieldValue("第一行\n我：12:30\n第三行", TextRange(7))
        val updated = setLineSpeaker(script, "龙司", names)
        assertEquals("第一行\n龙司:12:30\n第三行", updated.text)
        assertEquals(TextRange(7), updated.selection)
        assertEquals("第一行\n我:12:30\n第三行", setLineSpeaker(updated, "我", names).text)
        assertEquals("龙司:https://example.com", setLineSpeaker(TextFieldValue("https://example.com"), "龙司", names).text)
    }

    @Test
    fun advancingNeverChoosesAnAnswerEvenWithRepeatedPrompts() {
        val prompt = ReplyOptions(listOf("A", "B"))
        val session = ChatSession("", "", listOf(prompt, prompt), BackgroundParticle.NONE)
        assertFalse(session.hasAllReplies(emptyMap()))
        assertFalse(session.hasAllReplies(mapOf(0 to 1, 1 to 2)))
        assertTrue(session.hasAllReplies(mapOf(0 to 1, 1 to 0)))
        val cursor = MessagesState(session)
        assertEquals(prompt, cursor.advance()?.message)
        assertNull(cursor.advance())
        assertNull(cursor.selectOption(-1))
        assertNull(cursor.selectOption(2))
        assertEquals(PlainText("B"), cursor.selectOption(1)?.message)
        assertNull(cursor.selectOption(0))
        assertEquals(1, cursor.advance()?.position)
        assertNull(cursor.advance())
        assertEquals(PlainText("A"), cursor.selectOption(0)?.message)
        assertEquals(prompt, cursor.advance()?.message)
    }

    @Test
    fun feedRepliesUseMessageOffsetsAcrossRepeatedQuestions() {
        val prompt = ReplyOptions(listOf("A", "B"))
        val chat = ChatSession("", "", listOf(PlainText("Hi"), prompt), BackgroundParticle.NONE)
        val choices = mapOf(1 to 0, 3 to 1)
        assertEquals(mapOf(1 to 0), chat.localReplies(0, choices))
        assertEquals(mapOf(1 to 1), chat.localReplies(2, choices))
        assertFailsWith<NoSuchElementException> { chat.localReplies(2, mapOf(1 to 0)) }
    }

    @Test
    fun restoringPlaybackPreservesChosenTextAndPendingQuestion() {
        val prompt = ReplyOptions(listOf("A", "B"))
        val chat = ChatSession("", "", listOf(prompt, prompt, PlainText("end")), BackgroundParticle.NONE)
        // Disable animation jobs to simulate a disposed host without a frame clock.
        val old = CoroutineScope(Job()).apply { cancel() }
        val original = TranscriptState(chat, Density(1f), old)
        original.advance()
        original.selectOption(1)
        original.advance()
        val host = CoroutineScope(Job()).apply { cancel() }
        val restored = original.forHost(Density(2f), host)
        restored.advance()
        assertEquals(listOf<ChatMessage>(PlainText("B"), prompt), restored.entries.map { it.message })
        restored.selectOption(0)
        restored.advance()
        assertEquals(listOf<ChatMessage>(PlainText("B"), PlainText("A"), PlainText("end")), restored.entries.map { it.message })
        assertSame(restored, restored.forHost(Density(2f), host))
    }

    @Test
    fun duplicateKeepsRowMetadataAndGetsAnIndependentSessionId() {
        val chat = ChatSession("one", "A", listOf(PlainText("Hi")), BackgroundParticle.SNOWFLAKE)
        val original = FeedItem(chat, sender, "Preview", 6, 20, Weekday.Fr, FeedStatus.HOLD)
        val next = original.copy(session = chat.copy(sessionID = "two"))
        val feed = Feed("Test", listOf(original, next))
        val rows = feed.duplicateAt(0).items
        assertEquals(2, feed.items.size)
        assertEquals(3, rows.map { it.session.sessionID }.distinct().size)
        assertEquals(original, rows[0])
        assertEquals(original, rows[1].copy(session = rows[1].session.copy(sessionID = "one")))
        assertEquals(next, rows[2])
    }

    @Test
    fun linkedPortraitSetsDefaultSpeakerExceptForGroupChats() {
        assertEquals(MessageSenderSelf, defaultSpeaker(null))
        assertEquals(MessageSenderSelf, defaultSpeaker(StandardMessageSender.SENDER_PHANTOM_THIEVES))
        val other = StandardMessageSender.SENDER_ANN
        val script = parseScript("hi\n我:ok\n龙司:yes", names, defaultSpeaker(other))
        assertEquals(listOf(other, MessageSenderSelf, sender), script.messages.map { it.sender })
    }

    @Test
    fun scriptKeepsOrderAndColonsWithinMessages() {
        val result = parseScript("龙司：几点？\r\n\n我: 12:30\nRyuji: OK!\n见！", names)
        assertNull(result.errorLine)
        assertEquals(listOf(
            ReceiveMessage(sender, EmotionMarker.EMOTION_MARKER_QUESTION_MARK, "几点？"), PlainText("12:30"),
            ReceiveMessage(sender, EmotionMarker.EMOTION_MARKER_EXCLAMATION_MARK, "OK!"), PlainText("见！")
        ), result.messages)
    }

    @Test
    fun invalidScriptNeverAppendsPartialResults() {
        for (bad in listOf("谁：你好", "龙司：  ", "a".repeat(141))) {
            val result = parseScript("第一行\n\n$bad", names)
            assertEquals(3, result.errorLine)
            assertTrue(result.messages.isEmpty())
        }
        assertEquals(1, parseScript("a".repeat(140), names).messages.size)
    }

    @Test
    fun previewStartReplacesPreviousRouteWithoutModifyingEditor() {
        val stack = NavBackStack<NavKey>().apply { add(ChatSessionCreate) }
        stack.addSessionDisplayRoute("id", PlaybackLayout.AUTO, 8)
        stack.addSessionDisplayRoute("id", PlaybackLayout.AUTO, 2)
        assertEquals(listOf(ChatSessionCreate, ChatSessionDisplay("id", PlaybackLayout.AUTO, 2)), stack.toList())
    }

    @Test
    fun reorderUsesCurrentKeysAndIgnoresDeletedItems() {
        val items = listOf(7, 4, 9).map { ChatSessionEntry(it, PlainText("same")) }
        val moved = items.moveEntry(7, 9)
        assertEquals(listOf(4, 9, 7), moved.map { it.id })
        assertEquals(items, moved.moveEntry(7, 4))
        assertSame(moved, moved.moveEntry(3, 4))
        assertSame(moved, moved.moveEntry(4, 3))
    }

    @Test
    fun scriptCanJumpReverseReturnAndRevisitWithoutEditingTheList() {
        val chat = ChatSession("1", "", listOf(PlainText("A"), PlainText("B"), PlainText("C")), BackgroundParticle.NONE)
        val feed = Feed("list", (1..5).map { FeedItem(chat.copy(sessionID = it.toString()), sender) })
        val plan = feed.compileScript("5-3 → 1 → 打开 4:2-3 → 返回 → Open 4 → Back → 打开 2")
        assertNull(plan.error)
        assertEquals(listOf(4, 3, 2, 0, 3, 3, 1), plan.visits.map { it.row })
        assertEquals(chat.messages.drop(1), plan.visits[4].chat?.messages)
        assertTrue(plan.visits[4].back)
        assertFalse(plan.visits.last().back)
        assertEquals(chat.messages, feed.items[3].session.messages)
        for (bad in listOf("0", "6", "1-9", "open 1:3-2", "打开 2:1-4", "1 → 返回", "open 2, back, back")) {
            assertNotNull(feed.compileScript(bad).error, bad)
        }
    }

    @Test
    fun overlappingBrowseStepsShareRowsAndPreserveDirection() {
        val rows = List(8) { FeedItem(ChatSession("$it", "", emptyList(), BackgroundParticle.NONE), sender) }
        val resolver = StepResolver(Feed("", rows))
        val step = PlaybackStep("7", open = false, fromId = "1")
        val forward = resolver.visits(step)
        val backward = resolver.visits(step.copy(sessionId = "2", fromId = "6"))
        assertEquals((1..7).toList(), forward.map { it.row })
        assertEquals((6 downTo 2).toList(), backward.map { it.row })
        assertSame(forward[5], backward.first())
        assertEquals(listOf(1, 7), resolver.visits(step.copy(through = false)).map { it.row })
    }

    @Test
    fun suspendedBrowserFramesDoNotExtendTheMovie() {
        val clock = RecordingClock()
        assertEquals(0L, clock.tick(100))
        assertEquals(67L, clock.tick(167))
        assertEquals(117L, clock.tick(15_167))
        assertEquals(184L, clock.tick(15_234))
    }

    @Test
    fun holdingOnlySkipsTheLastPromptAndForcesReturn() {
        val prompt = ReplyOptions(listOf("A", "B"))
        val chat = ChatSession("id", "", listOf(prompt, prompt), BackgroundParticle.NONE)
        val feed = Feed("Test", listOf(FeedItem(chat, sender)))
        val step = PlaybackStep("id", hold = true, back = false, replies = mapOf(0 to 1))
        val visit = StepResolver(feed).visits(step).single()
        assertTrue(visit.hold && visit.back)
        assertEquals(mapOf(0 to 1, 1 to 0), chat.replyHighlights(visit.replies, visit.hold))
        assertEquals(mapOf(0 to 1), chat.replyHighlights(visit.replies, false))
        assertEquals(mapOf(0 to 1), listOf(visit).movieReplies())
        assertNull(step.pendingReply(chat.messages))
        val request = MediaRequest(chat, true, 1f, feed = feed, visits = listOf(visit))
        assertFalse(request.hasAllReplies())
        assertTrue(request.copy(replyChoices = visit.replies).hasAllReplies())
        assertEquals(visit.replies, chat.localReplies(0, visit.replies, hold = true))
        assertFalse(step.copy(hold = false).resolve(0, chat)!!.hold)
    }

    @Test
    fun onlyOpenedRangesRequireRepliesAndRepeatVisitsAreIndependent() {
        val question = ReplyOptions(listOf("A", "B"))
        val chat = ChatSession("id", "", listOf(question, PlainText("Hi"), question), BackgroundParticle.NONE)
        val feed = Feed("Test", listOf(FeedItem(chat, sender)))
        val visits = feed.compileScript("1 → 打开 1:2-3 → 返回 → 打开 1:1-1").visits
        val request = MediaRequest(chat, true, 1f, feed = feed, visits = visits)
        assertFalse(request.copy(replyChoices = mapOf(1 to 1)).hasAllReplies())
        assertTrue(request.copy(replyChoices = mapOf(1 to 1, 2 to 0)).hasAllReplies())
        assertFalse(request.copy(replyChoices = mapOf(1 to 1, 2 to 4)).hasAllReplies())
        assertTrue(request.copy(visits = feed.compileScript("1").visits).hasAllReplies())
    }

    @Test
    fun messageSearchUsesVisiblePositionsAndCoversAllMessageTypes() {
        val entries = listOf(
            ChatSessionEntry(99, PlainText("Hello")),
            ChatSessionEntry(15, ReplyOptions(listOf("Yes", "No"))),
            ChatSessionEntry(7, ImageMessage(sender, "test")),
            ChatSessionEntry(4, ReceiveMessage(sender, content = "hello there")),
        )
        fun find(text: String) = entries.findMessages(text, mapOf(sender to "龙司"), "图片")
        assertEquals(listOf(0, 3), find(" HELLO "))
        assertEquals(listOf(1), find("No"))
        assertEquals(listOf(2), find("图片"))
        assertEquals(listOf(2, 3), find("龙司"))
        assertEquals(listOf(3), find("#4"))
        assertTrue(find("#0").isEmpty())
        assertTrue(find("#99").isEmpty())
        assertTrue(find(" ").isEmpty())
    }

    @Test
    fun chatSearchKeepsOriginalRowNumbers() {
        val chat = ChatSession("a", "Night", listOf(PlainText("hello")), BackgroundParticle.NONE)
        val feed = Feed("", listOf(FeedItem(chat, sender),
            FeedItem(chat.copy(sessionID = "b", alias = "Afternoon"), MessageSenderSelf, "周末")))
        val names = mapOf<MessageSender, String>(sender to "龙司", MessageSenderSelf to "我")
        assertEquals(listOf(1), feed.matchingChats("noon", names))
        assertEquals(listOf(1), feed.matchingChats("周末", names))
        assertEquals(listOf(0), feed.matchingChats("HELLO", names))
        assertEquals(listOf(0), feed.matchingChats("龙司", names))
        assertEquals(listOf(0, 1), feed.matchingChats("", names))
        assertTrue(feed.matchingChats("missing", names).isEmpty())
    }

    @Test
    fun pendingReplySkipsExcludedAndAnsweredQuestions() {
        val question = ReplyOptions(listOf("A", "B"))
        val messages = listOf(question, question, PlainText("Hello"), question, ReplyOptions(listOf("")))
        val step = PlaybackStep("a", start = 1, end = 3, replies = mapOf(1 to 0))
        assertEquals(3, step.pendingReply(messages))
        assertNull(step.copy(end = 2).pendingReply(messages))
        assertEquals(4, step.copy(end = null).pendingReply(messages))
    }

    @Test
    fun legacyPlansBindBeforeReordering() {
        val chat = ChatSession("a", "", listOf(PlainText("Q")), BackgroundParticle.NONE)
        val feed = Feed("", listOf("a", "b").map { FeedItem(chat.copy(sessionID = it), sender) }, script = "打开 1")
        val moved = feed.bindLegacySteps().copy(items = feed.items.reversed())
        assertEquals("", moved.script)
        assertEquals(1, StepResolver(moved).visits(moved.steps.single()).single().row)
    }

    @Test
    fun visualStepsFollowChatsAndKeepAnswersAttachedAfterReordering() {
        val question = ReplyOptions(listOf("A", "B"))
        val chat = ChatSession("a", "", listOf(PlainText("Q"), question, PlainText("end")), BackgroundParticle.NONE)
        val feed = Feed("", listOf("c", "b", "a").map { FeedItem(chat.copy(sessionID = it), sender) })
        val resolver = StepResolver(feed)
        val move = PlaybackStep("c", open = false, fromId = "a")
        assertEquals(listOf(2, 1, 0), resolver.visits(move).map { it.row })
        assertEquals(listOf(2, 0), resolver.visits(move.copy(through = false)).map { it.row })
        val first = PlaybackStep("b", start = 1, end = 1, replies = mapOf(1 to 1))
        val second = PlaybackStep("b", replies = mapOf(1 to 0))
        val visits = listOf(second, move, first).flatMap(resolver::visits)
        assertEquals(mapOf(1 to 0, 3 to 1), visits.movieReplies())
        assertEquals(mapOf(0 to 1), visits.last().replies)
        assertTrue(resolver.visits(first.copy(replies = mapOf(1 to 8))).single().replies.isEmpty())
        assertTrue(resolver.visits(first.copy(start = 9)).isEmpty())
        assertTrue(resolver.visits(first.copy(sessionId = "missing")).isEmpty())
        assertTrue(resolver.visits(first.copy(start = 0, end = 0)).movieReplies().isEmpty())
    }

    @Test
    fun customVideoSizeRejectsInvalidDimensions() {
        assertTrue(VideoSize.presets.all { it.valid })
        assertTrue(VideoSize(480, 800).valid)
        assertFalse(VideoSize(0, 1280).valid)
        assertFalse(VideoSize(8192, 8192).valid)
        assertEquals(2f, VideoSize.Default.density.density)
    }

    @Test
    fun readingTimeScalesWithSpeedAndRespectsPhotoAnimation() {
        val short = PlainText("Hi")
        assertEquals(messageDuration(short, 1f), 2 * messageDuration(short, 2f))
        assertTrue(messageDuration(PlainText("Longer"), 1f) > messageDuration(short, 1f))
        assertTrue(messageDuration(ImageMessage(sender, "photo"), 2f) > 920)
    }
}
