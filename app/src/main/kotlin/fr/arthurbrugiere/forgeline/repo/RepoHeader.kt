package fr.arthurbrugiere.forgeline.repo

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.People
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.VisibilityOff
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.FundingLink
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLanguage
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import fr.arthurbrugiere.forgeline.core.model.withEmoji
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeMark
import fr.arthurbrugiere.forgeline.core.ui.format.compactCount
import fr.arthurbrugiere.forgeline.core.ui.format.languageColor
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.LocalOpenForks
import fr.arthurbrugiere.forgeline.ui.LocalOpenRepoPeople
import fr.arthurbrugiere.forgeline.ui.LocalOpenTopic
import fr.arthurbrugiere.forgeline.ui.LocalUserSettings

@Composable
internal fun RepoHeader(
    details: RepoDetails,
    starred: Boolean?,
    signedIn: Boolean,
    onToggleStar: () -> Unit,
    onLinkClick: (String) -> Unit,
    onOpenUser: (String) -> Unit,
    watching: Boolean? = null,
    onToggleWatch: () -> Unit = {},
    watchLevel: WatchLevel? = null,
    onChooseWatchLevel: () -> Unit = {},
    isForking: Boolean = false,
    onFork: () -> Unit = {},
    onOpenWiki: () -> Unit = {},
    languages: List<RepoLanguage> = emptyList(),
    onOpenRepo: (RepoId) -> Unit = {},
    funding: List<FundingLink> = emptyList(),
    onSupport: (String) -> Unit = {},
) {
    val colors = Soft.colors
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.clip(SoftTokens.ControlCorner).clickable(role = Role.Button) { onOpenUser(details.id.owner) }.padding(end = 8.dp),
            ) {
                Avatar(details.ownerAvatarUrl, details.id.owner, size = 28.dp, placeholderColor = colors.surface, placeholderContentColor = colors.inkMuted)
                Text(details.id.owner, style = Soft.type.secondary, color = colors.inkMuted)
            }
            ForgeMark(details.id.forge, style = Soft.type.secondary, color = colors.inkMuted, size = 16.dp)
        }
        Text(details.id.name, style = Soft.type.detailTitle, color = colors.ink, modifier = Modifier.semantics { heading() })
        details.description?.let {
            Text(remember(it) { it.withEmoji() }, style = Soft.type.lead, color = colors.ink, modifier = Modifier.widthIn(max = SoftTokens.MaxMeasure))
        }
        val roomy = LocalUserSettings.current.roomyTargets
        val tall = if (roomy) 48.dp else 0.dp
        val giveBack = if (roomy) 10.dp else 0.dp
        details.parent?.let { parent ->
            Origin(Icons.AutoMirrored.Outlined.CallSplit, stringResource(R.string.repo_forked_from, parent.fullName), tall, giveBack) { onOpenRepo(parent) }
        }
        details.mirrorOf?.let { source ->
            val address = source.removeSuffix("/").removeSuffix(".git")
            Origin(Icons.Outlined.Sync, stringResource(R.string.repo_mirror_of, address.removePrefix("https://").removePrefix("http://")), tall, giveBack) { onLinkClick(address) }
        }
        details.homepage?.let { url ->
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.bleed(top = giveBack).clip(SoftTokens.ControlCorner).clickable(role = Role.Button) { onLinkClick(url) }.heightIn(min = tall).padding(end = 8.dp),
            ) {
                Icon(Icons.Outlined.Link, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                Text(url.removePrefix("https://").removePrefix("http://").trimEnd('/'), style = Soft.type.secondary, color = colors.accent)
            }
        }
        if (funding.isNotEmpty()) {
            Row(
                Modifier.bleed(sides = HeaderInset, top = giveBack, bottom = giveBack).horizontalScroll(rememberScrollState()).padding(horizontal = HeaderInset),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Icons.Outlined.FavoriteBorder, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
                Text(stringResource(R.string.repo_support), style = Soft.type.secondary, color = colors.inkMuted, modifier = Modifier.padding(end = 2.dp))
                funding.forEach { link ->
                    Box(
                        Modifier
                            .heightIn(min = tall)
                            .clip(SoftTokens.TagCorner)
                            .clickable(role = Role.Button, onClickLabel = stringResource(R.string.repo_support_open, link.label)) { onSupport(link.url) },
                        contentAlignment = Alignment.Center,
                    ) {
                        SoftTag(link.label, background = colors.accentSoft, content = colors.accent)
                    }
                }
            }
        }
        if (details.topics.isNotEmpty()) {
            Row(
                Modifier.bleed(sides = HeaderInset, top = giveBack, bottom = giveBack).horizontalScroll(rememberScrollState()).padding(horizontal = HeaderInset),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val openTopic = LocalOpenTopic.current
                details.topics.forEach { topic ->
                    if (openTopic == null) {
                        Box(Modifier.heightIn(min = tall), contentAlignment = Alignment.Center) { SoftTag(topic, background = colors.surface) }
                    } else {
                        val press = remember { MutableInteractionSource() }
                        Box(
                            Modifier
                                .heightIn(min = tall)
                                .clickable(press, indication = null, role = Role.Button, onClickLabel = stringResource(R.string.topic_open, topic)) { openTopic(topic) },
                            contentAlignment = Alignment.Center,
                        ) {
                            SoftTag(topic, modifier = Modifier.clip(SoftTokens.TagCorner).indication(press, LocalIndication.current), background = colors.surface)
                        }
                    }
                }
            }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val openPeople = LocalOpenRepoPeople.current
            val starsText = stringResource(R.string.trending_stars, compactCount(details.stars))
            if (openPeople != null && details.stars > 0 && details.id.forge.type.listsStargazers) {
                LinkStat(Icons.Outlined.StarBorder, starsText, stringResource(R.string.repo_stargazers_open), tall, giveBack) { openPeople(details.id, Relation.STARGAZERS) }
            } else {
                Stat(starsText)
            }
            val openForks = LocalOpenForks.current?.takeIf { details.forks > 0 && details.id.forge.type.listsForks }
            if (openForks == null) {
                Stat(stringResource(R.string.trending_forks, compactCount(details.forks)))
            } else {
                LinkStat(Icons.AutoMirrored.Outlined.CallSplit, stringResource(R.string.trending_forks, compactCount(details.forks)), stringResource(R.string.forks_open), tall, giveBack) {
                    openForks(details.id)
                }
            }
            Stat(stringResource(R.string.repo_watchers, compactCount(details.watchers)))
            if (openPeople != null && details.id.forge.type.listsContributors) {
                LinkStat(Icons.Outlined.People, stringResource(R.string.repo_contributors), null, tall, giveBack) { openPeople(details.id, Relation.CONTRIBUTORS) }
            }
            if (languages.isEmpty()) {
                details.language?.let { language ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        languageColor(language)?.let { dot ->
                            Box(Modifier.size(9.dp).background(dot, CircleShape))
                            Spacer(Modifier.width(6.dp))
                        }
                        Stat(language)
                    }
                }
            }
            details.license?.let { Stat(it) }
        }
        if (languages.isNotEmpty()) LanguageBar(languages)
        if (details.isArchived || (details.isFork && details.parent == null)) {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                if (details.isArchived) SoftTag(stringResource(R.string.repo_archived), background = colors.surface)
                if (details.isFork && details.parent == null) SoftTag(stringResource(R.string.repo_fork), background = colors.surface)
            }
        }
        val isStarred = starred == true && signedIn
        FlowRow(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (details.id.forge.type.isSocial) {
                HeaderAction(
                    icon = if (isStarred) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    label = stringResource(if (isStarred) R.string.repo_starred else R.string.repo_star),
                    prominent = !isStarred,
                    on = isStarred,
                    onToggle = onToggleStar,
                )
            }
            if (signedIn && watchLevel != null && details.id.forge.type.isSocial) {
                HeaderAction(
                    icon = when (watchLevel) {
                        WatchLevel.WATCHING -> Icons.Filled.Visibility
                        WatchLevel.IGNORING -> Icons.Outlined.VisibilityOff
                        else -> Icons.Outlined.Visibility
                    },
                    label = stringResource(watchLevel.headerLabel),
                    on = watchLevel == WatchLevel.WATCHING,
                    onClick = onChooseWatchLevel,
                )
            } else if (signedIn && watching != null && details.id.forge.type.isSocial) {
                HeaderAction(
                    icon = if (watching) Icons.Filled.Visibility else Icons.Outlined.Visibility,
                    label = stringResource(if (watching) R.string.repo_watching else R.string.repo_watch),
                    on = watching,
                    onToggle = onToggleWatch,
                )
            }
            if (details.hasWiki) {
                HeaderAction(icon = Icons.AutoMirrored.Outlined.MenuBook, label = stringResource(R.string.repo_wiki), onClick = onOpenWiki)
            }
            if (signedIn && details.id.forge.type.isSocial) {
                HeaderAction(
                    icon = Icons.AutoMirrored.Outlined.CallSplit,
                    label = stringResource(if (isForking) R.string.repo_forking else R.string.repo_fork_action),
                    enabled = !isForking,
                    onClick = onFork,
                )
            }
        }
    }
}

