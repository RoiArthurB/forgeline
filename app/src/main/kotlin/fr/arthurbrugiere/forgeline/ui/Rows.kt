package fr.arthurbrugiere.forgeline.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallMerge
import androidx.compose.material.icons.outlined.Adjust
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.CheckCircleOutline
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.withEmoji
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.format.iconRes
import fr.arthurbrugiere.forgeline.core.ui.format.languageColor
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTile
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.rowHairline
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable

private val RowModifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth()

private val RowTextStart = 60.dp

@Composable
fun RepoSummaryRow(
    repo: RepoSummary,
    onOpenRepo: (RepoId) -> Unit,
    showOwner: Boolean = true,
    forge: ForgeInstance? = null,
    highlight: String = "",
    pushedNowMillis: Long? = null,
) {
    val colors = Soft.colors
    Row(
        RowModifier.softPressable { onOpenRepo(repo.id) }.rowHairline(start = if (showOwner) RowTextStart else 16.dp).padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (showOwner) {
            SoftTile(badge = forge?.let { painterResource(it.iconRes) }, badgeDescription = forge?.displayName) {
                Avatar(
                    repo.ownerAvatarUrl,
                    repo.id.owner,
                    size = SoftTokens.Tile,
                    shape = SoftTokens.TileCorner,
                    placeholderColor = colors.surface,
                    placeholderContentColor = colors.inkMuted,
                    modifier = Modifier.clearAndSetSemantics {},
                )
            }
            Spacer(Modifier.width(12.dp))
        }
        Column(Modifier.weight(1f)) {
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = colors.inkMuted)) { append("${repo.id.owner}/") }
                    append(repo.id.name)
                    highlight.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }.forEach { word ->
                        Regex(Regex.escape(word), RegexOption.IGNORE_CASE).findAll(repo.id.fullName).forEach { match ->
                            addStyle(SpanStyle(background = colors.accentSoft, color = colors.ink), match.range.first, match.range.last + 1)
                        }
                    }
                },
                style = Soft.type.name,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            repo.description?.let {
                Text(
                    remember(it) { it.withEmoji() },
                    style = Soft.type.secondary,
                    color = colors.ink,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp).widthIn(max = SoftTokens.MaxMeasure),
                )
            }
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                if (repo.isPrivate) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(with(LocalDensity.current) { 13.sp.toDp() }))
                        Text(stringResource(R.string.repo_visibility_private), style = Soft.type.meta, color = colors.inkMuted)
                    }
                }
                repo.language?.let { language ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        languageColor(language)?.let { dot ->
                            Box(Modifier.size(8.dp).background(dot, CircleShape))
                            Spacer(Modifier.width(5.dp))
                        }
                        Text(language, style = Soft.type.meta, color = colors.inkMuted)
                    }
                }
                if (repo.starsKnown && (pushedNowMillis == null || repo.stars > 0)) {
                    Text(stringResource(R.string.trending_stars, compactCount(repo.stars)), style = Soft.type.meta, color = colors.inkMuted)
                }
                if (pushedNowMillis != null) {
                    (repo.pushedAt ?: repo.updatedAt)?.let { Text(stringResource(R.string.you_repos_pushed, relativeInSentence(it, pushedNowMillis)), style = Soft.type.meta, color = colors.inkMuted) }
                }
                if (!showOwner) forge?.let { ForgeMark(it, style = Soft.type.meta, color = colors.inkMuted) }
            }
        }
    }
}

@Composable
fun IssueSummaryRow(
    issue: IssueSummary,
    nowMillis: Long,
    onOpen: (Int) -> Unit,
    repo: RepoId? = null,
    forge: ForgeInstance? = null,
    pinned: Boolean = false,
) {
    val colors = Soft.colors
    val quiet = issue.isDraft || issue.state == IssueState.CLOSED
    val badge = when {
        quiet -> colors.surface
        issue.state == IssueState.MERGED -> colors.fields[1]
        else -> colors.fields[if (issue.isPullRequest) 2 else 0]
    }
    val icon = when {
        pinned -> Icons.Outlined.PushPin
        issue.isPullRequest -> Icons.AutoMirrored.Outlined.CallMerge
        issue.state == IssueState.CLOSED -> Icons.Outlined.CheckCircleOutline
        else -> Icons.Outlined.Adjust
    }
    Row(RowModifier.softPressable { onOpen(issue.number) }.rowHairline(start = RowTextStart).padding(start = 16.dp, top = 10.dp, bottom = 10.dp, end = 16.dp), verticalAlignment = Alignment.Top) {
        SoftTile(background = badge, badge = forge?.let { painterResource(it.iconRes) }, badgeDescription = forge?.displayName) {
            Icon(icon, contentDescription = null, tint = if (quiet) colors.inkMuted else colors.ink, modifier = Modifier.size(18.dp))
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            repo?.let {
                Text(
                    it.fullName,
                    style = Soft.type.meta,
                    color = colors.inkMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Text(remember(issue.title) { issue.title.withEmoji() }, style = Soft.type.rowTitle, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                stringResource(R.string.repo_issue_meta, issue.number, relativeInSentence(issue.createdAt, nowMillis), issue.author?.login ?: stringResource(R.string.deleted_account)),
                style = Soft.type.meta,
                color = colors.inkMuted,
                modifier = Modifier.padding(top = 2.dp),
            )
            if (issue.labels.isNotEmpty() || issue.isDraft) {
                FlowRow(
                    Modifier.padding(top = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (issue.isDraft) Badge(stringResource(R.string.repo_draft))
                    issue.labels.forEach { LabelChip(it) }
                }
            }
        }
        issue.comments?.takeIf { it > 0 }?.let { count ->
            val description = pluralStringResource(R.plurals.repo_comments, count, count)
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(start = 8.dp, top = 2.dp).semantics(mergeDescendants = true) { contentDescription = description },
            ) {
                Icon(Icons.Outlined.ChatBubbleOutline, contentDescription = null, tint = colors.inkMuted, modifier = Modifier.size(16.dp))
                Text("$count", style = Soft.type.meta, color = colors.inkMuted)
            }
        }
    }
}
