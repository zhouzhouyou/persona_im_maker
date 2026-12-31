package com.yuri.persona_im_maker.chat.session

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.*
import androidx.compose.ui.test.v2.runComposeUiTest
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.editor.MediaRequest
import com.yuri.persona_im_maker.chat.session.editor.VideoSettings
import org.jetbrains.compose.resources.stringResource
import kotlin.test.*

class VideoSettingsTest {
    @OptIn(ExperimentalTestApi::class)
    @Test
    fun requestRequiresEveryChoiceAndUsesTheSelectedAnswers() = runComposeUiTest {
        val chat = ChatSession("demo", "", listOf(
            ReplyOptions(listOf("One", "Two")), ReplyOptions(listOf("Three", "Four"))
        ), BackgroundParticle.NONE)
        val choices = mutableStateOf(emptyMap<Int, Int>())
        var result: MediaRequest? = null
        var render = ""
        setContent {
            render = stringResource(ChatSessionRes.string.render_video)
            VideoSettings(chat, 1f, choices.value, {}, { index, choice ->
                choices.value = choices.value + (index to choice)
            }, {}, { result = it })
        }
        waitForIdle()
        onNodeWithText(render).assertIsNotEnabled()
        onNodeWithText("Two").performClick()
        onNodeWithText("Two").assertIsSelected()
        onNodeWithText(render).assertIsNotEnabled()
        onNodeWithText("Four").performScrollTo().performClick()
        onNodeWithText(render).assertIsEnabled().performClick()
        assertEquals(mapOf(0 to 1, 1 to 1), assertNotNull(result).replyChoices)
        assertIs<ReplyOptions>(chat.messages.first())
    }
}
