package fr.arthurbrugiere.forgeline.repo

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.CallSplit
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.ForksRoute
import fr.arthurbrugiere.forgeline.ui.RepoSummaryRow
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.flow.distinctUntilChanged

val ForgeType.listsForks: Boolean get() = this != ForgeType.TANGLED && this != ForgeType.SOURCEHUT

@Composable
fun ForksRoute(route: ForksRoute, onBack: () -> Unit, onOpenRepo: (RepoId) -> Unit) {
    val viewModel = hiltViewModel<ForksViewModel, ForksViewModel.Factory>(key = "forks/${route.repo.key.lowercase()}") { it.create(route.repo) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    ForksScreen(state, onBack = onBack, onOpenRepo = onOpenRepo, onLoadMore = viewModel::loadMore, onRetry = viewModel::retry)
}

@Composable
fun ForksScreen(
    state: ForksUiState,
    onBack: () -> Unit,
    onOpenRepo: (RepoId) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soft.colors
    val listState = rememberLazyListState()
    LaunchedEffect(listState, state.hasMore) {
        if (!state.hasMore) return@LaunchedEffect
        snapshotFlow { listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index }
            .distinctUntilChanged()
            .collect { last -> if (last != null && last >= listState.layoutInfo.totalItemsCount - 5) onLoadMore() }
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = listBottomPadding()),
            modifier = Modifier.fillMaxSize().sideSafeArea(),
        ) {
            item(key = "header") {
                SoftHeader(onBack = onBack, backDescription = stringResource(R.string.navigate_up)) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(stringResource(R.string.forks_title), style = Soft.type.hero, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
                        Text(state.repo.fullName, style = Soft.type.secondary, color = Soft.colors.inkMuted)
                    }
                }
            }
            when {
                state.forks.isEmpty() && state.error != null -> item(key = "error") {
                    SoftNotice(stringResource(R.string.forks_error_title), stringResource(state.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                }
                state.forks.isEmpty() && state.isLoading -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.forks_loading), rows = 6) }
                state.forks.isEmpty() -> item(key = "empty") {
                    SoftNotice(stringResource(R.string.forks_empty_title), stringResource(R.string.forks_empty_body, state.repo.fullName), icon = Icons.AutoMirrored.Outlined.CallSplit)
                }
                else -> {
                    items(state.forks, key = { it.id.key }) { fork -> RepoSummaryRow(fork, onOpenRepo) }
                    when {
                        state.error != null -> item(key = "retry") {
                            Box(Modifier.fillMaxWidth().padding(12.dp), contentAlignment = Alignment.Center) { SoftTonalButton(stringResource(R.string.retry), onRetry) }
                        }
                        state.hasMore -> item(key = "more") {
                            Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = colors.accent, trackColor = colors.surface)
                            }
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}
