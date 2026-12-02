package fr.arthurbrugiere.forgeline.core.model

enum class SearchScope {
    REPOSITORIES,
    ISSUES,
    USERS,
    ;

    val sorts: List<SearchSort>
        get() = when (this) {
            REPOSITORIES -> listOf(SearchSort.BEST_MATCH, SearchSort.STARS, SearchSort.UPDATED)
            ISSUES -> listOf(SearchSort.BEST_MATCH, SearchSort.NEWEST, SearchSort.UPDATED)
            USERS -> listOf(SearchSort.BEST_MATCH)
        }
}

enum class SearchSort { BEST_MATCH, STARS, UPDATED, NEWEST }

enum class WorkKind { REVIEW_REQUESTED, OWN_PULL_REQUESTS, ASSIGNED }

data class IssueSearchResult(val repo: RepoId, val issue: IssueSummary)

data class UserSummary(
    val login: String,
    val avatarUrl: String?,
    val isOrganization: Boolean,
    val forge: ForgeInstance = ForgeInstance.GitHub,
    val contributions: Int? = null,
)

enum class Relation {
    FOLLOWERS,
    FOLLOWING,
    STARGAZERS,
    CONTRIBUTORS;

    val ofRepository: Boolean get() = this == STARGAZERS || this == CONTRIBUTORS
}

data class PeoplePage(val people: List<UserSummary>, val nextPage: Int?)

data class SearchPage<T>(val items: List<T>, val totalCount: Int, val nextPage: Int?)
