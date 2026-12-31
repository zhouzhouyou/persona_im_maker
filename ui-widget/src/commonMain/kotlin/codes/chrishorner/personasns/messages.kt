package codes.chrishorner.personasns

import com.yuri.im.schema.ChatMessage
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.PlainText
import com.yuri.im.schema.ReplyOptions

/** Only an explicit selection can replace a pending question. Keep the original script for replay. */
class MessagesState(chatSession: ChatSession) {
    private val messages = chatSession.messages
    private var next = 0
    private var pending: ReplyOptions? = null

    data class AdvanceResult(val position: Int, val message: ChatMessage, val replace: Boolean)

    fun advance(): AdvanceResult? {
        if (pending != null || messages.isEmpty()) return null
        if (next == messages.size) next = 0
        val message = messages[next]
        pending = message as? ReplyOptions
        return AdvanceResult(next++, message, replace = false)
    }

    fun selectOption(index: Int): AdvanceResult? {
        val text = pending?.options?.getOrNull(index) ?: return null
        pending = null
        return AdvanceResult(next - 1, PlainText(text), replace = true)
    }
}
