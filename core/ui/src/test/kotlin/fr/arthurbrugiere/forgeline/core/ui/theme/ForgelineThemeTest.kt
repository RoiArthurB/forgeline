package fr.arthurbrugiere.forgeline.core.ui.theme

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.text.font.FontFamily
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.HeaderStyle
import fr.arthurbrugiere.forgeline.core.model.ThemeMode
import fr.arthurbrugiere.forgeline.core.ui.soft.Geist
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftColors
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDark
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLight
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftType
import fr.arthurbrugiere.forgeline.core.ui.soft.animationsEnabled
import fr.arthurbrugiere.forgeline.core.ui.soft.bandIsDark
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ForgelineThemeTest {
    @get:Rule
    val composeRule = createComposeRule()

    private class Provided(val scheme: ColorScheme, val typography: Typography, val soft: SoftColors)

    private fun provided(darkTheme: Boolean, amoledBlack: Boolean, headerStyle: HeaderStyle = HeaderStyle.INK): Provided {
        lateinit var provided: Provided
        composeRule.setContent {
            ForgelineTheme(darkTheme = darkTheme, amoledBlack = amoledBlack, headerStyle = headerStyle) {
                provided = Provided(MaterialTheme.colorScheme, MaterialTheme.typography, Soft.colors)
            }
        }
        composeRule.waitForIdle()
        return provided
    }

    @Test
    fun theme_mode_resolves_against_the_system_setting() {
        assertThat(ThemeMode.SYSTEM.isDark(systemInDarkTheme = true)).isTrue()
        assertThat(ThemeMode.SYSTEM.isDark(systemInDarkTheme = false)).isFalse()
        assertThat(ThemeMode.DARK.isDark(systemInDarkTheme = false)).isTrue()
        assertThat(ThemeMode.LIGHT.isDark(systemInDarkTheme = true)).isFalse()
    }

    @Test
    fun material_pieces_and_soft_screens_share_one_palette() {
        val light = provided(darkTheme = false, amoledBlack = false)

        assertThat(light.soft).isEqualTo(SoftLight)
        assertThat(light.scheme.background).isEqualTo(SoftLight.ground)
        assertThat(light.scheme.onSurface).isEqualTo(SoftLight.ink)
        assertThat(light.scheme.primary).isEqualTo(SoftLight.accent)
    }

    @Test
    fun material_text_uses_the_soft_fonts() {
        val typography = provided(darkTheme = false, amoledBlack = false).typography

        assertThat(typography.titleLarge.fontFamily).isEqualTo(Geist)
        assertThat(typography.bodyLarge.fontFamily).isEqualTo(Geist)
        assertThat(typography.labelLarge.fontFamily).isEqualTo(Geist)
    }

    @Test
    fun the_phone_s_own_font_reaches_soft_and_material_text_and_code_stays_monospace() {
        lateinit var soft: SoftType
        lateinit var material: Typography
        composeRule.setContent {
            ForgelineTheme(darkTheme = false, systemFont = true) {
                soft = Soft.type
                material = MaterialTheme.typography
            }
        }
        composeRule.waitForIdle()

        assertThat(listOf(soft.title, soft.body, soft.control, soft.meta, soft.tag).map { it.fontFamily }.toSet()).containsExactly(FontFamily.Default)
        assertThat(listOf(material.titleLarge, material.bodyLarge, material.labelLarge).map { it.fontFamily }.toSet()).containsExactly(FontFamily.Default)
        assertThat(listOf(soft.code, soft.codeDense, soft.gutter).map { it.fontFamily }.toSet()).containsExactly(FontFamily.Monospace)
        assertThat(soft.title.copy(fontFamily = Geist)).isEqualTo(SoftType().title)
    }

    @Test
    fun soft_text_is_in_geist_unless_the_phone_s_font_is_asked_for() {
        lateinit var soft: SoftType
        composeRule.setContent { ForgelineTheme(darkTheme = false) { soft = Soft.type } }
        composeRule.waitForIdle()

        assertThat(soft.body.fontFamily).isEqualTo(Geist)
    }

    @Test
    fun pure_black_reaches_both_palettes_in_dark_theme() {
        val dark = provided(darkTheme = true, amoledBlack = true)

        assertThat(dark.soft.ground).isEqualTo(Color.Black)
        assertThat(dark.scheme.background).isEqualTo(Color.Black)
        assertThat(dark.scheme.surface).isEqualTo(Color.Black)
    }

    @Test
    fun without_pure_black_dark_theme_keeps_its_charcoal_ground() {
        assertThat(provided(darkTheme = true, amoledBlack = false).soft).isEqualTo(SoftDark)
    }

    @Test
    fun pure_black_is_ignored_in_light_theme() {
        assertThat(provided(darkTheme = false, amoledBlack = true).soft).isEqualTo(SoftLight)
    }

    @Test
    fun the_header_band_is_ink_by_default_and_a_step_off_the_page_in_dark_theme() {
        val light = softColors(darkTheme = false, amoledBlack = false)
        val dark = softColors(darkTheme = true, amoledBlack = false)
        val amoled = softColors(darkTheme = true, amoledBlack = true)

        assertThat(light.band).isEqualTo(Color(0xFF16181A))
        assertThat(dark.band.luminance()).isGreaterThan(dark.ground.luminance())
        assertThat(amoled.band.luminance()).isGreaterThan(amoled.ground.luminance())
        listOf(light, dark, amoled).forEach { assertThat(it.bandIsDark).isTrue() }
    }

    @Test
    fun the_header_style_reaches_the_palette_the_screens_get() {
        assertThat(provided(darkTheme = true, amoledBlack = false, headerStyle = HeaderStyle.WHITE).soft.band).isEqualTo(Color(0xFFEDEDF0))
    }

    @Test
    fun each_header_style_changes_the_band_alone() {
        assertThat(softColors(darkTheme = false, amoledBlack = false, headerStyle = HeaderStyle.BLACK).band).isEqualTo(Color.Black)
        assertThat(softColors(darkTheme = true, amoledBlack = false, headerStyle = HeaderStyle.BLACK).band).isEqualTo(Color.Black)
        val white = softColors(darkTheme = true, amoledBlack = false, headerStyle = HeaderStyle.WHITE)
        assertThat(white.bandIsDark).isFalse()
        assertThat(white.copy(band = SoftDark.band)).isEqualTo(SoftDark)
    }

    @Test
    fun turning_animations_off_while_the_app_is_open_stops_them_at_once() {
        val resolver = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>().contentResolver
        val scale = android.provider.Settings.Global.ANIMATOR_DURATION_SCALE
        android.provider.Settings.Global.putFloat(resolver, scale, 1f)
        val seen = mutableListOf<Boolean>()
        composeRule.setContent {
            ForgelineTheme { seen += animationsEnabled() }
        }
        composeRule.waitForIdle()
        assertThat(seen.last()).isTrue()

        android.provider.Settings.Global.putFloat(resolver, scale, 0f)
        resolver.notifyChange(android.provider.Settings.Global.getUriFor(scale), null)
        org.robolectric.shadows.ShadowLooper.idleMainLooper()
        composeRule.waitForIdle()

        assertThat(seen.last()).isFalse()
        android.provider.Settings.Global.putFloat(resolver, scale, 1f)
    }
}
