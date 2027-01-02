package codes.chrishorner.personasns

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.draw.CacheDrawScope
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import codes.chrishorner.personasns.TranscriptSizes.MaxLineShift
import codes.chrishorner.personasns.TranscriptSizes.MaxLineWidth
import codes.chrishorner.personasns.TranscriptSizes.MinLineShift
import codes.chrishorner.personasns.TranscriptSizes.MinLineWidth
import codes.chrishorner.personasns.TranscriptSizes.RenMessageCenter
import com.yuri.im.schema.ChatMessage
import com.yuri.im.schema.ChatSession
import com.yuri.im.schema.EmotionMarker
import com.yuri.im.schema.ImageAsset
import com.yuri.im.schema.ImageMessage
import com.yuri.im.schema.ReplyOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun rememberTranscriptState(chatSession: ChatSession): TranscriptState {
    val density = LocalDensity.current
    val coroutineScope = rememberCoroutineScope()
    return remember(chatSession, density) { TranscriptState(chatSession, density, coroutineScope) }
}

/** A message in the transcript with every needed for rendering. */
data class Entry(
    val message: ChatMessage,
    val image: ImageAsset?,
    val lineCoordinates: LineCoordinates,
    val emotionMarker: EmotionMarker,
    /** Animated percentage progress of the black line connecting this message to the next. */
    val lineProgress: State<Float>,
    val avatarBackgroundScale: State<Float>,
    val avatarForegroundScale: State<Float>,
    val messageHorizontalScale: State<Float>,
    val messageVerticalScale: State<Float>,
    val messageTextAlpha: State<Float>,
    val punctuationScale: State<Float>,
    val imageProgress: State<Float>,
)

/**
 * Represents where the black background line connects to a message entry - relative to its avatar.
 */
data class LineCoordinates(
    val leftPoint: Offset,
    val rightPoint: Offset,
)

/**
 * Responsible for keeping track of all the current entries in the transcript, and animating them
 * over time.
 */
