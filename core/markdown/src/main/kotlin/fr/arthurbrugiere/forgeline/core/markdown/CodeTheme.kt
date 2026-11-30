package fr.arthurbrugiere.forgeline.core.markdown

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftColors
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDark
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLight

val LocalCodeDarkTheme = staticCompositionLocalOf<Boolean?> { null }

internal fun codeColors(app: SoftColors, dark: Boolean?): SoftColors = when (dark) {
    null, app.isDark -> app
    true -> SoftDark
    false -> SoftLight
}

val currentCodeColors: SoftColors
    @Composable @ReadOnlyComposable
    get() = codeColors(Soft.colors, LocalCodeDarkTheme.current)
