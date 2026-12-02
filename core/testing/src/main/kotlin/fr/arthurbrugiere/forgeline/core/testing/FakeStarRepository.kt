package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.data.star.StarRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoViewer
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import kotlinx.coroutines.CompletableDeferred

class FakeStarRepository : StarRepository {
    val starred = mutableSetOf<RepoId>()
    var signedIn = true
    var setFailure: ForgeError? = null
    val lookups = mutableListOf<List<RepoId>>()

    var gate: CompletableDeferred<Unit>? = null

    override suspend fun starredStatus(repos: List<RepoId>): Map<RepoId, Boolean> {
        lookups += repos
        return if (signedIn) repos.associateWith { it in starred } else emptyMap()
    }

    override suspend fun setStarred(repo: RepoId, starred: Boolean): ForgeResult<Unit> {
        gate?.await()
        setFailure?.let { return ForgeResult.Failure(it) }
        if (starred) this.starred += repo else this.starred -= repo
        return ForgeResult.Success(Unit)
    }

    val watched = mutableSetOf<RepoId>()

    var watchKnown = true

    var forkedTo: RepoId? = null
    var forkFailure: ForgeError = ForgeError.Http(403, null)
    val forks = mutableListOf<RepoId>()

    override suspend fun isWatching(repo: RepoId): Boolean? = if (signedIn && watchKnown) repo in watched else null

    override suspend fun setWatching(repo: RepoId, watching: Boolean): ForgeResult<Unit> {
        gate?.await()
        setFailure?.let { return ForgeResult.Failure(it) }
        if (watching) watched += repo else watched -= repo
        return ForgeResult.Success(Unit)
    }

    val viewerLookups = mutableListOf<RepoId>()

    override suspend fun viewer(repo: RepoId): RepoViewer {
        viewerLookups += repo
        val level = levels[repo]?.takeIf { signedIn && watchKnown && offeredLevels.isNotEmpty() }
        return RepoViewer(starred = if (signedIn) repo in starred else null, watching = level?.let { it == WatchLevel.WATCHING } ?: isWatching(repo), watchLevel = level)
    }

    var offeredLevels: List<WatchLevel> = emptyList()
    val levels = mutableMapOf<RepoId, WatchLevel>()

    override fun watchLevels(forge: ForgeInstance): List<WatchLevel> = offeredLevels

    override suspend fun setWatchLevel(repo: RepoId, level: WatchLevel): ForgeResult<Unit> {
        gate?.await()
        setFailure?.let { return ForgeResult.Failure(it) }
        levels[repo] = level
        return ForgeResult.Success(Unit)
    }

    val created = mutableListOf<Pair<ForgeInstance, NewRepo>>()
    var createFailure: ForgeError? = null

    override suspend fun createRepo(forge: ForgeInstance, repo: NewRepo): ForgeResult<RepoId> {
        gate?.await()
        createFailure?.let { return ForgeResult.Failure(it) }
        created += forge to repo
        return ForgeResult.Success(RepoId("me", repo.name, forge))
    }

    override suspend fun fork(repo: RepoId): ForgeResult<RepoId> {
        gate?.await()
        forks += repo
        return forkedTo?.let { ForgeResult.Success(it) } ?: ForgeResult.Failure(forkFailure)
    }
}
