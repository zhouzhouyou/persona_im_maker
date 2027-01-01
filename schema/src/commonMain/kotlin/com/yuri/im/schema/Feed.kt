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
    val script: String = "",
)
