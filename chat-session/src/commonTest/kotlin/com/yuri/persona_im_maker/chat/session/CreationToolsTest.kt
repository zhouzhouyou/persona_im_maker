package com.yuri.persona_im_maker.chat.session

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavKey
import com.yuri.im.schema.*
import codes.chrishorner.personasns.MessagesState
import com.yuri.persona_im_maker.chat.session.editor.hasAllReplies
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import com.yuri.persona_im_maker.chat.session.editor.moveEntry
import com.yuri.persona_im_maker.chat.session.editor.parseScript
import com.yuri.persona_im_maker.chat.session.editor.matchingSenders
import com.yuri.persona_im_maker.chat.session.editor.setLineSpeaker
import com.yuri.persona_im_maker.chat.session.play.messageDuration
import com.yuri.persona_im_maker.chat.session.play.nextSpeed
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
    fun readingTimeScalesWithSpeedAndRespectsPhotoAnimation() {
        assertEquals(listOf(1f, 1.5f, 2f, 0.5f, 1f), generateSequence(1f, ::nextSpeed).take(5).toList())
        val short = PlainText("Hi")
        assertEquals(messageDuration(short, 1f), 2 * messageDuration(short, 2f))
        assertTrue(messageDuration(PlainText("Longer"), 1f) > messageDuration(short, 1f))
        assertTrue(messageDuration(ImageMessage(sender, "photo"), 2f) > 920)
    }
}
