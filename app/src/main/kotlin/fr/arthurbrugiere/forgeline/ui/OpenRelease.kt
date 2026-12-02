package fr.arthurbrugiere.forgeline.ui

import androidx.compose.runtime.compositionLocalOf
import fr.arthurbrugiere.forgeline.core.model.RepoId

val LocalOpenRelease = compositionLocalOf<((RepoId, String) -> Unit)?> { null }

val LocalOpenDiscussion = compositionLocalOf<((RepoId, Int) -> Unit)?> { null }

val LocalOpenWiki = compositionLocalOf<((RepoId, String?) -> Unit)?> { null }

val LocalOpenTopic = compositionLocalOf<((String) -> Unit)?> { null }

val LocalOpenForks = compositionLocalOf<((RepoId) -> Unit)?> { null }

val LocalOpenGist = compositionLocalOf<((fr.arthurbrugiere.forgeline.core.model.ForgeInstance, String) -> Unit)?> { null }

val LocalOpenRepoPeople = compositionLocalOf<((RepoId, fr.arthurbrugiere.forgeline.core.model.Relation) -> Unit)?> { null }

val LocalOpenCommit = compositionLocalOf<((RepoId, String) -> Unit)?> { null }

val LocalOpenFile = compositionLocalOf<((RepoId, String, String, IntRange?) -> Unit)?> { null }
