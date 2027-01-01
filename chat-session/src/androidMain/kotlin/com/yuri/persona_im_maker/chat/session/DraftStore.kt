package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import android.util.AtomicFile
import androidx.compose.ui.platform.LocalContext
import java.io.File

@Composable
internal actual fun rememberDraftStore(): DraftStore {
    val folder = LocalContext.current.noBackupFilesDir
    return remember(folder) { AndroidDraftStore(folder) }
}

private class AndroidDraftStore(private val folder: File) : DraftStore {
    override suspend fun read(key: String) = withContext(Dispatchers.IO) {
        val file = File(folder, key)
        if (file.exists() || File(folder, "$key.bak").exists()) AtomicFile(file).readFully() else null
    }

    override suspend fun write(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        val file = AtomicFile(File(folder, key))
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Throwable) {
            file.failWrite(out)
            throw e
        }
    }
}
