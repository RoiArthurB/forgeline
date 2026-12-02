package fr.arthurbrugiere.forgeline.forge.gitlab

import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.JobLogSteps
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.LogFormat
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.WorkKind
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class GitLabSignedInLiveTest {
    private val token = System.getenv("GITLAB_LIVE_TOKEN").orEmpty()
    private val http = gitlabHttpClient(OkHttp.create())

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun the_signed_in_person_s_work_reads() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val me = GitLabAuthApi(http).fetchAuthenticatedUser(token).value()
        val search = GitLabSearchApi(http)

        for (kind in WorkKind.entries) {
            val started = System.currentTimeMillis()
            val found = search.work(token, me.login, kind)
            assertWithMessage("%s", "$kind: ${(found as? ForgeResult.Failure)?.error}").that(found).isInstanceOf(ForgeResult.Success::class.java)
            System.err.println("GITLAB work $kind: ${found.value().size} in ${System.currentTimeMillis() - started} ms")
            assertWithMessage("%s", "$kind open").that(found.value().all { it.issue.state == IssueState.OPEN }).isTrue()
            assertWithMessage("%s", "$kind forge").that(found.value().all { it.repo.forge == ForgeInstance.GitLab && it.repo.name.isNotBlank() }).isTrue()
            if (kind != WorkKind.ASSIGNED) assertWithMessage("%s", "$kind merge requests").that(found.value().all { it.issue.isPullRequest }).isTrue()
        }
    }

    @Test
    fun a_wiki_lists_its_pages_and_reads_its_home() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val fdroid = RepoId("fdroid", "wiki", ForgeInstance.GitLab)
        val api = GitLabRepoApi(http)

        val pages = api.wikiPages(token, fdroid).value()
        assertWithMessage("pages").that(pages.size).isGreaterThan(10)
        assertWithMessage("a page in a folder").that(pages.any { '/' in it.key }).isTrue()
        val home = api.wikiPage(token, fdroid, api.wikiHome).value()
        assertWithMessage("home").that(home.body).contains("F-Droid")
        val nested = api.wikiPage(token, fdroid, pages.first { '/' in it.key }.key).value()
        assertWithMessage("nested page").that(nested.body).isNotEmpty()
    }

    @Test
    fun labels_milestones_and_weights_still_come_from_resource_events() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val issue = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gitlab-org", "gitlab", ForgeInstance.GitLab), 373997, isPullRequest = false)
        val api = GitLabIssueApi(http)
        val items = mutableListOf<fr.arthurbrugiere.forgeline.core.model.TimelineItem>()
        var page: Int? = 1
        while (page != null && page <= 20) {
            val read = api.timeline(token, issue, page).value()
            items += read.items
            page = read.nextPage
        }

        assertWithMessage("labels").that(items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Labeled>().map { it.label.name })
            .contains("maintenance::dependency")
        val events = items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Event>().map { it.event to it.subject }
        assertWithMessage("milestone").that(events).contains(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.MILESTONED to "15.8")
        assertWithMessage("weight").that(events).contains(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.WEIGHT_SET to "4")
    }

    @Test
    fun saved_replies_still_read() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())

        val replies = GitLabIssueApi(http).savedReplies(token)

        assertWithMessage("%s", "saved replies: $replies").that(replies).isInstanceOf(ForgeResult.Success::class.java)
    }

    @Test
    fun the_merge_requests_that_close_an_issue_are_still_told() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val issue = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("fdroid", "fdroidserver", ForgeInstance.GitLab), 1355, isPullRequest = false)

        val closers = GitLabIssueApi(http).closingPulls(token, issue).value()

        assertWithMessage("!1848").that(closers.map { it.ref.number to it.ref.repo.fullName }).contains(1848 to "fdroid/fdroidserver")
    }

    @Test
    fun an_issue_closed_by_a_commit_says_which_once() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val issue = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("fdroid", "fdroidserver", ForgeInstance.GitLab), 1355, isPullRequest = false)

        val changes = GitLabIssueApi(http).timeline(token, issue, page = 1).value().items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.StateChanged>()

        assertWithMessage("closes").that(changes.count { it.change == fr.arthurbrugiere.forgeline.core.model.StateChange.CLOSED }).isEqualTo(1)
        val commit = changes.firstNotNullOf { it.commit }
        assertWithMessage("sha").that(commit.sha).startsWith("38c3cbc")
        assertWithMessage("message").that(commit.message).startsWith("Don't ignore errors in sign_jar with use_old_algos")
    }

    @Test
    fun a_real_job_s_trace_reads_into_its_steps() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val fdroid = RepoId("fdroid", "fdroidclient", ForgeInstance.GitLab)
        val actions = GitLabActionsApi(http)
        val run = GitLabRepoApi(http).workflowRuns(token, fdroid).value().first { it.conclusion == RunConclusion.SUCCESS }
        val job = actions.jobs(token, fdroid, run.id).value().first { it.conclusion == RunConclusion.SUCCESS }

        val log = ByteArrayOutputStream().also { actions.downloadJobLog(token, fdroid, job.id, it).value() }.toByteArray()
        val steps = JobLogSteps.index(log.inputStream(), LogFormat.GITLAB)

        System.err.println("GITLAB job ${job.id}: ${steps.map { it.title }}")
        assertWithMessage("steps").that(steps.map { it.title }).contains("Getting source from Git repository")
        assertWithMessage("lines").that(steps.sumOf { it.lines ?: 0 }).isEqualTo(String(log).count { it == '\n' } + if (log.last() == '\n'.code.toByte()) 0 else 1)
    }

    @Test
    fun a_profile_s_preferences_and_a_group_s_settings_read() = runBlocking {
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val api = GitLabOwnerSettingsApi(http, ForgeInstance.GitLab)
        val profile = api.settings(token, fr.arthurbrugiere.forgeline.core.model.Owner.Me).value()
        assertWithMessage("%s", "preferences: $profile").that(profile.switches.keys)
            .containsExactly(fr.arthurbrugiere.forgeline.core.model.OwnerSwitch.DIFFS_FILE_BY_FILE, fr.arthurbrugiere.forgeline.core.model.OwnerSwitch.SHOW_WHITESPACE)
        assertWithMessage("%s", "status: $profile").that(profile.status).isNotNull()

        val group = api.settings(token, fr.arthurbrugiere.forgeline.core.model.Owner.Organization("gitlab-org")).value()
        assertWithMessage("%s", "group: $group").that(group.texts[fr.arthurbrugiere.forgeline.core.model.OwnerText.NAME]).isEqualTo("GitLab.org")
        assertWithMessage("%s", "group: $group").that(group.choices.keys).contains(fr.arthurbrugiere.forgeline.core.model.OwnerChoice.VISIBILITY)
        val members = api.members(token, "gitlab-org").value()
        assertWithMessage("members").that(members.members.all { it.role in members.roles }).isTrue()
        assertWithMessage("owns gitlab-org").that(api.administers(token, "gitlab-org").value()).isFalse()
    }

    @Test
    fun who_follows_someone_and_how_much_a_project_notifies_read_signed_in() = runBlocking {
        val users = GitLabUserApi(http)
        val runner = RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab)
        assertWithMessage("signed out").that(users.people(null, "dzaporozhets", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWERS, 1)).isInstanceOf(ForgeResult.Failure::class.java)
        assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())

        val followers = users.people(token, "dzaporozhets", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWERS, 1).value()
        assertWithMessage("followers").that(followers.people).isNotEmpty()
        assertWithMessage("following").that(users.people(token, "dzaporozhets", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWING, 1)).isInstanceOf(ForgeResult.Success::class.java)
        assertWithMessage("watch level").that(GitLabStarApi(http).watchLevel(token, runner)).isInstanceOf(ForgeResult.Success::class.java)
    }
}
