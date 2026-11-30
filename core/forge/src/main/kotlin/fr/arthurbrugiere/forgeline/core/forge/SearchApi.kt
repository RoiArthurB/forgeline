package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.IssueSearchResult
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoSummary
import fr.arthurbrugiere.forgeline.core.model.SearchPage
import fr.arthurbrugiere.forgeline.core.model.SearchScope
import fr.arthurbrugiere.forgeline.core.model.SearchSort
import fr.arthurbrugiere.forgeline.core.model.UserSummary
import fr.arthurbrugiere.forgeline.core.model.WorkKind

interface SearchApi {
    fun sorts(scope: SearchScope): Set<SearchSort> = setOf(SearchSort.BEST_MATCH)

    suspend fun repositories(token: String?, query: String, page: Int = 1, sort: SearchSort = SearchSort.BEST_MATCH): ForgeResult<SearchPage<RepoSummary>>

    suspend fun issues(token: String?, query: String, page: Int = 1, sort: SearchSort = SearchSort.BEST_MATCH): ForgeResult<SearchPage<IssueSearchResult>>

    suspend fun users(token: String?, query: String, page: Int = 1): ForgeResult<SearchPage<UserSummary>>

    suspend fun firstIssues(token: String?, repos: List<RepoId>): ForgeResult<List<IssueSearchResult>>

    suspend fun topic(token: String?, topic: String, page: Int = 1): ForgeResult<SearchPage<RepoSummary>>

    suspend fun work(token: String, login: String, kind: WorkKind): ForgeResult<List<IssueSearchResult>>
}