@Composable
private fun Origin(icon: ImageVector, text: String, tall: Dp, giveBack: Dp, onClick: () -> Unit) {
    val colors = Soft.colors
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.bleed(top = giveBack).clip(SoftTokens.ControlCorner).clickable(role = Role.Button, onClick = onClick).heightIn(min = tall).padding(end = 8.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp), tint = colors.accent)
        Text(text, style = Soft.type.secondary, color = colors.accent)
    }
}

@Composable
private fun LanguageBar(languages: List<RepoLanguage>) {
    val colors = Soft.colors
    val shown = languages.take(LEGEND)
    val other = languages.drop(LEGEND).sumOf { it.share }
    val unknown = colors.inkMuted.copy(alpha = 0.45f)
    val said = (shown.map { "${it.name} ${percent(it.share)}" } + listOfNotNull(if (other > 0) "${stringResource(R.string.repo_languages_other)} ${percent(other)}" else null)).joinToString(", ")
    Column(Modifier.widthIn(max = SoftTokens.MaxMeasure).fillMaxWidth().clearAndSetSemantics { contentDescription = said }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val bars = languages.filter { it.share >= 0.005 }
            bars.forEach { language ->
                Box(Modifier.weight(language.share.toFloat()).fillMaxHeight().background(languageColor(language.name) ?: unknown))
            }
            val rest = 1.0 - bars.sumOf { it.share }
            if (rest > 0.0005) Box(Modifier.weight(rest.toFloat()).fillMaxHeight().background(unknown))
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            shown.forEach { LanguageShare(it.name, it.share, languageColor(it.name) ?: unknown) }
            if (other > 0) LanguageShare(stringResource(R.string.repo_languages_other), other, unknown)
        }
    }
}

