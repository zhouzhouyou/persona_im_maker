package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.Feed
import com.yuri.im.ui.resource.utils.ResourceUtil
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ScriptInput(feed: Feed, script: String, plan: FeedPlan, change: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val open = stringResource(ChatSessionRes.string.step_open)
    val back = stringResource(ChatSessionRes.string.step_back)
    fun append(command: String) = change(if (script.isBlank()) command else "${script.trimEnd()} → $command")
    OutlinedTextField(script, change, Modifier.fillMaxWidth(), minLines = 2, maxLines = 5,
        label = { Text(stringResource(ChatSessionRes.string.script_order)) },
        placeholder = { Text("1-3 → $open 2 → $back → $open 4") },
        isError = plan.error != null,
        supportingText = {
            Text(if (plan.error != null) stringResource(ChatSessionRes.string.script_invalid, plan.error)
                else stringResource(ChatSessionRes.string.script_guide))
        })
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        FilledTonalButton(onClick = { picking = true }, contentPadding = PaddingValues(horizontal = 12.dp)) {
            Text(stringResource(ChatSessionRes.string.script_add))
        }
        TextButton(onClick = { append(back) }, enabled = plan.visits.lastOrNull()?.let { it.chat != null && !it.back } == true) {
            Text(back)
        }
        TextButton(onClick = { change("") }, enabled = script.isNotEmpty()) {
            Text(stringResource(ChatSessionRes.string.btn_delete_all))
        }
    }
    if (picking) AlertDialog(onDismissRequest = { picking = false },
        title = { Text(stringResource(ChatSessionRes.string.script_add)) },
        text = {
            LazyColumn(Modifier.heightIn(max = 420.dp)) {
                item {
                    TextButton(onClick = { append("1-${feed.items.size}"); picking = false }) {
                        Text(stringResource(ChatSessionRes.string.script_browse_all))
                    }
                    TextButton(enabled = feed.items.any { it.session.messages.isNotEmpty() }, onClick = {
                        append(feed.items.indices.filter { feed.items[it].session.messages.isNotEmpty() }
                            .joinToString(" → ") { "$open ${it + 1} → $back" })
                        picking = false
                    }) { Text(stringResource(ChatSessionRes.string.script_open_all)) }
                }
                itemsIndexed(feed.items) { index, item ->
                    HorizontalDivider()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("${index + 1} · " + item.session.alias.ifBlank { ResourceUtil.getSenderStringResource(item.sender) },
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(item.previewText(), style = MaterialTheme.typography.bodySmall,
                                maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        TextButton(onClick = { append("${index + 1}"); picking = false }) {
                            Text(stringResource(ChatSessionRes.string.step_focus))
                        }
                        TextButton(enabled = item.session.messages.isNotEmpty(), onClick = {
                            append("$open ${index + 1}"); picking = false
                        }) { Text(open) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = { picking = false }) { Text(stringResource(ChatSessionRes.string.btn_cancel)) } })
}
