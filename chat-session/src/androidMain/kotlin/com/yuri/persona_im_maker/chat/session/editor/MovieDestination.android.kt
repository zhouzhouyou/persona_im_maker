package com.yuri.persona_im_maker.chat.session.editor

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.delete
import io.github.vinceglb.filekit.sink
import kotlinx.coroutines.*
import kotlinx.io.buffered

internal actual suspend fun pickMovieDestination(name: String): MovieDestination? {
    // SAF CreateDocument gives us a new document, possibly backed by a non-seekable provider.
    val document = FileKit.openFileSaver(suggestedName = name, extension = "mov") ?: return null
    return MovieDestination { record ->
        try {
            val stream = withContext(NonCancellable + Dispatchers.IO) { document.sink().buffered() }
            try {
                record(MovieSink { bytes -> withContext(Dispatchers.IO) { stream.write(bytes) } })
            } finally {
                withContext(NonCancellable + Dispatchers.IO) { stream.close() }
            }
        } catch (failure: Throwable) {
            withContext(NonCancellable + Dispatchers.IO) { runCatching { document.delete() } }
            throw failure
        }
    }
}

internal actual fun needsMovieDownload() = false
internal actual suspend fun loadMovieSupport() = Unit
