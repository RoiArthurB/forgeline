package fr.arthurbrugiere.forgeline.forge.gitlab

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class GitLabProfileLiveTest {
    private val http = gitlabHttpClient(OkHttp.create())
    private val token = System.getenv("GITLAB_LIVE_TOKEN").orEmpty()
    private val reader = token.ifBlank { null }
    private val users = GitLabUserApi(http)
    private val runner = RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun a_group_s_projects_list_in_each_order_a_page_at_a_time() = runBlocking<Unit> {
        val mostStarred = users.repoPage(reader, "gitlab-org", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 1).value()
        assertWithMessage("most stars").that(mostStarred.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(mostStarred.nextPage).isEqualTo(2)
        val next = users.repoPage(reader, "gitlab-org", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 2).value()
        assertWithMessage("page 2 starts where page 1 ends").that(next.repos.first().stars).isAtMost(mostStarred.repos.last().stars)

        val fewest = users.repoPage(reader, "gitlab-org", mine = false, organization = true, order = RepoOrder.FEWEST_STARS, page = 1).value()
        assertWithMessage("fewest stars").that(fewest.repos.map { it.stars }).isInOrder()

        val byName = users.repoPage(reader, "gitlab-org", mine = false, organization = true, order = RepoOrder.NAME, page = 1).value()
        assertWithMessage("by path, capitals first").that(byName.repos.map { it.id.name.first() }).isInOrder()

        val recent = users.repoPage(reader, "gitlab-org", mine = false, organization = true, order = RepoOrder.RECENT, page = 1).value()
        assertWithMessage("recently active").that(recent.repos.mapNotNull { it.updatedAt }).isInOrder(Comparator.reverseOrder<java.time.Instant>())
    }

    @Test
    fun a_person_s_projects_list_most_starred_first() = runBlocking<Unit> {
        val page = users.repoPage(reader, "dzaporozhets", mine = false, organization = false, order = RepoOrder.MOST_STARS, page = 1).value()

        assertThat(page.repos).isNotEmpty()
        assertThat(page.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(page.repos.all { it.id.owner.equals("dzaporozhets", ignoreCase = true) }).isTrue()
    }

    @Test
    fun a_person_s_starred_projects_read_a_page_at_a_time() = runBlocking<Unit> {
        val first = users.starredPage(reader, "dnsmichi", 1).value()
        assertThat(first.repos).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = users.starredPage(reader, "dnsmichi", 2).value()
        assertThat(second.repos.map { it.id }).containsNoneIn(first.repos.map { it.id })
    }

    @Test
    fun a_project_s_releases_read_a_page_at_a_time() = runBlocking<Unit> {
        val api = GitLabRepoApi(http)
        val first = api.releasePage(reader, runner, 1).value()
        assertThat(first.releases).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = api.releasePage(reader, runner, 2).value()
        assertThat(second.releases.map { it.tag }).containsNoneIn(first.releases.map { it.tag })
    }

    @Test
    fun a_status_reads() = runBlocking<Unit> {
        val profiles = listOf("jameslopez", "godfat", "DylanGriffith", "ayufan").map { users.user(reader, it).value() }

        assertWithMessage("%s", "statuses: ${profiles.map { it.status }}").that(profiles.count { it.status != null }).isAtLeast(1)
        assertWithMessage("%s", "statuses: ${profiles.map { it.status }}").that(profiles.count { it.status?.emoji?.isNotBlank() == true }).isAtLeast(1)
    }

    @Test
    fun pronouns_read_signed_in() = runBlocking<Unit> {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val profiles = listOf("jameslopez", "sabrams", "tkuah").map { users.user(token, it).value() }

        assertWithMessage("%s", "pronouns: ${profiles.map { it.pronouns }}").that(profiles.count { !it.pronouns.isNullOrBlank() }).isAtLeast(1)
    }

    @Test
    fun issues_and_merge_requests_sort_the_way_picked() = runBlocking<Unit> {
        val api = GitLabRepoApi(http)

        val newest = api.issues(reader, runner, IssueQuery(sort = ConversationSort.NEWEST)).value()
        val oldest = api.issues(reader, runner, IssueQuery(sort = ConversationSort.OLDEST)).value()
        assertWithMessage("oldest").that(oldest.map { it.createdAt }).isInOrder()
        assertWithMessage("the oldest page is older than the newest one").that(oldest.last().createdAt).isLessThan(newest.last().createdAt)

        val updated = api.pullRequests(reader, runner, IssueQuery(sort = ConversationSort.RECENTLY_UPDATED)).value()
        assertThat(updated).isNotEmpty()
        assertWithMessage("recently updated").that(updated.map { it.updatedAt }.all { it != null }).isTrue()
        assertWithMessage("recently updated").that(updated.mapNotNull { it.updatedAt }).isInOrder(Comparator.reverseOrder<java.time.Instant>())
    }

    @Test
    fun a_merge_request_s_head_reads() = runBlocking<Unit> {
        val open = GitLabRepoApi(http).pullRequests(reader, runner, IssueQuery()).value().first()

        val head = GitLabPullRequestApi(http).headSha(reader, IssueRef(runner, open.number, isPullRequest = true)).value()

        assertThat(head).matches("[0-9a-f]{40}")
    }
}
