package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.*
import com.yuri.persona_im_maker.chat.session.*
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private data class Command(val title: StringResource, val run: () -> Unit)
private data class Section(val title: StringResource, val commands: List<Command>)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun FeedToolbar(
    project: Draft<*>,
    populated: Boolean,
    back: () -> Unit,
    play: () -> Unit,
    add: () -> Unit,
    loadChat: () -> Unit,
    loadFeed: () -> Unit,
    saveFeed: () -> Unit,
    image: () -> Unit,
    movie: () -> Unit,
) {
    val imports = listOf(Command(ChatSessionRes.string.feed_load_chat, loadChat),
        Command(ChatSessionRes.string.feed_load, loadFeed))
    val media = Section(ChatSessionRes.string.feed_media, listOf(
        Command(ChatSessionRes.string.feed_image, image),
        Command(ChatSessionRes.string.feed_movie, movie),
    ))
    BoxWithConstraints(Modifier.fillMaxWidth().windowInsetsPadding(TopAppBarDefaults.windowInsets)) {
        // Five standard targets and two wider buttons with dropdown arrows.
        val wide = maxWidth >= 360.dp
        Row(Modifier.fillMaxWidth().height(64.dp).padding(horizontal = if (maxWidth < 376.dp) 4.dp else 8.dp),
            verticalAlignment = Alignment.CenterVertically) {
            EditorAction(MyIconPack.Home, stringResource(ChatSessionRes.string.home_back), onClick = back)
            DraftButton(project)
            Spacer(Modifier.weight(1f))
            if (wide) {
                MenuButton(MyIconPack.Import, ChatSessionRes.string.feed_import,
                    listOf(Section(ChatSessionRes.string.feed_import, imports)))
                EditorAction(MyIconPack.Export, stringResource(ChatSessionRes.string.feed_save), onClick = saveFeed)
                MenuButton(MyIconPack.Image, ChatSessionRes.string.feed_media, listOf(media), enabled = populated)
            } else {
                val files = Section(ChatSessionRes.string.feed_files, imports + Command(ChatSessionRes.string.feed_save, saveFeed))
                MenuButton(MyIconPack.MoreVert, ChatSessionRes.string.more_actions,
                    if (populated) listOf(files, media) else listOf(files), grouped = true)
            }
            MenuButton(MyIconPack.Play, ChatSessionRes.string.feed_play, listOf(Section(
                ChatSessionRes.string.feed_play, listOf(
                    Command(ChatSessionRes.string.feed_manual, play),
                    Command(ChatSessionRes.string.feed_script, movie),
                ),
            )), enabled = populated, arrow = false)
            EditorAction(MyIconPack.Add, stringResource(ChatSessionRes.string.feed_add), primary = true, onClick = add)
        }
    }
}

@Composable
private fun MenuButton(
    icon: ImageVector,
    description: StringResource,
    sections: List<Section>,
    enabled: Boolean = true,
    grouped: Boolean = false,
    arrow: Boolean = !grouped,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        EditorAction(icon, stringResource(description), enabled = enabled, dropdown = arrow) { expanded = true }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            sections.forEachIndexed { index, section ->
                if (grouped) {
                    if (index > 0) HorizontalDivider()
                    Text(stringResource(section.title), Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                        color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
                }
                section.commands.forEach { command ->
                    DropdownMenuItem(text = { Text(stringResource(command.title)) }, onClick = {
                        expanded = false
                        command.run()
                    })
                }
            }
        }
    }
}
