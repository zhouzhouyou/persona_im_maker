package com.yuri.im.json

import com.yuri.im.json.model.*
import com.yuri.im.schema.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** A .piml contains ordered metadata and one independently usable PIM per row. */
object PimListFile {
    @Serializable
    private data class Manifest(
        val formatVersion: Int,
        val name: String,
        val background: JsonBackgroundParticle,
        val items: List<Row>,
        val script: String = "",
        val steps: List<Step> = emptyList(),
    )

    @Serializable
    private data class Step(
        val sessionId: String,
        val open: Boolean,
        val start: Int,
        val end: Int?,
        val back: Boolean,
        val replies: Map<Int, Int>,
        val fromId: String? = null,
        val through: Boolean = true,
        val hold: Boolean = false,
        val replyText: Map<Int, String> = emptyMap(),
    ) {
        fun model() = PlaybackStep(sessionId, open, start, end, back, replies, fromId, through, hold)
    }

    private fun PlaybackStep.dto() = Step(sessionId, open, start, end, back, replies, fromId, through, hold)

    @Serializable
    private data class SequenceFile(val version: Int, val steps: List<Step>)

    private fun Feed.sessionsById() = items.associate { it.session.sessionID to it.session }

    private fun ChatSession.replyAt(index: Int, option: Int): String? =
        (messages.getOrNull(index) as? ReplyOptions)?.options?.getOrNull(option)?.takeIf { it.isNotBlank() }

    fun encodeSteps(feed: Feed, steps: List<PlaybackStep>): ByteArray {
        val sessions = feed.sessionsById()
        val rows = steps.map { step ->
            val chat = sessions.getValue(step.sessionId)
            val text = step.replies.mapValues { (index, option) -> requireNotNull(chat.replyAt(index, option)) }
            step.dto().copy(replyText = text)
        }
        return Json.encodeToString(SequenceFile(2, rows)).encodeToByteArray()
    }

    fun decodeSteps(feed: Feed, bytes: ByteArray): List<PlaybackStep> {
        val file = Json.decodeFromString<SequenceFile>(bytes.decodeToString(throwOnInvalidSequence = true))
        require(file.version in 1..2)
        val sessions = feed.sessionsById()
        return file.steps.map { step ->
            val chat = sessions.getValue(step.sessionId)
            // Older standalone files carry only indices. Ask again instead of guessing.
            step.model().copy(replies = step.replies.filter { (index, option) ->
                file.version == 2 && step.replyText[index]?.let { it == chat.replyAt(index, option) } == true
            })
        }
    }

    @Serializable
    private data class Row(
        val path: String,
        val sender: JsonMessageSender,
        val summary: String,
        val month: Int,
        val day: Int,
        val weekday: String,
        val status: String,
    )

    fun encode(feed: Feed): ByteArray {
        val rows = feed.items.mapIndexed { index, item ->
            Row("sessions/$index.pim", item.sender.toJsonMessageSender(), item.summary,
                item.month, item.day, item.weekday.name, item.status.name)
        }
        val steps = feed.steps.map { it.dto() }
        val manifest = Json.encodeToString(Manifest(1, feed.name, feed.background.toDto(), rows, feed.script, steps)).encodeToByteArray()
        require(manifest.size <= 1024 * 1024) { "Feed manifest is too large" }
        val entries = linkedMapOf<String, StoredZip.Payload>("feed.json" to StoredZip.Raw(manifest))
        var total = manifest.size.toLong()
        feed.items.forEachIndexed { index, item ->
            val archive = PimSessionFile.archive(item.session)
            total += archive.size
            require(total <= PimSessionFile.MAX_BYTES) { "Feed exceeds 100 MB" }
            entries[rows[index].path] = archive
        }
        return StoredZip.Archive(entries, feed = true).encode()
    }

    fun decode(bytes: ByteArray): Feed {
        val entries = StoredZip.read(StoredZip.Slice(bytes), feed = true)
        val json = requireNotNull(entries["feed.json"]) { "Missing feed.json" }
        val manifest = Json.decodeFromString<Manifest>(json.copy().decodeToString(throwOnInvalidSequence = true))
        require(manifest.formatVersion == 1) { "Unsupported feed version" }
        val paths = manifest.items.map { it.path }.toSet()
        require(paths.size == manifest.items.size && paths == entries.keys - "feed.json") { "Invalid session references" }
        val items = manifest.items.map { row ->
            FeedItem(PimSessionFile.readSession(entries.getValue(row.path)), row.sender.toMessageSender(),
                row.summary, row.month, row.day, Weekday.valueOf(row.weekday), FeedStatus.valueOf(row.status))
        }
        val steps = manifest.steps.map { it.model() }
        return Feed(manifest.name, items, manifest.background.toModel(), manifest.script, steps)
    }
}
