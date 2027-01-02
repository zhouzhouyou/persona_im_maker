package com.yuri.persona_im_maker.chat.session

import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yuri.im.ui.resource.utils.decodeForDisplay
import com.yuri.im.ui.resource.utils.displaySize
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import javax.imageio.ImageIO
import com.yuri.im.schema.*
import com.yuri.persona.im.task.state.DataOf
import com.yuri.persona_im_maker.chat.session.editor.*
import com.russhwolf.settings.Settings
import kotlinx.coroutines.runBlocking
import kotlin.test.*

@OptIn(ExperimentalTestApi::class)
class PlaybackMemoryTest {
    private val chat = ChatSession("one", "", emptyList(), BackgroundParticle.NONE)

    @Test
    fun editingReusesPhotosAndUnlinkReleasesHistory() {
        val settings = java.lang.reflect.Proxy.newProxyInstance(
            Settings::class.java.classLoader, arrayOf(Settings::class.java)
        ) { _, method, _ -> error("Unexpected settings call: $method") } as Settings
        val model = ChatSessionEditorViewModel(settings, TemporaryMemoryCache())
        val photo = ImageAsset("a", "image/png", 1, 1, byteArrayOf(1))
        val message = ImageMessage(MessageSenderSelf, photo.id)
        model.replaceSession(chat.copy(messages = listOf(message), images = mapOf(photo.id to photo)), linking = true)
        val first = model.state.value
        assertTrue(sameDraft(first, first.copy(snackbarMessage = SnackbarMessage("saved"))))
        model.sendUIEvent(ChatSessionEditorUIEvent.AddEntry(PlainText("caption")))
        assertSame(first.images, model.state.value.images)
        assertFalse(sameDraft(first, model.state.value))
        val duplicate = ImageAsset("b", "image/png", 1, 1, photo.bytes.copyOf())
        model.sendUIEvent(ChatSessionEditorUIEvent.AddEntry(message.copy(imageId = "b"), duplicate))
        assertEquals(message, model.state.value.entries.last().chatMessage)
        assertSame(first.images, model.state.value.images)
        assertTrue(model.history.canUndo)
        model.unlink()
        assertNull(model.state.value.linkedId)
        assertTrue(model.state.value.images.isEmpty())
        assertTrue(model.state.value.entries.isEmpty())
        assertFalse(model.history.canUndo)
    }

    @Test fun thumbnailPreservesAspectRatioAndAlpha() = runComposeUiTest {
        val input = BufferedImage(1024, 512, BufferedImage.TYPE_INT_ARGB)
        input.createGraphics().apply {
            fillRect(512, 0, 512, 512)
            dispose()
        }
        val bytes = ByteArrayOutputStream().also { ImageIO.write(input, "png", it) }
        val asset = ImageAsset.fromBytes("photo", bytes.toByteArray())
        val thumbnail = asset.decodeForDisplay(asset.displaySize(256))
        assertEquals(256, thumbnail.width)
        assertEquals(128, thumbnail.height)
        val pixel = IntArray(1)
        thumbnail.readPixels(pixel, width = 1, height = 1)
        assertEquals(0, pixel[0] ushr 24)
        thumbnail.readPixels(pixel, startX = 200, width = 1, height = 1)
        assertEquals(255, pixel[0] ushr 24)
    }

    @Test
    fun landscapePhotosAreBoundedByTheBubbleWidth() {
        assertEquals(1170, VideoSize(1920, 1080).photoEdge)
        assertEquals(720, VideoSize.Default.photoEdge)
    }

    @Test
    fun onlyActivePlaybackRoutesRetainSnapshots() = runBlocking {
        val cache = TemporaryMemoryCache()
        cache.add(chat)
        cache.add(chat.copy(sessionID = "two"))
        cache.retainPlayback(listOf(ChatSessionEdit("two"), ChatSessionDisplay("one")))
        assertEquals(DataOf(listOf(chat)), cache.getAll())
        cache.retainPlayback(listOf(ChatSessionEdit("one")))
        assertEquals(DataOf(emptyList<ChatSession>()), cache.getAll())
    }

    @Test
    fun cachedPhotosCountOncePerIdAgainstExportLimit() = runComposeUiTest {
        val ids = (1..17).map { it.toString() }
        val session = chat.copy(
            messages = ids.map { ImageMessage(MessageSenderSelf, it) },
            images = ids.associateWith { ImageAsset(it, "image/png", 1000, 1000, byteArrayOf()) },
        )
        val bitmap = ImageBitmap(1000, 1000)
        val cached = ids.take(16).associateWith { bitmap }
        runBlocking {
            val repeated = session.messages.take(16) + session.messages.first()
            assertEquals(cached, preparePhotos(session, repeated, cached, 1000))
            // Reject the next photo before attempting to decode its empty payload.
            assertFailsWith<MediaTooLarge> { preparePhotos(session, cached = cached, targetWidth = 1000) }
        }
    }
}
