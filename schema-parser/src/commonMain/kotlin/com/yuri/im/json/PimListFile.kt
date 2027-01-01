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
    )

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
        val manifest = Json.encodeToString(Manifest(1, feed.name, feed.background.toDto(), rows, feed.script)).encodeToByteArray()
        require(manifest.size <= 1024 * 1024) { "Feed manifest is too large" }
        val entries = linkedMapOf("feed.json" to manifest)
        var total = manifest.size.toLong()
        feed.items.forEachIndexed { index, item ->
            val bytes = PimSessionFile.encode(item.session)
            total += bytes.size
            require(total <= PimSessionFile.MAX_BYTES) { "Feed exceeds 100 MB" }
            entries[rows[index].path] = bytes
        }
        return StoredZip.encode(entries, feed = true)
    }

    fun decode(bytes: ByteArray): Feed {
        val entries = StoredZip.decode(bytes, feed = true)
        val json = requireNotNull(entries["feed.json"]) { "Missing feed.json" }
        val manifest = Json.decodeFromString<Manifest>(json.decodeToString(throwOnInvalidSequence = true))
        require(manifest.formatVersion == 1) { "Unsupported feed version" }
        val paths = manifest.items.map { it.path }.toSet()
        require(paths.size == manifest.items.size && paths == entries.keys - "feed.json") { "Invalid session references" }
        val items = manifest.items.map { row ->
            FeedItem(PimSessionFile.decode(entries.getValue(row.path)), row.sender.toMessageSender(),
                row.summary, row.month, row.day, Weekday.valueOf(row.weekday), FeedStatus.valueOf(row.status))
        }
        return Feed(manifest.name, items, manifest.background.toModel(), manifest.script)
    }
}
