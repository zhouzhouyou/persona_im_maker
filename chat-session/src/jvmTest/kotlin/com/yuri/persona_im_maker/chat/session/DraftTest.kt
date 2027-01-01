package com.yuri.persona_im_maker.chat.session

import com.yuri.im.json.PimListFile
import com.yuri.im.json.PimSessionFile
import com.yuri.im.schema.*
import kotlinx.coroutines.*
import java.nio.file.Files
import kotlin.test.*

class DraftTest {
    @Test
    fun newYearListOnlyAppearsWithoutASavedDraft() = runBlocking {
        var saved: ByteArray? = null
        val store = object : DraftStore {
            override suspend fun read(key: String) = saved
            override suspend fun write(key: String, bytes: ByteArray) = error("unexpected write")
        }
        val initial = listDraft(store).apply { load() }
        assertEquals(SaveStatus.EMPTY, initial.status)
        val sample = initial.value
        assertEquals(14, sample.items.size)
        assertEquals(sample.items.map { it.session.sessionID }, sample.steps.map { it.sessionId })
        assertTrue(sample.steps.all { it.open && it.hold && it.back && it.replies.isEmpty() })
        assertEquals(sample, PimListFile.decode(PimListFile.encode(sample)))
        for (feed in listOf(Feed("", emptyList()), Feed("Mine", sample.items.take(1)))) {
            saved = PimListFile.encode(feed)
            val draft = listDraft(store).apply { load() }
            assertEquals(SaveStatus.SAVED, draft.status)
            assertEquals(feed, draft.value)
        }
    }

    private val chat = ChatSession("id", "single", listOf(PlainText("hi")), BackgroundParticle.NONE)

    @Test
    fun loadingOneDraftDoesNotBlockAnotherOrOverwriteTheSession() = runBlocking {
        val release = CompletableDeferred<Unit>()
        val store = object : DraftStore {
            override suspend fun read(key: String): ByteArray? {
                if (key == "slow") release.await()
                return if (key == "slow") PimSessionFile.encode(chat) else null
            }
            override suspend fun write(key: String, bytes: ByteArray) = error("unexpected write")
        }
        fun draft(key: String) = Draft(key, chat.copy(alias = "sample"), store, PimSessionFile::decode, PimSessionFile::encode)
        val slow = draft("slow")
        val fast = draft("fast")
        val loading = launch(start = CoroutineStart.UNDISPATCHED) { slow.load() }
        fast.load()
        assertTrue(fast.ready)
        assertFalse(slow.ready)
        release.complete(Unit)
        loading.join()
        assertTrue(slow.ready)
        assertEquals(chat, slow.value)
    }

    @Test
    fun continuousTypingHasBoundedWritesAndPersistsTheLastEdit() = runBlocking {
        val saved = mutableListOf<String>()
        val store = object : DraftStore {
            override suspend fun read(key: String): ByteArray? = null
            override suspend fun write(key: String, bytes: ByteArray) { saved += bytes.decodeToString() }
        }
        val draft = Draft("test", "", store, { it.decodeToString() }, { it.encodeToByteArray() })
        val writer = launch { draft.writeChanges() }
        try {
            repeat(24) { draft.update(it.toString()); delay(55) }
            withTimeout(3000) { while (draft.status != SaveStatus.SAVED) delay(10) }
            assertEquals("23", saved.last())
            assertTrue(saved.size in 2..3, "Expected a checkpoint and the final edit, got $saved")
        } finally {
            writer.cancelAndJoin()
        }
    }

    @Test
    fun separateProjectsPersistOnlyTheirLatestEdits() = runBlocking {
        val folder = Files.createTempDirectory("persona-drafts")
        try {
            val store = DesktopDraftStore(folder)
            val single = Draft("chat.pim", chat, store, PimSessionFile::decode, PimSessionFile::encode)
            val list = Draft("feed.piml", Feed("", emptyList()), store, PimListFile::decode, PimListFile::encode)
            val writers = listOf(launch { single.writeChanges() }, launch { list.writeChanges() })
            single.update(chat.copy(alias = "edited"))
            list.update(Feed("list", listOf(FeedItem(chat, StandardMessageSender.SENDER_ANN))))
            single.update(chat.copy(alias = "final"))
            withTimeout(5000) {
                while (single.status != SaveStatus.SAVED || list.status != SaveStatus.SAVED) delay(20)
            }
            writers.forEach { it.cancelAndJoin() }
            val reopened = DesktopDraftStore(folder)
            assertEquals("final", PimSessionFile.decode(reopened.read("chat.pim")!!).alias)
            assertEquals(chat, PimListFile.decode(reopened.read("feed.piml")!!).items.single().session)
            assertNull(reopened.read("missing"))
        } finally {
            folder.toFile().deleteRecursively()
        }
    }

    @Test
    fun corruptDraftIsNotOverwrittenByEdits() = runBlocking {
        val store = object : DraftStore {
            override suspend fun read(key: String) = byteArrayOf(1, 2)
            override suspend fun write(key: String, bytes: ByteArray) = error("unavailable")
        }
        val draft = Draft("chat.pim", chat, store, PimSessionFile::decode, PimSessionFile::encode)
        draft.load()
        draft.update(chat.copy(alias = "edit"))
        assertTrue(draft.ready)
        assertEquals(SaveStatus.UNREADABLE, draft.status)
        val writer = launch { draft.writeChanges() }
        draft.save()
        withTimeout(5000) { while (draft.status == SaveStatus.SAVING) delay(20) }
        assertEquals(SaveStatus.FAILED, draft.status)
        writer.cancelAndJoin()
    }
}
