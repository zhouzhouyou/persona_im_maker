package com.yuri.persona_im_maker.chat.session.editor

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFileSaver
import kotlinx.coroutines.*
import java.io.File
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*

internal actual suspend fun pickMovieDestination(name: String): MovieDestination? {
    val file = FileKit.openFileSaver(suggestedName = name, extension = "mov") ?: return null
    return desktopMovieDestination(file.file)
}

internal fun desktopMovieDestination(file: File) = MovieDestination { record ->
    // Stage beside the target so cancellation never truncates a previously saved movie.
    val target = file.toPath().toAbsolutePath()
    val temp = withContext(NonCancellable + Dispatchers.IO) {
        Files.createTempFile(target.parent, ".persona-", ".part")
    }
    try {
        val stream = withContext(NonCancellable + Dispatchers.IO) { Files.newOutputStream(temp).buffered() }
        try {
            record(MovieSink { bytes -> withContext(Dispatchers.IO) { stream.write(bytes) } })
        } finally {
            withContext(NonCancellable + Dispatchers.IO) { stream.close() }
        }
        withContext(Dispatchers.IO) {
            try {
                Files.move(temp, target, ATOMIC_MOVE, REPLACE_EXISTING)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, target, REPLACE_EXISTING)
            }
        }
    } finally {
        withContext(NonCancellable + Dispatchers.IO) { Files.deleteIfExists(temp) }
    }
}

internal actual fun needsMovieDownload() = false
internal actual suspend fun loadMovieSupport() = Unit
