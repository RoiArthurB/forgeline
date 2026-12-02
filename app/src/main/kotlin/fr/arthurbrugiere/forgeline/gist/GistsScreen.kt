package fr.arthurbrugiere.forgeline.gist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.model.GistSummary
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.core.ui.soft.softPressable
import fr.arthurbrugiere.forgeline.navigation.GistsRoute
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.relative
import fr.arthurbrugiere.forgeline.ui.rememberNow
import fr.arthurbrugiere.forgeline.ui.sideSafeArea
import kotlinx.coroutines.flow.distinctUntilChanged

@Composable
fun GistsRoute(route: GistsRoute, onBack: () -> Unit, onOpenGist: (String) -> Unit) {
    val viewModel = hiltViewModel<GistsViewModel, GistsViewModel.Factory>(key = "gists/${route.host}/${route.login.lowercase()}") { it.create(route.forge, route.login) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    GistsScreen(state, onBack = onBack, onOpenGist = onOpenGist, onLoadMore = viewModel::loadMore, onRetry = viewModel::retry)
}

@Composable
fun GistsScreen(
    state: GistsUiState,
    onBack: () -> Unit,
    onOpenGist: (String) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    modifier: Modifier = Modifier,
    nowMillis: Long = rememberNow(state.gists.size),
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
                        Text(stringResource(R.string.gists_title), style = Soft.type.hero, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
                        Text(state.login, style = Soft.type.secondary, color = Soft.colors.inkMuted)
                    }
                }
            }
            when {
                state.gists.isEmpty() && state.error != null -> item(key = "error") {
                    SoftNotice(stringResource(R.string.gists_error_title), stringResource(state.error.message), action = stringResource(R.string.retry), onAction = onRetry)
                }
                state.gists.isEmpty() && state.isLoading -> item(key = "loading") {
                    SoftLoadingRows(stringResource(R.string.gists_loading), rows = 6)
                }
                state.gists.isEmpty() -> item(key = "empty") {
                    SoftNotice(stringResource(R.string.gists_empty_title), stringResource(R.string.gists_empty_body, state.login), icon = Icons.Outlined.Code)
                }
                else -> {
                    items(state.gists, key = { it.id }) { gist -> GistRow(gist, nowMillis) { onOpenGist(gist.id) } }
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

@Composable
internal fun GistRow(gist: GistSummary, nowMillis: Long, onOpen: () -> Unit) {
    val colors = Soft.colors
    Row(
        Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(horizontal = 8.dp, vertical = 2.dp).softPressable(onClick = onOpen).padding(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(Modifier.size(36.dp).background(colors.surface, SoftTokens.TileCorner), contentAlignment = Alignment.Center) {
            Icon(
                if (gist.isPublic) Icons.Outlined.Code else Icons.Outlined.Lock,
                contentDescription = if (gist.isPublic) null else stringResource(R.string.gists_secret),
                tint = colors.ink,
                modifier = Modifier.size(18.dp),
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(gist.title, style = Soft.type.name, color = colors.ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val files = gist.fileNames.size
            val facts = listOfNotNull(
                gist.fileNames.firstOrNull()?.takeIf { gist.description != null },
                pluralStringResource(R.plurals.gists_more_files, files - 1, files - 1).takeIf { files > 1 },
                gist.language,
                gist.updatedAt?.let { relative(it, nowMillis) },
                pluralStringResource(R.plurals.repo_discussion_comments, gist.comments, gist.comments).takeIf { gist.comments > 0 },
            )
            Text(facts.joinToString(" · "), style = Soft.type.meta, color = colors.inkMuted)
        }
    }
}
