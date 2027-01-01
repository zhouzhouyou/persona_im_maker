package com.yuri.persona_im_maker.chat.session

import Sns
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import codes.chrishorner.personasns.PersonaRed
import com.yuri.im.ui.resource.MyResourcePack
import com.yuri.im.ui.resource.icon.MyIconPack
import com.yuri.im.ui.resource.icon.myiconpack.Save
import com.yuri.im.ui.resource.drawable.LogoIm
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ProjectHome(projects: Projects, openFeed: () -> Unit, openSingle: () -> Unit) {
    val feed = projects.list.value
    val single = projects.single.value
    Box(Modifier.fillMaxSize().background(PersonaRed).drawBehind {
        drawPath(Path().apply {
            moveTo(0f, size.height * .92f)
            lineTo(size.width, size.height * .79f)
            lineTo(size.width, size.height)
            lineTo(0f, size.height)
            close()
        }, Color.Black)
    }.safeDrawingPadding(), contentAlignment = Alignment.Center) {
        Column(Modifier.widthIn(max = 540.dp).fillMaxWidth().verticalScroll(rememberScrollState())
            .padding(horizontal = 18.dp, vertical = 32.dp)) {
            Text("PERSONA IM MAKER", color = Color.Black, fontWeight = FontWeight.Black,
                fontSize = 15.sp, letterSpacing = 2.sp)
            Text(stringResource(ChatSessionRes.string.home_title), fontSize = 36.sp,
                fontWeight = FontWeight.Black, color = Color.White, lineHeight = 46.sp)
            Spacer(Modifier.height(24.dp))
            ModeCard(MyResourcePack.LogoIm, stringResource(ChatSessionRes.string.home_feed),
                feed.name, stringResource(ChatSessionRes.string.home_sessions, feed.items.size),
                projects.list.status, projects.list.ready, openFeed, Modifier.padding(end = 12.dp))
            Spacer(Modifier.height(16.dp))
            ModeCard(MyResourcePack.Sns, stringResource(ChatSessionRes.string.home_single),
                single.alias, stringResource(ChatSessionRes.string.home_messages, single.messages.size),
                projects.single.status, projects.single.ready, openSingle, Modifier.padding(start = 12.dp))
        }
    }
}

@Composable
private fun ModeCard(icon: ImageVector, title: String, name: String, count: String,
                     status: SaveStatus, ready: Boolean, open: () -> Unit, modifier: Modifier) {
    Row(modifier.fillMaxWidth().drawBehind {
        val edge = 20.dp.toPx()
        val panel = Path().apply {
            lineTo(size.width, 0f)
            lineTo(size.width - edge, size.height)
            lineTo(0f, size.height)
            close()
        }
        drawPath(panel, Color.White)
        panel.translate(androidx.compose.ui.geometry.Offset(-4.dp.toPx(), -4.dp.toPx()))
        drawPath(panel, Color.Black)
    }.clickable(enabled = ready, onClick = open).padding(start = 8.dp, end = 28.dp, top = 16.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Image(icon, null, Modifier.width(86.dp).height(76.dp))
        Column(Modifier.weight(1f).padding(horizontal = 8.dp)) {
            Text(title, color = Color.White, fontWeight = FontWeight.Black, fontSize = 23.sp)
            Text(if (!ready) stringResource(ChatSessionRes.string.draft_loading) else listOf(name, count).filter { it.isNotBlank() }.joinToString(" · "),
                color = Color.LightGray, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (status != SaveStatus.EMPTY) Text(saveLabel(status), color = Color.White, fontSize = 12.sp)
        }
        if (!ready) CircularProgressIndicator(Modifier.size(22.dp), color = Color.White, strokeWidth = 2.dp)
        else Text("›", fontSize = 42.sp, color = Color.White, fontWeight = FontWeight.Black)
    }
}

@Composable
private fun saveLabel(status: SaveStatus) = stringResource(when (status) {
    SaveStatus.EMPTY -> ChatSessionRes.string.draft_save
    SaveStatus.SAVING -> ChatSessionRes.string.draft_saving
    SaveStatus.SAVED -> ChatSessionRes.string.draft_saved
    SaveStatus.FAILED -> ChatSessionRes.string.draft_failed
    SaveStatus.UNREADABLE -> ChatSessionRes.string.draft_unreadable
})

@Composable
internal fun DraftButton(draft: Draft<*>) {
    var confirm by remember { mutableStateOf(false) }
    val error = draft.status == SaveStatus.FAILED || draft.status == SaveStatus.UNREADABLE
    val save = stringResource(ChatSessionRes.string.draft_save)
    val label = if (draft.status == SaveStatus.EMPTY) save else "$save · ${saveLabel(draft.status)}"
    EditorAction(MyIconPack.Save, label, enabled = draft.status != SaveStatus.SAVING,
        tint = when {
            error -> MaterialTheme.colorScheme.error
            draft.status == SaveStatus.SAVED -> MaterialTheme.colorScheme.primary
            else -> Color.Unspecified
        }) {
        if (draft.status == SaveStatus.UNREADABLE) confirm = true else draft.save()
    }
    if (confirm) AlertDialog(onDismissRequest = { confirm = false },
        text = { Text(stringResource(ChatSessionRes.string.draft_confirm)) },
        confirmButton = { TextButton(onClick = { confirm = false; draft.save() }) {
            Text(stringResource(ChatSessionRes.string.feed_replace))
        } },
        dismissButton = { TextButton(onClick = { confirm = false }) {
            Text(stringResource(ChatSessionRes.string.btn_cancel))
        } })
}
