package fr.arthurbrugiere.forgeline.forge.forgejo

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.IssueSummary
import fr.arthurbrugiere.forgeline.core.model.Label
import fr.arthurbrugiere.forgeline.core.model.Milestone
import fr.arthurbrugiere.forgeline.core.model.MilestoneDetails
import fr.arthurbrugiere.forgeline.core.model.MilestoneDraft
import fr.arthurbrugiere.forgeline.core.model.MilestoneState
import fr.arthurbrugiere.forgeline.core.model.Release
import fr.arthurbrugiere.forgeline.core.model.ReleaseAsset
import fr.arthurbrugiere.forgeline.core.model.RepoDetails
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoLabel
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Attachment
import fr.arthurbrugiere.forgeline.forge.forgejo.api.GitEntry
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Issue
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Repository
import fr.arthurbrugiere.forgeline.forge.forgejo.api.User
import kotlinx.serialization.Serializable
import java.time.Instant
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Label as LabelJson
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Milestone as MilestoneJson
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Release as ReleaseJson

internal fun <T : Any> required(value: T?, field: String): T = requireNotNull(value) { "Forgejo answered without $field" }

internal val User.name: String get() = required(login, "a user's login")

internal fun User.toModel() = ForgeUser(name, fullName?.ifBlank { null }, avatarUrl)

internal fun User.toSummary(forge: ForgeInstance) = UserSummary(name, avatarUrl, isOrganization = false, forge = forge)

internal fun Repository.id(forge: ForgeInstance) = RepoId(required(owner, "a repository's owner").name, required(name, "a repository's name"), forge)

internal val Repository.logoUrl: String? get() = avatarUrl?.ifBlank { null } ?: owner?.avatarUrl

internal fun Repository.toDetails(forge: ForgeInstance) = RepoDetails(
    id = id(forge),
    description = description?.ifBlank { null },
    homepage = website?.ifBlank { null },
    topics = topics.orEmpty(),
    stars = starsCount.count(),
    forks = forksCount.count(),
    watchers = watchersCount.count(),
    language = language?.ifBlank { null },
    license = null,
    defaultBranch = defaultBranch ?: "main",
    ownerAvatarUrl = logoUrl,
    isFork = fork == true,
    isArchived = archived == true,
    pushedAt = instant(updatedAt),
    hasActions = hasActions == true,
    hasIssues = hasIssues != false,
    hasWiki = hasWiki == true,
    listsReleases = hasReleases != false,
    openIssues = openIssuesCount?.toInt(),
    openPulls = openPrCounter?.toInt(),
    isEmpty = empty == true,
    parent = parent?.takeIf { fork == true }?.let { runCatching { it.id(forge) }.getOrNull() },
    mirrorOf = originalUrl?.takeIf { mirror == true }?.ifBlank { null },
)

internal fun Repository.toSummary(forge: ForgeInstance) = RepoSummary(
    id = id(forge),
    description = description?.ifBlank { null },
    language = language?.ifBlank { null },
    stars = starsCount.count(),
    forks = forksCount.count(),
    isFork = fork == true,
    updatedAt = instant(updatedAt),
    ownerAvatarUrl = logoUrl,
    isPrivate = private == true,
)

internal fun Long?.count(): Int = this?.toInt() ?: 0

internal fun LabelJson.toModel() = Label(required(name, "a label's name"), color?.removePrefix("#"))

internal fun MilestoneJson.toModel() = Milestone(id ?: 0, title.orEmpty())

internal fun LabelJson.toRepoLabel() = RepoLabel(
    id = required(id, "a label's id").toString(),
    name = required(name, "a label's name"),
    color = color?.removePrefix("#")?.lowercase(),
    description = description?.takeIf { it.isNotBlank() },
)

internal fun MilestoneJson.toDetails() = MilestoneDetails(
    id = required(id, "a milestone's id"),
    title = title.orEmpty(),
    description = description?.takeIf { it.isNotBlank() },
    dueOn = dueOn?.let(MilestoneDraft::parseDate),
    state = if (state == "closed") MilestoneState.CLOSED else MilestoneState.OPEN,
    openIssues = openIssues?.toInt(),
    closedIssues = closedIssues?.toInt(),
)

internal val Issue.isPullRequest: Boolean get() = pullRequest != null

internal fun Issue.state(): IssueState = when {
    pullRequest?.merged == true -> IssueState.MERGED
    state == "closed" -> IssueState.CLOSED
    else -> IssueState.OPEN
}

internal fun Issue.toSummary() = IssueSummary(
    number = required(number, "an issue's number").toInt(),
    title = required(title, "an issue's title"),
    state = state(),
    author = user?.toModel(),
    comments = comments.count(),
    createdAt = instant(required(createdAt, "an issue's creation time")) ?: Instant.EPOCH,
    labels = labels.orEmpty().map { it.toModel() },
    isPullRequest = isPullRequest,
    isDraft = pullRequest?.draft == true,
    updatedAt = instant(updatedAt),
)

internal val ReleaseJson.isDraft: Boolean get() = draft == true

internal fun ReleaseJson.toModel(): Release {
    val archives = hideArchiveLinks != true
    return Release(
        tag = required(tagName, "a release's tag"),
        name = name?.ifBlank { null },
        body = body?.ifBlank { null },
        publishedAt = instant(publishedAt),
        isPrerelease = prerelease == true,
        author = author?.toModel(),
        assets = assets.orEmpty().map { it.toAsset() },
        zipUrl = zipballUrl?.takeIf { archives },
        tarUrl = tarballUrl?.takeIf { archives },
        webUrl = htmlUrl,
    )
}

private fun Attachment.toAsset() =
    ReleaseAsset(required(name, "an asset's name"), propertySize ?: 0, downloadCount?.toInt(), required(browserDownloadUrl, "an asset's address"))

internal val GitEntry.entryPath: String get() = required(path, "a tree entry's path")

internal val GitEntry.entryType: String get() = required(type, "a tree entry's type")

@Serializable
internal data class SearchJson<T>(val data: List<T> = emptyList())
