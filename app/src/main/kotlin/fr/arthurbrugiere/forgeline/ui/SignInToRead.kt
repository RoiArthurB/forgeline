package fr.arthurbrugiere.forgeline.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import fr.arthurbrugiere.forgeline.R
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.ui.soft.SoftNotice

fun ForgeError?.asksToSignIn(signedIn: Boolean): Boolean = this == ForgeError.Unauthorized && !signedIn

@Composable
fun SignInToRead(forge: ForgeInstance, onSignIn: () -> Unit) = SoftNotice(
    stringResource(R.string.sign_in_to_read_title, forge.displayName),
    stringResource(R.string.sign_in_to_read_body, forge.displayName),
    action = stringResource(R.string.sign_in),
    onAction = onSignIn,
)

@Composable
fun SignInToSearch(forge: ForgeInstance, onSignIn: () -> Unit) = SoftNotice(
    stringResource(R.string.search_sign_in_title, forge.displayName),
    stringResource(R.string.search_sign_in_body, forge.displayName),
    action = stringResource(R.string.sign_in),
    onAction = onSignIn,
)
