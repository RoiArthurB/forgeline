package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class GitHubProfileLiveTest {
    private val client = gitHubHttpClient(OkHttp.create())
    private val pat = System.getenv("LIVE_TEST_PAT").orEmpty()
    private val publicToken = pat.ifBlank { System.getenv("GITHUB_READ_TOKEN").orEmpty() }.ifBlank { null }
    private val users = GitHubUserApi(client)
    private val cli = RepoId("cli", "cli")

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun a_profile_s_repositories_still_list_in_each_order_a_page_at_a_time() = runBlocking<Unit> {
        val mostStarred = users.repoPage(publicToken, "sindresorhus", mine = false, organization = false, order = RepoOrder.MOST_STARS, page = 1).value()
        assertWithMessage("most stars").that(mostStarred.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(mostStarred.nextPage).isEqualTo(2)
        val next = users.repoPage(publicToken, "sindresorhus", mine = false, organization = false, order = RepoOrder.MOST_STARS, page = 2).value()
        assertWithMessage("page 2 starts where page 1 ends").that(next.repos.first().stars).isAtMost(mostStarred.repos.last().stars)
        assertThat(next.repos.map { it.id }).containsNoneIn(mostStarred.repos.map { it.id })

        val fewest = users.repoPage(publicToken, "sindresorhus", mine = false, organization = false, order = RepoOrder.FEWEST_STARS, page = 1).value()
        assertWithMessage("fewest stars").that(fewest.repos.map { it.stars }).isInOrder()

        val byName = users.repoPage(publicToken, "sindresorhus", mine = false, organization = false, order = RepoOrder.NAME, page = 1).value()
        assertWithMessage("by name").that(byName.repos.map { it.id.name.lowercase() }).isInOrder()

        val recent = users.repoPage(publicToken, "sindresorhus", mine = false, organization = false, order = RepoOrder.RECENT, page = 1).value()
        assertWithMessage("recently pushed").that(recent.repos.mapNotNull { it.pushedAt }).isInOrder(Comparator.reverseOrder<java.time.Instant>())

        val organization = users.repoPage(publicToken, "square", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 1).value()
        assertWithMessage("an organization's, most stars").that(organization.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(organization.repos.all { it.id.owner.equals("square", ignoreCase = true) }).isTrue()
    }

    @Test
    fun a_profile_s_starred_repositories_still_read_a_page_at_a_time() = runBlocking<Unit> {
        val first = users.starredPage(publicToken, "sindresorhus", 1).value()
        assertThat(first.repos).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = users.starredPage(publicToken, "sindresorhus", 2).value()
        assertThat(second.repos.map { it.id }).containsNoneIn(first.repos.map { it.id })
    }

    @Test
    fun a_repository_s_releases_still_read_a_page_at_a_time() = runBlocking<Unit> {
        val api = GitHubRepoApi(client)
        val first = api.releasePage(publicToken, cli, 1).value()
        assertThat(first.releases).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = api.releasePage(publicToken, cli, 2).value()
        assertThat(second.releases.map { it.tag }).containsNoneIn(first.releases.map { it.tag })
    }

    @Test
    fun a_profile_s_pinned_repositories_still_read() = runBlocking<Unit> {
        assumeTrue("neither LIVE_TEST_PAT nor GITHUB_READ_TOKEN set", publicToken != null)
        val pinned = listOf("torvalds", "sindresorhus", "kentcdodds").associateWith { users.pinnedRepos(publicToken, it).value() }

        assertWithMessage("%s", "pinned: $pinned").that(pinned.values.count { it.isNotEmpty() }).isAtLeast(1)
        assertThat(pinned.values.flatten().all { it.id.owner.isNotBlank() && it.id.name.isNotBlank() }).isTrue()
    }

    @Test
    fun pronouns_and_a_status_still_read_on_a_profile_signed_in() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val profiles = listOf("mitchellh", "kentcdodds", "gaearon", "jessfraz").map { users.user(pat, it).value() }

        assertWithMessage("%s", "pronouns: ${profiles.map { it.pronouns }}").that(profiles.count { !it.pronouns.isNullOrBlank() }).isAtLeast(1)
        assertWithMessage("%s", "statuses: ${profiles.map { it.status }}").that(profiles.count { !it.status?.message.isNullOrBlank() }).isAtLeast(1)
    }

    @Test
    fun issues_still_sort_the_way_picked() = runBlocking<Unit> {
        val api = GitHubRepoApi(client)
        fun issues(sort: ConversationSort) = runBlocking { api.issues(publicToken, cli, IssueQuery(sort = sort)).value() }

        val newest = issues(ConversationSort.NEWEST)
        val oldest = issues(ConversationSort.OLDEST)
        assertWithMessage("oldest").that(oldest.map { it.createdAt }).isInOrder()
        assertWithMessage("the oldest page is older than the newest one").that(oldest.last().createdAt).isLessThan(newest.last().createdAt)
        assertWithMessage("most commented").that(issues(ConversationSort.MOST_COMMENTED).map { it.comments ?: 0 }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(issues(ConversationSort.RECENTLY_UPDATED)).isNotEmpty()
    }

    @Test
    fun a_pull_request_s_head_still_reads() = runBlocking<Unit> {
        val pull = GitHubRepoApi(client).pullRequests(publicToken, cli).value().first()

        val head = GitHubPullRequestApi(client).headSha(publicToken, IssueRef(cli, pull.number, isPullRequest = true)).value()

        assertThat(head).matches("[0-9a-f]{40}")
    }
}
