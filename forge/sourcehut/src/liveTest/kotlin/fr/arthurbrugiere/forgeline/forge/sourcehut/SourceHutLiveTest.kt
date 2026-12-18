package fr.arthurbrugiere.forgeline.forge.sourcehut

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.RepoFileType
import fr.arthurbrugiere.forgeline.core.model.RepoId
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

class SourceHutLiveTest {
    private val token = System.getenv("SOURCEHUT_LIVE_TOKEN").orEmpty()
    private val http = sourceHutHttpClient(OkHttp.create())

    private val scdoc = RepoId("~sircmpwn", "scdoc", ForgeInstance.SourceHut)

    private fun <T> ForgeResult<T>.value(): T = if (this is ForgeResult.Success) value else error("$this")

    @Before
    fun needsAToken() = assumeTrue("SOURCEHUT_LIVE_TOKEN not set", token.isNotBlank())

    @Test
    fun the_token_says_who_it_is() = runBlocking<Unit> {
        assertThat(SourceHutAuthApi(http).fetchAuthenticatedUser(token).value().login).startsWith("~")
    }

    @Test
    fun a_repository_its_readme_refs_files_and_releases_read() = runBlocking<Unit> {
        val api = SourceHutRepoApi(http)

        val repo = api.repo(token, scdoc).value()
        assertThat(repo.description).isNotEmpty()
        assertThat(api.readme(token, scdoc).value()?.markdown).isNotEmpty()
        val refs = api.refs(token, scdoc).value()
        assertThat(refs.branches).contains(repo.defaultBranch)
        assertThat(refs.tags).isNotEmpty()
        val root = api.contents(token, scdoc, "", repo.defaultBranch).value()
        assertThat(root.map { it.path }).contains("Makefile")
        assertThat(root.filter { it.type == RepoFileType.DIR }.map { it.name }).contains("src")
        assertThat(api.contents(token, scdoc, "src", repo.defaultBranch).value()).isNotEmpty()
        assertThat(api.fileText(token, scdoc, "Makefile", repo.defaultBranch).value()).isNotEmpty()
        val releases = api.releases(token, scdoc).value()
        assertThat(releases.first().publishedAt).isNotNull()
        assertThat(api.release(token, scdoc, releases.first().tag).value().tag).isEqualTo(releases.first().tag)
    }

    @Test
    fun a_repository_s_history_and_a_commit_s_files_read() = runBlocking<Unit> {
        val api = SourceHutPullRequestApi(http)

        val first = api.history(token, scdoc, null, null, page = 1).value()
        assertThat(first.commits).isNotEmpty()
        assertThat(first.commits.first().date).isNotNull()
        assertThat(first.nextPage).isEqualTo(2)
        val second = api.history(token, scdoc, null, null, page = 2).value()
        assertThat(second.commits).isNotEmpty()
        assertThat(second.commits.map { it.sha }).containsNoneIn(first.commits.map { it.sha })
        val withFiles = first.commits.first { api.commit(token, scdoc, it.sha).value().files.isNotEmpty() }
        assertThat(api.commit(token, scdoc, withFiles.sha).value().commit.sha).isEqualTo(withFiles.sha)
    }

    @Test
    fun a_repository_s_tracker_its_tickets_and_their_events_read() = runBlocking<Unit> {
        val issues = SourceHutIssueApi(http)
        val repos = SourceHutRepoApi(http, tickets = issues)
        assertThat(repos.repo(token, scdoc).value().listsConversations).isTrue()

        val all = repos.issues(token, scdoc, fr.arthurbrugiere.forgeline.core.model.IssueQuery(open = false)).value() +
            repos.issues(token, scdoc, fr.arthurbrugiere.forgeline.core.model.IssueQuery()).value()
        assertThat(all).isNotEmpty()
        val ref = fr.arthurbrugiere.forgeline.core.model.IssueRef(scdoc, all.first().number, isPullRequest = false)
        assertThat(issues.issue(token, ref).value().title).isEqualTo(all.first().title)
        assertThat(issues.timeline(token, ref, 1)).isInstanceOf(fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success::class.java)
        assertThat(issues.access(token, scdoc)).isInstanceOf(fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success::class.java)
    }

    private fun <T> ForgeResult<T>.orSkip(scope: String): T {
        val error = (this as? ForgeResult.Failure)?.error
        assumeTrue("token lacks $scope", error != fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized && (error as? fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http)?.status != 403)
        return value()
    }

    @Test
    fun a_repository_s_patchsets_their_replies_and_patches_read() = runBlocking<Unit> {
        val hare = RepoId("~sircmpwn", "hare", ForgeInstance.SourceHut)
        val patchsets = SourceHutPatchsets(http)
        assertThat(patchsets.mailingList(token, hare).orSkip("lists.sr.ht")).isNotNull()
        val issues = SourceHutIssueApi(http, patchsets = patchsets)
        val repos = SourceHutRepoApi(http, tickets = issues, patchsets = patchsets)
        val pulls = SourceHutPullRequestApi(http, patchsets)

        val closed = repos.pullRequests(token, hare, fr.arthurbrugiere.forgeline.core.model.IssueQuery(open = false)).value()
        assertThat(closed).isNotEmpty()
        val ref = fr.arthurbrugiere.forgeline.core.model.IssueRef(hare, closed.first().number, isPullRequest = true)
        val details = issues.issue(token, ref).value()
        assertThat(details.title).isEqualTo(closed.first().title)
        assertThat(details.pullRequest?.commits).isAtLeast(1)
        assertThat(issues.timeline(token, ref, 1)).isInstanceOf(ForgeResult.Success::class.java)
        val commits = pulls.commits(token, ref).value()
        assertThat(pulls.commit(token, hare, commits.first().sha).value().commit.title).isEqualTo(commits.first().title)
        assertThat(pulls.files(token, ref, 1).value().files).isNotEmpty()
    }

    @Test
    fun a_repository_s_builds_and_a_build_s_log_read() = runBlocking<Unit> {
        val builds = SourceHutActionsApi(http)

        val runs = builds.runs(token, scdoc).orSkip("builds.sr.ht")
        assertThat(runs).isNotEmpty()
        val job = builds.jobs(token, scdoc, runs.first().id).value().single()
        assertThat(job.steps.first().name).isEqualTo("Set up job")
        val log = java.io.ByteArrayOutputStream()
        builds.downloadJobLog(token, scdoc, job.id, log).value()
        assertThat(log.toString()).startsWith("⭐ Run Set up job")
    }

    @Test
    fun a_person_and_their_repositories_read() = runBlocking<Unit> {
        val users = SourceHutUserApi(http)

        assertThat(users.user(token, "~sircmpwn").value().login).isEqualTo("~sircmpwn")
        assertThat(users.repos(token, "~sircmpwn", mine = false, organization = false).value().map { it.id.name }).contains("scdoc")
    }

    @Test
    fun a_person_s_pronouns_read_from_meta_sr_ht() = runBlocking<Unit> {
        assertThat(SourceHutUserApi(http).user(token, "~sircmpwn").value().pronouns).isNotEmpty()
    }

    @Test
    fun the_profile_reads_from_meta_sr_ht() = runBlocking<Unit> {
        val profile = SourceHutOwnerSettingsApi(http).settings(token, fr.arthurbrugiere.forgeline.core.model.Owner.Me)
        assumeTrue("SOURCEHUT_LIVE_TOKEN doesn't reach meta.sr.ht: $profile", profile is ForgeResult.Success)
        assertThat(profile.value().texts.keys).contains(fr.arthurbrugiere.forgeline.core.model.OwnerText.EMAIL)
    }
}
