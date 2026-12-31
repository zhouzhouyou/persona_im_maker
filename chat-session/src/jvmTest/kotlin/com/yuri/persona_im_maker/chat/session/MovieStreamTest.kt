package com.yuri.persona_im_maker.chat.session

import com.yuri.persona_im_maker.chat.session.editor.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO
import kotlin.random.Random
import kotlin.test.*
import kotlinx.coroutines.*

class MovieStreamTest {
    @Test
    fun streamsPast64MiBWithoutRetainingInputFrames() = runBlocking {
        val image = BufferedImage(720, 1280, BufferedImage.TYPE_INT_RGB)
        val random = Random(3)
        image.setRGB(0, 0, 720, 1280, IntArray(720 * 1280) { random.nextInt() }, 0, 720)
        val jpeg = ByteArrayOutputStream().also { ImageIO.write(image, "jpeg", it) }.toByteArray()
        val file = File("build/large-sample.mov")
        var written = 0L
        desktopMovieDestination(file).record { sink ->
            val movie = JpegMovie(720, 1280, MovieSink { bytes ->
                sink.write(bytes)
                written += bytes.size
            })
            repeat(128) { index ->
                movie.add(jpeg, 50)
                assertEquals(20L + (jpeg.size + 8L) * (index + 1), written)
            }
            assertTrue(written > 64L * 1024 * 1024)
            // Reuse of an encoder buffer must never corrupt already written frames.
            jpeg.fill(0)
            movie.finish()
        }
        assertEquals(written, file.length())
    }

    @Test
    fun cancelAndFailurePreserveExistingMovie() = runBlocking {
        val directory = Files.createTempDirectory("pim-movie").toFile()
        try {
            val file = File(directory, "existing.mov").apply { writeText("old") }
            val destination = desktopMovieDestination(file)
            for (failure in listOf(CancellationException("cancel"), java.io.IOException("full"))) {
                val thrown = assertFails {
                    destination.record { sink ->
                        sink.write(ByteArray(16384))
                        throw failure
                    }
                }
                assertEquals(failure.message, thrown.message)
                assertEquals("old", file.readText())
                assertEquals(listOf(file), directory.listFiles()!!.toList())
            }
        } finally {
            directory.deleteRecursively()
        }
    }
}
