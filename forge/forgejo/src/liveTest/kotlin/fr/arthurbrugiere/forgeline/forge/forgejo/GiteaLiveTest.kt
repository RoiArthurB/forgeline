package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoId
import io.ktor.client.engine.okhttp.OkHttp
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import kotlinx.coroutines.runBlocking
import org.junit.Test

class GiteaLiveTest {
    private val http = forgejoHttpClient(OkHttp.create())
    private val gitea = ForgeInstance.Gitea

    private val cli = RepoId("gitea", "cli", gitea)
    private val tea = RepoId("gitea", "tea", gitea)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun gitea_com_tells_a_version_that_says_gitea_not_forgejo() = runBlocking<Unit> {
        val version = http.get("https://gitea.com/api/v1/version").bodyAsText()

        assertThat(version).containsMatch(""""version":"\d+\.\d+\.\d+""")
        assertThat(version).doesNotContain("+gitea-")
    }

    @Test
    fun a_repository_its_readme_refs_files_and_conversations_read() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, gitea)

        val repo = api.repo(null, cli).value()
        assertThat(repo.id).isEqualTo(cli)
        assertThat(repo.stars).isGreaterThan(10)
        assertThat(api.readme(null, cli).value()?.markdown).isNotEmpty()
        val refs = api.refs(null, cli).value()
        assertThat(refs.branches).contains(repo.defaultBranch)
        assertThat(api.contents(null, cli, "", repo.defaultBranch).value().map { it.path }).contains("go.mod")
        assertThat(api.fileText(null, cli, "go.mod", repo.defaultBranch).value()).contains("module ")
        assertThat(api.issues(null, cli).value()).isNotEmpty()
        assertThat(api.pullRequests(null, cli).value().all { it.isPullRequest }).isTrue()
        assertThat(api.releases(null, cli).value()).isNotEmpty()
    }

    @Test
    fun the_trending_job_reads_gitea_com_signed_out() = runBlocking<Unit> {
        val crawl = fr.arthurbrugiere.forgeline.forge.forgejo.trending.ForgejoTrendingCrawler(http, gitea, topPages = 1, forkPages = 1).crawl()

        assertThat(crawl.top).hasSize(fr.arthurbrugiere.forgeline.forge.forgejo.trending.ForgejoTrendingCrawler.PAGE_SIZE)
        assertThat(crawl.top.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(crawl.top.map { it.id }.toSet()).hasSize(crawl.top.size)
        assertThat(crawl.forks).isNotEmpty()
    }

    @Test
    fun a_person_and_their_repositories_read() = runBlocking<Unit> {
        val users = ForgejoUserApi(http, gitea)

        assertThat(users.contributions(null, "lunny").value().total).isGreaterThan(0)
    }

    @Test
    fun runs_list_with_their_jobs_and_finished_runs_can_be_rerun_but_not_cancelled() = runBlocking<Unit> {
        val actions = ForgejoActionsApi(http, gitea)

        val runs = actions.runs(null, cli).value()
        assertThat(runs).isNotEmpty()
        assertThat(runs.first().title).isNotEmpty()
        assertThat(runs.first().status).isNotEqualTo(fr.arthurbrugiere.forgeline.core.model.RunStatus.OTHER)
        assertThat(actions.jobs(null, cli, runs.first().id).value()).isNotEmpty()
        assertThat(actions.supportsRerun).isTrue()
        assertThat(actions.supportsCancel).isFalse()
    }

    @Test
    fun a_pull_request_s_pushes_and_auto_merge_still_read() = runBlocking<Unit> {
        val items = ForgejoIssueApi(http, gitea).timeline(null, fr.arthurbrugiere.forgeline.core.model.IssueRef(tea, 1155), 1).value().items
        val events = items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Event>().map { it.event }

        assertThat(events).containsAtLeast(
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.PUSHED,
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.AUTO_MERGE_ENABLED,
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.BRANCH_DELETED,
        )
    }

    @Test
    fun forks_stargazers_and_a_comparison_read_signed_out() = runBlocking<Unit> {
        val forks = ForgejoRepoApi(http, gitea).forks(null, tea, 1).value()
        assertThat(forks.repos).isNotEmpty()

        val stargazers = ForgejoUserApi(http, gitea).repoPeople(null, tea, fr.arthurbrugiere.forgeline.core.model.Relation.STARGAZERS, 1).value()
        assertThat(stargazers.people).isNotEmpty()

        val comparison = ForgejoPullRequestApi(http, gitea).compare(null, tea, "v0.9.0", "v0.9.1").value()
        assertThat(comparison.aheadBy).isGreaterThan(0)
        assertThat(comparison.commits).isNotEmpty()
    }
}
