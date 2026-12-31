package com.yuri.persona_im_maker.chat.session.feed

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yuri.im.schema.FeedItem
import com.yuri.im.schema.FeedStatus
import com.yuri.im.schema.Weekday

private val red = Color(0xFFE32211)

@Composable
internal fun FeedStatusBadge(status: FeedStatus, modifier: Modifier) {
    if (status == FeedStatus.READ) return
    val fresh = status == FeedStatus.NEW
    val ink = if (fresh) red else Color.White
    val paper = if (fresh) Color.White else red
    Spacer(modifier.size(62.dp, 28.dp).rotate(-5f)
        .clearAndSetSemantics { contentDescription = status.name }
        .drawWithCache {
            val edge = Path().apply {
                moveTo(0f, 0f)
                lineTo(102f, 1f)
                lineTo(118f, 14f)
                lineTo(105f, 53f)
                lineTo(17f, 52f)
                close()
            }
            val face = Path().apply {
                moveTo(11f, 7f)
                lineTo(100f, 5f)
                lineTo(102f, 28f)
                lineTo(97f, 45f)
                lineTo(21f, 45f)
                close()
            }
            val letters = if (fresh) newLetters() else holdLetters()
            onDrawBehind {
                scale(size.width / 118f, size.height / 53f, androidx.compose.ui.geometry.Offset.Zero) {
                    drawPath(edge, Color.Black)
                    drawPath(face, paper)
                    drawPath(letters, ink)
                }
            }
        })
}

// The middle E sits lower than the tall, narrow N and the wide W.
private fun newLetters() = Path().apply {
    moveTo(29f, 41f)
    lineTo(29f, 12f)
    lineTo(35f, 12f)
    lineTo(42f, 29f)
    lineTo(42f, 12f)
    lineTo(47f, 12f)
    lineTo(47f, 41f)
    lineTo(41f, 41f)
    lineTo(34f, 24f)
    lineTo(34f, 41f)
    close()

    moveTo(50f, 15f)
    lineTo(63f, 15f)
    lineTo(63f, 20f)
    lineTo(55f, 20f)
    lineTo(55f, 25f)
    lineTo(62f, 25f)
    lineTo(62f, 30f)
    lineTo(55f, 30f)
    lineTo(55f, 36f)
    lineTo(63f, 36f)
    lineTo(63f, 41f)
    lineTo(50f, 41f)
    close()

    moveTo(64f, 12f)
    lineTo(70f, 12f)
    lineTo(73f, 30f)
    lineTo(76f, 12f)
    lineTo(81f, 12f)
    lineTo(84f, 30f)
    lineTo(87f, 12f)
    lineTo(93f, 12f)
    lineTo(87f, 40f)
    lineTo(81f, 40f)
    lineTo(78.5f, 25f)
    lineTo(76f, 40f)
    lineTo(70f, 40f)
    close()
}

private fun holdLetters() = Path().apply {
    fillType = PathFillType.EvenOdd
    addRect(Rect(22f, 12f, 28f, 39f))
    addRect(Rect(28f, 22f, 35f, 28f))
    addRect(Rect(35f, 12f, 41f, 39f))
    addOval(Rect(42f, 16f, 60f, 38f))
    addOval(Rect(48f, 21f, 54f, 32f))

    moveTo(60f, 13f)
    lineTo(66f, 13f)
    lineTo(66f, 32f)
    lineTo(74f, 32f)
    lineTo(74f, 38f)
    lineTo(60f, 38f)
    close()

    moveTo(76f, 11f)
    lineTo(83f, 11f)
    cubicTo(98f, 11f, 98f, 38f, 83f, 38f)
    lineTo(76f, 38f)
    close()
    moveTo(82f, 17f)
    cubicTo(90f, 15f, 90f, 34f, 82f, 32f)
    close()
}

