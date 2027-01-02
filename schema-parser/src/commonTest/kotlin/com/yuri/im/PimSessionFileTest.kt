package com.yuri.im

import com.yuri.im.json.PimSessionFile
import com.yuri.im.json.PimListFile
import com.yuri.im.json.StoredZip
import com.yuri.im.schema.*
import kotlin.test.*

class PimSessionFileTest {
    private val png = listOf(137,80,78,71,13,10,26,10,0,0,0,13,73,72,68,82,0,0,0,1,0,0,0,1,8,4,0,0,0,181,28,12,2,0,0,0,11,73,68,65,84,120,218,99,252,255,31,0,3,3,2,0,239,154,218,42,0,0,0,0,73,69,78,68,174,66,96,130).map { it.toByte() }.toByteArray()
    private val image = ImageAsset.fromBytes("photo", png)
    private fun session() = ChatSession("test-session", "My photos", listOf(
        ReceiveMessage(StandardMessageSender.SENDER_ANN, content = "Photo!"),
        ImageMessage(StandardMessageSender.SENDER_ANN, image.id),
        ImageMessage(MessageSenderSelf, image.id),
        PlainText("Next text"),
    ), BackgroundParticle.SAKURA, mapOf(image.id to image))

    @Test fun feedKeepsOrderedSelfContainedSessionsAndRejectsMissingFiles() {
        val row = FeedItem(session(), StandardMessageSender.SENDER_ANN, "周末", 2, 29, Weekday.Th, FeedStatus.HOLD)
        val feed = Feed("旅行", listOf(row, row.copy(sender = MessageSenderSelf, status = FeedStatus.READ)), BackgroundParticle.SNOWFLAKE)
        val bytes = PimListFile.encode(feed)
        assertEquals(feed, PimListFile.decode(bytes))
        val nested = StoredZip.decode(bytes, feed = true)
        assertContentEquals(PimSessionFile.encode(row.session), nested.getValue("sessions/1.pim"))
        val corrupt = nested.getValue("sessions/1.pim").copyOf().apply { this[50] = (this[50] + 1).toByte() }
        // Rebuild the outer checksum so the inner reader must detect the damage.
        assertFailsWith<IllegalArgumentException> {
            PimListFile.decode(StoredZip.encode(nested + ("sessions/1.pim" to corrupt), feed = true))
        }
        val scripted = feed.copy(script = "2-1 → 打开 2:1-3 → 返回")
        assertEquals(scripted, PimListFile.decode(PimListFile.encode(scripted)))
        val steps = listOf(PlaybackStep("test-session", replies = mapOf(3 to 1)), PlaybackStep("test-session", open = false, fromId = "test-session"))
        val prompt = row.copy(session = session().copy(messages = listOf(ReplyOptions(listOf("A", "B")))))
        val source = Feed("", listOf(prompt))
        val held = listOf(PlaybackStep("test-session", hold = true))
        assertEquals(held, PimListFile.decodeSteps(source, PimListFile.encodeSteps(source, held)))
        assertEquals(held, PimListFile.decode(PimListFile.encode(source.copy(steps = held))).steps)
        val order = listOf(PlaybackStep("test-session", replies = mapOf(0 to 1)))
        val sequence = PimListFile.encodeSteps(source, order)
        assertEquals(order, PimListFile.decodeSteps(source, sequence))
        val changed = prompt.copy(session = prompt.session.copy(messages = listOf(ReplyOptions(listOf("B", "A")))))
        assertTrue(PimListFile.decodeSteps(Feed("", listOf(changed)), sequence).single().replies.isEmpty())
        assertEquals(steps, PimListFile.decode(PimListFile.encode(feed.copy(steps = steps))).steps)
        val entries = StoredZip.decode(bytes, feed = true)
        assertEquals(session(), PimSessionFile.decode(entries.getValue("sessions/1.pim")))
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(bytes) }
        assertFailsWith<IllegalArgumentException> { PimListFile.decode(PimSessionFile.encode(session())) }
        assertFailsWith<IllegalArgumentException> {
            PimListFile.decode(StoredZip.encode(entries - "sessions/0.pim", feed = true))
        }
        assertFailsWith<IllegalArgumentException> { row.copy(day = 30) }
    }

    @Test fun mixedSessionRoundTripsBinaryResourceOnce() {
        val original = session()
        val bytes = PimSessionFile.encode(original)
        assertEquals(original, PimSessionFile.decode(bytes))
        val entries = StoredZip.decode(bytes)
        assertEquals(setOf("session.json", "images/photo.png"), entries.keys)
        assertContentEquals(png, entries.getValue("images/photo.png"))
        val manifest = entries.getValue("session.json").decodeToString()
        assertTrue(manifest.contains("\"formatVersion\": 1"))
        assertFalse(manifest.contains("base64"))
    }

    @Test fun exportSkipsUnusedImagesAndChecksReferencedIds() {
        val unused = ImageAsset.fromBytes("unused", png)
        val original = session()
        val extra = original.copy(images = original.images + (unused.id to unused))
        assertContentEquals(PimSessionFile.encode(original), PimSessionFile.encode(extra))
        assertFailsWith<IllegalArgumentException> {
            PimSessionFile.encode(original.copy(images = mapOf(image.id to unused)))
        }
    }

    @Test fun missingResourceAndInvalidMetadataAreRejected() {
        val entries = StoredZip.decode(PimSessionFile.encode(session()))
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(StoredZip.encode(entries - "images/photo.png")) }
        val invalid = entries + ("session.json" to entries.getValue("session.json").decodeToString().replace("\"width\": 1", "\"width\": 999").encodeToByteArray())
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(StoredZip.encode(invalid)) }
        assertFailsWith<IllegalArgumentException> { PimSessionFile.encode(session().copy(images = emptyMap())) }
    }

    @Test fun corruptTruncatedAndUnexpectedEntriesAreRejected() {
        val bytes = PimSessionFile.encode(session())
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(bytes.copyOf(bytes.size - 5)) }
        val broken = bytes.copyOf().apply { this[50] = (this[50].toInt() xor 1).toByte() }
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(broken) }
        assertFailsWith<IllegalArgumentException> { StoredZip.encode(mapOf("../secret" to png)) }
        val entries = StoredZip.decode(bytes) + ("images/undeclared.png" to png)
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(StoredZip.encode(entries)) }
    }

    @Test fun resourceIdAndInputLimitsAreValidated() {
        assertFailsWith<IllegalArgumentException> { ImageAsset.fromBytes("../bad", png) }
        assertFailsWith<IllegalArgumentException> { ImageAsset.fromBytes("bad", byteArrayOf(1,2,3)) }
        assertFailsWith<IllegalArgumentException> { ImageAsset.fromBytes("large", ByteArray(ImageAsset.MAX_BYTES + 1)) }
        val wide = png.copyOf().apply { this[16] = 1 }
        assertFailsWith<IllegalArgumentException> { ImageAsset.fromBytes("wide", wide) }
    }

    @Test fun duplicateResourceIdsAndNewerFormatAreRejected() {
        val entries = StoredZip.decode(PimSessionFile.encode(session()))
        val json = entries.getValue("session.json").decodeToString()
        val newer = entries + ("session.json" to json.replace("\"formatVersion\": 1", "\"formatVersion\": 2").encodeToByteArray())
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(StoredZip.encode(newer)) }
        val duplicate = json.replace("\"images\": [", "\"images\": [{\"id\":\"photo\",\"mimeType\":\"image/png\",\"width\":1,\"height\":1},")
        assertFailsWith<IllegalArgumentException> { PimSessionFile.decode(StoredZip.encode(entries + ("session.json" to duplicate.encodeToByteArray()))) }
    }
}
