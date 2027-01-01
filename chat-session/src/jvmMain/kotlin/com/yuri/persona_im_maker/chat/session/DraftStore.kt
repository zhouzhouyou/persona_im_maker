package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.*
import kotlinx.coroutines.*
import java.nio.file.*

@Composable
internal actual fun rememberDraftStore(): DraftStore = remember {
    DesktopDraftStore(Paths.get(System.getProperty("user.home"), ".persona-im-maker"))
}

internal class DesktopDraftStore(private val folder: Path) : DraftStore {
    override suspend fun read(key: String) = withContext(Dispatchers.IO) {
        val file = folder.resolve(key)
        if (Files.notExists(file)) null else Files.readAllBytes(file)
    }

    override suspend fun write(key: String, bytes: ByteArray) = withContext(Dispatchers.IO) {
        Files.createDirectories(folder)
        val temp = Files.createTempFile(folder, key, ".tmp")
        try {
            Files.write(temp, bytes)
            Files.move(temp, folder.resolve(key), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temp)
        }
        Unit
    }
}
