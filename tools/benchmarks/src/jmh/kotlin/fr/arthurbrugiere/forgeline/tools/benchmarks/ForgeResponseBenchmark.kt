package fr.arthurbrugiere.forgeline.tools.benchmarks

import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.forge.forgejo.ForgejoIssueApi
import fr.arthurbrugiere.forgeline.forge.forgejo.forgejoHttpClient
import fr.arthurbrugiere.forgeline.forge.github.GitHubFeedApi
import fr.arthurbrugiere.forgeline.forge.github.GitHubIssueApi
import fr.arthurbrugiere.forgeline.forge.github.GitHubRepoApi
import fr.arthurbrugiere.forgeline.forge.github.GitHubSearchApi
import fr.arthurbrugiere.forgeline.forge.github.GitHubTrendingParser
import fr.arthurbrugiere.forgeline.forge.github.gitHubHttpClient
import kotlinx.coroutines.runBlocking
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State

@State(Scope.Benchmark)
open class ForgeResponseBenchmark {
    private val paperclip = RepoId("paperclipai", "paperclip")
    private lateinit var gitHubIssues: GitHubIssueApi
    private lateinit var gitHubRepos: GitHubRepoApi
    private lateinit var gitHubFeed: GitHubFeedApi
    private lateinit var gitHubSearch: GitHubSearchApi
    private lateinit var codebergIssues: ForgejoIssueApi
    private lateinit var trendingPage: String

    @Setup
    fun setUp() {
        val timeline = Fixtures.read("github/issue/issue_timeline.json")
        val pulls = Fixtures.read("github/repo/pulls.json")
        val events = Fixtures.read("github/feed/received_events.json")
        val searchIssues = Fixtures.read("github/search/issues.json")
        gitHubIssues = GitHubIssueApi(gitHubHttpClient(answering { json(timeline) }))
        gitHubRepos = GitHubRepoApi(gitHubHttpClient(answering { json(pulls) }))
        gitHubFeed = GitHubFeedApi(gitHubHttpClient(answering { json(events) }))
        gitHubSearch = GitHubSearchApi(gitHubHttpClient(answering { json(searchIssues) }))
        val codebergTimeline = Fixtures.read("codeberg/timeline.json")
        val codebergReviews = Fixtures.read("codeberg/reviews.json")
        val codebergPull = Fixtures.read("codeberg/pull.json")
        val codebergIssue = Fixtures.read("codeberg/issue_pull.json")
        codebergIssues = ForgejoIssueApi(
            forgejoHttpClient(
                answering {
                    val path = it.url.encodedPath
                    when {
                        path.endsWith("/reactions") -> json("null")
                        path.endsWith("/reviews") -> json(codebergReviews)
                        path.endsWith("/timeline") -> json(codebergTimeline)
                        path.contains("/pulls/") -> json(codebergPull)
                        else -> json(codebergIssue)
                    }
                },
            ),
            ForgeInstance.Codeberg,
        )
        trendingPage = Fixtures.read("github/trending_daily.html")
    }

    @Benchmark
    fun gitHubIssueTimeline() = runBlocking { gitHubIssues.timeline(null, IssueRef(paperclip, 5462), 1).successful() }

    @Benchmark
    fun gitHubPullRequestList() = runBlocking { gitHubRepos.pullRequests(null, paperclip).successful() }

    @Benchmark
    fun gitHubReceivedEvents() = runBlocking { gitHubFeed.receivedEvents("token", "me", 1).successful() }

    @Benchmark
    fun gitHubIssueSearch() = runBlocking { gitHubSearch.issues(null, "kotlin").successful() }

    @Benchmark
    fun codebergPullRequestTimeline() = runBlocking {
        codebergIssues.timeline(null, IssueRef(RepoId("forgejo", "forgejo", ForgeInstance.Codeberg), 14597), 1).successful()
    }

    @Benchmark
    fun gitHubTrendingPage() = GitHubTrendingParser.parse(trendingPage)
}

internal fun <T> ForgeResult<T>.successful(): T = when (this) {
    is ForgeResult.Success -> value
    is ForgeResult.Failure -> error("Benchmark call failed: $error")
}
