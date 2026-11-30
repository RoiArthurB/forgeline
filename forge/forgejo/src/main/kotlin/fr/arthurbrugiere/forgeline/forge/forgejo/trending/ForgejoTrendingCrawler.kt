package fr.arthurbrugiere.forgeline.forge.forgejo.trending

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.forge.forgejo.api.Repository
import fr.arthurbrugiere.forgeline.forge.forgejo.api.SearchResults
import fr.arthurbrugiere.forgeline.forge.forgejo.count
import io.ktor.client.HttpClient
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.isSuccess
import kotlinx.coroutines.delay
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.Clock
import java.time.OffsetDateTime

class ForgejoTrendingCrawler(
    private val http: HttpClient,
    private val forge: ForgeInstance,
    private val token: String? = null,
    private val topPages: Int = TOP_PAGES,
    private val forkPages: Int = FORK_PAGES,
    private val clock: Clock = Clock.systemUTC(),
    private val retryDelayMillis: Long = 10_000,
    private val attempts: Int = ATTEMPTS,
    private val patienceMillis: Long? = null,
) {
    suspend fun crawl(): Crawl {
        val at = clock.instant()
        val top = mutableListOf<Repository>()
        for (page in 1..topPages) {
            val repos = page("source", "stars", page)
            top += repos
            if (repos.size < PAGE_SIZE || (repos.lastOrNull()?.starsCount ?: 0) < MIN_PERIOD_STARS) break
        }
        val forks = mutableListOf<Repository>()
        for (page in 1..forkPages) {
            val batch = page("fork", "created", page)
            forks += batch
            if (batch.size < PAGE_SIZE) break
        }
        return Crawl(
            at = at,
            top = top.distinctBy { it.id }.mapNotNull { it.toCrawled() },
            forks = forks.mapNotNull { fork -> fork.parent?.id?.let { parent -> instant(fork.createdAt)?.let { CrawledFork(it, parent) } } },
        )
    }

    private suspend fun page(mode: String, sort: String, page: Int): List<Repository> {
        val url = "${forge.webUrl}/api/v1/repos/search?mode=$mode&sort=$sort&order=desc&limit=$PAGE_SIZE&page=$page"
        var failure: String? = null
        var wait = 0L
        repeat(attempts) { attempt ->
            if (attempt > 0) delay(wait)
            wait = retryDelayMillis shl attempt
            try {
                val response = http.get(url) {
                    token?.let { header(HttpHeaders.Authorization, "token $it") }
                    patienceMillis?.let { timeout { socketTimeoutMillis = it } }
                }
                if (response.status.isSuccess()) return json.decodeFromString<SearchResults>(response.bodyAsText()).`data`.orEmpty()
                failure = "HTTP ${response.status.value}"
                if (response.status == HttpStatusCode.TooManyRequests) {
                    response.headers[HttpHeaders.RetryAfter]?.trim()?.toLongOrNull()?.let { seconds ->
                        wait = (seconds * 1_000).coerceIn(0, MAX_RETRY_AFTER_MILLIS)
                    }
                }
            } catch (e: IOException) {
                failure = e.toString()
            }
        }
        throw IOException("Couldn't read $url: $failure")
    }

    private fun Repository.toCrawled(): CrawledRepo? {
        val created = instant(createdAt) ?: return null
        val owner = owner?.login ?: return null
        val avatar = avatarUrl?.ifBlank { null } ?: this.owner?.avatarUrl
        return CrawledRepo(id ?: return null, owner, name ?: return null, description?.ifBlank { null }, language?.ifBlank { null }, starsCount.count(), forksCount.count(), created, avatar)
    }

    private fun instant(value: String?) = value?.let { runCatching { OffsetDateTime.parse(it).toInstant() }.getOrNull() }

    companion object {
        const val TOP_PAGES = 28
        const val FORK_PAGES = 2
        const val PAGE_SIZE = 50

        const val ATTEMPTS = 3

        const val MAX_RETRY_AFTER_MILLIS = 2 * 60 * 1_000L
    }
}

internal val json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    explicitNulls = false
}
