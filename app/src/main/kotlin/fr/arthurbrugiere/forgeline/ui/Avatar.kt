package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import coil3.compose.AsyncImage

@Composable
fun Avatar(
    url: String?,
    login: String,
    size: Dp,
    modifier: Modifier = Modifier,
    placeholderColor: Color = MaterialTheme.colorScheme.primaryContainer,
    placeholderContentColor: Color = MaterialTheme.colorScheme.onPrimaryContainer,
    shape: Shape = CircleShape,
) {
    var loaded by remember(url) { mutableStateOf(false) }
    Box(modifier = modifier.size(size).clip(shape), contentAlignment = Alignment.Center) {
        if (!loaded) {
            Box(Modifier.matchParentSize().background(placeholderColor), contentAlignment = Alignment.Center) {
                val fontSize = with(LocalDensity.current) { (size * 0.45f).toSp() }
                Text(
                    login.trimStart('~', '@').take(1).uppercase(),
                    style = MaterialTheme.typography.titleMedium.copy(fontSize = fontSize, lineHeight = fontSize),
                    color = placeholderContentColor,
                )
            }
        }
        if (url != null) {
            val pixels = with(LocalDensity.current) { size.roundToPx() }
            AsyncImage(model = remember(url, pixels) { sizedAvatarUrl(url, pixels) }, contentDescription = null, modifier = Modifier.size(size), onSuccess = { loaded = true })
        }
    }
}

private const val GITHUB_AVATARS = "https://avatars.githubusercontent.com/"

private val AVATAR_STEPS = listOf(48, 96, 144, 192, 288)

private const val AVATAR_FULL = 460

internal fun sizedAvatarUrl(url: String, pixels: Int): String {
    if (!url.startsWith(GITHUB_AVATARS)) return url
    val query = url.substringAfter('?', "")
    if (query.split('&').any { it.startsWith("s=") || it.startsWith("size=") }) return url
    val size = AVATAR_STEPS.firstOrNull { it >= pixels } ?: AVATAR_FULL
    return url + (if (query.isEmpty() && '?' !in url) "?" else "&") + "s=$size"
}
