package fr.arthurbrugiere.forgeline.pull

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.SwapVert
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.Comparison
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.navigation.CompareRoute
import fr.arthurbrugiere.forgeline.repo.Loadable
import fr.arthurbrugiere.forgeline.repo.RefPill
import fr.arthurbrugiere.forgeline.repo.RefSheet
import fr.arthurbrugiere.forgeline.ui.LocalBottomBarSpace
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea

@Composable
fun CompareRoute(route: CompareRoute, onBack: () -> Unit, onOpenCommit: (String) -> Unit, onOpenFiles: (RepoId, String, String) -> Unit) {
    val viewModel = hiltViewModel<CompareViewModel, CompareViewModel.Factory>(key = "compare-$route") { it.create(route.repo, route.base, route.head) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    CompareScreen(
        state = state,
        onBack = onBack,
        onLoadRefs = viewModel::loadRefs,
        onRetryRefs = viewModel::retryRefs,
        onBaseChange = viewModel::baseChanged,
        onHeadChange = viewModel::headChanged,
        onSwap = viewModel::swap,
        onRetry = viewModel::compare,
        onOpenCommit = onOpenCommit,
        onOpenFiles = { base, head -> onOpenFiles(route.repo, base, head) },
        onOpenInBrowser = openUrl,
    )
}

private enum class Picking { BASE, HEAD }

@Composable
fun CompareScreen(
    state: CompareUiState,
    onBack: () -> Unit,
    onLoadRefs: () -> Unit,
    onRetryRefs: () -> Unit,
    onBaseChange: (String) -> Unit,
    onHeadChange: (String) -> Unit,
    onSwap: () -> Unit,
    onRetry: () -> Unit,
    onOpenCommit: (String) -> Unit,
    onOpenFiles: (String, String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = rememberNow(state.comparison),
) {
    val colors = Soft.colors
    var picking by rememberSaveable { mutableStateOf<Picking?>(null) }
    val listState = rememberLazyListState()
    val pickRef = { which: Picking ->
        onLoadRefs()
        picking = which
    }
    Box(modifier.fillMaxSize().background(colors.ground)) {
        LazyColumn(
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            contentPadding = PaddingValues(bottom = 24.dp),
            modifier = Modifier.fillMaxSize().sideSafeArea().padding(bottom = LocalBottomBarSpace.current),
        ) {
            item(key = "header") {
                SoftHeader(title = stringResource(R.string.compare_title), onBack = onBack, backDescription = stringResource(R.string.navigate_up)) {
                    Text(state.repo.fullName, style = Soft.type.secondary, color = Soft.colors.inkMuted)
                }
            }
            item(key = "refs") {
                Column(Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(top = 8.dp)) {
                    RefChoice(stringResource(R.string.compare_base), state.base, state, onClick = { pickRef(Picking.BASE) })
                    RefChoice(stringResource(R.string.compare_head), state.head, state, onClick = { pickRef(Picking.HEAD) })
                    if (state.base != null && state.head != null) {
                        Row(Modifier.padding(horizontal = 12.dp)) {
                            SoftIconButton(onClick = onSwap) {
                                Icon(Icons.Outlined.SwapVert, contentDescription = stringResource(R.string.compare_swap), tint = colors.ink)
                            }
                        }
                    }
                }
            }
            val base = state.base
            val head = state.head
            when {
                base == null -> item(key = "base-loading") { SoftLoadingRows(stringResource(R.string.compare_loading), rows = 2, leadingDot = false) }
                head == null -> item(key = "hint") { Hint(stringResource(R.string.compare_pick_hint, base)) }
                state.isSameRef -> item(key = "same") { Hint(stringResource(R.string.compare_same)) }
                else -> when (val comparison = state.comparison) {
                    Loadable.Idle, Loadable.Loading -> item(key = "loading") { SoftLoadingRows(stringResource(R.string.compare_loading), rows = 4) }
                    is Loadable.Failed -> item(key = "error") {
                        SoftNotice(stringResource(R.string.compare_error_title), stringResource(comparison.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                    }
                    is Loadable.Loaded -> {
                        item(key = "summary") {
                            Summary(comparison.value, base, head, state, onOpenFiles = { onOpenFiles(base, head) }, onOpenInBrowser = onOpenInBrowser)
                        }
                        items(comparison.value.commits, key = { it.sha }, contentType = { "commit" }) { commit ->
                            CommitRow(commit, nowMillis, onClick = { onOpenCommit(commit.sha) })
                        }
                    }
                }
            }
        }
        val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
        SoftStatusBarScrim(scrolled)
    }
    val choosing = picking
    if (choosing != null) {
        val current = (if (choosing == Picking.BASE) state.base else state.head) ?: state.defaultBranch.orEmpty()
        RefSheet(
            current = current,
            defaultBranch = state.defaultBranch.orEmpty(),
            refs = state.refs,
            onSelect = { ref ->
                picking = null
                if (choosing == Picking.BASE) onBaseChange(ref) else onHeadChange(ref)
            },
            onRetry = onRetryRefs,
            onDismiss = { picking = null },
        )
    }
}

@Composable
private fun RefChoice(label: String, ref: String?, state: CompareUiState, onClick: () -> Unit) {
    Column {
        Text(label, style = Soft.type.label, color = Soft.colors.inkMuted, modifier = Modifier.padding(start = 20.dp, top = 8.dp))
        RefPill(ref ?: stringResource(R.string.compare_pick), state.refs, onClick = onClick)
    }
}

@Composable
private fun Hint(text: String) {
    Text(
        text,
        style = Soft.type.body,
        color = Soft.colors.inkMuted,
        modifier = Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
    )
}

@Composable
private fun Summary(comparison: Comparison, base: String, head: String, state: CompareUiState, onOpenFiles: () -> Unit, onOpenInBrowser: (String) -> Unit) {
    val ahead = if (comparison.aheadBy == 0) {
        stringResource(R.string.compare_even, head, base)
    } else {
        pluralStringResource(R.plurals.compare_ahead, comparison.aheadBy, head, comparison.aheadBy, base)
    }
    val behind = comparison.behindBy?.takeIf { it > 0 && comparison.aheadBy > 0 }?.let { pluralStringResource(R.plurals.compare_behind, it, it) }
    Column(
        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(listOfNotNull(ahead, behind).joinToString(" "), style = Soft.type.body, color = Soft.colors.ink)
        val files = comparison.files
        when {
            files == null -> SoftTonalButton(stringResource(R.string.compare_files_on_forge, state.repo.forge.displayName), onClick = { onOpenInBrowser(webCompareUrl(state.repo, base, head)) })
            files.isNotEmpty() -> SoftTonalButton(pluralStringResource(R.plurals.compare_files, files.size, files.size), onClick = onOpenFiles)
        }
    }
}

internal fun webCompareUrl(repo: RepoId, base: String, head: String): String = "https://${repo.forge.host}/${repo.owner}/${repo.name}/compare/$base...$head"
