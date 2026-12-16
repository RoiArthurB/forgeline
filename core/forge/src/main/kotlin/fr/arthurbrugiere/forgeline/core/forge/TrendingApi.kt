package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.TrendingRepo
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

interface TrendingApi {
    val forge: ForgeInstance

    suspend fun trending(period: TrendingPeriod): ForgeResult<List<TrendingRepo>>

    val ranksByLanguage: Boolean get() = false

    suspend fun trending(period: TrendingPeriod, language: String): ForgeResult<List<TrendingRepo>> = ForgeResult.Failure(ForgeError.Unsupported)
}

data class RepoViewer(val starred: Boolean?, val watching: Boolean?, val watchLevel: WatchLevel? = null)

interface StarApi {
    suspend fun starredStatus(token: String, repos: List<RepoId>): ForgeResult<Map<RepoId, Boolean>>

    suspend fun setStarred(token: String, repo: RepoId, starred: Boolean): ForgeResult<Unit>

    suspend fun isWatching(token: String, repo: RepoId): ForgeResult<Boolean> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setWatching(token: String, repo: RepoId, watching: Boolean): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    val watchLevels: List<WatchLevel> get() = emptyList()

    suspend fun watchLevel(token: String, repo: RepoId): ForgeResult<WatchLevel> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun setWatchLevel(token: String, repo: RepoId, level: WatchLevel): ForgeResult<Unit> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun viewer(token: String, repo: RepoId): RepoViewer = coroutineScope {
        val starred = async { (starredStatus(token, listOf(repo)) as? ForgeResult.Success)?.value?.get(repo) }
        if (watchLevels.isEmpty()) {
            val watching = async { (isWatching(token, repo) as? ForgeResult.Success)?.value }
            RepoViewer(starred.await(), watching.await())
        } else {
            val level = (watchLevel(token, repo) as? ForgeResult.Success)?.value
            RepoViewer(starred.await(), level?.let { it == WatchLevel.WATCHING }, level)
        }
    }

    suspend fun fork(token: String, repo: RepoId): ForgeResult<RepoId> = ForgeResult.Failure(ForgeError.Unsupported)

    suspend fun createRepo(token: String, forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> = ForgeResult.Failure(ForgeError.Unsupported)
}
