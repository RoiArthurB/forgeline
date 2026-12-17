package fr.arthurbrugiere.forgeline.core.ui.soft

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.google.common.truth.Truth.assertThat
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SoftRowTest {
    @get:Rule
    val composeRule = createComposeRule()

    private fun pixel(tag: String, x: (Int) -> Int = { it / 2 }, y: (Int) -> Int = { it / 2 }): Int {
        val image = composeRule.onNodeWithTag(tag).captureToImage().asAndroidBitmap()
        return image.getPixel(x(image.width), y(image.height))
    }

    @Test
    fun a_pressed_row_fills_with_the_surface_and_answers_its_tap() {
        val taps = mutableListOf<String>()
        composeRule.setContent {
            SoftTheme(SoftLight) {
                Box(Modifier.background(SoftLight.ground)) {
                    Box(Modifier.testTag("row").size(120.dp, 56.dp).softPressable(role = Role.Button) { taps += "row" })
                }
            }
        }

        composeRule.onNodeWithTag("row").assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        assertThat(pixel("row")).isEqualTo(SoftLight.ground.toArgb())
        composeRule.onNodeWithTag("row").performTouchInput { down(center) }
        composeRule.waitForIdle()
        assertThat(pixel("row")).isEqualTo(SoftLight.surface.toArgb())
        composeRule.onNodeWithTag("row").performTouchInput { up() }
        composeRule.waitForIdle()
        assertThat(pixel("row")).isEqualTo(SoftLight.ground.toArgb())

        composeRule.onNodeWithTag("row").performClick()
        assertThat(taps).containsExactly("row", "row")
    }

    @Test
    fun a_row_s_hairline_follows_the_theme_when_it_changes() {
        var colors by mutableStateOf(SoftLight)
        composeRule.setContent {
            SoftTheme(colors) {
                Box(Modifier.background(colors.ground)) {
                    Box(Modifier.testTag("row").size(120.dp, 56.dp).rowHairline(start = 60.dp))
                }
            }
        }

        val bottom: (Int) -> Int = { it - 1 }
        assertThat(pixel("row", x = { it - 2 }, y = bottom)).isEqualTo(SoftLight.hairline.toArgb())
        assertThat(pixel("row", x = { 4 }, y = bottom)).isEqualTo(SoftLight.ground.toArgb())

        colors = SoftDark
        composeRule.waitForIdle()

        assertThat(pixel("row", x = { it - 2 }, y = bottom)).isEqualTo(SoftDark.hairline.toArgb())
    }
}
