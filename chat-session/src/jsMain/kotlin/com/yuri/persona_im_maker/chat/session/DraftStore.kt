@file:OptIn(kotlin.js.ExperimentalWasmJsInterop::class)
package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import io.github.vinceglb.filekit.PlatformFile
import io.github.vinceglb.filekit.readBytes
import io.github.vinceglb.filekit.utils.toBitsArray
import kotlin.js.*
import org.w3c.files.File

private external fun personaDraft(key: String, file: File?): Promise<File?>

@Composable
internal actual fun rememberDraftStore(): DraftStore = BrowserDraftStore

private object BrowserDraftStore : DraftStore {
    override suspend fun read(key: String): ByteArray? =
        personaDraft(key, null).await<File?>()?.let { PlatformFile(it).readBytes() }

    override suspend fun write(key: String, bytes: ByteArray) {
        personaDraft(key, File(bytes.toBitsArray(), key)).await<File?>()
    }
}
