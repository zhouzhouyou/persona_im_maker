package com.yuri.persona_im_maker.chat.session.editor

internal fun interface MovieSink {
    suspend fun write(bytes: ByteArray)
}

/** Open only when recording begins. Commit on success, release resources on cancellation or error. */
internal fun interface MovieDestination {
    suspend fun record(block: suspend (MovieSink) -> Unit)
}

internal expect fun needsMovieDownload(): Boolean
internal expect suspend fun loadMovieSupport()
internal expect suspend fun pickMovieDestination(name: String): MovieDestination?

/** One self-sized mdat per JPEG allows forward-only writes, including Android content URIs. */
internal class JpegMovie(private val width: Int, private val height: Int, private val sink: MovieSink) {
    private val sizes = mutableListOf<Int>()
    private val durations = mutableListOf<Int>()
    private var duration = 0L
    private var payload = 0L

    suspend fun add(jpeg: ByteArray, millis: Int) {
        require(millis > 0 && jpeg.isNotEmpty())
        val header = ByteArray(if (sizes.isEmpty()) 28 else 8)
        Writer(header).apply {
            if (sizes.isEmpty()) atom("ftyp") { tag("qt  "); int(0); tag("qt  ") }
            int(jpeg.size + 8)
            tag("mdat")
        }
        sink.write(header)
        sink.write(jpeg)
        sizes += jpeg.size
        durations += millis
        duration += millis
        payload += jpeg.size + 8L
    }

    suspend fun finish() {
        check(sizes.isNotEmpty())
        // Only the sample index remains in memory. No seeking or rereading media data.
        val length = Writer(null).apply { writeIndex() }.position
        val index = ByteArray(length)
        Writer(index).writeIndex()
        sink.write(index)
    }

    private fun Writer.writeIndex() {
        val extended = duration >= 0xffffffffL
        fun times(flags: Int, track: Boolean = false) {
            int(if (extended) (1 shl 24) or flags else flags)
            zeros(if (extended) 16 else 8)
            if (track) { int(1); int(0) } else int(1000)
            if (extended) long(duration) else int(duration.toInt())
        }
        atom("moov") {
            atom("mvhd") {
                times(0); int(65536); short(256)
                zeros(10); matrix(); zeros(24); int(2)
            }
            atom("trak") {
                atom("tkhd") {
                    times(7, track = true)
                    zeros(16); matrix(); int(width shl 16); int(height shl 16)
                }
                atom("mdia") {
                    atom("mdhd") { times(0); int(0) }
                    handler("mhlr", "vide")
                    atom("minf") {
                        atom("vmhd") { int(1); zeros(8) }
                        handler("dhlr", "alis")
                        atom("dinf") {
                            atom("dref") { int(0); int(1); atom("alis") { int(1) } }
                        }
                        atom("stbl") {
                            atom("stsd") {
                                int(0); int(1)
                                atom("jpeg") {
                                    zeros(6); short(1); zeros(16)
                                    short(width); short(height)
                                    int(72 shl 16); int(72 shl 16); int(0); short(1)
                                    zeros(32); short(24); short(-1)
                                }
                            }
                            atom("stts") {
                                int(0); int(sizes.size)
                                durations.forEach { int(1); int(it) }
                            }
                            atom("stsc") { int(0); int(1); int(1); int(1); int(1) }
                            atom("stsz") { int(0); int(0); int(sizes.size); sizes.forEach { int(it) } }
                            val wideOffsets = payload + 20 > 0xffffffffL
                            atom(if (wideOffsets) "co64" else "stco") {
                                int(0); int(sizes.size)
                                var offset = 28L // ftyp plus the first mdat header
                                sizes.forEach { size ->
                                    if (wideOffsets) long(offset) else int(offset.toInt())
                                    offset += size + 8L
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private class Writer(val output: ByteArray?) {
        var position = 0
        fun bytes(data: ByteArray) {
            if (output != null) data.copyInto(output, position)
            position += data.size
        }
        fun zeros(count: Int) { position += count }
        fun tag(value: String) = bytes(value.encodeToByteArray())
        fun short(value: Int) {
            output?.set(position, (value ushr 8).toByte())
            output?.set(position + 1, value.toByte())
            position += 2
        }
        fun int(value: Int) { short(value ushr 16); short(value) }
        fun long(value: Long) { int((value ushr 32).toInt()); int(value.toInt()) }
        fun atom(type: String, body: Writer.() -> Unit) {
            val start = position
            zeros(4); tag(type); body()
            val end = position
            position = start
            int(end - start)
            position = end
        }
        fun matrix() { int(65536); zeros(12); int(65536); zeros(12); int(1 shl 30) }
        fun handler(component: String, type: String) {
            atom("hdlr") { int(0); tag(component); tag(type); zeros(13) }
        }
    }
}

internal class MediaTooLarge : Exception()
