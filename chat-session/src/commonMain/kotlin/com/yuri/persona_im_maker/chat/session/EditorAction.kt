package com.yuri.persona_im_maker.chat.session

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** Use the same action name for pointer hover, long press and assistive technology. */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
internal fun EditorAction(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    primary: Boolean = false,
    dropdown: Boolean = false,
    tint: Color = Color.Unspecified,
    onClick: () -> Unit,
) {
    TooltipBox(
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.Above),
        tooltip = { PlainTooltip { Text(description) } },
        state = rememberTooltipState(),
    ) {
        if (primary) {
            FilledIconButton(onClick = onClick, enabled = enabled) { Icon(icon, description) }
        } else {
            IconButton(onClick = onClick, enabled = enabled,
                modifier = if (dropdown) Modifier.width(56.dp) else Modifier) {
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Icon(icon, description, tint = if (tint == Color.Unspecified) LocalContentColor.current else tint)
                    if (dropdown) Box(Modifier.size(18.dp)) {
                        ExposedDropdownMenuDefaults.TrailingIcon(expanded = false)
                    }
                }
            }
        }
    }
}
