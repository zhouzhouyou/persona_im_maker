package com.yuri.persona_im_maker.chat.session

import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEditorViewEvent.UpdateEntries
import com.yuri.persona_im_maker.chat.session.editor.MessageHistory
import kotlin.test.*

class MessageHistoryTest {
    private fun snapshot(vararg ids: Int) = UpdateEntries(
        ids.map { ChatSessionEntry(it, PlainText("message $it")) }, emptyMap()
    )

    @Test fun appendUndoRedoAndBranch() {
        val history = MessageHistory()
        val one = snapshot(1)
        val batch = snapshot(1, 2, 3)
        history.record(one, batch)
        assertEquals(one, history.restore(batch, false))
        assertFalse(history.canUndo)
        assertEquals(batch, history.restore(one, true))
        history.restore(batch, false)
        history.record(one, one)
        assertTrue(history.canRedo)
        history.record(one, snapshot(4))
        assertFalse(history.canRedo)
        history.clear()
        assertFalse(history.canUndo)
        assertNull(history.restore(one, true))
    }

    @Test fun dragAcrossSeveralRowsIsOneEdit() {
        val history = MessageHistory()
        val first = snapshot(1, 2, 3)
        val middle = snapshot(2, 1, 3)
        val last = snapshot(2, 3, 1)
        history.drag(true)
        history.record(first, middle, move = true)
        history.record(middle, last, move = true)
        history.drag(false)
        assertEquals(first, history.restore(last, false))
        assertFalse(history.canUndo)
        assertEquals(last, history.restore(first, true))
        history.drag(true)
        history.record(last, middle, move = true)
        history.record(middle, last, move = true)
        history.drag(false)
        assertEquals(first, history.restore(last, false))
    }

    @Test fun undoRestoresPhotosAndTrimsOlderBuffers() {
        val history = MessageHistory(imageBudget = 4)
        fun photo(id: String) = UpdateEntries(listOf(ChatSessionEntry(0, ImageMessage(MessageSenderSelf, id))),
            mapOf(id to ImageAsset(id, "image/png", 1, 1, ByteArray(4))))
        val first = photo("a")
        val next = photo("b")
        val empty = snapshot()
        history.record(first, next)
        history.record(next, empty)
        assertSame(next.images["b"], history.restore(empty, false)?.images?.get("b"))
        assertFalse(history.canUndo)
        assertEquals(empty, history.restore(next, true))
    }

    @Test fun textEditAfterImageReplacementAlsoEnforcesBudget() {
        val history = MessageHistory(imageBudget = 4)
        fun photo(id: String) = UpdateEntries(listOf(ChatSessionEntry(0, ImageMessage(MessageSenderSelf, id))),
            mapOf(id to ImageAsset(id, "image/png", 1, 1, ByteArray(4))))
        val first = photo("a")
        val next = photo("b")
        val captioned = next.copy(entries = next.entries + snapshot(1).entries)
        history.record(first, next)
        history.record(next, captioned)
        assertSame(next, history.restore(captioned, false))
        assertFalse(history.canUndo)
    }

    @Test fun restoredQuestionRecoversBothVisitsButReplacementDoesNot() {
        val question = ChatSessionEntry(1, ReplyOptions(listOf("Yes", "No")))
        val steps = listOf(0, 1).map { PlaybackStep("a", replies = mapOf(0 to it)) }
        val linked = LinkedReplies("a", listOf(question), steps)
        assertTrue(linked.stepsFor(emptyList()).all { it.replies.isEmpty() })
        assertTrue(linked.stepsFor(listOf(question.copy(id = 2))).all { it.replies.isEmpty() })
        assertTrue(linked.stepsFor(listOf(question.copy(chatMessage = ReplyOptions(listOf("No", "Yes"))))).all { it.replies.isEmpty() })
        assertEquals(steps, linked.stepsFor(listOf(question)))
    }
}
