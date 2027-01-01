package com.yuri.im.schema

enum class FeedStatus { NEW, HOLD, READ }

enum class Weekday { Mo, Tu, We, Th, Fr, Sa, Su }

data class FeedItem(
    val session: ChatSession,
    val sender: MessageSender,
    val summary: String = "",
    val month: Int = 3,
    val day: Int = 19,
    val weekday: Weekday = Weekday.Su,
    val status: FeedStatus = FeedStatus.NEW,
) {
    init {
        require(validDate(month, day)) { "Invalid date" }
    }

    companion object {
        fun validDate(month: Int, day: Int): Boolean = month in 1..12 && day in 1..when (month) {
            2 -> 29
            4, 6, 9, 11 -> 30
            else -> 31
        }
    }
}

data class Feed(
    val name: String,
    val items: List<FeedItem>,
    val background: BackgroundParticle = BackgroundParticle.NONE,
    val script: String = "", // Legacy text plans are imported by the visual editor.
    val steps: List<PlaybackStep> = emptyList(),
)

/** Message positions are zero-based. A null end follows the end of the conversation. */
data class PlaybackStep(
    val sessionId: String,
    val open: Boolean = true,
    val start: Int = 0,
    val end: Int? = null,
    val back: Boolean = true,
    val replies: Map<Int, Int> = emptyMap(),
    val fromId: String? = null,
    val through: Boolean = true,
    val hold: Boolean = false, // Leave the final reply prompt unanswered and return to the list.
)