@Composable
internal fun FeedDate(item: FeedItem, modifier: Modifier) {
    val monthWidth = if (item.month < 10) 24.dp else 33.dp
    val dayWidth = 31.dp
    val seam = monthWidth - 2.dp
    val weekdayColor = when (item.weekday) {
        Weekday.Sa -> Color(0xFF008BBB)
        Weekday.Su -> red
        else -> Color.White
    }
    Box(modifier.size(seam + dayWidth + 23.dp, 32.dp)
        .clearAndSetSemantics { contentDescription = "${item.month}/${item.day} ${item.weekday.name}" }
        .drawWithCache {
            val join = seam.toPx()
            val end = join + dayWidth.toPx()
            val width = size.width
            fun month(inset: Float) = Path().apply {
                moveTo(inset, 5.dp.toPx() + inset)
                lineTo(join + 3.dp.toPx() - inset, 4.dp.toPx() + inset)
                lineTo(join + 2.dp.toPx() - inset, 31.dp.toPx() - inset)
                lineTo(3.dp.toPx() + inset, 30.dp.toPx() - inset)
                close()
            }
            fun day(inset: Float) = Path().apply {
                moveTo(join + inset, 2.dp.toPx() + inset)
                lineTo(end - inset, inset)
                lineTo(end - inset, 28.dp.toPx() - inset)
                lineTo(join + inset, 30.dp.toPx() - inset)
                close()
            }
            fun weekday(inset: Float) = Path().apply {
                moveTo(end - 3.dp.toPx(), inset)
                lineTo(width - inset, 3.dp.toPx() + inset)
                lineTo(width - 7.dp.toPx() - inset, 29.dp.toPx() - inset)
                lineTo(end - 3.dp.toPx(), 25.dp.toPx() - inset)
                close()
            }
            val border = 2.dp.toPx()
            val weekdayEdge = weekday(0f)
            val monthEdge = month(0f)
            val dayEdge = day(0f)
            val monthPaper = month(border)
            val dayPaper = day(border)
            val weekdayPaper = weekday(border)
            val bridge = Rect(join - 3.dp.toPx(), 9.dp.toPx(), join + 4.dp.toPx(), 26.dp.toPx())
            val slash = Path().apply {
                moveTo(join + 1.dp.toPx(), 14.dp.toPx())
                lineTo(join + 3.5.dp.toPx(), 14.dp.toPx())
                lineTo(join, 23.dp.toPx())
                lineTo(join - 2.5.dp.toPx(), 23.dp.toPx())
                close()
            }
            onDrawBehind {
                drawPath(weekdayEdge, Color.Black)
                drawPath(weekdayPaper, weekdayColor)
                drawPath(dayEdge, Color.Black)
                drawPath(monthEdge, Color.Black)
                drawPath(monthPaper, Color.White)
                drawPath(dayPaper, Color.White)
                drawRect(Color.White, bridge.topLeft, bridge.size)
                drawPath(slash, Color.Black)
            }
        }) {
        DatePart(item.month.toString(), 17, Color.Black, Modifier.offset(y = 5.dp).size(monthWidth, 24.dp).rotate(-3f))
        DatePart(item.day.toString(), 19, Color.Black, Modifier.offset(seam, 1.dp).size(dayWidth, 26.dp).rotate(-5f))
        DatePart(item.weekday.name, 13, if (weekdayColor == Color.White) Color.Black else Color.White,
            Modifier.offset(seam + dayWidth - 2.dp, 2.dp).size(21.dp, 22.dp).rotate(7f), weekday = true)
    }
}

@Composable
private fun DatePart(value: String, size: Int, color: Color, modifier: Modifier, weekday: Boolean = false) {
    Box(modifier, contentAlignment = Alignment.Center) {
        Text(value, color = color, maxLines = 1, softWrap = false,
            style = TextStyle(
                fontSize = size.sp, fontWeight = FontWeight.Black, letterSpacing = (-.7).sp,
                fontStyle = if (weekday) FontStyle.Normal else FontStyle.Italic,
            ), modifier = Modifier.wrapContentSize(unbounded = true).graphicsLayer {
                scaleX = if (weekday) .62f else .84f
                scaleY = if (weekday) 1.24f else 1.08f
            })
    }
}