@Composable
private fun LanguageShare(name: String, share: Double, dot: Color) {
    val colors = Soft.colors
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Box(Modifier.size(with(LocalDensity.current) { 9.sp.toDp() }).background(dot, CircleShape))
        Text(name, style = Soft.type.meta.copy(fontWeight = FontWeight.SemiBold), color = colors.ink)
        Text(percent(share), style = Soft.type.meta, color = colors.inkMuted)
    }
}

private fun percent(share: Double): String =
    if (share < 0.001) "<0.1%" else String.format(java.util.Locale.getDefault(), "%.1f%%", share * 100)

private const val LEGEND = 4

@Composable
private fun HeaderAction(
    icon: ImageVector,
    label: String,
    prominent: Boolean = false,
    on: Boolean = false,
    enabled: Boolean = true,
    onToggle: (() -> Unit)? = null,
    onClick: () -> Unit = {},
) {
    val colors = Soft.colors
    Box(
        Modifier
            .clip(SoftTokens.ControlCorner)
            .background(if (prominent) colors.thumb else colors.surface)
            .then(
                if (onToggle != null) Modifier.toggleable(value = on, role = Role.Switch, onValueChange = { onToggle() })
                else Modifier.clickable(enabled = enabled, role = Role.Button, onClick = onClick),
            )
            .heightIn(min = 48.dp)
            .padding(horizontal = 20.dp),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(
                icon,
                contentDescription = null,
                tint = when {
                    prominent -> colors.onThumb
                    on -> colors.accent
                    else -> colors.ink.copy(alpha = if (enabled) 1f else 0.5f)
                },
                modifier = Modifier.size(18.dp),
            )
            Text(label, style = Soft.type.control, color = if (prominent) colors.onThumb else colors.ink.copy(alpha = if (enabled) 1f else 0.5f))
        }
    }
}

