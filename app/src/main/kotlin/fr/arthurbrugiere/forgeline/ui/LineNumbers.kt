package fr.arthurbrugiere.forgeline.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp

@Composable
fun lineNumberWidth(largest: Int, style: TextStyle, floor: Dp): Dp {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val figures = largest.coerceAtLeast(1).toString().length
    return remember(figures, style, density, floor) {
        val widest = measurer.measure("8".repeat(figures), style, softWrap = false, maxLines = 1, density = density).size.width
        maxOf(floor, with(density) { widest.toDp() })
    }
}
