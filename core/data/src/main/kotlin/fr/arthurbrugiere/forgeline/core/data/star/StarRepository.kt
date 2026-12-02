package fr.arthurbrugiere.forgeline.core.data.star

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoViewer
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import kotlinx.coroutines.flow.first
import javax.inject.Inject

interface StarRepository {
    suspend fun starredStatus(repos: List<RepoId>): Map<RepoId, Boolean>

    suspend fun setStarred(repo: RepoId, starred: Boolean): ForgeResult<Unit>

    suspend fun isWatching(repo: RepoId): Boolean?

    suspend fun setWatching(repo: RepoId, watching: Boolean): ForgeResult<Unit>

    suspend fun viewer(repo: RepoId): RepoViewer

    fun watchLevels(forge: ForgeInstance): List<WatchLevel> = emptyList()

    suspend fun setWatchLevel(repo: RepoId, level: WatchLevel): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun fork(repo: RepoId): ForgeResult<RepoId>

    suspend fun createRepo(forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> = ForgeResult.Failure(ForgeError.Unsupported)
}

class DefaultStarRepository @Inject constructor(
    private val accounts: AccountRepository,
    private val clients: ForgeClients,
) : StarRepository {
    override suspend fun starredStatus(repos: List<RepoId>): Map<RepoId, Boolean> = repos.groupBy { it.forge }.flatMap { (forge, ids) -> starredOn(forge, ids).entries }.associate { it.key to it.value }

    private suspend fun starredOn(forge: ForgeInstance, repos: List<RepoId>): Map<RepoId, Boolean> {
        val token = accounts.tokenOn(forge) ?: return emptyMap()
        return when (val result = clients.stars(forge).starredStatus(token, repos)) {
            is ForgeResult.Success -> result.value
            is ForgeResult.Failure -> emptyMap()
        }
    }

    override suspend fun setStarred(repo: RepoId, starred: Boolean): ForgeResult<Unit> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.stars(repo.forge).setStarred(token, repo, starred)
    }

    override suspend fun isWatching(repo: RepoId): Boolean? {
        val token = accounts.tokenOn(repo.forge) ?: return null
        return (clients.stars(repo.forge).isWatching(token, repo) as? ForgeResult.Success)?.value
    }

    override suspend fun setWatching(repo: RepoId, watching: Boolean): ForgeResult<Unit> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.stars(repo.forge).setWatching(token, repo, watching)
    }

    override fun watchLevels(forge: ForgeInstance): List<WatchLevel> = clients.stars(forge).watchLevels

    override suspend fun setWatchLevel(repo: RepoId, level: WatchLevel): ForgeResult<Unit> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.stars(repo.forge).setWatchLevel(token, repo, level)
    }

    override suspend fun viewer(repo: RepoId): RepoViewer {
        val token = accounts.tokenOn(repo.forge) ?: return RepoViewer(starred = null, watching = null)
        return clients.stars(repo.forge).viewer(token, repo)
    }

    override suspend fun createRepo(forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> {
        val token = accounts.tokenOn(forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.stars(forge).createRepo(token, forge, repo)
    }

    override suspend fun fork(repo: RepoId): ForgeResult<RepoId> {
        val token = accounts.tokenOn(repo.forge) ?: return ForgeResult.Failure(ForgeError.Unauthorized)
        return clients.stars(repo.forge).fork(token, repo)
    }
}
