package com.yuri.persona_im_maker

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.Preview
import com.russhwolf.settings.Settings
import com.yuri.im.schema.*
import com.yuri.persona_im_maker.chat.session.ChatSessionNavHost

private val editorColors = lightColorScheme(
    primary = Color(0xFFBB1606),
    primaryContainer = Color(0xFFFFDAD4),
    onPrimaryContainer = Color(0xFF690700),
    secondary = Color(0xFF242424),
    secondaryContainer = Color(0xFF242424),
    onSecondaryContainer = Color.White,
    background = Color.White,
    surface = Color.White,
    onSurface = Color(0xFF151515),
    onSurfaceVariant = Color(0xFF474747),
    surfaceVariant = Color(0xFFECECEC),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF7F7F7),
    surfaceContainer = Color(0xFFF4F4F4),
    surfaceContainerHigh = Color(0xFFF1F1F1),
    surfaceContainerHighest = Color(0xFFEDEDED),
)

class AppWrapper() {
    @Composable
    fun Content() {
        App()
    }
}

@Composable
@Preview
fun App() {
    val settings = remember { Settings() }
    val sample = remember { ChatSession("1", "", messages2, BackgroundParticle.SNOWFLAKE) }
    MaterialTheme(colorScheme = editorColors) { ChatSessionNavHost(settings, sample) }
}
