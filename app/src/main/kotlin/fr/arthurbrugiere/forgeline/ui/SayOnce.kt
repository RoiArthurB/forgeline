package fr.arthurbrugiere.forgeline.ui

import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import kotlinx.coroutines.flow.filterNotNull

@Composable
fun SayOnce(message: String?, snackbar: SnackbarHostState, onSaid: () -> Unit) {
    val current = rememberUpdatedState(message)
    val said = rememberUpdatedState(onSaid)
    LaunchedEffect(snackbar) {
        snapshotFlow { current.value }.filterNotNull().collect { words ->
            said.value()
            snackbar.showSnackbar(words)
        }
    }
}
