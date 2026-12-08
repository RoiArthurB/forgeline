package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftConfirmSheet
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftDangerButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTag
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.MilestoneRoute
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.IssueSummaryRow
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import java.time.LocalDate

@Composable
fun MilestoneRoute(route: MilestoneRoute, onBack: () -> Unit, onOpenIssue: (Int, Boolean) -> Unit) {
    val viewModel = hiltViewModel<MilestoneViewModel, MilestoneViewModel.Factory>(key = "milestone/${route.repo.key.lowercase()}/${route.id}") {
        it.create(route.repo, route.id, route.closed)
    }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.deleted) { if (state.deleted) onBack() }
    MilestoneScreen(
        state,
        onBack = onBack,
        onRetry = viewModel::refresh,
        onShowOpen = viewModel::showOpen,
        onLoadMore = viewModel::loadMore,
        onOpenIssue = onOpenIssue,
        onEdit = viewModel::edit,
        onSetState = viewModel::setState,
        onDelete = viewModel::delete,
        onRefusalShown = viewModel::refusalShown,
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MilestoneScreen(
    state: MilestoneUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onShowOpen: (Boolean) -> Unit,
    onOpenIssue: (Int, Boolean) -> Unit,
    onEdit: (MilestoneDraft) -> Unit,
    onSetState: (MilestoneState) -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    onLoadMore: () -> Unit = {},
    onRefusalShown: () -> Unit = {},
    today: LocalDate = LocalDate.now(),
) {
    val colors = Soft.colors
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    val nowMillis = rememberNow()
    var editing by rememberSaveable { mutableStateOf(false) }
    var deleting by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.done) {
        editing = false
        deleting = false
    }
    RefusalSnackbar(state.refused, snackbar, onRefusalShown)
    val milestone = (state.milestone as? Loadable.Loaded)?.value
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") { PlanningHeader(milestone?.title ?: stringResource(R.string.milestones_title), state.repo.fullName, onBack) }
            when (val loadable = state.milestone) {
                Loadable.Idle, Loadable.Loading -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.milestone_loading), rows = 4) }
                is Loadable.Failed -> item(key = "error") {
                    SoftNotice(stringResource(R.string.milestone_error), stringResource(loadable.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                }
                is Loadable.Loaded -> {
                    val details = loadable.value
                    item(key = "about") {
                        Column(
                            Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                SoftTag(stringResource(if (details.state == MilestoneState.OPEN) R.string.milestone_open else R.string.milestone_closed))
                                dueText(details, today)?.let { Text(it, style = Soft.type.secondary, color = if (details.isOverdue(today)) colors.accent else colors.inkMuted) }
                            }
                            details.description?.let { Text(it, style = Soft.type.body, color = colors.ink) }
                            MilestoneProgress(details)
                            if (state.mayEdit) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SoftTonalButton(stringResource(R.string.milestone_edit), onClick = { editing = true }, enabled = !state.working)
                                    if (details.state == MilestoneState.OPEN) {
                                        SoftTonalButton(stringResource(R.string.milestone_close), onClick = { onSetState(MilestoneState.CLOSED) }, enabled = !state.working)
                                    } else {
                                        SoftTonalButton(stringResource(R.string.milestone_reopen), onClick = { onSetState(MilestoneState.OPEN) }, enabled = !state.working)
                                    }
                                    SoftDangerButton(stringResource(R.string.milestone_delete), onClick = { deleting = true }, enabled = !state.working)
                                }
                            }
                        }
                    }
                    item(key = "switch") {
                        SoftSwitch(
                            listOf(stringResource(R.string.repo_list_open), stringResource(R.string.repo_list_closed)),
                            selected = if (state.open) 0 else 1,
                            onSelect = { onShowOpen(it == 0) },
                            modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                    when (val issues = state.issues) {
                        Loadable.Idle, Loadable.Loading -> item(key = "issues-loading") { SoftLoadingRows(stringResource(R.string.milestone_issues_loading), rows = 4) }
                        is Loadable.Failed -> item(key = "issues-error") {
                            SoftNotice(stringResource(R.string.milestone_issues_error), stringResource(issues.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                        }
                        is Loadable.Loaded -> if (issues.value.isEmpty()) {
                            item(key = "issues-empty") {
                                Text(
                                    stringResource(if (state.open) R.string.milestone_no_open_issues else R.string.milestone_no_closed_issues),
                                    style = Soft.type.body,
                                    color = colors.inkMuted,
                                    modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp),
                                )
                            }
                        } else {
                            items(issues.value, key = { "issue-${it.isPullRequest}-${it.number}" }) { issue ->
                                IssueSummaryRow(issue, nowMillis, { number -> onOpenIssue(number, issue.isPullRequest) })
                            }
                            if (state.hasMore) {
                                item(key = "more") {
                                    Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) {
                                        SoftTonalButton(stringResource(R.string.milestone_more), onClick = onLoadMore, enabled = !state.loadingMore)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
    if (editing && milestone != null) MilestoneSheet(milestone, state.working, onSave = onEdit, onDismiss = { editing = false })
    if (deleting && milestone != null) {
        SoftConfirmSheet(
            title = stringResource(R.string.milestone_delete_title, milestone.title),
            body = stringResource(R.string.milestone_delete_body),
            confirm = stringResource(R.string.milestone_delete),
            cancel = stringResource(R.string.cancel),
            danger = true,
            confirmEnabled = !state.working,
            onConfirm = onDelete,
            onDismiss = { deleting = false },
        )
    }
}
