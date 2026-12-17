package fr.arthurbrugiere.forgeline.inbox

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Done
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.MarkEmailRead
import androidx.compose.material.icons.outlined.MarkEmailUnread
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material3.Icon
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxDefaults
import androidx.compose.material3.SwipeToDismissBoxState
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.SwipeAction
import fr.arthurbrugiere.forgeline.core.ui.format.iconRes
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftMenu
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftMenuItem
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTile
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.animationsEnabled
import fr.arthurbrugiere.forgeline.core.ui.soft.rowHairline
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.feed.unbreakable
import fr.arthurbrugiere.forgeline.ui.Avatar
import fr.arthurbrugiere.forgeline.ui.LocalUserSettings
import fr.arthurbrugiere.forgeline.ui.relative
import kotlinx.coroutines.launch

internal fun List<NotificationThread>.byOwnerAndRepo(): List<Pair<Pair<ForgeInstance, String>, Map<RepoId, List<NotificationThread>>>> =
    groupBy { it.repo.forge to it.repo.owner.lowercase() }.map { (forgeOwner, owned) -> forgeOwner to owned.groupBy { it.repo } }

internal fun LazyListScope.threadItems(
    threads: List<NotificationThread>,
    section: InboxSection,
    nowMillis: Long,
    picking: Picking,
    onOpen: (NotificationThread) -> Unit,
    onMarkRead: (NotificationThread) -> Unit,
    onMarkUnread: (NotificationThread) -> Unit,
    onMarkDone: (NotificationThread) -> Unit,
    onUnsubscribe: (NotificationThread) -> Unit,
) {
    items(threads, key = { THREAD_ITEM_PREFIX + it.key }, contentType = { "thread" }) { thread ->
        ThreadRow(
            thread, section, nowMillis, picking, onOpen, onMarkRead, onMarkUnread, onMarkDone, onUnsubscribe,
            Modifier.widthIn(max = SoftTokens.MaxReadingWidth).animateItem(),
        )
    }
}

@Composable
internal fun OwnerHeading(thread: NotificationThread, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 2.dp)
            .semantics(mergeDescendants = true) { heading() },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OwnerAvatar(thread, 20.dp)
        Spacer(Modifier.width(8.dp))
        Text(thread.repo.owner, style = Soft.type.label, color = Soft.colors.inkMuted, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        HeadingForge(thread)
    }
}

@Composable
internal fun RepoHeading(thread: NotificationThread, showOwner: Boolean, onMarkAllDone: () -> Unit, modifier: Modifier = Modifier) {
    val colors = Soft.colors
    val markAllDone = stringResource(R.string.inbox_mark_all_done)
    val swipes = LocalUserSettings.current
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    SwipeToDismissBox(
        state = swipe,
        modifier = modifier.padding(top = if (showOwner) 10.dp else 4.dp),
        enableDismissFromStartToEnd = swipes.inboxSwipeRight == SwipeAction.DONE,
        enableDismissFromEndToStart = swipes.inboxSwipeLeft == SwipeAction.DONE,
        backgroundContent = { SwipeBackground(swipe.dismissDirection, SwipeAction.DONE) },
        onDismiss = { direction -> if (direction != SwipeToDismissBoxValue.Settled) onMarkAllDone() },
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .background(colors.ground)
                .padding(start = if (showOwner) 16.dp else ThreadTextStart, end = 16.dp, top = 4.dp, bottom = 2.dp)
                .semantics(mergeDescendants = true) {
                    heading()
                    customActions = listOf(CustomAccessibilityAction(markAllDone) { onMarkAllDone(); true })
                },
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (showOwner) {
                OwnerAvatar(thread, 20.dp)
                Spacer(Modifier.width(8.dp))
            }
            Text(
                buildAnnotatedString {
                    if (showOwner) withStyle(SpanStyle(color = colors.inkMuted)) { append("${thread.repo.owner}/\u2060") }
                    append(thread.repo.name)
                },
                style = Soft.type.label,
                color = colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false),
            )
            HeadingForge(thread)
        }
    }
}

