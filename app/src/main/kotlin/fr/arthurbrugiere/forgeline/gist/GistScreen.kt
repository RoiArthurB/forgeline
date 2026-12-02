package fr.arthurbrugiere.forgeline.gist

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.markdown.ForgelineMarkdown
import fr.arthurbrugiere.forgeline.core.markdown.ReadmeContext
import fr.arthurbrugiere.forgeline.core.markdown.rememberReadmeState
import fr.arthurbrugiere.forgeline.core.model.GistFile
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftIconButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftLoadingRows
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.file.CodeFile
import fr.arthurbrugiere.forgeline.navigation.GistRoute
import fr.arthurbrugiere.forgeline.ui.ShareLinkButton
import fr.arthurbrugiere.forgeline.ui.handleOf
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.message
import fr.arthurbrugiere.forgeline.ui.rememberCustomTabOpener
import fr.arthurbrugiere.forgeline.ui.sideSafeArea

@Composable
fun GistRoute(route: GistRoute, onBack: () -> Unit, onOpenUser: (String) -> Unit, onLinkClick: (String) -> Unit) {
    val viewModel = hiltViewModel<GistViewModel, GistViewModel.Factory>(key = "gist/${route.host}/${route.id}") { it.create(route.forge, route.id) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    val openUrl = rememberCustomTabOpener()
    GistScreen(
        state,
        onBack = onBack,
        onRetry = viewModel::load,
        onSelectFile = viewModel::selectFile,
        onOpenUser = onOpenUser,
        onOpenInBrowser = openUrl,
        onLinkClick = onLinkClick,
    )
}

@Composable
fun GistScreen(
    state: GistUiState,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onSelectFile: (Int) -> Unit,
    onOpenUser: (String) -> Unit,
    onOpenInBrowser: (String) -> Unit,
    onLinkClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Soft.colors
    val gist = state.gist
    Column(modifier.fillMaxSize().background(colors.ground).sideSafeArea()) {
        SoftHeader(
            onBack = onBack,
            backDescription = stringResource(R.string.navigate_up),
            actions = {
                ShareLinkButton(state.webUrl, gist?.summary?.title)
                SoftIconButton(onClick = { onOpenInBrowser(state.webUrl) }) {
                    Icon(Icons.AutoMirrored.Outlined.OpenInNew, contentDescription = stringResource(R.string.repo_open_on_forge, state.forge.displayName), tint = Soft.colors.ink)
                }
            },
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    gist?.summary?.title ?: stringResource(R.string.gist_title),
                    style = Soft.type.hero,
                    color = Soft.colors.ink,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() },
                )
                gist?.summary?.owner?.takeIf { it.isNotEmpty() }?.let { owner ->
                    SoftTonalButton(handleOf(owner), { onOpenUser(owner) })
                }
            }
        }
        when {
            gist == null && state.error != null -> SoftNotice(stringResource(R.string.gist_error_title), stringResource(state.error.message), action = stringResource(R.string.retry), onAction = onRetry)
            gist == null -> SoftLoadingRows(stringResource(R.string.gist_loading), rows = 6)
            gist.files.isEmpty() -> SoftNotice(stringResource(R.string.gist_empty_title), stringResource(R.string.gist_empty_body))
            else -> {
                if (gist.files.size > 1) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp)) {
                        SoftChoicePill(stringResource(R.string.gist_file), gist.files.map { it.name }, state.file, onSelectFile)
                    }
                }
                val file = gist.files[state.file.coerceIn(gist.files.indices)]
                GistFileContent(file, onOpenInBrowser = { onOpenInBrowser(file.rawUrl ?: state.webUrl) }, onLinkClick = onLinkClick)
            }
        }
    }
}

@Composable
private fun GistFileContent(file: GistFile, onOpenInBrowser: () -> Unit, onLinkClick: (String) -> Unit) {
    val text = file.text
    when {
        text == null || file.isTruncated -> SoftNotice(
            stringResource(R.string.gist_too_large_title),
            stringResource(R.string.gist_too_large_body, file.name),
            action = stringResource(R.string.gist_open_raw),
            onAction = onOpenInBrowser,
        )
        file.name.endsWith(".md", ignoreCase = true) || file.name.endsWith(".markdown", ignoreCase = true) -> GistMarkdown(text, onLinkClick)
        else -> CodeFile(text, file.name)
    }
}

@Composable
private fun GistMarkdown(text: String, onLinkClick: (String) -> Unit) {
    val colors = Soft.colors
    val parsed = rememberReadmeState(text, ReadmeContext(rawBaseUrl = "", blobBaseUrl = ""), colors.isDark)
    if (parsed == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator(color = colors.accent, trackColor = colors.surface) }
    } else {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(bottom = listBottomPadding()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            ForgelineMarkdown(parsed, onLinkClick, Modifier.widthIn(max = SoftTokens.MaxReadingWidth).padding(horizontal = 20.dp, vertical = 16.dp), selectable = true)
        }
    }
}
