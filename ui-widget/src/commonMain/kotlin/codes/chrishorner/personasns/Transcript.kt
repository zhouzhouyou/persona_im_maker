package codes.chrishorner.personasns

import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.add
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.dp
import com.yuri.im.schema.PlainText
import com.yuri.im.schema.ReceiveMessage
import com.yuri.im.schema.ReplyOptions
import com.yuri.im.schema.ImageMessage
import androidx.compose.runtime.snapshotFlow
import androidx.compose.foundation.gestures.scrollBy

/**
 * Scrollable list of messages - including the background line connecting each entry.
 */
@Composable
fun Transcript(
    entries: List<Entry>,
    modifier: Modifier = Modifier,
    fullWidthPx: Int? = null,
    includeInsets: Boolean = true,
    replyChoices: Map<Int, Int> = emptyMap(),
    selectOption: ((Int) -> Unit)?,
) {
  val padding = if (includeInsets) WindowInsets.systemBars
      .add(WindowInsets(top = 100.dp, bottom = 100.dp)).asPaddingValues()
      else PaddingValues(vertical = 100.dp)
  val spacing = Arrangement.spacedBy(TranscriptSizes.EntrySpacing)
  if (fullWidthPx != null) {
      Column(modifier.padding(padding), verticalArrangement = spacing) {
          entries.forEachIndexed { index, entry ->
              TranscriptRow(entry, entries.getOrNull(index + 1), fullWidthPx, replyChoices[index], selectOption)
          }
          TypingIndicator()
      }
      return
  }

  val listState = rememberLazyListState()
  val totalItemCount by remember { derivedStateOf { listState.layoutInfo.totalItemsCount } }

  LaunchedEffect(totalItemCount) {
    val lastVisibleItem = listState.layoutInfo.visibleItemsInfo.lastOrNull() ?: return@LaunchedEffect
    // animateScrollToItem isn't super smooth, so if the newly added item is visible, then animate
    // manually with a tween.
    if (lastVisibleItem.index == totalItemCount - 1) {
      listState.animateScrollBy(
        value = lastVisibleItem.size.toFloat() + listState.layoutInfo.afterContentPadding,
        animationSpec = tween(durationMillis = 280),
      )
    } else {
      listState.animateScrollToItem(totalItemCount - 1)
    }
  }
  val lastEntry = entries.lastOrNull()
  LaunchedEffect(lastEntry) {
      if (lastEntry?.message is ImageMessage) {
          snapshotFlow { lastEntry.imageProgress.value }.collect {
              val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()
              if (lastVisible != null && lastVisible.index >= entries.lastIndex) {
                  val overflow = lastVisible.offset + lastVisible.size - listState.layoutInfo.viewportEndOffset
                  if (overflow > 0) listState.scrollBy(overflow.toFloat())
              }
          }
      }
  }

  var globalWidth by remember { mutableStateOf(0) }
  LazyColumn(
    verticalArrangement = spacing,
    state = listState,
    contentPadding = padding,
    modifier = Modifier.fillMaxSize().onGloballyPositioned {
        globalWidth = it.size.width
    }.then(modifier)
  ) {
    itemsIndexed(
      items = entries,
    ) { index, entry ->
        TranscriptRow(entry, entries.getOrNull(index + 1), globalWidth, replyChoices[index], selectOption)
    }

    item {
      TypingIndicator()
    }
  }
}


@Composable
private fun TranscriptRow(entry: Entry, next: Entry?, width: Int, choice: Int?, selectOption: ((Int) -> Unit)?) {
    val modifier = Modifier.drawConnectingLine(entry, next, width)
    when (entry.message) {
        is ImageMessage -> ImageEntry(entry, modifier)
        is PlainText, is ReplyOptions -> Reply(entry, modifier, choice, selectOption)
        is ReceiveMessage -> Entry(entry, modifier)
        else -> Unit
    }
}
