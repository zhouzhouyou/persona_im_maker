package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.runtime.*
import com.yuri.im.schema.ImageAsset
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEditorViewEvent.UpdateEntries

/** Snapshots reuse unchanged entries and image buffers. Only message edits participate. */
internal class MessageHistory(
    private val limit: Int = 50,
    private val imageBudget: Long = ImageAsset.MAX_SESSION_BYTES.toLong(),
) {
    private val past = ArrayDeque<UpdateEntries>()
    private val future = ArrayDeque<UpdateEntries>()
    private var dragging = false
    private var grouped = false
    var canUndo by mutableStateOf(false)
        private set
    var canRedo by mutableStateOf(false)
        private set

    fun clear() {
        past.clear()
        future.clear()
        drag(false)
        refresh()
    }

    fun drag(active: Boolean) {
        dragging = active
        grouped = false
    }

    fun record(before: UpdateEntries, after: UpdateEntries, move: Boolean = false) {
        if (before == after) return
        val push = !move || !grouped
        val newImages = push && past.lastOrNull()?.images !== before.images
        if (push) past.addLast(before)
        grouped = dragging && move
        if (grouped && past.last() == after) {
            // Returning to the original position should not consume an undo.
            past.removeLast()
            grouped = false
        }
        future.clear()
        while (past.size > limit) past.removeFirst()
        // Count retained buffers once, without hashing the image bytes.
        if (newImages && before.images.isNotEmpty()) {
            val seen = mutableMapOf<String, ImageAsset>()
            var bytes = 0L
            for (i in past.lastIndex downTo 0) {
                for ((id, asset) in past[i].images) {
                    if (seen.put(id, asset) !== asset) bytes += asset.bytes.size
                }
                if (bytes > imageBudget) {
                    repeat(i + 1) { past.removeFirst() }
                    break
                }
            }
        }
        refresh()
    }

    fun restore(current: UpdateEntries, redo: Boolean): UpdateEntries? {
        val source = if (redo) future else past
        val target = if (redo) past else future
        val snapshot = source.removeLastOrNull() ?: return null
        target.addLast(current)
        drag(false)
        refresh()
        return snapshot
    }

    private fun refresh() {
        canUndo = past.isNotEmpty()
        canRedo = future.isNotEmpty()
    }
}
