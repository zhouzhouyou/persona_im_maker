@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)

package com.yuri.persona_im_maker.chat.session.editor

import io.github.vinceglb.filekit.utils.toJsArray
import kotlinx.coroutines.*
import kotlin.js.*
import org.w3c.files.Blob

private external interface BrowserMovie : JsAny {
    fun open(): Promise<JsAny?>
    fun write(chunk: Blob): Promise<JsAny?>
    fun commit(): Promise<JsAny?>
    fun abort(): Promise<JsAny?>
}

private external fun pickPersonaMovie(filename: String): Promise<BrowserMovie?>

internal actual suspend fun pickMovieDestination(name: String): MovieDestination? {
    val output = pickPersonaMovie("$name.mov").await<BrowserMovie?>() ?: return null
    return MovieDestination { record ->
        try {
            withContext(NonCancellable) { output.open().await<JsAny?>() }
            currentCoroutineContext().ensureActive()
            record(MovieSink { bytes ->
                output.write(Blob(bytes.toJsArray())).await<JsAny?>()
            })
            currentCoroutineContext().ensureActive()
            withContext(NonCancellable) { output.commit().await<JsAny?>() }
        } catch (failure: Throwable) {
            withContext(NonCancellable) { runCatching { output.abort().await<JsAny?>() } }
            throw failure
        }
    }
}

private external fun personaMovieReady(): Boolean
private external fun loadPersonaMovie(): Promise<JsAny?>

internal actual fun needsMovieDownload() = !personaMovieReady()

internal actual suspend fun loadMovieSupport() {
    loadPersonaMovie().await<JsAny?>()
}
