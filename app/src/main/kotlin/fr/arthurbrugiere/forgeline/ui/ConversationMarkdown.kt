package fr.arthurbrugiere.forgeline.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.MutableIntState
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import fr.arthurbrugiere.forgeline.core.markdown.ForgelineMarkdown
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.markdown.ReferenceLinks
import fr.arthurbrugiere.forgeline.core.markdown.rememberReadmeState
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.blobBaseUrl
import fr.arthurbrugiere.forgeline.core.model.rawBaseUrl
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft

fun RepoId.referenceLinks(): ReferenceLinks = when (forge.type) {
    ForgeType.GITLAB -> ReferenceLinks(forge.webUrl, fullName, issuePath = "/-/issues/", mergeRequestPath = "/-/merge_requests/")
    else -> ReferenceLinks(forge.webUrl, fullName, issuePath = "/issues/")
}

fun RepoId.conversationContext(ref: String = "HEAD"): ReadmeContext =
    ReadmeContext(rawBaseUrl = rawBaseUrl(ref), blobBaseUrl = blobBaseUrl(ref), references = referenceLinks(), lineBreaks = forge.type != ForgeType.GITLAB)

const val MARKDOWN_PENDING_TAG = "markdown-pending"

internal val LocalUnreadMarkdown = compositionLocalOf<MutableIntState> { mutableIntStateOf(0) }

@Composable
internal fun Markdown(body: String, context: ReadmeContext, onLinkClick: (String) -> Unit, selectable: Boolean = false) {
    val colors = Soft.colors
    val parsed = rememberReadmeState(body, context, colors.isDark)
    if (parsed == null) {
        val unread = LocalUnreadMarkdown.current
        DisposableEffect(unread) {
            unread.intValue++
            onDispose { unread.intValue-- }
        }
        Text(
            body,
            style = MaterialTheme.typography.bodyLarge,
            color = colors.ink,
            maxLines = 6,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.testTag(MARKDOWN_PENDING_TAG),
        )
    } else {
        ForgelineMarkdown(parsed, onLinkClick, selectable = selectable)
    }
}
