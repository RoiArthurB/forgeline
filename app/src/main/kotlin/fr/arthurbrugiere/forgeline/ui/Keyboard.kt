package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp

private val KeptInSight = 300.dp

@Composable
fun Modifier.staysAboveKeyboard(keyboardHeight: Int = WindowInsets.ime.getBottom(LocalDensity.current)): Modifier {
    val requester = remember { BringIntoViewRequester() }
    var focused by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val kept = with(LocalDensity.current) { KeptInSight.toPx() }
    LaunchedEffect(focused, keyboardHeight, size) {
        if (focused && keyboardHeight > 0 && size.height > 0) {
            requester.bringIntoView(Rect(0f, (size.height - kept).coerceAtLeast(0f), size.width.toFloat(), size.height.toFloat()))
        }
    }
    return this.bringIntoViewRequester(requester).onSizeChanged { size = it }.onFocusChanged { focused = it.hasFocus }
}
