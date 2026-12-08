package fr.arthurbrugiere.forgeline.navigation

import androidx.navigation3.runtime.NavKey
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.NotificationThread
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunArtifact
import kotlinx.serialization.Serializable

@Serializable
data object InboxRoute : NavKey

@Serializable
data object FeedRoute : NavKey

@Serializable
data object TrendingRoute : NavKey

@Serializable
data object YouRoute : NavKey

@Serializable
data object SettingsRoute : NavKey

@Serializable
data class SettingsSectionRoute(val section: fr.arthurbrugiere.forgeline.settings.SettingsSection) : NavKey

@Serializable
data object CreditsRoute : NavKey

@Serializable
data object NewRepoRoute : NavKey

@Serializable
data class SignInRoute(val host: String? = null, val choice: String? = null) : NavKey {
    val forge: ForgeInstance? get() = host?.let(ForgeInstance::of)
}

@Serializable
data class RepoRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class FileRoute(
    val host: String,
    val owner: String,
    val name: String,
    val path: String,
    val ref: String,
    val firstLine: Int? = null,
    val lastLine: Int? = null,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
    val lines: IntRange? get() = firstLine?.let { it..(lastLine ?: it) }
}

@Serializable
data class DiscussionRoute(
    val host: String,
    val owner: String,
    val name: String,
    val number: Int,
    val unread: Boolean = false,
    val lastReadAtMillis: Long? = null,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class NewDiscussionRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class NewReleaseRoute(val host: String, val owner: String, val name: String, val target: String, val editing: String? = null) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class WikiRoute(val host: String, val owner: String, val name: String, val page: String? = null) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class PictureRoute(val url: String, val description: String? = null) : NavKey {
    val fileName: String get() = url.substringBefore('?').substringBefore('#').trimEnd('/').substringAfterLast('/')
}

@Serializable
data class IssueRoute(
    val host: String,
    val owner: String,
    val name: String,
    val number: Int,
    val isPullRequest: Boolean? = null,
    val unread: Boolean = false,
    val lastReadAtMillis: Long? = null,
) : NavKey {
    val issue: IssueRef get() = IssueRef(RepoId(owner, name, ForgeInstance.of(host)), number, isPullRequest)
}

@Serializable
data class NewIssueRoute(
    val host: String,
    val owner: String,
    val name: String,
    val edit: Int? = null,
    val editIsPullRequest: Boolean? = null,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))

    val editing: IssueRef? get() = edit?.let { IssueRef(repo, it, editIsPullRequest) }
}

@Serializable
data class ReleaseRoute(val host: String, val owner: String, val name: String, val tag: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class ChangesRoute(
    val host: String,
    val owner: String,
    val name: String,
    val number: Int? = null,
    val sha: String? = null,
    val path: String? = null,
    val base: String? = null,
    val head: String? = null,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))

    val target: fr.arthurbrugiere.forgeline.pull.ChangesTarget
        get() = when {
            number != null -> fr.arthurbrugiere.forgeline.pull.ChangesTarget.Pull(IssueRef(repo, number, isPullRequest = true))
            base != null && head != null -> fr.arthurbrugiere.forgeline.pull.ChangesTarget.Compared(repo, base, head)
            else -> fr.arthurbrugiere.forgeline.pull.ChangesTarget.OfCommit(repo, sha.orEmpty())
        }
}

@Serializable
data class CompareRoute(val host: String, val owner: String, val name: String, val base: String? = null, val head: String? = null) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class CommitsRoute(val host: String, val owner: String, val name: String, val number: Int? = null, val ref: String? = null, val path: String? = null) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))

    val target: fr.arthurbrugiere.forgeline.pull.CommitsTarget
        get() = if (number != null) {
            fr.arthurbrugiere.forgeline.pull.CommitsTarget.Pull(IssueRef(repo, number, isPullRequest = true))
        } else {
            fr.arthurbrugiere.forgeline.pull.CommitsTarget.History(repo, ref, path)
        }
}

