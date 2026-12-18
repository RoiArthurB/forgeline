package fr.arthurbrugiere.forgeline.forge.tangled

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class TangledLiveTest {
    private val http = tangledHttpClient(OkHttp.create())
    private val xrpc = TangledXrpc(http)
    private val identity = TangledIdentity(http, xrpc)

    private val core = RepoId("tangled.org", "core", ForgeInstance.Tangled)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun a_handle_resolves_to_a_did() = runBlocking<Unit> {
        assertThat(identity.did("tangled.org").value()).startsWith("did:")
    }

    @Test
    fun a_repository_its_readme_refs_and_files_read() = runBlocking<Unit> {
        val api = TangledRepoApi(xrpc, identity)

        val repo = api.repo(null, core).value()
        assertThat(repo.id).isEqualTo(core)
        assertThat(repo.stars).isGreaterThan(10)
        assertThat(api.languages(null, core).value()).isNotEmpty()
        assertThat(api.readme(null, core).value()?.markdown).isNotEmpty()
        val refs = api.refs(null, core).value()
        assertThat(refs.branches).contains(repo.defaultBranch)
        val root = api.contents(null, core, "", repo.defaultBranch).value()
        assertThat(root.map { it.path }).contains("go.mod")
        assertThat(root.first().type).isEqualTo(RepoFileType.DIR)
        assertThat(api.fileText(null, core, "go.mod", repo.defaultBranch).value()).contains("module ")
    }

    @Test
    fun trending_lists_repositories() = runBlocking<Unit> {
        val trending = TangledTrendingApi(xrpc, identity).trending(TrendingPeriod.MONTHLY).value()

        assertThat(trending).isNotEmpty()
        assertThat(trending.all { it.id.forge == ForgeInstance.Tangled }).isTrue()
    }

    @Test
    fun a_person_and_their_repositories_read() = runBlocking<Unit> {
        val users = TangledUserApi(xrpc, identity)

        assertThat(users.user(null, "tangled.org").value().login).isEqualTo("tangled.org")
        assertThat(users.repos(null, "tangled.org", mine = false, organization = false).value().map { it.id.name }).contains("core")
    }

    @Test
    fun a_profile_record_reads_and_people_have_their_pictures() = runBlocking<Unit> {
        val profile = TangledUserApi(xrpc, identity).user(null, "oppi.li").value()

        assertThat(profile.bio).isNotEmpty()
        assertThat(profile.avatarUrl).startsWith("https://")
        val trending = TangledTrendingApi(xrpc, identity).trending(TrendingPeriod.MONTHLY).value()
        assertThat(trending.count { it.ownerAvatarUrl != null }).isGreaterThan(0)
    }

    @Test
    fun a_profile_record_tells_pronouns_and_pinned_repositories() = runBlocking<Unit> {
        val users = TangledUserApi(xrpc, identity)
        val handles = listOf("oppi.li", "anirudh.fi", "tangled.org", "boltless.me")

        val pronouns = handles.map { users.user(null, it).value().pronouns }
        assertWithMessage("%s", "pronouns: $pronouns").that(pronouns.count { !it.isNullOrBlank() }).isAtLeast(1)

        val pinned = handles.associateWith { users.pinnedRepos(null, it).value() }
        assertWithMessage("%s", "pinned: $pinned").that(pinned.values.count { it.isNotEmpty() }).isAtLeast(1)
        assertThat(pinned.values.flatten().all { it.id.forge == ForgeInstance.Tangled && it.id.name.isNotBlank() }).isTrue()
    }

    private val apis = TangledApis(http)

    @Test
    fun issues_list_and_read_with_their_comments() = runBlocking<Unit> {
        val open = apis.repos.issues(null, core, IssueQuery(open = true)).value()
        assertThat(open).isNotEmpty()
        assertThat(open.none { it.isPullRequest }).isTrue()
        val closed = apis.repos.issues(null, core, IssueQuery(open = false)).value()
        assertThat(closed.none { it.state == IssueState.OPEN }).isTrue()

        val busiest = (open + closed).maxBy { it.comments ?: 0 }
        val issue = apis.issues.issue(null, IssueRef(core, busiest.number)).value()
        assertThat(issue.title).isEqualTo(busiest.title)
        assertThat(issue.author?.login).isNotEmpty()
        val timeline = apis.issues.timeline(null, IssueRef(core, busiest.number), 1).value()
        assertThat(timeline.items.filterIsInstance<TimelineItem.Comment>()).isNotEmpty()
        val found = listOf(true, false).flatMap { asked ->
            apis.repos.issues(null, core, IssueQuery(open = asked, text = "editorconfig")).value()
                .onEach { assertThat(it.state == IssueState.OPEN).isEqualTo(asked) }
        }
        assertThat(found).isNotEmpty()
    }

    @Test
    fun a_pull_request_reads_its_patch_files_commits_and_checks() = runBlocking<Unit> {
        val merged = apis.repos.pullRequests(null, core, IssueQuery(open = false)).value()
        assertThat(merged.all { it.isPullRequest }).isTrue()
        val ref = IssueRef(core, merged.first { it.state == IssueState.MERGED }.number, isPullRequest = true)

        val details = apis.issues.issue(null, ref).value()
        assertThat(details.pullRequest?.baseRef).isNotEmpty()
        val files = apis.pulls.files(null, ref, 1).value().files
        assertThat(files).isNotEmpty()
        assertThat(files.mapNotNull { it.patch }.first()).startsWith("@@ -")
        assertThat(apis.pulls.commits(null, ref).value()).isNotEmpty()

        val checked = merged.filter { it.state == IssueState.MERGED }.take(10)
            .map { IssueRef(core, it.number, isPullRequest = true) }
            .firstOrNull { apis.pulls.checks(null, it).value().isNotEmpty() }
        assertWithMessage("a merged pull request with checks among the latest ten").that(checked).isNotNull()
        val commits = apis.pulls.commits(null, checked!!).value()
        val states = apis.pulls.commitChecks(null, checked).value()
        assertThat(states).containsKey(commits.last().sha)
    }

    @Test
    fun the_history_a_commit_and_a_blame_read_from_the_knot() = runBlocking<Unit> {
        val history = apis.pulls.history(null, core, null, null, 1).value()
        assertThat(history.commits).isNotEmpty()
        assertThat(history.nextPage).isEqualTo(2)
        assertThat(apis.pulls.history(null, core, null, null, 2).value().commits.first().sha).isNotEqualTo(history.commits.first().sha)

        val commit = apis.pulls.commit(null, core, history.commits.first().sha).value()
        assertThat(commit.files).isNotEmpty()
        assertThat(apis.pulls.blame(null, core, "master", "go.mod").value()).isNotEmpty()
    }

    @Test
    fun search_finds_tickets_repositories_and_people_and_the_feed_reads() = runBlocking<Unit> {
        assertThat(apis.search.issues(null, "editorconfig", 1).value().items).isNotEmpty()
        assertThat(apis.search.repositories(null, "tangled", 1).value().items).isNotEmpty()
        assertThat(apis.search.users(null, "oppi", 1).value().items.map { it.login }).contains("oppi.li")
    }

    @Test
    fun the_feed_is_only_for_someone_signed_in() = runBlocking<Unit> {
        assertThat(apis.feed.receivedEvents(null, "oppi.li", 1)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
    }

    @Test
    fun the_feed_reads_as_the_one_signed_in() = runBlocking<Unit> {
        val handle = System.getenv("TANGLED_LIVE_HANDLE").orEmpty()
        val password = System.getenv("TANGLED_LIVE_APP_PASSWORD").orEmpty()
        assumeTrue("TANGLED_LIVE_HANDLE or TANGLED_LIVE_APP_PASSWORD not set", handle.isNotBlank() && password.isNotBlank())

        val session = apis.auth.signInWithPassword(handle, password).value()
        val page = apis.feed.receivedEvents(session.accessToken, handle, 1).value()

        assertThat(page.events).isNotNull()
    }

    @Test
    fun the_profile_reads_as_the_one_signed_in() = runBlocking<Unit> {
        val handle = System.getenv("TANGLED_LIVE_HANDLE").orEmpty()
        val password = System.getenv("TANGLED_LIVE_APP_PASSWORD").orEmpty()
        assumeTrue("TANGLED_LIVE_HANDLE or TANGLED_LIVE_APP_PASSWORD not set", handle.isNotBlank() && password.isNotBlank())

        val session = apis.auth.signInWithPassword(handle, password).value()
        val profile = apis.ownerSettings.settings(session.accessToken, fr.arthurbrugiere.forgeline.core.model.Owner.Me).value()

        assertThat(profile.texts.keys).contains(fr.arthurbrugiere.forgeline.core.model.OwnerText.BIO)
        assertThat(profile.links).isNotNull()
    }
}
