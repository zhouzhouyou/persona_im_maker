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
    val replies: Map<Int, Int> = emptyMap(),
    val hold: Boolean = false,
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
    showChat: suspend (Visit?) -> Unit,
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
        if (visit.chat != null) {
            statuses[visit.row] = if (visit.hold) FeedStatus.HOLD else FeedStatus.READ
            showChat(visit)
            if (visit.back || step < visits.lastIndex) {
                showChat(null)
                showList((850 / speed).toInt().coerceAtLeast(500))
            }
        }
        progress(step + 1)
    }
}

// Bind legacy row numbers before the user can move, duplicate or delete rows.
internal fun Feed.bindLegacySteps(): Feed {
    if (script.isBlank()) return this
    val bound = playbackSteps()
    return if (bound.isEmpty()) this else copy(script = "", steps = bound)
}

internal fun Feed.playbackSteps(): List<PlaybackStep> {
    if (steps.isNotEmpty() || script.isBlank()) return steps
    return compileScript(script).visits.map { visit ->
        val session = items[visit.row].session
        val last = visit.chat?.let { visit.start + it.messages.lastIndex }
        PlaybackStep(session.sessionID, visit.chat != null, visit.start,
            last?.takeUnless { it == session.messages.lastIndex }, visit.back)
    }
}

internal fun PlaybackStep.resolve(row: Int, session: ChatSession): Visit? {
    if (!open) return Visit(row)
    val last = end ?: session.messages.lastIndex
    if (start !in 0..last || last !in session.messages.indices) return null
    val messages = session.messages.subList(start, last + 1)
    val selected = buildMap {
        replies.forEach { (index, option) ->
            if (index in start..last) {
                val prompt = session.messages[index] as? ReplyOptions
                if (!prompt?.options?.getOrNull(option).isNullOrBlank()) put(index - start, option)
            }
        }
    }
    val pending = hold && messages.last() is ReplyOptions && messages.lastIndex !in selected
    return Visit(row, session.copy(messages = messages), start, back || pending, selected, pending)
}

internal fun List<Visit>.movieReplies(): Map<Int, Int> = buildMap {
    var offset = 0
    for (visit in this@movieReplies) {
        val chat = visit.chat ?: continue
        visit.replies.forEach { (index, option) -> put(offset + index, option) }
        offset += chat.messages.size
    }
}

/** Resolve stable conversation IDs against the current list only when preparing playback. */
internal class StepResolver(private val feed: Feed) {
    private val rows = feed.items.withIndex().associate { it.value.session.sessionID to it.index }
    // Overlapping browse ranges can share the same immutable rows in either direction.
    private val browseRows by lazy { List(feed.items.size) { Visit(it) } }
    fun item(id: String?) = rows[id]?.let { feed.items[it] }

    fun visits(step: PlaybackStep): List<Visit> {
        val target = rows[step.sessionId] ?: return emptyList()
        if (step.open || step.fromId == null) {
            return listOfNotNull(step.resolve(target, feed.items[target].session))
        }
        val from = rows[step.fromId] ?: return emptyList()
        if (from == target) return listOf(Visit(target))
        if (!step.through) return listOf(Visit(from), Visit(target))
        return if (from < target) browseRows.subList(from, target + 1)
        else browseRows.subList(target, from + 1).asReversed()
    }
}
