package fr.arthurbrugiere.forgeline.tools.trending

import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.forge.forgejo.forgejoHttpClient
import fr.arthurbrugiere.forgeline.forge.forgejo.trending.ForgejoTrendingCrawler
import fr.arthurbrugiere.forgeline.forge.forgejo.trending.TrendingState
import fr.arthurbrugiere.forgeline.forge.forgejo.trending.lists
import fr.arthurbrugiere.forgeline.forge.forgejo.trending.record
import fr.arthurbrugiere.forgeline.forge.gitlab.trending.GitLabTrendingCrawler
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import java.io.File

fun main(args: Array<String>) = runBlocking {
    require(args.size == 3 && args[0] in FORGES) { "Usage: trending <${FORGES.joinToString("|")}> <previous state.json> <output directory>" }
    val previous = File(args[1]).takeIf { it.isFile }?.readText()?.takeIf { it.isNotBlank() }
        ?.let { json.decodeFromString<TrendingState>(it) } ?: TrendingState()
    forgejoHttpClient(OkHttp.create()).use { http ->
        val (state, file) = when (args[0]) {
            "codeberg", "gitea" -> {
                val forge = if (args[0] == "codeberg") ForgeInstance.Codeberg else ForgeInstance.Gitea
                val token = System.getenv("${args[0].uppercase()}_TOKEN")?.trim()?.ifEmpty { null }
                println("${args[0]}: reading ${if (token != null) "with a token" else "anonymously"}.")
                val crawl = ForgejoTrendingCrawler(http, forge, token, retryDelayMillis = 30_000, attempts = JOB_ATTEMPTS, patienceMillis = JOB_PATIENCE_MILLIS).crawl()
                previous.record(crawl).let { it to it.lists(crawl) }
            }
            else -> {
                val token = System.getenv("GITLAB_TOKEN")?.trim()?.ifEmpty { null }
                println("gitlab: reading ${if (token != null) "with a token" else "anonymously"}.")
                val gitlab = GitLabTrendingCrawler(http, token = token)
                val crawl = gitlab.crawl()
                previous.record(crawl).let { it to gitlab.withLanguages(it.lists(crawl), crawl) }
            }
        }
        val output = File(args[2]).apply { mkdirs() }
        File(output, "state.json").writeText(json.encodeToString(state))
        File(output, "trending.json").writeText(json.encodeToString(file))
        println("${args[0]}: tracked ${state.repos.size} repositories over ${state.days.size} days.")
    }
}

private val FORGES = listOf("codeberg", "gitea", "gitlab")

private const val JOB_ATTEMPTS = 5

private const val JOB_PATIENCE_MILLIS = 60_000L

private val json = Json {
    encodeDefaults = true
    ignoreUnknownKeys = true
    explicitNulls = false
}
