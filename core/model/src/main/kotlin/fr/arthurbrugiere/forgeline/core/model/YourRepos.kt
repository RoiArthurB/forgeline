package fr.arthurbrugiere.forgeline.core.model

data class RepoOwner(
    val login: String,
    val avatarUrl: String?,
    val forge: ForgeInstance,
    val isOrganization: Boolean,
    val isYou: Boolean,
    val repoCount: Int,
) {
    fun owns(repo: RepoSummary) = repo.id.forge == forge && repo.id.owner.equals(login, ignoreCase = true)
}

sealed interface RepoFilter {
    data object All : RepoFilter

    data object Shared : RepoFilter

    data class Of(val owner: RepoOwner) : RepoFilter
}

data class YourRepos(
    val repos: List<RepoSummary>,
    val owners: List<RepoOwner>,
    val syncedAtMillis: Long?,
) {
    fun isShared(repo: RepoSummary) = owners.none { it.owns(repo) }

    val sharedCount: Int get() = repos.count(::isShared)

    fun shows(repo: RepoSummary, filter: RepoFilter): Boolean = when (filter) {
        RepoFilter.All -> true
        RepoFilter.Shared -> isShared(repo)
        is RepoFilter.Of -> filter.owner.owns(repo)
    }

    companion object {
        fun of(accounts: List<Pair<ForgeUser, ForgeInstance>>, repos: List<RepoSummary>, organizations: List<UserSummary>, syncedAtMillis: Long?): YourRepos {
            val sorted = repos.distinctBy { it.id }.sortedByDescending { it.pushedAt ?: it.updatedAt }
            fun count(login: String, forge: ForgeInstance) = sorted.count { it.id.forge == forge && it.id.owner.equals(login, ignoreCase = true) }
            fun latest(login: String, forge: ForgeInstance) = sorted.indexOfFirst { it.id.forge == forge && it.id.owner.equals(login, ignoreCase = true) }
            val you = accounts.map { (user, forge) -> RepoOwner(user.login, user.avatarUrl, forge, isOrganization = false, isYou = true, repoCount = count(user.login, forge)) }
            val owning = sorted.filter { it.ownerIsOrganization == true }
                .map { UserSummary(it.id.owner, it.ownerAvatarUrl, isOrganization = true, forge = it.id.forge) }
            val orgs = (organizations + owning).distinctBy { it.forge to it.login.lowercase() }
                .map { RepoOwner(it.login, it.avatarUrl, it.forge, isOrganization = true, isYou = false, repoCount = count(it.login, it.forge)) }
                .sortedWith(compareBy({ latest(it.login, it.forge).let { at -> if (at < 0) Int.MAX_VALUE else at } }, { it.login.lowercase() }))
            return YourRepos(sorted, you + orgs, syncedAtMillis)
        }
    }
}

fun RepoSummary.matches(query: String): Boolean {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return true
    val text = "${id.fullName} ${description.orEmpty()}".lowercase()
    return words.all { it in text }
}
