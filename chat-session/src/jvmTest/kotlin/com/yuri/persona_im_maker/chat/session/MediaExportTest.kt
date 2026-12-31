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
import java.io.File
import javax.imageio.ImageIO
import kotlin.test.*

class MediaExportTest {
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
