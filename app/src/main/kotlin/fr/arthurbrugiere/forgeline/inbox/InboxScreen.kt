package fr.arthurbrugiere.forgeline.inbox

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DoneAll
import androidx.compose.material.icons.outlined.Groups
import androidx.compose.material.icons.outlined.Inbox
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.Hint
import fr.arthurbrugiere.forgeline.core.model.InboxAction
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.ui.format.ForgeIcon
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.TopLevelDestination
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.ui.LocalBottomBarSpace
import fr.arthurbrugiere.forgeline.ui.LocalOpenSearch
import fr.arthurbrugiere.forgeline.ui.ScrollToTopOnReselect
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import fr.arthurbrugiere.forgeline.work.WorkUiState
import fr.arthurbrugiere.forgeline.work.WorkViewModel
import fr.arthurbrugiere.forgeline.work.workItems

@Composable
fun InboxRoute(
    session: SessionState,
    onSignIn: () -> Unit,
    onOpenThread: (NotificationThread) -> Unit,
    onBrowseTrending: () -> Unit = {},
    onOpenIssue: (IssueRef) -> Unit = {},
) {
    if (session !is SessionState.SignedIn) {
        InboxSignedOut(session, onSignIn, onBrowseTrending)
        return
    }
    val viewModel = hiltViewModel<InboxViewModel>(key = session.account.id)
    val state by viewModel.state.collectAsStateWithLifecycle()
    val notifications = rememberNotificationPrompt()
    LifecycleResumeEffect(viewModel) {
        viewModel.shown()
        onPauseOrDispose {}
    }
    val work = if (state.filter == InboxFilter.YOURS) hiltViewModel<WorkViewModel>(key = "work-${session.account.id}") else null
    val workState = work?.state?.collectAsStateWithLifecycle()?.value
    InboxScreen(
        state = state,
        work = workState,
        onRefreshWork = { work?.refresh() },
        onWorkErrorShown = { work?.errorShown() },
        onOpenIssue = onOpenIssue,
        notificationPrompt = notifications.prompt.takeIf { state.backgroundChecks },
        onAllowNotifications = notifications.onAllow,
        onSelectFilter = viewModel::selectFilter,
        onSelectAccount = viewModel::selectAccount,
        onRefresh = viewModel::refresh,
        onOpen = { thread ->
            viewModel.opened(thread)
            onOpenThread(thread)
        },
        onMarkRead = viewModel::markRead,
        onMarkUnread = viewModel::markUnread,
        onMarkDone = viewModel::markDone,
        onMarkAllDone = viewModel::markAllDone,
        onMarkFinishedDone = viewModel::markFinishedDone,
        onUnsubscribe = viewModel::unsubscribe,
        onUndo = viewModel::undo,
        onToggleSelected = viewModel::toggleSelected,
        onSetSelected = viewModel::setSelected,
        onSelectAll = viewModel::selectAll,
        onClearSelection = viewModel::clearSelection,
        onActOnSelected = viewModel::actOnSelected,
        onErrorShown = viewModel::errorShown,
        onActionFailureShown = viewModel::actionFailureShown,
        onRetryFailed = viewModel::retryFailed,
        onDismissHint = viewModel::hintSeen,
    )
}

@Composable
private fun InboxSignedOut(session: SessionState, onSignIn: () -> Unit, onBrowseTrending: () -> Unit) {
    val colors = Soft.colors
    Column(Modifier.fillMaxSize().background(colors.ground), horizontalAlignment = Alignment.CenterHorizontally) {
        InboxHeader(filter = null, onSelectFilter = {})
        if (session == SessionState.SignedOut) {
            SoftNotice(
                stringResource(R.string.inbox_signed_out_title),
                stringResource(R.string.inbox_signed_out_body),
                action = stringResource(R.string.sign_in),
                onAction = onSignIn,
                secondaryAction = stringResource(R.string.browse_trending),
                onSecondaryAction = onBrowseTrending,
                icon = Icons.Outlined.Inbox,
            )
        }
    }
}

internal val LocalShowForge = staticCompositionLocalOf { false }