@Stable
class TranscriptState(
    private val chatSession: ChatSession,
    private val density: Density,
    private val coroutineScope: CoroutineScope,
) {

    private var messagesState = MessagesState(chatSession)

    private val visible = mutableStateListOf<Entry>()
    private var lastBubble: EntryState? = null
    val entries: List<Entry> get() = visible.toList()

    /** Recreate the visible bubbles without replaying animations from a disposed composition. */
    fun forHost(density: Density, scope: CoroutineScope): TranscriptState {
        if (scope === coroutineScope && density == this.density) return this
        val restored = TranscriptState(chatSession, density, scope)
        restored.messagesState = messagesState
        restored.visible.addAll(restored.settledEntries(entries.map { it.message }))
        return restored
    }

    fun selectOption(index: Int) {
        messagesState.selectOption(index)?.let(::show)
    }

    fun advance() {
        if (entries.lastOrNull()?.imageProgress?.value?.let { it < 1f } == true) return
        messagesState.advance()?.let(::show)
    }

    private fun show(step: MessagesState.AdvanceResult) {
        if (step.position == 0 && !step.replace) {
            visible.clear()
            lastBubble = null
        }
        val next = createEntryState(step.position, step.message)
        // Only the previous bubble's connecting line changes when a new reply is sent.
        if (step.message !is ReplyOptions) {
            lastBubble?.let { previous ->
                finalizeEntryState(previous)
                visible[previous.position] = previous.toEntry()
            }
            lastBubble = next
        }
        if (step.replace) visible[step.position] = next.toEntry()
        else visible.add(next.toEntry())
    }

    /** Resolve the same line geometry as playback, without launching entrance animations. */
    fun settledEntries(): List<Entry> = settledEntries(chatSession.messages)

    private fun settledEntries(messages: List<ChatMessage>): List<Entry> {
        val complete = mutableStateOf(1f)
        return messages.mapIndexed { index, message ->
            val line = initialLine(message)
            Entry(
                message = message,
                image = (message as? ImageMessage)?.let { chatSession.images.getValue(it.imageId) },
                lineCoordinates = if (index == messages.lastIndex) line else shiftedLine(index, message, line),
                emotionMarker = message.emotionMarker,
                lineProgress = complete,
                avatarBackgroundScale = complete,
                avatarForegroundScale = complete,
                messageHorizontalScale = complete,
                messageVerticalScale = complete,
                messageTextAlpha = complete,
                punctuationScale = complete,
                imageProgress = complete,
            )
        }
    }

    private fun initialLine(message: ChatMessage): LineCoordinates = with(density) {
        val width = randomBetween(MinLineWidth.toPx(), MaxLineWidth.toPx())

        when {
            message.fromSelf -> {
                val leftX = RenMessageCenter.x.toPx() - (width / 2f)
                val y = RenMessageCenter.y.toPx()
                LineCoordinates(
                    leftPoint = Offset(leftX, y),
                    rightPoint = Offset(leftX + width, y),
                )
            }

            else -> {
                val leftX = (TranscriptSizes.AvatarSize.width.toPx() / 2f) - (width / 2f)
                val y = TranscriptSizes.AvatarSize.height.toPx() / 2f
                LineCoordinates(
                    leftPoint = Offset(leftX, y),
                    rightPoint = Offset(leftX + width, y),
                )
            }
        }

    }

    private fun createEntryState(index: Int, message: ChatMessage): EntryState {
        return EntryState(
            position = index,
            message = message,
            image = (message as? ImageMessage)?.imageId?.let(chatSession.images::get),
            lineProgress = Animatable(initialValue = 0f),
            imageProgress = Animatable(if (message is ImageMessage) 0f else 1f).apply {
                if (message is ImageMessage) coroutineScope.launch {
                    delay(500L * AnimationDurationScale)
                    animateTo(1f, tween(420 * AnimationDurationScale))
                }
            },
            avatarBackgroundScale = Animatable(initialValue = 0.6f).apply {
                coroutineScope.launch {
                    animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 300 * AnimationDurationScale,
                            easing = BetterEaseOutBack,
                        ),
                    )
                }
            },
            avatarForegroundScale = Animatable(0.0f).apply {
                coroutineScope.launch {
                    delay(160L * AnimationDurationScale)
                    snapTo(0.8f)
                    animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 150 * AnimationDurationScale,
                            easing = BetterEaseOutBack,
                        ),
                    )
                }
            },
            messageHorizontalScale = Animatable(0.3f).apply {
                coroutineScope.launch {
                    animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 180 * AnimationDurationScale,
                            easing = BetterEaseOutBack,
                        ),
                    )
                }
            },
            messageVerticalScale = Animatable(0.8f).apply {
                coroutineScope.launch {
                    animateTo(
                        targetValue = 1f,
                        animationSpec = tween(
                            durationMillis = 180 * AnimationDurationScale,
                            easing = BetterEaseOutBack,
                        ),
                    )
                }
            },
            messageTextAlpha = Animatable(0f).apply {
                coroutineScope.launch {
                    delay(100L * AnimationDurationScale)
                    animateTo(
                        targetValue = 1f,
                        animationSpec = tween(durationMillis = 130 * AnimationDurationScale),
                    )
                }
            },
            punctuationScale = Animatable(0f).apply {
                if (message.emotionMarker != EmotionMarker.EMOTION_MARKER_NONE && message.emotionMarker != EmotionMarker.EMOTION_MARKER_UNKNOWN) {
                    coroutineScope.launch {
                        delay(130L * AnimationDurationScale)
                        snapTo(0.4f)
                        animateTo(
                            targetValue = 1f,
                            animationSpec = tween(durationMillis = 100 * AnimationDurationScale),
                        )
                    }
                }
            },
            lineCoordinates = initialLine(message),
        )
    }

    private fun shiftedLine(index: Int, message: ChatMessage, line: LineCoordinates) = with(density) {
        val direction = if (index % 2 == 0) 1f else -1f
        val horizontalShift = when {
            index > 0 -> randomBetween(MinLineShift.toPx(), MaxLineShift.toPx()) * direction
            else -> 0f
        }
        val horizontalOffset = when {
            message.fromSelf -> Offset(0f, 0f)
            else -> Offset(horizontalShift, 0f)
        }

        line.copy(
            leftPoint = line.leftPoint + horizontalOffset,
            rightPoint = line.rightPoint + horizontalOffset,
        )
    }

    private fun finalizeEntryState(entryState: EntryState) {
        entryState.lineCoordinates = shiftedLine(entryState.position, entryState.message, entryState.lineCoordinates)
        coroutineScope.launch {
            entryState.lineProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 180 * AnimationDurationScale)
            )
        }
    }
}

object TranscriptSizes {
    val MaxPhotoWidth = 520.dp
    val AvatarSize = DpSize(110.dp, 90.dp)
    val EntrySpacing = 16.dp
    val RenMessageCenter = DpOffset(x = 60.dp, y = 28.dp)
    val MinLineShift = 16.dp
    val MaxLineShift = 48.dp
    val MinLineWidth = 44.dp
    val MaxLineWidth = 60.dp