@Serializable
data class EditFileRoute(val host: String, val owner: String, val name: String, val path: String, val ref: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class BlameRoute(val host: String, val owner: String, val name: String, val path: String, val ref: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class NewPullRequestRoute(
    val host: String,
    val owner: String,
    val name: String,
    val head: String? = null,
    val base: String? = null,
    val title: String? = null,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class RunRoute(val host: String, val owner: String, val name: String, val runId: Long) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class ArtifactRoute(
    val host: String,
    val owner: String,
    val name: String,
    val runId: Long,
    val artifactId: Long,
    val artifactName: String,
    val sizeBytes: Long,
) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
    val artifact: RunArtifact get() = RunArtifact(artifactId, artifactName, sizeBytes, expired = false)
}

@Serializable
data class RepoSettingsRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class LabelsRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class MilestonesRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class MilestoneRoute(val host: String, val owner: String, val name: String, val id: Long, val closed: Boolean = false) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class ForksRoute(val host: String, val owner: String, val name: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class CheckRoute(val host: String, val owner: String, val name: String, val checkId: Long, val checkName: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class JobLogRoute(val host: String, val owner: String, val name: String, val runId: Long, val jobId: Long, val jobName: String) : NavKey {
    val repo: RepoId get() = RepoId(owner, name, ForgeInstance.of(host))
}

@Serializable
data class UserRoute(val host: String, val login: String) : NavKey {
    val forge: ForgeInstance get() = ForgeInstance.of(host)
}

@Serializable
data class PeopleRoute(val host: String, val login: String, val relation: fr.arthurbrugiere.forgeline.core.model.Relation, val name: String? = null) : NavKey {
    val forge: ForgeInstance get() = ForgeInstance.of(host)

    val repo: RepoId? get() = name?.let { RepoId(login, it, forge) }
}

@Serializable
data class GistsRoute(val host: String, val login: String) : NavKey {
    val forge: ForgeInstance get() = ForgeInstance.of(host)
}

@Serializable
data class GistRoute(val host: String, val id: String) : NavKey {
    val forge: ForgeInstance get() = ForgeInstance.of(host)
}

@Serializable
data class OwnerSettingsRoute(val host: String, val login: String, val organization: Boolean) : NavKey

@Serializable
data object SearchRoute : NavKey

@Serializable
data object CollectionsRoute : NavKey

@Serializable
data class CollectionRoute(val id: String) : NavKey

@Serializable
data object FirstIssuesRoute : NavKey

@Serializable
data class TopicRoute(val topic: String) : NavKey

fun RepoId.route() = RepoRoute(forge.host, owner, name)

fun RepoId.releaseRoute(tag: String) = ReleaseRoute(forge.host, owner, name, tag)

fun RepoId.newIssueRoute() = NewIssueRoute(forge.host, owner, name)

fun IssueRef.changesRoute(path: String? = null) = ChangesRoute(repo.forge.host, repo.owner, repo.name, number = number, path = path)

fun IssueRef.commitsRoute() = CommitsRoute(repo.forge.host, repo.owner, repo.name, number = number)

fun RepoId.commitRoute(sha: String) = ChangesRoute(forge.host, owner, name, sha = sha)

fun RepoId.comparedChangesRoute(base: String, head: String) = ChangesRoute(forge.host, owner, name, base = base, head = head)

fun RepoId.compareRoute(base: String? = null, head: String? = null) = CompareRoute(forge.host, owner, name, base, head)

fun RepoId.historyRoute(ref: String?, path: String? = null) = CommitsRoute(forge.host, owner, name, ref = ref, path = path)

fun RepoId.settingsRoute() = RepoSettingsRoute(forge.host, owner, name)

fun RepoId.checkRoute(checkId: Long, checkName: String) = CheckRoute(forge.host, owner, name, checkId, checkName)

fun IssueRef.route() = IssueRoute(repo.forge.host, repo.owner, repo.name, number, isPullRequest)

fun NotificationThread.route(): NavKey? = when {
    type == fr.arthurbrugiere.forgeline.core.model.SubjectType.DISCUSSION -> number?.let { DiscussionRoute(repo.forge.host, repo.owner, repo.name, it, unread, lastReadAt?.toEpochMilli()) }
    else -> subject?.route()?.copy(unread = unread, lastReadAtMillis = lastReadAt?.toEpochMilli())
}

fun ForgeInstance.userRoute(login: String) = UserRoute(host, login)
