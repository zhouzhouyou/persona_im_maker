package com.yuri.persona_im_maker.chat.session.feed

import com.yuri.im.schema.*
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/** A visit refers to a row in the original list. Only opened visits consume reply positions. */
internal data class Visit(
    val row: Int,
    val chat: ChatSession? = null,
    val start: Int = 0,
    val back: Boolean = false,
)

internal data class FeedPlan(val visits: List<Visit> = emptyList(), val error: String? = null)

private val separator = Regex("""(?:->|→|,|，|;|；|\n)+""")
private val browse = Regex("""(\d+)(?:[-~至](\d+))?""")
private val enter = Regex("""(?:打开|进入|open)(\d+)(?:[:：](\d+)(?:[-~至](\d+))?)?""")

internal fun Feed.compileScript(source: String): FeedPlan {
    val visits = mutableListOf<Visit>()
    for (raw in source.split(separator)) {
        val token = raw.trim().replace(" ", "").lowercase()
        if (token.isEmpty()) continue
        fun invalid() = FeedPlan(error = raw.trim())
        if (token == "返回" || token == "back") {
            val last = visits.lastOrNull() ?: return invalid()
            if (last.chat == null || last.back) return invalid()
            visits[visits.lastIndex] = last.copy(back = true)
            continue
        }
        val range = browse.matchEntire(token)
        if (range != null) {
            val first = range.groupValues[1].toIntOrNull() ?: return invalid()
            val last = range.groupValues[2].ifEmpty { first.toString() }.toIntOrNull() ?: return invalid()
            if (first !in 1..items.size || last !in 1..items.size) return invalid()
            for (n in if (first <= last) first..last else first downTo last) visits += Visit(n - 1)
            continue
        }
        val (number, from, to) = enter.matchEntire(token)?.destructured ?: return invalid()
        val row = (number.toIntOrNull() ?: return invalid()) - 1
        val chat = items.getOrNull(row)?.session ?: return invalid()
        val first = from.ifEmpty { "1" }.toIntOrNull() ?: return invalid()
        val last = to.ifEmpty { chat.messages.size.toString() }.toIntOrNull() ?: return invalid()
        if (first !in 1..last || last > chat.messages.size) return invalid()
        visits += Visit(row, chat.copy(messages = chat.messages.subList(first - 1, last)), first - 1)
    }
    return FeedPlan(visits)
}

/** The live preview and MOV recorder share selection, scrolling, read state and return timing. */
internal suspend fun FeedPlayback.runScript(
    visits: List<Visit>,
    speed: Float,
    showList: suspend (Int) -> Unit,
    showChat: suspend (ChatSession?) -> Unit,
    progress: (Int) -> Unit = {},
) {
    visits.forEachIndexed { step, visit ->
        selected = visit.row
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.find { it.index == visit.row }
        val scroll = step > 0 && (row == null || row.offset < 0 || row.offset + row.size > layout.viewportEndOffset)
        coroutineScope {
            if (scroll) launch {
                list.animateScrollToItem(visit.row, -layout.viewportSize.height / 3)
            }
            showList((1100 / speed).toInt() + if (step == 0) 450 else 0)
        }
        if (scroll) showList(200)
        visit.chat?.let { chat ->
            statuses[visit.row] = FeedStatus.READ
            showChat(chat)
            if (visit.back || step < visits.lastIndex) {
                showChat(null)
                showList((850 / speed).toInt().coerceAtLeast(500))
            }
        }
        progress(step + 1)
    }
}
