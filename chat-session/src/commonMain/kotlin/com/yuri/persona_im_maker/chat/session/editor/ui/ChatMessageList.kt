package com.yuri.persona_im_maker.chat.session.editor.ui

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import com.yuri.im.ui.resource.icon.myiconpack.Edit
import com.yuri.im.ui.resource.icon.myiconpack.Play
import com.yuri.persona_im_maker.chat.session.play_here
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.ChatSessionRes
import com.yuri.persona_im_maker.chat.session.btn_delete
import com.yuri.persona_im_maker.chat.session.btn_edit
import com.yuri.persona_im_maker.chat.session.image_message
import com.yuri.persona_im_maker.chat.session.editor.ChatSessionEntry
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableCollectionItemScope
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@Composable
fun ChatMessageList(
    onDrag: (Boolean) -> Unit,
    selectedId: Int?,
    listState: () -> LazyListState,
    entries: List<ChatSessionEntry>,
    images: Map<String, ImageAsset>,
    isManagementMode: Boolean,
    onDelete: (ChatSessionEntry) -> Unit,
    onEdit: (ChatSessionEntry) -> Unit,
    onPlay: (ChatSessionEntry) -> Unit,
    onMove: (Int, Int) -> Unit
) {
    val reorderableLazyListState = rememberReorderableLazyListState(listState()) { from, to ->
        onMove(from.key as Int, to.key as Int)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        state = listState(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        items(entries, key = { it.id }) {
            ReorderableItem(reorderableLazyListState, key = it.id) { isDragging ->
                ChatMessageCard(
                    onDrag = onDrag,
                    selected = it.id == selectedId,
                    entry = it,
                    image = (it.chatMessage as? ImageMessage)?.imageId?.let(images::get),
                    isManagementMode = isManagementMode,
                    scope = this,
                    onDelete = { onDelete(it) },
                    onPlay = { onPlay(it) },
                    onEdit = { onEdit(it) }
                )
            }
        }
    }
}

@Composable
fun ChatMessageCard(
    onDrag: (Boolean) -> Unit,
    selected: Boolean,
    entry: ChatSessionEntry,
    image: ImageAsset?,
    isManagementMode: Boolean,
    scope: ReorderableCollectionItemScope,
    onDelete: () -> Unit,
    onPlay: () -> Unit,
    onEdit: () -> Unit
) {
    Card(
        onClick = onEdit,
        colors = if (selected) CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer,
            contentColor = MaterialTheme.colorScheme.onPrimaryContainer) else CardDefaults.cardColors(),
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp)
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (isManagementMode) {
                DraggableIndicator(scope, onDrag)
                Spacer(modifier = Modifier.width(16.dp))
            }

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

            Spacer(modifier = Modifier.width(16.dp))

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
                if (isManagementMode) IconButton(onClick = onEdit) {
                    Icon(MyIconPack.Edit, contentDescription = stringResource(ChatSessionRes.string.btn_edit))
                }
                if (!isManagementMode) IconButton(onClick = onPlay) {
                    Icon(MyIconPack.Play, contentDescription = stringResource(ChatSessionRes.string.play_here))
                }
                IconButton(onClick = onDelete) {
                    Icon(MyIconPack.Delete, contentDescription = stringResource(ChatSessionRes.string.btn_delete))
                }
            }
        }
    }
}
