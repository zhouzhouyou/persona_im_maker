package com.yuri.persona_im_maker.chat.session.editor.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.stringResource
import sh.calvin.reorderable.ReorderableCollectionItemScope

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MessageHandle(
    scope: ReorderableCollectionItemScope, index: Int, last: Int,
    onDrag: (Boolean) -> Unit, move: (Int) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val label = stringResource(ChatSessionRes.string.move_message, index + 1)
    Box {
        TooltipBox(
            positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
            tooltip = { PlainTooltip { Text(label) } },
            state = rememberTooltipState(),
        ) {
            IconButton(
                onClick = { expanded = true },
                modifier = with(scope) {
                    Modifier.size(48.dp).pointerHoverIcon(PointerIcon.Hand)
                        .draggableHandle(onDragStarted = { onDrag(true) }, onDragStopped = { onDrag(false) })
                },
            ) {
                Column(Modifier.clearAndSetSemantics { contentDescription = label }, horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(MyIconPack.DragIndicator, null, Modifier.size(22.dp))
                    Text((index + 1).toString(), style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
        }
        DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
            fun choose(position: Int) {
                expanded = false
                move(position)
            }
            DropdownMenuItem(text = { Text(stringResource(ChatSessionRes.string.move_up)) },
                leadingIcon = { Icon(MyIconPack.ExpandLess, null) },
                enabled = index > 0, onClick = { choose(index - 1) })
            DropdownMenuItem(text = { Text(stringResource(ChatSessionRes.string.move_down)) },
                leadingIcon = { Icon(MyIconPack.ExpandMore, null) },
                enabled = index < last, onClick = { choose(index + 1) })
            if (last > 1) {
                HorizontalDivider()
                DropdownMenuItem(text = { Text(stringResource(ChatSessionRes.string.move_top)) },
                    leadingIcon = { Icon(MyIconPack.ToTop, null) },
                    enabled = index > 0, onClick = { choose(0) })
                DropdownMenuItem(text = { Text(stringResource(ChatSessionRes.string.move_bottom)) },
                    leadingIcon = { Icon(MyIconPack.ToBottom, null) },
                    enabled = index < last, onClick = { choose(last) })
            }
        }
    }
}
