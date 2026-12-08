package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Flag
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSnackbarHost
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.MilestonesRoute
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.overBottomBarOrKeyboard
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import java.time.LocalDate

const val MILESTONE_ROW_TAG = "repo-milestone"

@Composable
fun MilestonesRoute(route: MilestonesRoute, onBack: () -> Unit, onOpenMilestone: (MilestoneDetails) -> Unit) {
    val viewModel = hiltViewModel<MilestonesViewModel, MilestonesViewModel.Factory>(key = "milestones/${route.repo.key.lowercase()}") { it.create(route.repo) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val resumed = remember { booleanArrayOf(false) }
    LifecycleResumeEffect(Unit) {
        if (resumed[0]) viewModel.refresh() else resumed[0] = true
        onPauseOrDispose {}
    }
    MilestonesScreen(
        state,
        onBack = onBack,
        onShow = viewModel::show,
        onRetry = viewModel::refresh,
        onOpen = onOpenMilestone,
        onCreate = viewModel::create,
        onRefusalShown = viewModel::refusalShown,
    )
}

@Composable
fun MilestonesScreen(
    state: MilestonesUiState,
    onBack: () -> Unit,
    onShow: (MilestoneState) -> Unit,
    onRetry: () -> Unit,
    onOpen: (MilestoneDetails) -> Unit,
    onCreate: (MilestoneDraft) -> Unit,
    modifier: Modifier = Modifier,
    onRefusalShown: () -> Unit = {},
    today: LocalDate = LocalDate.now(),
) {
    val colors = Soft.colors
    val listState = rememberLazyListState()
    val snackbar = remember { SnackbarHostState() }
    var creating by rememberSaveable { mutableStateOf(false) }
    LaunchedEffect(state.done) { creating = false }
    RefusalSnackbar(state.refused, snackbar, onRefusalShown)
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") { PlanningHeader(stringResource(R.string.milestones_title), state.repo.fullName, onBack) }
            item(key = "controls") {
                Row(
                    Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SoftSwitch(
                        listOf(stringResource(R.string.repo_list_open), stringResource(R.string.repo_list_closed)),
                        selected = if (state.showing == MilestoneState.OPEN) 0 else 1,
                        onSelect = { onShow(if (it == 0) MilestoneState.OPEN else MilestoneState.CLOSED) },
                        modifier = Modifier.weight(1f),
                    )
                    if (state.mayEdit) SoftTonalButton(stringResource(R.string.milestones_new), onClick = { creating = true })
                }
            }
            when (val loadable = state.milestones) {
                Loadable.Idle, Loadable.Loading -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.milestones_loading), rows = 4) }
                is Loadable.Failed -> item(key = "error") {
                    SoftNotice(stringResource(R.string.milestones_error), stringResource(loadable.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                }
                is Loadable.Loaded -> if (loadable.value.isEmpty()) {
                    item(key = "empty") {
                        SoftNotice(
                            stringResource(if (state.showing == MilestoneState.OPEN) R.string.milestones_empty_open else R.string.milestones_empty_closed),
                            stringResource(R.string.milestones_empty_body),
                            icon = Icons.Outlined.Flag,
                        )
                    }
                } else {
                    items(loadable.value, key = { "milestone-${it.id}" }) { milestone -> MilestoneRow(milestone, today) { onOpen(milestone) } }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
        SoftSnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter).overBottomBarOrKeyboard())
    }
    if (creating) MilestoneSheet(null, state.working, onSave = onCreate, onDismiss = { creating = false })
}

@Composable
private fun MilestoneRow(milestone: MilestoneDetails, today: LocalDate, onClick: () -> Unit) {
    val colors = Soft.colors
    Column(
        Modifier
            .widthIn(max = SoftTokens.MaxReadingWidth)
            .fillMaxWidth()
            .softPressable(onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .testTag(MILESTONE_ROW_TAG),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(milestone.title, style = Soft.type.name, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
        dueText(milestone, today)?.let { Text(it, style = Soft.type.meta, color = if (milestone.isOverdue(today)) colors.accent else colors.inkMuted) }
        milestone.description?.let { Text(it, style = Soft.type.secondary, color = colors.inkMuted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        MilestoneProgress(milestone)
    }
}
