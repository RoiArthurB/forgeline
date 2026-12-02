package fr.arthurbrugiere.forgeline.you

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.hilt.lifecycle.viewmodel.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLicense
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftButton
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftCheckRow
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftChoicePill
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftStatusBarScrim
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftSwitch
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTextField
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTokens
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftTonalButton
import fr.arthurbrugiere.forgeline.session.SessionState
import fr.arthurbrugiere.forgeline.ui.listBottomPadding
import fr.arthurbrugiere.forgeline.ui.sideSafeArea

fun SessionState.repoForges(): List<ForgeInstance> =
    (this as? SessionState.SignedIn)?.let { signedIn -> (listOf(signedIn.account) + signedIn.accounts).map { it.forge }.distinct().filter { it.type.createsRepos } }.orEmpty()

@Composable
fun NewRepoDestination(session: SessionState, onBack: () -> Unit, onSignIn: () -> Unit, onCreated: (RepoId) -> Unit) {
    val viewModel = hiltViewModel<NewRepoViewModel>()
    val forges = session.repoForges()
    LaunchedEffect(forges) { viewModel.offer(forges) }
    val state by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(state.created) { state.created?.let(onCreated) }
    NewRepoScreen(
        state = state,
        forges = forges,
        onForgeChange = viewModel::forgeChanged,
        onNameChange = viewModel::nameChanged,
        onDescriptionChange = viewModel::descriptionChanged,
        onPrivateChange = viewModel::privateChanged,
        onReadmeChange = viewModel::readmeChanged,
        onLicenseChange = viewModel::licenseChanged,
        onSend = viewModel::send,
        onSignIn = onSignIn,
        onBack = onBack,
    )
}

private val LICENSES = listOf(null, RepoLicense.MIT, RepoLicense.APACHE_2, RepoLicense.GPL_3)

@Composable
fun NewRepoScreen(
    state: NewRepoUiState,
    forges: List<ForgeInstance>,
    onNameChange: (String) -> Unit,
    onSend: () -> Unit,
    onSignIn: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    onForgeChange: (ForgeInstance) -> Unit = {},
    onDescriptionChange: (String) -> Unit = {},
    onPrivateChange: (Boolean) -> Unit = {},
    onReadmeChange: (Boolean) -> Unit = {},
    onLicenseChange: (RepoLicense?) -> Unit = {},
) {
    val colors = Soft.colors
    val scroll = rememberScrollState()
    Box(modifier.fillMaxSize().background(colors.ground)) {
        Column(
            Modifier.fillMaxSize().sideSafeArea().imePadding().verticalScroll(scroll),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            SoftHeader(title = stringResource(R.string.new_repo_title), onBack = onBack, backDescription = stringResource(R.string.navigate_up))
            Column(
                Modifier.widthIn(max = SoftTokens.MaxReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val forge = state.forge
                if (forges.isEmpty() || forge == null) {
                    Text(stringResource(R.string.new_repo_none), style = Soft.type.body, color = colors.inkMuted)
                    SoftTonalButton(stringResource(R.string.sign_in), onSignIn)
                    return@Column
                }
                if (forges.size > 1) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.new_repo_forge), style = Soft.type.secondary, color = colors.inkMuted)
                        SoftChoicePill(
                            name = stringResource(R.string.new_repo_forge),
                            options = forges.map { it.displayName },
                            selected = forges.indexOf(forge).coerceAtLeast(0),
                            onSelect = { onForgeChange(forges[it]) },
                            background = colors.surface,
                        )
                    }
                }
                SoftTextField(
                    value = state.name,
                    onValueChange = onNameChange,
                    label = stringResource(R.string.new_repo_name_label),
                    placeholder = "",
                    error = if (state.nameIsWrong) stringResource(R.string.new_repo_name_wrong) else null,
                    readOnly = state.isSending,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
                    modifier = Modifier.fillMaxWidth(),
                )
                SoftTextField(
                    value = state.description,
                    onValueChange = onDescriptionChange,
                    label = stringResource(R.string.new_repo_description_label),
                    placeholder = "",
                    readOnly = state.isSending,
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                    modifier = Modifier.fillMaxWidth(),
                )
                SoftSwitch(
                    options = listOf(stringResource(R.string.new_repo_public), stringResource(R.string.new_repo_private)),
                    selected = if (state.isPrivate) 1 else 0,
                    onSelect = { onPrivateChange(it == 1) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    stringResource(if (state.isPrivate) R.string.new_repo_private_summary else R.string.new_repo_public_summary),
                    style = Soft.type.secondary,
                    color = colors.inkMuted,
                )
                SoftCheckRow(
                    stringResource(R.string.new_repo_readme),
                    checked = state.withReadme,
                    onCheckedChange = onReadmeChange,
                    summary = stringResource(R.string.new_repo_readme_summary),
                )
                if (state.offersLicenses) {
                    val names = LICENSES.map { stringResource(it.label) }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalArrangement = Arrangement.spacedBy(10.dp), itemVerticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.new_repo_license), style = Soft.type.secondary, color = colors.inkMuted)
                        SoftChoicePill(
                            name = stringResource(R.string.new_repo_license),
                            options = names,
                            selected = LICENSES.indexOf(state.license).coerceAtLeast(0),
                            onSelect = { onLicenseChange(LICENSES[it]) },
                            background = colors.surface,
                        )
                    }
                }
                state.error?.let { error ->
                    Text(newRepoErrorText(error, forge.displayName), style = Soft.type.secondary, color = colors.accent)
                }
                Row(Modifier.align(Alignment.End)) {
                    SoftButton(stringResource(if (state.isSending) R.string.new_repo_sending else R.string.new_repo_send), onSend, enabled = state.canSend)
                }
            }
            Spacer(Modifier.height(listBottomPadding()))
        }
        val scrolled by remember { derivedStateOf { scroll.value > 0 } }
        SoftStatusBarScrim(scrolled)
    }
}

private val RepoLicense?.label: Int
    get() = when (this) {
        null -> R.string.new_repo_license_none
        RepoLicense.MIT -> R.string.new_repo_license_mit
        RepoLicense.APACHE_2 -> R.string.new_repo_license_apache
        RepoLicense.GPL_3 -> R.string.new_repo_license_gpl
    }

@Composable
private fun newRepoErrorText(error: ForgeError, forge: String): String = when {
    error == ForgeError.Unauthorized -> stringResource(R.string.new_repo_error_expired, forge)
    error is ForgeError.Http && error.status in setOf(400, 409, 422) -> stringResource(R.string.new_repo_error_taken, forge)
    error == ForgeError.Network -> stringResource(R.string.new_repo_error_offline)
    else -> stringResource(R.string.new_repo_error)
}