@Composable
private fun InboxHeader(filter: InboxFilter?, onSelectFilter: (InboxFilter) -> Unit, accountPicker: (@Composable () -> Unit)? = null) {
    val colors = Soft.colors
    val openSearch = LocalOpenSearch.current
    SoftHeader(
        title = stringResource(R.string.tab_inbox),
        actions = {
            accountPicker?.invoke()
            if (openSearch != null) {
                SoftIconButton(onClick = openSearch) {
                    Icon(Icons.Outlined.Search, contentDescription = stringResource(R.string.search), tint = Soft.colors.ink)
                }
            }
        },
        content = filter?.let {
            {
                SoftSwitch(
                    options = InboxFilter.entries.map { stringResource(it.label) },
                    selected = filter.ordinal,
                    onSelect = { onSelectFilter(InboxFilter.entries[it]) },
                )
            }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun InboxScreen(
    state: InboxUiState,
    onSelectFilter: (InboxFilter) -> Unit,
    onRefresh: () -> Unit,
    onOpen: (NotificationThread) -> Unit,
    onMarkRead: (NotificationThread) -> Unit,
    onMarkDone: (NotificationThread) -> Unit,
    onUnsubscribe: (NotificationThread) -> Unit,
    onErrorShown: () -> Unit,
    onActionFailureShown: () -> Unit,
    modifier: Modifier = Modifier,
    notificationPrompt: NotificationPrompt? = null,
    onAllowNotifications: () -> Unit = {},
    onUndo: (PendingUndo) -> Unit = {},
    onRetryFailed: () -> Unit = {},
    onMarkAllDone: (List<NotificationThread>) -> Unit = {},
    onMarkFinishedDone: () -> Unit = {},
    onSelectAccount: (String?) -> Unit = {},
    onMarkUnread: (NotificationThread) -> Unit = {},
    onToggleSelected: (NotificationThread) -> Unit = {},
    onSetSelected: (Set<String>) -> Unit = {},
    onSelectAll: () -> Unit = {},
    onClearSelection: () -> Unit = {},
    onActOnSelected: (InboxAction) -> Unit = {},
    work: WorkUiState? = null,
    onRefreshWork: () -> Unit = {},
    onWorkErrorShown: () -> Unit = {},
    onOpenIssue: (IssueRef) -> Unit = {},
    onDismissHint: (Hint) -> Unit = {},
    nowMillis: Long = rememberNow(state.groups),
) = CompositionLocalProvider(LocalShowForge provides state.showForge) {
    val colors = Soft.colors
    val snackbar = remember { SnackbarHostState() }
    val refreshFailed = stringResource(R.string.trending_refresh_failed)
    val retry = stringResource(R.string.retry)
    val hasThreads = state.groups.isNotEmpty()
    val yours = state.filter == InboxFilter.YOURS
    val workRefreshFailed = yours && work?.error != null && work.work != null
    LaunchedEffect(workRefreshFailed) {
        if (workRefreshFailed) {
            snackbar.showSnackbar(refreshFailed)
            onWorkErrorShown()
        }
    }
    LaunchedEffect(state.error, hasThreads) {
        if (state.error != null && hasThreads) {
            snackbar.showSnackbar(refreshFailed)
            onErrorShown()
        }
    }
    val undoMessages = mapOf(
        InboxAction.READ to stringResource(R.string.inbox_undo_read),
        InboxAction.UNREAD to stringResource(R.string.inbox_undo_unread),
        InboxAction.DONE to stringResource(R.string.inbox_undo_done),
        InboxAction.UNSUBSCRIBE to stringResource(R.string.inbox_undo_unsubscribed),
    )
    val undoLabel = stringResource(R.string.inbox_undo)
    val resources = LocalResources.current
    LaunchedEffect(state.undo) {
        val undo = state.undo ?: return@LaunchedEffect
        val many = when (undo.action) {
            InboxAction.DONE -> R.plurals.inbox_undo_done_many
            InboxAction.READ -> R.plurals.inbox_undo_read_many
            InboxAction.UNREAD -> R.plurals.inbox_undo_unread_many
            InboxAction.UNSUBSCRIBE -> R.plurals.inbox_undo_unsubscribed_many
        }
        val message = if (undo.others.isNotEmpty()) {
            resources.getQuantityString(many, undo.keys.size, undo.keys.size)
        } else {
            undoMessages.getValue(undo.action)
        }
        val result = snackbar.showSnackbar(message, actionLabel = undoLabel, duration = SnackbarDuration.Indefinite)
        if (result == SnackbarResult.ActionPerformed) onUndo(undo)
    }
    LaunchedEffect(state.actionFailed) {
        val failed = state.actionFailed ?: return@LaunchedEffect
        val message = failed.title?.let { resources.getString(R.string.inbox_action_failed_one, it) }
            ?: resources.getQuantityString(R.plurals.inbox_action_failed_many, failed.count, failed.count)
        when (snackbar.showSnackbar(message, actionLabel = retry, duration = SnackbarDuration.Long)) {
            SnackbarResult.ActionPerformed -> onRetryFailed()
            SnackbarResult.Dismissed -> onActionFailureShown()
        }
    }

    val selecting = state.selected.isNotEmpty()
    BackHandler(selecting) { onClearSelection() }
    val listState = rememberLazyListState()
    ScrollToTopOnReselect(listState, TopLevelDestination.INBOX)
    val drag = remember { DragPick() }
    val picking = Picking(state.selected, onToggleSelected, onDragStart = { drag.start(it.key, state.selected) })
    val owners = remember(state.groups) {
        state.groups.filter { it.section != InboxSection.NEEDS_YOU }.associate { it.section to it.threads.byOwnerAndRepo() }
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        val pullState = rememberPullToRefreshState()
        val refreshing = if (yours) work?.isLoading == true && work.work != null else state.isRefreshing
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = if (yours) onRefreshWork else onRefresh,
            state = pullState,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = pullState,
                    isRefreshing = refreshing,
                    modifier = Modifier.align(Alignment.TopCenter).windowInsetsPadding(WindowInsets.statusBars),
                    containerColor = colors.raised,
                    color = colors.accent,
                )
            },
            modifier = Modifier.fillMaxSize(),
        ) {
            LazyColumn(
                state = listState,
                horizontalAlignment = Alignment.CenterHorizontally,
                contentPadding = PaddingValues(bottom = listBottomPadding() + if (selecting) 64.dp else 0.dp),
                modifier = Modifier.fillMaxSize().sideSafeArea().dragToPick(listState, drag, onSetSelected),
            ) {
                item(key = "header", contentType = "header") {
                    InboxHeader(
                        state.filter,
                        onSelectFilter,
                        accountPicker = if (state.accountTabs.isNotEmpty()) {
                            {
                                val allAccounts = stringResource(R.string.inbox_all_accounts)
                                SoftChoicePill(
                                    name = stringResource(R.string.choice_account),
                                    options = listOf(allAccounts) +
                                        state.accountTabs.map { "${fr.arthurbrugiere.forgeline.ui.handleOf(it.user.login)} · ${it.forge.displayName}" },
                                    selected = state.accountTabs.indexOfFirst { it.id == state.selectedAccountId } + 1,
                                    onSelect = { onSelectAccount(state.accountTabs.getOrNull(it - 1)?.id) },
                                    tileOnly = true,
                                    leading = { index, color ->
                                        val account = state.accountTabs.getOrNull(index - 1)
                                        if (account != null) {
                                            ForgeIcon(account.forge, size = 18.dp, tint = color, contentDescription = null)
                                        } else {
                                            Icon(Icons.Outlined.Groups, contentDescription = null, tint = color, modifier = Modifier.size(18.dp))
                                        }
                                    },
                                )
                            }
                        } else {
                            null
                        },
                    )
                }
                if (notificationPrompt != null) {
                    item(key = "prompt") {
                        NotificationPromptCard(
                            notificationPrompt,
                            onAllowNotifications,
                            Modifier.widthIn(max = SoftTokens.MaxReadingWidth).padding(start = 16.dp, end = 16.dp, top = 16.dp),
                        )
                    }
                }
                state.hint?.let { hint ->
                    item(key = "hint-$hint") {
                        InboxHintCard(
                            hint,
                            onDismiss = { onDismissHint(hint) },
                            Modifier.widthIn(max = SoftTokens.MaxReadingWidth).padding(start = 16.dp, end = 16.dp, top = 8.dp).animateItem(),
                        )
                    }
                }
                val finished = if (!yours && state.selected.isEmpty()) state.finished.size else 0
                val finishedUnder = if (state.groups.any { it.section == InboxSection.OTHERS }) InboxSection.OTHERS else InboxSection.NEEDS_YOU
                when {
                    yours -> workItems(work ?: WorkUiState(), nowMillis, onRefreshWork, onOpenIssue)
                    !hasThreads && state.error != null -> item(key = "error") {
                        SoftNotice(
                            stringResource(R.string.inbox_error_title),
                            stringResource(
                                if (state.error is ForgeError.Http && state.error.status == 403) R.string.inbox_error_scope else state.error.message,
                            ),
                            action = stringResource(R.string.retry),
                            onAction = onRefresh,
                        )
                    }
                    !hasThreads && state.silentForges.isNotEmpty() -> item(key = "silent") {
                        SoftNotice(
                            stringResource(R.string.inbox_silent_title),
                            stringResource(R.string.inbox_silent_body, state.silentForges.joinToString(", ") { it.displayName }),
                        )
                    }
                    !hasThreads && state.syncedAtMillis == null -> item(key = "loading") {
                        SoftLoadingRows(stringResource(R.string.inbox_loading))
                    }
                    !hasThreads -> item(key = "empty") {
                        SoftNotice(
                            stringResource(if (state.filter == InboxFilter.UNREAD) R.string.inbox_caught_up_title else R.string.inbox_empty_title),
                            stringResource(if (state.filter == InboxFilter.UNREAD) R.string.inbox_caught_up_body else R.string.inbox_empty_body),
                            icon = if (state.filter == InboxFilter.UNREAD) Icons.Outlined.DoneAll else null,
                        )
                    }
                    else -> state.groups.forEach { group ->
                        stickyHeader(key = "section-${group.section}", contentType = "section") {
                            SectionHeading(
                                group.section,
                                group.threads.count { it.unread },
                                Modifier.animateItem(),
                                finished = if (group.section == finishedUnder) finished else 0,
                                onMarkFinishedDone = onMarkFinishedDone,
                            )
                        }
                        if (group.section == InboxSection.NEEDS_YOU) {
                            threadItems(group.threads, group.section, nowMillis, picking, onOpen, onMarkRead, onMarkUnread, onMarkDone, onUnsubscribe)
                        } else {
                            owners.getValue(group.section).forEach { (forgeOwner, repos) ->
                                if (repos.size > 1) {
                                    item(key = "owner-${forgeOwner.first.host}-${forgeOwner.second}", contentType = "owner") {
                                        OwnerHeading(repos.values.first().first(), Modifier.widthIn(max = SoftTokens.MaxReadingWidth).animateItem())
                                    }
                                }
                                repos.forEach { (repo, threads) ->
                                    item(key = "repo-${repo.key}", contentType = "repo") {
                                        RepoHeading(
                                            threads.first(), showOwner = repos.size == 1, onMarkAllDone = { onMarkAllDone(threads) },
                                            Modifier.widthIn(max = SoftTokens.MaxReadingWidth).animateItem(),
                                        )
                                    }
                                    threadItems(threads, group.section, nowMillis, picking, onOpen, onMarkRead, onMarkUnread, onMarkDone, onUnsubscribe)
                                }
                            }
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        if (selecting) {
            SelectionBar(
                threads = state.selectedThreads,
                onSelectAll = onSelectAll,
                onClear = onClearSelection,
                onAct = onActOnSelected,
                modifier = Modifier.align(Alignment.BottomCenter).padding(start = 12.dp, end = 12.dp, bottom = LocalBottomBarSpace.current + 8.dp),
            )
        }
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
}
