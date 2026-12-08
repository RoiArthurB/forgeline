package fr.arthurbrugiere.forgeline.repo.planning

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.ui.soft.Soft
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftHeader
import fr.arthurbrugiere.forgeline.ui.message

data class PlanningLinks(val openLabels: (RepoId) -> Unit, val openMilestones: (RepoId) -> Unit)

val LocalPlanningLinks = compositionLocalOf<PlanningLinks?> { null }

@Composable
internal fun PlanningHeader(title: String, subtitle: String, onBack: () -> Unit) {
    SoftHeader(onBack = onBack, backDescription = stringResource(R.string.navigate_up)) {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(title, style = Soft.type.hero, color = Soft.colors.ink, modifier = Modifier.semantics { heading() })
            Text(subtitle, style = Soft.type.secondary, color = Soft.colors.inkMuted)
        }
    }
}

@Composable
internal fun RefusalSnackbar(refused: ForgeError?, snackbar: SnackbarHostState, onShown: () -> Unit) {
    val text = refused?.let { error -> stringResource(R.string.planning_refused, (error as? ForgeError.Http)?.message ?: stringResource(error.message)) }
    LaunchedEffect(refused) {
        if (text != null) {
            snackbar.showSnackbar(text)
            onShown()
        }
    }
}
