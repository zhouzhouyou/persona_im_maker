package com.yuri.persona_im_maker.chat.session.editor

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.key.*
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.*
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.stringResource

internal fun List<ChatSessionEntry>.findMessages(
    query: String, names: Map<MessageSender, String>, imageLabel: String,
): List<Int> {
    val term = query.trim()
    if (term.isEmpty()) return emptyList()
    if (term.startsWith('#')) {
        val number = term.drop(1).toIntOrNull()
        if (number != null) return if (number in 1..size) listOf(number - 1) else emptyList()
    }
    return indices.filter { index ->
        val message = this[index].chatMessage
        names[message.sender].orEmpty().contains(term, ignoreCase = true) || when (message) {
            is ReplyOptions -> message.options.any { it.contains(term, ignoreCase = true) }
            is ImageMessage -> imageLabel.contains(term, ignoreCase = true)
            else -> message.text.orEmpty().contains(term, ignoreCase = true)
        }
    }
}

@Composable
internal fun MessageSearch(
    entries: List<ChatSessionEntry>, list: LazyListState, highlight: (Int?) -> Unit, close: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val focus = remember { FocusRequester() }
    val senders = remember(entries) { entries.mapTo(linkedSetOf()) { it.chatMessage.sender } }
    val names = senders.associateWith { ResourceUtil.getSenderStringResource(it) }
    val image = stringResource(ChatSessionRes.string.image_message)
    val results = remember(entries, names, image, query) { entries.findMessages(query, names, image) }
    var cursor by remember(results, query) { mutableIntStateOf(0) }
    val index = results.getOrNull(cursor)
    val id = index?.let { entries[it].id }
    fun move(delta: Int) {
        if (results.isNotEmpty()) cursor = (cursor + delta + results.size) % results.size
    }
    LaunchedEffect(Unit) { focus.requestFocus() }
    LaunchedEffect(index, id) {
        highlight(id)
        if (index != null) list.scrollToItem(index)
    }
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).onPreviewKeyEvent {
        if (it.key == Key.Escape && it.type == KeyEventType.KeyDown) { close(); true } else false
    }) {
        TextField(query, { query = it }, Modifier.fillMaxWidth().focusRequester(focus),
            singleLine = true, label = { Text(stringResource(ChatSessionRes.string.search_messages)) },
            placeholder = { Text(stringResource(ChatSessionRes.string.search_hint)) },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { move(1) }),
            trailingIcon = {
                EditorAction(MyIconPack.Close, stringResource(ChatSessionRes.string.close_search), onClick = close)
            })
        Row(Modifier.fillMaxWidth().height(60.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(when {
                query.isBlank() -> stringResource(ChatSessionRes.string.home_messages, entries.size)
                index == null -> stringResource(ChatSessionRes.string.no_matches)
                else -> "${cursor + 1} / ${results.size}   ·   #${index + 1}"
            }, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            EditorAction(MyIconPack.ExpandLess, stringResource(ChatSessionRes.string.match_prev), results.size > 1) { move(-1) }
            EditorAction(MyIconPack.ExpandMore, stringResource(ChatSessionRes.string.match_next), results.size > 1) { move(1) }
        }
    }
}
