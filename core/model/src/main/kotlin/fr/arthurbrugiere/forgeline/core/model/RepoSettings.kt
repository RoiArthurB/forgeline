package fr.arthurbrugiere.forgeline.core.model

enum class RepoSwitch(val merging: Boolean = false) {
    ISSUES,
    PULL_REQUESTS,
    WIKI,
    DISCUSSIONS,
    PROJECTS,
    CI,
    RELEASES,
    PACKAGES,
    TEMPLATE,
    MERGE_COMMIT(merging = true),
    SQUASH_MERGE(merging = true),
    REBASE_MERGE(merging = true),
    FAST_FORWARD_MERGE(merging = true),
    AUTO_MERGE(merging = true),
    DELETE_BRANCH_ON_MERGE(merging = true),
    REQUIRE_PIPELINE(merging = true),
    REQUIRE_RESOLVED_THREADS(merging = true),
}

enum class MergeStyle { MERGE_COMMIT, SEMI_LINEAR, FAST_FORWARD }

enum class RepoVisibility { PUBLIC, INTERNAL, PRIVATE }

enum class RepoDeletion { DELETED, SCHEDULED }

data class RepoSettings(
    val description: String,
    val website: String = "",
    val hasWebsite: Boolean = true,
    val topics: List<String> = emptyList(),
    val defaultBranch: String,
    val switches: Map<RepoSwitch, Boolean> = emptyMap(),
    val membersOnly: Set<RepoSwitch> = emptySet(),
    val mergeStyle: MergeStyle? = null,
    val defaultMerge: MergeMethod? = null,
    val visibility: RepoVisibility = RepoVisibility.PUBLIC,
    val visibilities: List<RepoVisibility> = listOf(RepoVisibility.PUBLIC, RepoVisibility.PRIVATE),
    val archived: Boolean = false,
)

sealed interface RepoSettingsChange {
    data class Description(val text: String) : RepoSettingsChange

    data class Website(val url: String) : RepoSettingsChange

    data class Topics(val topics: List<String>) : RepoSettingsChange

    data class DefaultBranch(val branch: String) : RepoSettingsChange

    data class Switch(val switch: RepoSwitch, val on: Boolean) : RepoSettingsChange

    data class Style(val style: MergeStyle) : RepoSettingsChange

    data class DefaultMerge(val method: MergeMethod) : RepoSettingsChange

    data class Visibility(val visibility: RepoVisibility) : RepoSettingsChange

    data class Archived(val archived: Boolean) : RepoSettingsChange
}

fun RepoSettings.with(change: RepoSettingsChange): RepoSettings = when (change) {
    is RepoSettingsChange.Description -> copy(description = change.text)
    is RepoSettingsChange.Website -> copy(website = change.url)
    is RepoSettingsChange.Topics -> copy(topics = change.topics)
    is RepoSettingsChange.DefaultBranch -> copy(defaultBranch = change.branch)
    is RepoSettingsChange.Switch -> copy(switches = switches + (change.switch to change.on), membersOnly = membersOnly - change.switch)
    is RepoSettingsChange.Style -> copy(mergeStyle = change.style)
    is RepoSettingsChange.DefaultMerge -> copy(defaultMerge = change.method)
    is RepoSettingsChange.Visibility -> copy(visibility = change.visibility)
    is RepoSettingsChange.Archived -> copy(archived = change.archived)
}

fun normalizeTopic(text: String): String? =
    text.trim().lowercase().replace(Regex("[\\s_]+"), "-").replace(Regex("[^a-z0-9-]"), "").trimStart('-').take(50).ifEmpty { null }

sealed interface PagesBuild {
    data object Workflow : PagesBuild

    data class Branch(val branch: String, val folder: String = "/") : PagesBuild
}

data class PagesSite(
    val published: Boolean,
    val url: String? = null,
    val canPublish: Boolean = false,
    val build: PagesBuild? = null,
    val httpsEnforced: Boolean? = null,
    val customDomain: String? = null,
)

sealed interface PagesChange {
    data class Publish(val build: PagesBuild) : PagesChange

    data class Https(val enforced: Boolean) : PagesChange

    data class Domain(val domain: String) : PagesChange

    data object Unpublish : PagesChange
}
