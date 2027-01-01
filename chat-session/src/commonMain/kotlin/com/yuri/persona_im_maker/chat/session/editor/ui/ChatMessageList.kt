package com.yuri.persona_im_maker.chat.session.editor.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.MessageSenderSelf
import com.yuri.im.schema.ImageAsset
import com.yuri.im.schema.ImageMessage
import com.yuri.im.ui.resource.utils.EmbeddedImage
import com.yuri.im.schema.PlainText
import com.yuri.im.schema.ReceiveMessage
import com.yuri.im.schema.ReplyOptions
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.Delete
import com.yuri.im.ui.resource.icon.myiconpack.Play
import com.yuri.persona_im_maker.chat.session.play_here
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.ChatSessionRes
import com.yuri.persona_im_maker.chat.session.btn_delete
import com.yuri.persona_im_maker.chat.session.image_message
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun ChatMessageList(
    onDrag: (Boolean) -> Unit,
    selectedId: Int?,
    listState: () -> LazyListState,
    entries: List<ChatSessionEntry>,
    images: Map<String, ImageAsset>,
    onDelete: (ChatSessionEntry) -> Unit,
    onEdit: (ChatSessionEntry) -> Unit,
    onPlay: (ChatSessionEntry) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    val reorderableLazyListState = rememberReorderableLazyListState(listState()) { from, to ->
        onMove(from.key as Int, to.key as Int)
    }

    val list = listState()
    var reveal by remember { mutableStateOf<Int?>(null) }
    LaunchedEffect(reveal) {
        val id = reveal ?: return@LaunchedEffect
        val index = entries.indexOfFirst { it.id == id }
        if (index < 0) {
            reveal = null
            return@LaunchedEffect
        }
        withFrameMillis { }
        val layout = list.layoutInfo
        val row = layout.visibleItemsInfo.firstOrNull { it.key == id }
        if (row == null || row.offset < 0 || row.offset + row.size > layout.viewportEndOffset) {
            list.scrollToItem(index)
        }
        reveal = null
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = list,
        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        itemsIndexed(entries, key = { _, entry -> entry.id }) { index, entry ->
            ReorderableItem(reorderableLazyListState, key = entry.id) { isDragging ->
                ChatMessageCard(
                    selected = entry.id == selectedId,
                    dragging = isDragging,
                    entry = entry,
                    image = (entry.chatMessage as? ImageMessage)?.imageId?.let(images::get),
                    handle = {
                        if (entries.size > 1) MessageHandle(this@ReorderableItem, index, entries.lastIndex, onDrag) { target ->
                            onMove(entry.id, entries[target].id)
                            reveal = entry.id
                        } else Spacer(Modifier.width(12.dp))
                    },
                    onDelete = { onDelete(entry) },
                    onPlay = { onPlay(entry) },
                    onEdit = { onEdit(entry) }
                )
            }
        }
    }
}

@Composable
private fun ChatMessageCard(
    selected: Boolean,
    dragging: Boolean,
    entry: ChatSessionEntry,
    image: ImageAsset?,
    handle: @Composable () -> Unit,
    onDelete: () -> Unit,
    onPlay: () -> Unit,
    onEdit: () -> Unit
) {
    Card(
        onClick = onEdit,
        colors = if (selected || dragging) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer) else CardDefaults.cardColors(),
        border = if (dragging) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = if (dragging) 8.dp else 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(end = 4.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            handle()

            Box {
                SenderImage(
                    messageSender = entry.chatMessage.sender,
                    modifier = Modifier.clip(MaterialTheme.shapes.medium).align(Alignment.Center)
                )

                if (entry.chatMessage.sender != MessageSenderSelf) {
                    val emotionMarkerImageVector = ResourceUtil.getEmotionalMarkerImageVector(entry.chatMessage.emotionMarker)
                    if (emotionMarkerImageVector != null) {
                        Image(
                            painter = rememberVectorPainter(emotionMarkerImageVector),
                            contentDescription = null,
                            modifier = Modifier.Companion
                                .size(24.dp)
                                .align(Alignment.TopEnd)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.width(8.dp))

            Column(
                modifier = Modifier.weight(1f)
            ) {
                // 发送者名称
                Text(
                    text = ResourceUtil.getSenderStringResource(entry.chatMessage.sender),
                    style = MaterialTheme.typography.titleMedium
                )
                image?.let { asset ->
                    EmbeddedImage(asset, stringResource(ChatSessionRes.string.image_message), Modifier.size(96.dp), thumbnail = true)
                }
                Text(
                    text = buildAnnotatedString {
                      when (val chatMessage = entry.chatMessage) {
                          is ReceiveMessage -> append(chatMessage.text)
                          is PlainText -> append(chatMessage.text)
                          is ReplyOptions -> {
                              chatMessage.options.forEach {
                                  appendLine(it)
                              }
                              // issue to be fixed in cmp
//                              withBulletList {
//
//                              }
                          }
                          else -> {

                          }
                      }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Row {
                IconButton(onClick = onPlay) {
                    Icon(MyIconPack.Play, contentDescription = stringResource(ChatSessionRes.string.play_here))
                }
                IconButton(onClick = onDelete) {
                    Icon(MyIconPack.Delete, contentDescription = stringResource(ChatSessionRes.string.btn_delete))
                }
            }
        }
    }
}
