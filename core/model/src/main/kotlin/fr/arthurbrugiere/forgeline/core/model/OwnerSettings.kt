package fr.arthurbrugiere.forgeline.core.model

sealed interface Owner {
    data object Me : Owner

    data class Organization(val login: String) : Owner
}

enum class OwnerText(val multiline: Boolean = false) {
    NAME,
    BIO(multiline = true),
    PRONOUNS,
    COMPANY,
    LOCATION,
    WEBSITE,
    TWITTER,
    EMAIL,
    BILLING_EMAIL,
}

enum class OwnerSwitch {
    HIREABLE,
    HIDE_EMAIL,
    HIDE_PRONOUNS,
    HIDE_ACTIVITY,
    MEMBERS_CREATE_PUBLIC_REPOS,
    MEMBERS_CREATE_PRIVATE_REPOS,
    MEMBERS_CREATE_PAGES,
    MEMBERS_FORK_PRIVATE_REPOS,
    COMMIT_SIGNOFF,
    ORGANIZATION_PROJECTS,
    REPOSITORY_PROJECTS,
    REPO_ADMINS_CHANGE_TEAM_ACCESS,
    REQUEST_ACCESS,
    REQUIRE_TWO_FACTOR,
    SHARE_WITH_GROUP_LOCK,
    EMAILS,
    MENTIONS,
    LFS,

    DIFFS_FILE_BY_FILE,
    SHOW_WHITESPACE,
}

enum class OwnerChoice {
    VISIBILITY,

    DEFAULT_REPO_PERMISSION,

    PROJECT_CREATION,

    SUBGROUP_CREATION,

    DIFF_STYLE,

    FIRST_STAT,
    SECOND_STAT,

    INTERACTION_LIMIT,

    INTERACTION_LIMIT_DURATION,
}

enum class StatusDuration(val minutes: Long) { MIN_30(30), HOUR_3(180), HOUR_8(480), DAY_1(1_440), DAY_3(4_320), DAY_7(10_080), DAY_30(43_200) }

data class OwnerStatus(
    val emoji: String = "",
    val message: String = "",
    val busy: Boolean = false,
    val expiresAt: java.time.Instant? = null,
) {
    val isEmpty: Boolean get() = emoji.isBlank() && message.isBlank() && !busy
}

data class OwnerChoiceValue(val value: String, val options: List<String>)

data class OwnerSettings(
    val texts: Map<OwnerText, String> = emptyMap(),
    val switches: Map<OwnerSwitch, Boolean> = emptyMap(),
    val choices: Map<OwnerChoice, OwnerChoiceValue> = emptyMap(),
    val links: List<String>? = null,
    val maxLinks: Int = 0,
    val status: OwnerStatus? = null,
    val pinned: List<RepoId>? = null,
    val pinnable: List<RepoId> = emptyList(),
    val maxPinned: Int = 0,
)

sealed interface OwnerSettingsChange {
    data class Text(val field: OwnerText, val value: String) : OwnerSettingsChange

    data class Switch(val field: OwnerSwitch, val on: Boolean) : OwnerSettingsChange

    data class Choice(val field: OwnerChoice, val value: String) : OwnerSettingsChange

    data class Links(val links: List<String>) : OwnerSettingsChange

    data class Pinned(val repos: List<RepoId>) : OwnerSettingsChange

    data class Status(val status: OwnerStatus, val clearAfter: StatusDuration? = null) : OwnerSettingsChange
}

fun OwnerSettings.with(change: OwnerSettingsChange): OwnerSettings = when (change) {
    is OwnerSettingsChange.Text -> copy(texts = texts + (change.field to change.value))
    is OwnerSettingsChange.Switch -> copy(switches = switches + (change.field to change.on))
    is OwnerSettingsChange.Choice -> choices[change.field]?.let { copy(choices = choices + (change.field to it.copy(value = change.value))) } ?: this
    is OwnerSettingsChange.Links -> copy(links = change.links)
    is OwnerSettingsChange.Status -> copy(status = change.status)
    is OwnerSettingsChange.Pinned -> copy(pinned = change.repos)
}

data class OrgMember(val id: String, val login: String, val avatarUrl: String?, val role: String?)

data class OrgInvitation(val id: String, val invitee: String, val role: String)

data class OrgMembers(
    val members: List<OrgMember>,
    val roles: List<String>,
    val inviteRoles: List<String> = roles,
    val roleNames: Map<String, String> = emptyMap(),
    val invitations: List<OrgInvitation> = emptyList(),
    val changesRoles: Boolean = true,
    val invitesByEmail: Boolean = false,
)