    fun imagePhotoWidth(available: Dp, image: ImageAsset): Dp =
        minOf(available - 32.dp, MaxPhotoWidth, 360.dp * image.width.toFloat() / image.height).coerceAtLeast(110.dp)

    private fun CacheDrawScope.imageAvatarX(width: Float, image: ImageAsset): Float =
        (imagePhotoWidth(width.toDp(), image).toPx() - 96.dp.toPx()).coerceAtLeast(0f)

    private fun CacheDrawScope.imageHeight(width: Float, image: ImageAsset): Float =
        (imagePhotoWidth(width.toDp(), image).toPx() * image.height / image.width)
            .coerceIn(90.dp.toPx(), 360.dp.toPx()) + 24.dp.toPx()

    fun getTopDrawingOffset(scope: CacheDrawScope, entry: Entry): Offset = with(scope) {
        return when {
            entry.message is ImageMessage && entry.message.fromSelf -> Offset(
                x = size.width - RenMessageCenter.x.toPx() * 2f,
                y = (size.height - AvatarSize.height.toPx()).coerceAtLeast(0f),
            )
            entry.message is ImageMessage -> Offset(
                x = imageAvatarX(size.width, requireNotNull(entry.image)) * entry.imageProgress.value + 8.dp.toPx(),
                y = (size.height - AvatarSize.height.toPx()).coerceAtLeast(0f),
            )
            entry.message.fromSelf -> {
                val horizontalShift = size.width - (RenMessageCenter.x.toPx() * 2f)
                Offset(x = horizontalShift, y = 0f)
            }

            else -> Offset(x = 0f, y = 0f)
        }
    }

    fun getBottomDrawingOffset(scope: CacheDrawScope, entry: Entry, globalWidth: Float? = null): Offset = with(scope) {
        val verticalShift = size.height + EntrySpacing.toPx()
        return when {
            entry.message is ImageMessage && entry.message.fromSelf -> Offset(
                x = requireNotNull(globalWidth) - RenMessageCenter.x.toPx() * 2f,
                y = verticalShift + (imageHeight(requireNotNull(globalWidth), requireNotNull(entry.image)) - AvatarSize.height.toPx()).coerceAtLeast(0f) * entry.imageProgress.value,
            )
            entry.message is ImageMessage -> Offset(
                x = imageAvatarX(requireNotNull(globalWidth), requireNotNull(entry.image)) * entry.imageProgress.value + 8.dp.toPx(),
                y = verticalShift + (imageHeight(requireNotNull(globalWidth), requireNotNull(entry.image)) - AvatarSize.height.toPx()).coerceAtLeast(0f) * entry.imageProgress.value,
            )
            entry.message.fromSelf -> {
                val horizontalShift = requireNotNull(globalWidth) - (RenMessageCenter.x.toPx() * 2f)
                Offset(x = horizontalShift, y = verticalShift)
            }

            else -> Offset(x = 0f, y = verticalShift)
        }
    }
}

/**
 * Allows us to keep track of some mutable state associated with an individual entry in the
 * transcript.
 */
private class EntryState(
    val position: Int,
    val message: ChatMessage,
    val image: ImageAsset?,
    val lineProgress: Animatable<Float, AnimationVector1D>,
    val avatarBackgroundScale: Animatable<Float, AnimationVector1D>,
    val avatarForegroundScale: Animatable<Float, AnimationVector1D>,
    val messageHorizontalScale: Animatable<Float, AnimationVector1D>,
    val messageVerticalScale: Animatable<Float, AnimationVector1D>,
    val messageTextAlpha: Animatable<Float, AnimationVector1D>,
    val punctuationScale: Animatable<Float, AnimationVector1D>,
    var lineCoordinates: LineCoordinates,
    val imageProgress: Animatable<Float, AnimationVector1D>,
)

private fun EntryState.toEntry() = Entry(
    message = message,
    image = image,
    lineCoordinates = lineCoordinates,
    emotionMarker = message.emotionMarker,
    avatarBackgroundScale = avatarBackgroundScale.asState(),
    avatarForegroundScale = avatarForegroundScale.asState(),
    messageHorizontalScale = messageHorizontalScale.asState(),
    messageVerticalScale = messageVerticalScale.asState(),
    messageTextAlpha = messageTextAlpha.asState(),
    punctuationScale = punctuationScale.asState(),
    lineProgress = lineProgress.asState(),
    imageProgress = imageProgress.asState(),
)
