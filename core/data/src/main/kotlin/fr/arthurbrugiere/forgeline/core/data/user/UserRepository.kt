package fr.arthurbrugiere.forgeline.core.data.user

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.accountOn
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.Gist
import fr.arthurbrugiere.forgeline.core.model.GistPage
import fr.arthurbrugiere.forgeline.core.model.PeoplePage
import fr.arthurbrugiere.forgeline.core.model.ProfileReadme
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.Relation
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.UserProfile
import kotlinx.coroutines.flow.first
import javax.inject.Inject
import javax.inject.Singleton

interface UserRepository {
    fun cachedUser(forge: ForgeInstance, login: String): UserProfile?

    suspend fun user(forge: ForgeInstance, login: String): ForgeResult<UserProfile>

    suspend fun repos(forge: ForgeInstance, login: String): ForgeResult<List<RepoSummary>>

    suspend fun starred(forge: ForgeInstance, login: String): ForgeResult<List<RepoSummary>>

    fun repoOrders(forge: ForgeInstance): List<RepoOrder>

    suspend fun repoPage(forge: ForgeInstance, login: String, order: RepoOrder, page: Int): ForgeResult<RepoPage>

    suspend fun starredPage(forge: ForgeInstance, login: String, page: Int): ForgeResult<RepoPage>

    suspend fun pinnedRepos(forge: ForgeInstance, login: String): List<RepoSummary> = emptyList()

    suspend fun contributions(forge: ForgeInstance, login: String): ForgeResult<fr.arthurbrugiere.forgeline.core.model.Contributions>

    suspend fun profileReadme(forge: ForgeInstance, login: String, organization: Boolean): ProfileReadme?

    suspend fun isFollowing(forge: ForgeInstance, login: String): Boolean?

    suspend fun setFollowing(forge: ForgeInstance, login: String, follow: Boolean): ForgeResult<Unit>

    suspend fun people(forge: ForgeInstance, login: String, relation: Relation, page: Int): ForgeResult<PeoplePage> =
        ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun gists(forge: ForgeInstance, login: String, page: Int): ForgeResult<GistPage> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun gist(forge: ForgeInstance, id: String): ForgeResult<Gist> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun repoPeople(repo: RepoId, relation: Relation, page: Int): ForgeResult<PeoplePage> =
        ForgeResult.Failure(ForgeError.Unsupported)

    fun forget(forge: ForgeInstance)
}

@Singleton
class DefaultUserRepository @Inject constructor(
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
) : UserRepository {
    private val profiles = object : LinkedHashMap<String, UserProfile>(CACHE_SIZE, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, UserProfile>) = size > CACHE_SIZE
    }

    private fun key(forge: ForgeInstance, login: String) = "${forge.host}/${login.lowercase()}"

    override fun cachedUser(forge: ForgeInstance, login: String): UserProfile? = synchronized(profiles) { profiles[key(forge, login)] }

    override suspend fun user(forge: ForgeInstance, login: String): ForgeResult<UserProfile> =
        clients.users(forge).user(accounts.tokenOn(forge), login).also { result ->
            if (result is ForgeResult.Success) synchronized(profiles) { profiles[key(forge, login)] = result.value }
        }

    override fun forget(forge: ForgeInstance) {
        synchronized(profiles) { profiles.keys.removeAll { it.startsWith("${forge.host}/") } }
    }

    override suspend fun repos(forge: ForgeInstance, login: String): ForgeResult<List<RepoSummary>> {
        val mine = accounts.accountOn(forge)?.user?.login.equals(login, ignoreCase = true)
        val organization = cachedUser(forge, login)?.isOrganization == true
        return clients.users(forge).repos(accounts.tokenOn(forge), login, mine, organization)
    }

    override suspend fun starred(forge: ForgeInstance, login: String) = clients.users(forge).starred(accounts.tokenOn(forge), login)

    override fun repoOrders(forge: ForgeInstance): List<RepoOrder> = clients.users(forge).repoOrders

    override suspend fun repoPage(forge: ForgeInstance, login: String, order: RepoOrder, page: Int): ForgeResult<RepoPage> {
        val mine = accounts.accountOn(forge)?.user?.login.equals(login, ignoreCase = true)
        val organization = cachedUser(forge, login)?.isOrganization == true
        return clients.users(forge).repoPage(accounts.tokenOn(forge), login, mine, organization, order, page)
    }

    override suspend fun starredPage(forge: ForgeInstance, login: String, page: Int) = clients.users(forge).starredPage(accounts.tokenOn(forge), login, page)

    override suspend fun pinnedRepos(forge: ForgeInstance, login: String): List<RepoSummary> =
        (clients.users(forge).pinnedRepos(accounts.tokenOn(forge), login) as? ForgeResult.Success)?.value.orEmpty()

    override suspend fun contributions(forge: ForgeInstance, login: String) = clients.users(forge).contributions(accounts.tokenOn(forge), login)

    override suspend fun profileReadme(forge: ForgeInstance, login: String, organization: Boolean): ProfileReadme? {
        val token = accounts.tokenOn(forge)
        val repos = clients.repos(forge)
        suspend fun root(name: String): ProfileReadme? {
            val id = RepoId(login, name, forge)
            return (repos.readme(token, id) as? ForgeResult.Success)?.value?.takeIf { it.markdown.isNotBlank() }?.let { ProfileReadme(id, it) }
        }
        suspend fun inProfileFolder(name: String): ProfileReadme? {
            val id = RepoId(login, name, forge)
            return (repos.fileText(token, id, PROFILE_README, "HEAD") as? ForgeResult.Success)?.value?.takeIf { it.isNotBlank() }?.let { ProfileReadme(id, Readme(PROFILE_README, it)) }
        }
        return when (forge.type) {
            ForgeType.GITHUB -> if (organization) {
                (if (token != null) inProfileFolder(".github-private") else null) ?: inProfileFolder(".github")
            } else {
                root(login)
            }
            ForgeType.FORGEJO, ForgeType.GITEA -> root(".profile")
            ForgeType.GITLAB -> root(if (organization) "gitlab-profile" else login)
            ForgeType.TANGLED, ForgeType.SOURCEHUT -> null
        }
    }

    override suspend fun isFollowing(forge: ForgeInstance, login: String): Boolean? {
        val account = accounts.accountOn(forge) ?: return null
        if (account.user.login.equals(login, ignoreCase = true)) return null
        val token = accounts.token(account.id) ?: return null
        return (clients.users(forge).isFollowing(token, login) as? ForgeResult.Success)?.value
    }

    override suspend fun setFollowing(forge: ForgeInstance, login: String, follow: Boolean): ForgeResult<Unit> {
        val token = accounts.tokenOn(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.users(forge).setFollowing(token, login, follow)
    }

    override suspend fun people(forge: ForgeInstance, login: String, relation: Relation, page: Int) =
        clients.users(forge).people(accounts.tokenOn(forge), login, relation, page)

    override suspend fun gists(forge: ForgeInstance, login: String, page: Int) = clients.users(forge).gists(accounts.tokenOn(forge), login, page)

    override suspend fun gist(forge: ForgeInstance, id: String) = clients.users(forge).gist(accounts.tokenOn(forge), id)

    override suspend fun repoPeople(repo: RepoId, relation: Relation, page: Int) =
        clients.users(repo.forge).repoPeople(accounts.tokenOn(repo.forge), repo, relation, page)

    private companion object {
        const val PROFILE_README = "profile/README.md"
        const val CACHE_SIZE = 50
    }
}
