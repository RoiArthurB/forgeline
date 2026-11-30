package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.PagesChange
import fr.arthurbrugiere.forgeline.core.model.PagesSite
import fr.arthurbrugiere.forgeline.core.model.RepoDeletion
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSettings
import fr.arthurbrugiere.forgeline.core.model.RepoSettingsChange

interface RepoSettingsApi {
    suspend fun settings(token: String, repo: RepoId): ForgeResult<RepoSettings>

    val isSupported: Boolean get() = true

    suspend fun change(token: String, repo: RepoId, change: RepoSettingsChange): ForgeResult<RepoSettings>

    suspend fun rename(token: String, repo: RepoId, name: String): ForgeResult<RepoId>

    suspend fun delete(token: String, repo: RepoId): ForgeResult<RepoDeletion>

    suspend fun mayDelete(token: String): ForgeResult<Boolean> = ForgeResult.Success(true)

    suspend fun pages(token: String, repo: RepoId): ForgeResult<PagesSite?> = ForgeResult.Success(null)

    suspend fun changePages(token: String, repo: RepoId, change: PagesChange): ForgeResult<PagesSite> = ForgeResult.Failure(ForgeError.Unsupported)
}
