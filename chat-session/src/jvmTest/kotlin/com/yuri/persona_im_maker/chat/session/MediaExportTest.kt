package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.*
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.yuri.persona_im_maker.chat.session.play.ChatSessionView
import androidx.compose.ui.test.v2.runComposeUiTest
import androidx.compose.ui.test.v2.runDesktopComposeUiTest
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.editor.*
import com.yuri.persona_im_maker.chat.session.feed.exportSession
import com.yuri.persona_im_maker.chat.session.feed.compileScript
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

class MediaExportTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun feedExportsListAndVisitsChatsWithSeparateReplyChoices() = runComposeUiTest {
        val senders = StandardMessageSender.entries.drop(1).take(9)
        val feed = Feed("Feed", senders.mapIndexed { index, sender ->
            val text = listOf("今晚去车站碰头吧！", "下午一起去图书馆吗？", "今天的委托完成了。", "Ready?", "明天见", "OK")[index % 6]
            val messages = listOf(ReceiveMessage(sender, content = text), ReplyOptions(listOf("Yes", "No")))
            FeedItem(ChatSession("test$index", text, messages, BackgroundParticle.NONE),
                sender, text, month = if (index == 2) 12 else 3, day = if (index == 3) 4 else 19,
                weekday = Weekday.entries[(6 + index) % 7], status = FeedStatus.entries[index % 3])
        })
        val request = mutableStateOf<MediaRequest?>(null)
        var error: String? = null
        var done = false
        val png = File("build/feed.png")
        mainClock.autoAdvance = false
        setContent {
            request.value?.let {
                MediaExport(it, {}, { error = it }, { done = true }, { png.writeBytes(it); done = true })
            }
        }
        fun render(value: MediaRequest) {
            done = false
            request.value = value
            waitUntil(timeoutMillis = 30000) {
                mainClock.advanceTimeByFrame()
                Thread.sleep(2)
                done || error != null
            }
            assertNull(error)
        }
        render(MediaRequest(feed.exportSession(), false, 1f, feed = feed))
        val image = ImageIO.read(png)
        assertEquals(720, image.width)
        assertEquals(1280, image.height)
        val roleColor = ResourceUtil.getSenderBackgroundColor(senders.first()).toArgb()
        assertTrue(image.getRGB(0, 120, 240, 200, null, 0, 240).count { it == roleColor } > 100)
        // Sample the rendered silhouette just inside the top and bottom of each 65dp plate.
        // A bevel at the top-right or a bent diagonal moves the midpoint off the straight line.
        for (top in listOf(158, 332)) {
            fun edge(y: Int) = (image.width - 1 downTo 320).first { x ->
                image.getRGB(x, y) == java.awt.Color.BLACK.rgb
            }
            val upper = edge(top + 2)
            val middle = edge(top + 64)
            val lower = edge(top + 126)
            assertTrue(upper > middle && middle > lower)
            assertTrue(kotlin.math.abs(upper + lower - 2 * middle) <= 2)
        }
        for (full in listOf(false, true)) {
            val movie = File("build/feed-$full.mov")
            val visits = feed.compileScript(if (full) "9 → 1 → 打开 2 → 返回 → 打开 2:2" else "1-9").visits
            val size = if (full) VideoSize(640, 360) else VideoSize.Default
            render(MediaRequest(feed.exportSession(), true, 2f, if (full) mapOf(1 to 1, 2 to 0) else emptyMap(),
                desktopMovieDestination(movie), feed, visits, size))
            movie.inputStream().use {
                assertEquals("ftyp", it.readNBytes(28).decodeToString(4, 8))
                val frame = ImageIO.read(it)
                assertEquals(size.width, frame.width)
                assertEquals(size.height, frame.height)
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun playerAndExportMatchWithinAntialiasingTolerance() = runDesktopComposeUiTest(720, 1280) {
        val session = ChatSession("same", "test", listOf(
            ReceiveMessage(StandardMessageSender.SENDER_RYUJI, content = "今天去哪？")
        ), BackgroundParticle.NONE)
        val exporting = mutableStateOf(false)
        val png = mutableStateOf<ByteArray?>(null)
        mainClock.autoAdvance = false
        setContent {
            if (exporting.value) {
                MediaExport(MediaRequest(session, false, 1f), {}, { fail(it) }, { fail("Unexpected video") }, { png.value = it })
            } else {
                CompositionLocalProvider(LocalDensity provides Density(2f)) {
                    Box(Modifier.width(360.dp).testTag("player")) { ChatSessionView(session, {}) }
                }
            }
        }
        mainClock.advanceTimeBy(1200)
        val player = onNodeWithTag("player").captureToImage()
        assertEquals(720, player.width)
        exporting.value = true
        waitUntil(timeoutMillis = 10000) {
            mainClock.advanceTimeByFrame()
            png.value != null
        }
        val image = ImageIO.read(assertNotNull(png.value).inputStream())
        // Exclude the randomized header and typing indicator above and below the 90dp row.
        val expected = IntArray(720 * 180)
        player.readPixels(expected, startY = 200, height = 180)
        val actual = image.getRGB(0, 200, 720, 180, null, 0, 720)
        // Screen and offscreen Skia surfaces can round antialiased edges differently.
        for (i in expected.indices) {
            for (shift in 0..24 step 8) {
                val a = (expected[i] ushr shift) and 255
                val b = (actual[i] ushr shift) and 255
                assertTrue(kotlin.math.abs(a - b) <= 2, "Pixel (${i % 720}, ${i / 720}) differs")
            }
        }
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun rendersWholeTranscriptAndDecodableMovieSamples() = runComposeUiTest {
        val sender = StandardMessageSender.SENDER_RYUJI
        val request = mutableStateOf<MediaRequest?>(null)
        val result = mutableStateOf<ByteArray?>(null)
        val saved = mutableStateOf(false)
        val error = mutableStateOf<String?>(null)
        mainClock.autoAdvance = false
        setContent {
            request.value?.let {
                MediaExport(it, {}, { error.value = it }, { saved.value = true }, { result.value = it })
            }
        }
        fun export(chat: ChatSession, file: File? = null, choices: Map<Int, Int> = emptyMap()) {
            result.value = null
            saved.value = false
            request.value = MediaRequest(chat, file != null, 1f, choices, file?.let(::desktopMovieDestination))
            waitUntil(timeoutMillis = 30000) {
                mainClock.advanceTimeByFrame()
                Thread.sleep(3)
                result.value != null || saved.value || error.value != null
            }
            assertNull(error.value)
            assertEquals(file != null, saved.value)
        }
        val chat = ChatSession("demo", "放学以后", listOf(
            ReceiveMessage(sender, content = "今天去哪？"),
            PlainText("去咖啡店吧！"),
            ReceiveMessage(sender, content = "好啊！我刚好在车站附近。你们想几点出发？"),
            ReplyOptions(listOf("现在就走", "下午四点", "等大家到齐")),
            ReceiveMessage(sender, content = "行，那就一会儿见！"),
            PlainText("See you there!"),
            ReceiveMessage(sender, content = "别忘了带伞。"),
        ), BackgroundParticle.SAKURA)
        export(chat)
        val png = assertNotNull(result.value)
        val image = ImageIO.read(png.inputStream())
        assertEquals(720, image.width)
        assertTrue(image.height > 1280)
        val roleColor = ResourceUtil.getSenderBackgroundColor(sender).toArgb()
        val avatarPixels = image.getRGB(0, 200, 236, 180, null, 0, 236)
        assertTrue(avatarPixels.count { it == roleColor } > 500, "Missing sender-colored avatar frame")
        val movie = File("build/sample.mov")
        export(chat, movie, mapOf(3 to 1))
        val frame = movie.inputStream().buffered().use {
            assertEquals("ftyp", it.readNBytes(28).decodeToString(4, 8))
            ImageIO.read(it)
        }
        assertEquals(720, frame.width)
        assertEquals(1280, frame.height)
        val asset = ImageAsset.fromBytes("sample", png)
        val photos = chat.copy(
            messages = listOf(ImageMessage(sender, asset.id), ImageMessage(MessageSenderSelf, asset.id)),
            images = mapOf(asset.id to asset),
        )
        export(photos)
        val photoPng = assertNotNull(result.value)
        val photoMovie = File("build/sample-photos.mov")
        export(photos, photoMovie)
        assertEquals("ftyp", photoMovie.inputStream().use { it.readNBytes(8) }.decodeToString(4, 8))
        assertTrue(ImageIO.read(photoPng.inputStream()).height > 1280)
        File("build/sample.png").writeBytes(png)
    }
}
