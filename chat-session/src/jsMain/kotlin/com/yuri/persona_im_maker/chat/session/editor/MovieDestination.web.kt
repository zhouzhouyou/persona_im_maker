@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.yuri.persona_im_maker.chat.session.editor

import io.github.vinceglb.filekit.utils.toBitsArray
import kotlinx.coroutines.*
import kotlin.js.*
import org.w3c.files.Blob

private external interface BrowserMovie {
    fun open(): Promise<Unit>
    fun write(chunk: Blob): Promise<Unit>
    fun commit(): Promise<Unit>
    fun abort(): Promise<Unit>
}

private external fun pickPersonaMovie(filename: String): Promise<BrowserMovie?>

internal actual suspend fun pickMovieDestination(name: String): MovieDestination? {
    val output = pickPersonaMovie("$name.mov").await<BrowserMovie?>() ?: return null
    return MovieDestination { record ->
        try {
            withContext(NonCancellable) { output.open().await<Unit>() }
            currentCoroutineContext().ensureActive()
            record(MovieSink { bytes ->
                output.write(Blob(bytes.toBitsArray())).await<Unit>()
            })
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) { output.commit().await<Unit>() }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { runCatching { output.abort().await<Unit>() } }
            throw failure
        }
    }
}

private external fun personaMovieReady(): Boolean
private external fun loadPersonaMovie(): Promise<Unit>

internal actual fun needsMovieDownload() = !personaMovieReady()

internal actual suspend fun loadMovieSupport() {
    loadPersonaMovie().await<Unit>()
}
