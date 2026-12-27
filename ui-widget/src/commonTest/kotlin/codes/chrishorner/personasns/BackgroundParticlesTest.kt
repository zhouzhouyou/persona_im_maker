package codes.chrishorner.personasns

import androidx.compose.ui.unit.dp
import kotlin.test.Test
import kotlin.test.assertEquals

class BackgroundParticlesTest {
    @Test
    fun swayScalesWithElapsedTime() {
        for (fps in listOf(30, 60, 120)) {
            val step = verticalDisplacement(75.dp, -0.5f, 1f / fps)
            assertEquals(45f, step.value * fps, 0.0001f)
        }
        assertEquals(0.dp, verticalDisplacement(75.dp, 0.5f, 0f))
    }
}
