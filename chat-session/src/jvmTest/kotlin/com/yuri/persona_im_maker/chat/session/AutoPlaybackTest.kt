package com.yuri.persona_im_maker.chat.session

import androidx.compose.ui.test.*
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.play.ChatSessionView
import org.jetbrains.compose.resources.stringResource
import kotlin.test.Test

@OptIn(ExperimentalTestApi::class)
class AutoPlaybackTest {
    @Test
    fun autoplayWaitsForChoiceThenStopsAtEnd() = runComposeUiTest {
        val session = ChatSession("test", "", listOf(
            PlainText("First"), ReplyOptions(listOf("Yes", "No")), PlainText("Last")
        ), BackgroundParticle.NONE)
        var start = ""
        var pause = ""
        mainClock.autoAdvance = false
        setContent {
            start = stringResource(ChatSessionRes.string.start_auto)
            pause = stringResource(ChatSessionRes.string.pause_auto)
            ChatSessionView(session, {})
        }
        mainClock.advanceTimeBy(600)
        onNodeWithText("First").assertExists()
        val speed = onNode(SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress))
        speed.assertDoesNotExist()
        onNodeWithText(start).assertDoesNotExist()
        onRoot().performTouchInput { longClick() }
        mainClock.advanceTimeBy(100)
        onNodeWithText("No").assertDoesNotExist()
        onNodeWithText(start).performClick()
        mainClock.advanceTimeBy(100)
        speed.performSemanticsAction(SemanticsActions.SetProgress) { it(1.5f) }
        mainClock.advanceTimeBy(100)
        onNodeWithText("1.5×").assertExists()
        onNodeWithText(pause).performClick()
        mainClock.advanceTimeBy(100)
        speed.assertDoesNotExist()
        onNodeWithText("1.5×").assertDoesNotExist()
        onNodeWithText(start).assertDoesNotExist()
        onRoot().performKeyInput { keyDown(Key.P); keyUp(Key.P) }
        mainClock.advanceTimeBy(100)
        onNodeWithText(start).performClick()
        mainClock.advanceTimeBy(100)
        onNodeWithText("1.5×").assertExists()
        mainClock.advanceTimeBy(5000)
        onNodeWithText("Last").assertDoesNotExist()
        onNodeWithText("No").performClick()
        mainClock.advanceTimeBy(200)
        onNodeWithText("No").performClick()
        mainClock.advanceTimeBy(5000)
        onNodeWithText("Yes").assertDoesNotExist()
        onNodeWithText("Last").assertExists()
        onNodeWithText(start).assertDoesNotExist()
        speed.assertDoesNotExist()
    }
}