@Composable
private fun HeadingForge(thread: NotificationThread) {
    if (!LocalShowForge.current) return
    val forge = thread.repo.forge.displayName
    Spacer(Modifier.semantics { contentDescription = forge })
}

@Composable
private fun OwnerAvatar(thread: NotificationThread, size: Dp) {
    val colors = Soft.colors
    Avatar(
        thread.ownerAvatarUrl,
        thread.repo.owner,
        size = size,
        placeholderColor = colors.surface,
        placeholderContentColor = colors.inkMuted,
        modifier = Modifier.clearAndSetSemantics {},
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SectionHeading(section: InboxSection, unread: Int, modifier: Modifier = Modifier, finished: Int = 0, onMarkFinishedDone: () -> Unit = {}) {
    val colors = Soft.colors
    FlowRow(
        modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .background(colors.ground)
            .padding(start = 16.dp, end = if (finished > 0) 8.dp else 16.dp, top = if (finished > 0) 8.dp else 16.dp, bottom = if (finished > 0) 0.dp else 4.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        itemVerticalAlignment = Alignment.CenterVertically,
    ) {
        SectionTitle(section, unread)
        if (finished > 0) FinishedAction(finished, onMarkFinishedDone)
    }
}

@Composable
private fun FinishedAction(count: Int, onMarkDone: () -> Unit) {
    val colors = Soft.colors
    val action = pluralStringResource(R.plurals.inbox_finished_action, count, count)
    Row(
        Modifier
            .clip(SoftTokens.ControlCorner)
            .clickable(role = Role.Button, onClickLabel = action, onClick = onMarkDone)
            .clearAndSetSemantics {
                contentDescription = action
                role = Role.Button
            }
            .heightIn(min = 32.dp)
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Outlined.DoneAll, contentDescription = null, tint = colors.accent, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(6.dp))
        Text(pluralStringResource(R.plurals.inbox_finished, count, count), style = Soft.type.label, color = colors.accent, maxLines = 1)
    }
}

@Composable
private fun SectionTitle(section: InboxSection, unread: Int) {
    val colors = Soft.colors
    val animations = animationsEnabled()
    Row(Modifier.heightIn(min = 32.dp).semantics(mergeDescendants = true) { heading() }, verticalAlignment = Alignment.CenterVertically) {
        Text(
            stringResource(if (section == InboxSection.NEEDS_YOU) R.string.inbox_section_needs_you else R.string.inbox_section_others),
            style = Soft.type.section,
            color = colors.ink,
        )
        AnimatedVisibility(unread > 0, enter = fadeIn() + scaleIn(), exit = fadeOut() + scaleOut()) {
            Row {
                Spacer(Modifier.width(8.dp))
                AnimatedContent(
                    targetState = unread,
                    transitionSpec = {
                        if (!animations) {
                            EnterTransition.None togetherWith ExitTransition.None
                        } else {
                            val down = targetState < initialState
                            (slideInVertically { if (down) -it else it } + fadeIn()) togetherWith
                                (slideOutVertically { if (down) it else -it } + fadeOut())
                        }
                    },
                    label = "unread",
                ) { count ->
                    UnreadCount(count, background = if (section == InboxSection.NEEDS_YOU) colors.accentSoft else colors.surface)
                }
            }
        }
    }
}

@Composable
private fun UnreadCount(count: Int, background: androidx.compose.ui.graphics.Color) {
    val colors = Soft.colors
    val said = pluralStringResource(R.plurals.inbox_unread_count, count, count)
    Row(
        Modifier
            .clip(SoftTokens.TagCorner)
            .background(background)
            .padding(start = 6.dp, end = 7.dp, top = 2.dp, bottom = 2.dp)
            .clearAndSetSemantics { contentDescription = said },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(6.dp).background(colors.thumb, CircleShape))
        Spacer(Modifier.width(4.dp))
        Text("$count", style = Soft.type.tag, color = colors.ink, maxLines = 1)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ThreadRow(
    thread: NotificationThread,
    section: InboxSection,
    nowMillis: Long,
    picking: Picking,
    onOpen: (NotificationThread) -> Unit,
    onMarkRead: (NotificationThread) -> Unit,
    onMarkUnread: (NotificationThread) -> Unit,
    onMarkDone: (NotificationThread) -> Unit,
    onUnsubscribe: (NotificationThread) -> Unit,
    modifier: Modifier = Modifier,
) {
    val selecting = picking.selected.isNotEmpty()
    val picked = thread.key in picking.selected
    val selectLabel = stringResource(R.string.inbox_select)
    val haptics = LocalHapticFeedback.current
    val unreadState = stringResource(R.string.inbox_unread_state)
    val colors = Soft.colors
    val threshold = SwipeToDismissBoxDefaults.positionalThreshold
    val swipe = remember { SwipeToDismissBoxState(SwipeToDismissBoxValue.Settled, threshold) }
    val scope = rememberCoroutineScope()
    val markReadLabel = stringResource(R.string.inbox_mark_read)
    val markUnreadLabel = stringResource(R.string.inbox_mark_unread)
    val toggleRead = { if (thread.unread) onMarkRead(thread) else onMarkUnread(thread) }
    val toggleReadLabel = if (thread.unread) markReadLabel else markUnreadLabel
    val doneLabel = stringResource(R.string.inbox_mark_done)
    val unsubscribeLabel = stringResource(R.string.inbox_unsubscribe)
    val animations = animationsEnabled()
    val toEnd = LocalUserSettings.current.inboxSwipeRight
    val toStart = LocalUserSettings.current.inboxSwipeLeft
    val returning = remember { mutableStateOf(false) }
    SwipeToDismissBox(
        state = swipe,
        modifier = modifier,
        enableDismissFromStartToEnd = toEnd != SwipeAction.NONE && !selecting,
        enableDismissFromEndToStart = toStart != SwipeAction.NONE && !selecting,
        backgroundContent = {
            SwipeBackground(swipe.dismissDirection, if (swipe.dismissDirection == SwipeToDismissBoxValue.StartToEnd) toEnd else toStart, thread.unread)
        },
        onDismiss = { direction ->
            when (if (direction == SwipeToDismissBoxValue.StartToEnd) toEnd else toStart) {
                SwipeAction.MARK_READ -> if (!returning.value) {
                    returning.value = true
                    toggleRead()
                    scope.launch {
                        try {
                            swipe.reset()
                        } finally {
                            returning.value = false
                        }
                    }
                }
                SwipeAction.DONE -> onMarkDone(thread)
                SwipeAction.UNSUBSCRIBE -> onUnsubscribe(thread)
                SwipeAction.NONE -> Unit
            }
        },
    ) {
        var menuOpen by rememberSaveable(thread.id) { mutableStateOf(false) }
        val titleColor by animateColorAsState(
            if (thread.unread) colors.ink else colors.inkMuted,
            tween(if (animations) 300 else 0),
            label = "title",
        )
        val needsYou = section == InboxSection.NEEDS_YOU
        val forge = thread.repo.forge.takeIf { LocalShowForge.current }
        Row(
            Modifier
                .fillMaxWidth()
                .background(if (picked) colors.surface else colors.ground)
                .softPressable(
                    onLongClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        picking.onDragStart(thread)
                        picking.onToggle(thread)
                    },
                    onLongClickLabel = selectLabel,
                ) { if (selecting) picking.onToggle(thread) else onOpen(thread) }
                .semantics {
                    if (thread.unread) stateDescription = unreadState
                    if (selecting) selected = picked
                    customActions = buildList {
                        add(CustomAccessibilityAction(toggleReadLabel) { toggleRead(); true })
                        add(CustomAccessibilityAction(doneLabel) { onMarkDone(thread); true })
                        add(CustomAccessibilityAction(unsubscribeLabel) { onUnsubscribe(thread); true })
                    }
                }
                .rowHairline(start = ThreadTextStart)
                .padding(start = 16.dp, top = 9.dp, bottom = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            SoftTile(
                background = when {
                    picked -> colors.thumb
                    needsYou -> colors.accentSoft
                    else -> thread.stateTint(colors)
                },
                unread = thread.unread && !picked,
                badge = forge?.let { painterResource(it.iconRes) },
                badgeDescription = forge?.displayName,
            ) {
                Icon(
                    if (picked) Icons.Outlined.Check else thread.tileIcon,
                    contentDescription = null,
                    tint = if (needsYou && !picked) colors.accent else colors.ink,
                    modifier = Modifier.size(18.dp),
                )
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                val large = LocalDensity.current.fontScale > 1.3f
                val time = relative(thread.updatedAt, nowMillis, abbreviated = true)
                val reason = stringResource(thread.reason.label)
                var dropOwner by remember(thread.key, large) { mutableStateOf(false) }
                val kind = thread.kindLabel()
                fun source(owner: Boolean) = buildAnnotatedString {
                    if (needsYou) {
                        withStyle(SpanStyle(color = colors.accent, fontWeight = FontWeight.SemiBold)) { append(reason) }
                        append(" · ")
                        append(((if (owner) thread.repo.fullName else thread.repo.name) + (thread.number?.let { " #$it" } ?: "")).unbreakable())
                    } else {
                        append(kind)
                        thread.number?.let { append(" #$it") }
                        append(" · ")
                        append(reason)
                    }
                    if (large) append(" · ${time.replace(' ', '\u00A0')}")
                }
                val source = source(owner = !dropOwner)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        source,
                        style = Soft.type.meta,
                        color = colors.inkMuted,
                        maxLines = if (large) 3 else 1,
                        overflow = TextOverflow.Ellipsis,
                        onTextLayout = { layout ->
                            if (needsYou && !dropOwner) {
                                val repoStart = reason.length + 3
                                val repoEnd = repoStart + thread.repo.fullName.unbreakable().length - 1
                                val split = repoEnd <= layout.layoutInput.text.length && layout.getLineForOffset(repoStart) != layout.getLineForOffset(repoEnd)
                                if (layout.hasVisualOverflow || split) dropOwner = true
                            }
                        },
                        modifier = Modifier.weight(1f),
                    )
                    if (!large) {
                        Text(time, style = Soft.type.meta, color = colors.inkMuted, maxLines = 1, modifier = Modifier.padding(start = 8.dp))
                    }
                }
                Text(
                    thread.title,
                    style = Soft.type.rowTitle.copy(fontWeight = if (thread.unread) FontWeight.SemiBold else FontWeight.Normal),
                    color = titleColor,
                    maxLines = if (large) Int.MAX_VALUE else 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 1.dp),
                )
            }
            if (selecting) Spacer(Modifier.size(48.dp)) else Box {
                SoftIconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Outlined.MoreVert, contentDescription = stringResource(R.string.inbox_more), tint = colors.inkMuted, modifier = Modifier.size(20.dp))
                }
                SoftMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    SoftMenuItem(toggleReadLabel, onClick = { menuOpen = false; toggleRead() })
                    SoftMenuItem(doneLabel, onClick = { menuOpen = false; onMarkDone(thread) })
                    SoftMenuItem(unsubscribeLabel, onClick = { menuOpen = false; onUnsubscribe(thread) })
                }
            }
        }
    }
}

private val ThreadTextStart = 60.dp

@Composable
private fun SwipeBackground(direction: SwipeToDismissBoxValue, action: SwipeAction, unread: Boolean = true) {
    val colors = Soft.colors
    val alignment = when (direction) {
        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
        SwipeToDismissBoxValue.Settled -> return
    }
    val (icon, tint) = when (action) {
        SwipeAction.MARK_READ -> (if (unread) Icons.Outlined.MarkEmailRead else Icons.Outlined.MarkEmailUnread) to colors.fields[2]
        SwipeAction.DONE -> Icons.Outlined.Done to colors.fields[0]
        SwipeAction.UNSUBSCRIBE -> Icons.Outlined.NotificationsOff to colors.fields[1]
        SwipeAction.NONE -> return
    }
    Box(
        Modifier.fillMaxSize().clip(SoftTokens.RowCorner).background(tint).padding(horizontal = 24.dp),
        contentAlignment = alignment,
    ) {
        Icon(icon, contentDescription = null, tint = colors.ink)
    }
}