@Composable
private fun Stat(text: String) {
    Text(text, style = Soft.type.meta, color = Soft.colors.inkMuted)
}

@Composable
private fun LinkStat(icon: ImageVector, text: String, clickLabel: String?, tall: Dp, giveBack: Dp, onClick: () -> Unit) {
    val colors = Soft.colors
    Row(
        Modifier.bleed(top = giveBack, bottom = giveBack).clip(SoftTokens.ControlCorner)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick)
            .heightIn(min = tall),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp), tint = colors.accent)
        Text(text, style = Soft.type.meta, color = colors.accent)
    }
}

private val HeaderInset = 20.dp

private fun Modifier.bleed(sides: Dp = 0.dp, top: Dp = 0.dp, bottom: Dp = 0.dp): Modifier = layout { measurable, constraints ->
    val x = sides.roundToPx()
    val width = if (constraints.hasBoundedWidth) constraints.maxWidth + 2 * x else constraints.maxWidth
    val minWidth = if (x > 0 && constraints.hasBoundedWidth) width else constraints.minWidth
    val placeable = measurable.measure(constraints.copy(minWidth = minWidth, maxWidth = width, minHeight = 0))
    val trimmed = (placeable.height - top.roundToPx() - bottom.roundToPx()).coerceAtLeast(0)
    layout((placeable.width - 2 * x).coerceAtLeast(0), trimmed) { placeable.place(-x, -top.roundToPx()) }
}

internal val WatchLevel.headerLabel: Int
    get() = when (this) {
        WatchLevel.WATCHING -> R.string.repo_watching
        WatchLevel.IGNORING -> R.string.repo_watch_ignoring
        WatchLevel.CUSTOM -> R.string.repo_watch_custom
        WatchLevel.MENTIONS, WatchLevel.PARTICIPATING, WatchLevel.DEFAULT -> R.string.repo_watch
    }

internal val WatchLevel.choiceLabel: Int
    get() = when (this) {
        WatchLevel.WATCHING -> R.string.repo_watch_level_watching
        WatchLevel.PARTICIPATING -> R.string.repo_watch_level_participating
        WatchLevel.MENTIONS -> R.string.repo_watch_level_mentions
        WatchLevel.DEFAULT -> R.string.repo_watch_level_default
        WatchLevel.IGNORING -> R.string.repo_watch_level_ignoring
        WatchLevel.CUSTOM -> R.string.repo_watch_custom
    }

internal val WatchLevel.choiceSummary: Int
    get() = when (this) {
        WatchLevel.WATCHING -> R.string.repo_watch_level_watching_summary
        WatchLevel.PARTICIPATING -> R.string.repo_watch_level_participating_summary
        WatchLevel.MENTIONS -> R.string.repo_watch_level_mentions_summary
        WatchLevel.DEFAULT -> R.string.repo_watch_level_default_summary
        WatchLevel.IGNORING -> R.string.repo_watch_level_ignoring_summary
        WatchLevel.CUSTOM -> R.string.repo_watch_custom_summary
    }
