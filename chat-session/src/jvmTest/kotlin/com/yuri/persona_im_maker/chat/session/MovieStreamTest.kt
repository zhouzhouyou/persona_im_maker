package com.yuri.persona_im_maker.chat.session

import com.yuri.persona_im_maker.chat.session.editor.*
import java.awt.image.BufferedImage
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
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
    fun indexPreservesTimingAndOffsetsAcrossBufferGrowth() = runBlocking {
        var index = byteArrayOf()
        val movie = JpegMovie(720, 1280, MovieSink { index = it })
        repeat(600) { i -> movie.add(ByteArray(1 + i % 7), if (i in 250..499) 67 else 50) }
        movie.finish()
        fun atom(tag: String): ByteBuffer {
            val offset = index.toString(Charsets.ISO_8859_1).indexOf(tag)
            check(offset >= 0)
            return ByteBuffer.wrap(index, offset + 8, index.size - offset - 8)
        }
        val times = atom("stts")
        assertEquals(listOf(3, 250, 50, 250, 67, 100, 50), List(7) { times.int })
        val sizes = atom("stsz")
        assertEquals(0, sizes.int)
        assertEquals(600, sizes.int)
        val offsets = atom("stco")
        assertEquals(600, offsets.int)
        var offset = 28
        repeat(600) { i ->
            assertEquals(1 + i % 7, sizes.int)
            assertEquals(offset, offsets.int)
            offset += 9 + i % 7
        }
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
