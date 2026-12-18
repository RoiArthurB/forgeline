package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ConversationSort
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoOrder
import fr.arthurbrugiere.forgeline.core.model.RepoPage
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class ForgejoProfileLiveTest {
    private val http = liveForgejoClient()
    private val users = ForgejoUserApi(http, ForgeInstance.Codeberg)
    private val forgejo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    private fun assertOrdered(page: RepoPage, order: RepoOrder, owner: String = "forgejo") {
        val repos = page.repos
        assertWithMessage("%s", "$order: ${repos.map { it.id.name }}").that(repos).isNotEmpty()
        when (order) {
            RepoOrder.MOST_STARS -> assertWithMessage("%s", order).that(repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
            RepoOrder.FEWEST_STARS -> assertWithMessage("%s", order).that(repos.map { it.stars }).isInOrder()
            RepoOrder.NAME -> assertWithMessage("%s", order).that(repos.map { it.id.name.first().lowercaseChar() }).isInOrder()
            RepoOrder.NAME_DESC -> assertWithMessage("%s", order).that(repos.map { it.id.name.first().lowercaseChar() }).isInOrder(Comparator.reverseOrder<Char>())
            RepoOrder.RECENT -> assertWithMessage("%s", order).that(repos.mapNotNull { it.updatedAt }).isInOrder(Comparator.reverseOrder<java.time.Instant>())
            RepoOrder.LEAST_RECENT -> assertWithMessage("%s", order).that(repos.mapNotNull { it.updatedAt }).isInOrder()
        }
        assertThat(repos.all { it.id.owner.equals(owner, ignoreCase = true) }).isTrue()
    }

    @Test
    fun a_profile_s_repositories_list_in_each_order_signed_in() = runBlocking<Unit> {
        assumeTrue("Codeberg searches repositories only signed in: CODEBERG_LIVE_TOKEN not set", codebergToken != null)
        for (order in RepoOrder.entries) {
            assertOrdered(users.repoPage(codebergToken, "forgejo", mine = false, organization = true, order = order, page = 1).value(), order)
        }
        val first = users.repoPage(codebergToken, "Codeberg-Infrastructure", mine = false, organization = true, order = RepoOrder.NAME, page = 1).value()
        assertOrdered(first, RepoOrder.NAME, owner = "Codeberg-Infrastructure")
        assertThat(first.nextPage).isEqualTo(2)
        val second = users.repoPage(codebergToken, "Codeberg-Infrastructure", mine = false, organization = true, order = RepoOrder.NAME, page = 2).value()
        assertThat(second.repos).isNotEmpty()
        assertThat(second.repos.map { it.id }).containsNoneIn(first.repos.map { it.id })
    }

    @Test
    fun a_profile_s_repositories_list_in_the_order_picked_signed_out_whether_or_not_codeberg_searches() = runBlocking<Unit> {
        for (order in listOf(RepoOrder.MOST_STARS, RepoOrder.NAME)) {
            assertOrdered(users.repoPage(null, "forgejo", mine = false, organization = true, order = order, page = 1).value(), order)
        }
    }

    @Test
    fun a_profile_s_repositories_list_in_the_order_picked_on_gitea_com_signed_out() = runBlocking<Unit> {
        val gitea = ForgejoUserApi(forgejoHttpClient(io.ktor.client.engine.okhttp.OkHttp.create()), ForgeInstance.Gitea)

        val page = gitea.repoPage(null, "gitea", mine = false, organization = true, order = RepoOrder.MOST_STARS, page = 1).value()

        assertThat(page.repos).isNotEmpty()
        assertThat(page.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(page.repos.all { it.id.owner.equals("gitea", ignoreCase = true) }).isTrue()
    }

    @Test
    fun a_repository_s_releases_read_a_page_at_a_time() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)
        val first = api.releasePage(null, forgejo, 1).value()
        assertThat(first.releases).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = api.releasePage(null, forgejo, 2).value()
        assertThat(second.releases.map { it.tag }).containsNoneIn(first.releases.map { it.tag })
    }

    @Test
    fun a_profile_s_starred_repositories_read_a_page_at_a_time_signed_in() = runBlocking<Unit> {
        assumeTrue("Codeberg lists someone's stars only signed in: CODEBERG_LIVE_TOKEN not set", codebergToken != null)
        val first = users.starredPage(codebergToken, "fnetx", 1).value()
        assertThat(first.repos).isNotEmpty()
        assertThat(first.nextPage).isEqualTo(2)

        val second = users.starredPage(codebergToken, "fnetx", 2).value()
        assertThat(second.repos.map { it.id }).containsNoneIn(first.repos.map { it.id })
    }

    @Test
    fun pronouns_read_signed_out() = runBlocking<Unit> {
        val profiles = listOf("oliverpool", "algernon", "viceice", "fnetx").map { users.user(null, it).value() }

        assertWithMessage("%s", "pronouns: ${profiles.map { it.pronouns }}").that(profiles.count { !it.pronouns.isNullOrBlank() }).isAtLeast(1)
    }

    @Test
    fun issues_sort_the_way_picked() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)
        fun issues(sort: ConversationSort) = runBlocking { api.issues(codebergToken, forgejo, IssueQuery(sort = sort)).value() }

        val newest = issues(ConversationSort.NEWEST)
        val oldest = issues(ConversationSort.OLDEST)
        assertWithMessage("oldest").that(oldest.map { it.createdAt }).isInOrder()
        assertWithMessage("the oldest page is older than the newest one").that(oldest.last().createdAt).isLessThan(newest.last().createdAt)
        assertWithMessage("most commented").that(issues(ConversationSort.MOST_COMMENTED).map { it.comments ?: 0 }).isInOrder(Comparator.reverseOrder<Int>())
        assertWithMessage("recently updated").that(issues(ConversationSort.RECENTLY_UPDATED).mapNotNull { it.updatedAt }).isInOrder(Comparator.reverseOrder<java.time.Instant>())
    }

    @Test
    fun a_pull_request_s_head_reads() = runBlocking<Unit> {
        val open = ForgejoRepoApi(http, ForgeInstance.Codeberg).pullRequests(codebergToken, forgejo, IssueQuery()).value().first()

        val head = ForgejoPullRequestApi(http, ForgeInstance.Codeberg).headSha(codebergToken, IssueRef(forgejo, open.number, isPullRequest = true)).value()

        assertThat(head).matches("[0-9a-f]{40}")
    }
}
