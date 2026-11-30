package fr.arthurbrugiere.forgeline.core.ui.format

import androidx.annotation.DrawableRes
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.ui.R

@get:DrawableRes
val ForgeInstance.iconRes: Int
    get() = when {
        this == ForgeInstance.Codeberg -> R.drawable.ic_forge_codeberg
        type == ForgeType.GITHUB -> R.drawable.ic_forge_github
        type == ForgeType.GITLAB -> R.drawable.ic_forge_gitlab
        type == ForgeType.GITEA -> R.drawable.ic_forge_gitea
        type == ForgeType.TANGLED -> R.drawable.ic_forge_tangled
        type == ForgeType.SOURCEHUT -> R.drawable.ic_forge_sourcehut
        else -> R.drawable.ic_forge_forgejo
    }

@Composable
fun ForgeIcon(
    forge: ForgeInstance,
    modifier: Modifier = Modifier,
    size: Dp = 14.dp,
    tint: Color = LocalContentColor.current,
    contentDescription: String? = forge.displayName,
) {
    Icon(painterResource(forge.iconRes), contentDescription = contentDescription, tint = tint, modifier = modifier.size(size))
}

@Composable
fun ForgeMark(forge: ForgeInstance, style: TextStyle, color: Color, modifier: Modifier = Modifier, size: Dp = 14.dp) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        ForgeIcon(forge, size = size, tint = color, contentDescription = null)
        Text(forge.displayName, style = style, color = color, maxLines = 1)
    }
}

private fun ForgeInstance.inlineId() = "forge:$host"

fun AnnotatedString.Builder.appendForge(forge: ForgeInstance) {
    appendInlineContent(forge.inlineId(), "\u2060")
    append("\u00A0${forge.displayName}")
}

fun forgeInlineContent(forge: ForgeInstance, tint: Color): Map<String, InlineTextContent> = mapOf(
    forge.inlineId() to InlineTextContent(Placeholder(1.1.em, 1.1.em, PlaceholderVerticalAlign.TextCenter)) {
        Icon(painterResource(forge.iconRes), contentDescription = null, tint = tint, modifier = Modifier.fillMaxSize())
    },
)
