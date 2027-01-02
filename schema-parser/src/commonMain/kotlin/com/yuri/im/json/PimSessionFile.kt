package com.yuri.im.json

import com.yuri.im.json.model.toDto
import com.yuri.im.schema.ChatSession

/** Version 1 .pim: a bounded ZIP with STORE entries, session.json and binary images. */
object PimSessionFile {
    const val MAX_BYTES = com.yuri.im.schema.ImageAsset.MAX_SESSION_BYTES
    const val MAX_IMAGES = com.yuri.im.schema.ImageAsset.MAX_RESOURCES
    private const val MAX_MANIFEST = 1024 * 1024

    fun encode(session: ChatSession): ByteArray = archive(session).encode()

    internal fun archive(session: ChatSession): StoredZip.Archive {
        val dto = session.toDto()
        require(dto.images.size <= MAX_IMAGES) { "Too many images" }
        val manifest = JsonSerialUtil.toManifest(dto).encodeToByteArray()
        require(manifest.size <= MAX_MANIFEST) { "Session manifest is too large" }
        val entries = linkedMapOf("session.json" to manifest)
        dto.images.forEach { image ->
            entries[image.path] = session.images.getValue(image.id).bytes
        }
        return StoredZip.Archive(entries.mapValues { StoredZip.Raw(it.value) })
    }

    fun decode(bytes: ByteArray): ChatSession = readSession(StoredZip.Slice(bytes))

    internal fun readSession(bytes: StoredZip.Slice): ChatSession {
        val entries = StoredZip.read(bytes).mapValues { it.value.copy() }
        val manifest = requireNotNull(entries["session.json"]) { "Missing session.json" }
        require(manifest.size <= MAX_MANIFEST) { "Session manifest is too large" }
        return JsonSerialUtil.fromManifest(manifest.decodeToString(throwOnInvalidSequence = true), entries - "session.json")
    }
}

/** Deliberately accepts only the bounded, unencrypted STORE subset used by .pim v1. */
internal object StoredZip {
    private val crcTable = IntArray(256) { value ->
        var crc = value
        repeat(8) { crc = if (crc and 1 != 0) (crc ushr 1) xor 0xedb88320.toInt() else crc ushr 1 }
        crc
    }
    private fun crc(bytes: ByteArray, start: Int, size: Int): Int {
        var crc = -1
        for (i in start until start + size) crc = (crc ushr 8) xor crcTable[(crc xor bytes[i].toInt()) and 255]
        return crc.inv()
    }
    private val imagePath = Regex("images/[A-Za-z0-9_-]{1,80}\\.(png|jpg)")
    private val sessionPath = Regex("sessions/[0-9]+[.]pim")

    private fun validPath(name: String, feed: Boolean) = if (feed) {
        name == "feed.json" || sessionPath.matches(name)
    } else {
        name == "session.json" || imagePath.matches(name)
    }

    private fun entryLimit(feed: Boolean) = if (feed) 65534 else PimSessionFile.MAX_IMAGES + 1

    sealed interface Payload {
        val size: Int
        fun write(output: ByteArray, start: Int)
    }

    class Raw(private val bytes: ByteArray) : Payload {
        override val size get() = bytes.size
        override fun write(output: ByteArray, start: Int) {
            bytes.copyInto(output, start)
        }
    }

    // Write inner ZIPs into their final location. ZIP offsets are relative to each archive.
    class Archive(private val entries: Map<String, Payload>, feed: Boolean = false) : Payload {
        override val size: Int

        init {
            require(entries.size <= entryLimit(feed) && entries.keys.all { validPath(it, feed) }) { "Invalid ZIP entries" }
            // Valid paths contain ASCII only.
            val total = 22L + entries.entries.sumOf { (name, payload) -> 76L + name.length * 2L + payload.size }
            require(total <= PimSessionFile.MAX_BYTES) { "Session exceeds 100 MB" }
            size = total.toInt()
        }

        fun encode() = ByteArray(size).also { write(it, 0) }

        override fun write(output: ByteArray, start: Int) {
            var position = start
            fun short(value: Int) { repeat(2) { output[position++] = (value ushr (8 * it)).toByte() } }
            fun int(value: Int) { repeat(4) { output[position++] = (value ushr (8 * it)).toByte() } }
            fun data(bytes: ByteArray) { bytes.copyInto(output, position); position += bytes.size }
            data class Entry(val name: ByteArray, val offset: Int, val size: Int, val crc: Int)
            val index = entries.map { (name, bytes) ->
                val entry = Entry(name.encodeToByteArray(), position - start, bytes.size, 0)
                int(0x04034b50); short(20); short(0x800); short(0); short(0); short(33)
                val checksumOffset = position
                int(0); int(entry.size); int(entry.size); short(entry.name.size); short(0)
                data(entry.name)
                bytes.write(output, position)
                val checksum = crc(output, position, entry.size)
                val end = position + entry.size
                position = checksumOffset
                int(checksum)
                position = end
                entry.copy(crc = checksum)
            }
            val centralOffset = position
            index.forEach { entry ->
                int(0x02014b50); short(20); short(20); short(0x800); short(0); short(0); short(33)
                int(entry.crc); int(entry.size); int(entry.size); short(entry.name.size); short(0); short(0)
                short(0); short(0); int(0); int(entry.offset); data(entry.name)
            }
            val centralSize = position - centralOffset
            int(0x06054b50); short(0); short(0); short(index.size); short(index.size)
            int(centralSize); int(centralOffset - start); short(0)
            check(position == start + size)
        }
    }

