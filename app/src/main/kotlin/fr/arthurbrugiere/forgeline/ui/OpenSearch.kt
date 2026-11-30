package fr.arthurbrugiere.forgeline.ui

import androidx.compose.runtime.staticCompositionLocalOf

val LocalOpenSearch = staticCompositionLocalOf<(() -> Unit)?> { null }

val LocalOpenCollections = staticCompositionLocalOf<(() -> Unit)?> { null }

val LocalOpenFirstIssues = staticCompositionLocalOf<(() -> Unit)?> { null }