    fun encode(entries: Map<String, ByteArray>, feed: Boolean = false): ByteArray =
        Archive(entries.mapValues { Raw(it.value) }, feed).encode()

    class Slice(private val source: ByteArray, private val start: Int = 0, val size: Int = source.size) {
        operator fun get(index: Int) = source[start + index]
        fun copyOfRange(from: Int, to: Int) = source.copyOfRange(start + from, start + to)
        fun copy() = copyOfRange(0, size)
        fun slice(offset: Int, length: Int): Slice {
            require(offset >= 0 && length >= 0 && offset <= size - length)
            return Slice(source, start + offset, length)
        }
        fun checksum() = crc(source, start, size)
    }

    fun decode(bytes: ByteArray, feed: Boolean = false): Map<String, ByteArray> =
        read(Slice(bytes), feed).mapValues { it.value.copy() }

    fun read(bytes: Slice, feed: Boolean = false): Map<String, Slice> {
        require(bytes.size in 22..PimSessionFile.MAX_BYTES) { "Invalid ZIP size (maximum 100 MB)" }
        fun bounds(position: Int, size: Int) { require(position >= 0 && size >= 0 && position.toLong() + size <= bytes.size) { "Truncated ZIP" } }
        fun short(p: Int): Int { bounds(p, 2); return (bytes[p].toInt() and 255) or ((bytes[p + 1].toInt() and 255) shl 8) }
        fun int(p: Int): Int { bounds(p, 4); return short(p) or (short(p + 2) shl 16) }
        val end = (bytes.size - 22 downTo (bytes.size - 65557).coerceAtLeast(0)).firstOrNull { int(it) == 0x06054b50 && it + 22L + short(it + 20) == bytes.size.toLong() }
            ?: throw IllegalArgumentException("Missing ZIP directory")
        require(short(end + 4) == 0 && short(end + 6) == 0) { "Multi-volume ZIP is unsupported" }
        val count = short(end + 10)
        require(count in 1..entryLimit(feed) && short(end + 8) == count) { "Too many ZIP entries" }
        val centralSize = int(end + 12)
        val centralOffset = int(end + 16)
        require(centralOffset >= 0 && centralSize >= 0 && centralOffset.toLong() + centralSize == end.toLong()) { "Invalid ZIP directory" }
        var position = centralOffset
        var localEnd = 0
        var total = 0L
        val entries = linkedMapOf<String, Slice>()
        repeat(count) {
            bounds(position, 46)
            require(int(position) == 0x02014b50) { "Invalid ZIP directory entry" }
            val flags = short(position + 8)
            require(flags == 0 || flags == 0x800) { "Encrypted/streamed ZIP is unsupported" }
            require(short(position + 10) == 0 && short(position + 34) == 0) { "Only STORE entries are supported" }
            val checksum = int(position + 16)
            val size = int(position + 24)
            require(size >= 0 && int(position + 20) == size) { "Invalid STORE size" }
            total += size
            require(total <= PimSessionFile.MAX_BYTES) { "ZIP resources exceed 100 MB" }
            val nameSize = short(position + 28)
            val extraSize = short(position + 30)
            val commentSize = short(position + 32)
            bounds(position + 46, nameSize + extraSize + commentSize)
            val nameBytes = bytes.copyOfRange(position + 46, position + 46 + nameSize)
            val name = nameBytes.decodeToString(throwOnInvalidSequence = true)
            require(validPath(name, feed) && name !in entries) { "Invalid or duplicate ZIP path" }
            val offset = int(position + 42)
            require(offset == localEnd) { "Overlapping or hidden ZIP entries" }
            bounds(offset, 30)
            require(int(offset) == 0x04034b50 && short(offset + 6) == flags && short(offset + 8) == 0 && int(offset + 14) == checksum && int(offset + 18) == size && int(offset + 22) == size && short(offset + 26) == nameSize) { "ZIP entry metadata mismatch" }
            bounds(offset + 30, nameSize)
            require(bytes.copyOfRange(offset + 30, offset + 30 + nameSize).contentEquals(nameBytes)) { "ZIP path mismatch" }
            val dataStart = offset.toLong() + 30 + nameSize + short(offset + 28)
            val dataEnd = dataStart + size
            require(dataEnd <= centralOffset && dataStart <= centralOffset) { "Invalid ZIP entry bounds" }
            if (name == "session.json" || name == "feed.json") require(size <= 1024 * 1024) { "Manifest is too large" }
            else if (!feed) require(size <= com.yuri.im.schema.ImageAsset.MAX_BYTES) { "Image is too large" }
            val data = bytes.slice(dataStart.toInt(), size)
            require(data.checksum() == checksum) { "ZIP checksum mismatch" }
            entries[name] = data
            localEnd = dataEnd.toInt()
            position += 46 + nameSize + extraSize + commentSize
        }
        require(position == end && localEnd == centralOffset) { "Unexpected ZIP data" }
        return entries
    }
}
