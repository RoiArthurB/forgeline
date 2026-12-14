package fr.arthurbrugiere.forgeline.forge.forgejo

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.TimelineItem
import kotlinx.coroutines.runBlocking
import org.junit.Test

class ForgejoClientLiveTest {
    private val http = liveForgejoClient()
    private val forgejo = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun a_person_s_heatmap_reads_into_days() = runBlocking<Unit> {
        val contributions = ForgejoUserApi(http, ForgeInstance.Codeberg).contributions(null, "earl-warren").value()

        assertThat(contributions.total).isGreaterThan(0)
        assertThat(contributions.days.keys.max()).isAtLeast(java.time.LocalDate.now().minusDays(400))
    }

    @Test
    fun first_issues_read_under_forgejo_s_own_labels_and_nothing_else() = runBlocking<Unit> {
        val found = ForgejoSearchApi(http, ForgeInstance.Codeberg).firstIssues(null, listOf(forgejo, RepoId("Codeberg", "Community", ForgeInstance.Codeberg))).value()

        assertThat(found).isNotEmpty()
        assertThat(found.map { it.repo }.toSet()).containsExactly(forgejo)
        assertThat(found.all { result -> result.issue.labels.any { fr.arthurbrugiere.forgeline.core.model.FirstIssueLabels.matches(it.name) } }).isTrue()
    }

    @Test
    fun a_topic_lists_codeberg_s_repositories_tagged_with_it_most_starred_first() = runBlocking<Unit> {
        org.junit.Assume.assumeTrue("Codeberg searches repositories only signed in: CODEBERG_LIVE_TOKEN not set", codebergToken != null)
        val page = ForgejoSearchApi(http, ForgeInstance.Codeberg).topic(codebergToken, "selfhosted").value()

        assertThat(page.items.size).isAtLeast(2)
        assertThat(page.items.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        assertThat(page.nextPage).isEqualTo(2)
    }

    @Test
    fun a_signed_out_repository_search_answers_or_asks_for_an_account() = runBlocking<Unit> {
        val result = ForgejoSearchApi(http, ForgeInstance.Codeberg).repositories(null, "forgejo", 1)

        when (result) {
            is ForgeResult.Success -> println("Codeberg answers signed-out repository searches again: ${result.value.items.size} found")
            is ForgeResult.Failure -> assertThat(result.error).isEqualTo(ForgeError.Unauthorized)
        }
    }

    @Test
    fun a_repository_its_readme_and_refs_read() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)

        val repo = api.repo(null, forgejo).value()
        assertThat(repo.id).isEqualTo(forgejo)
        assertThat(repo.stars).isGreaterThan(1000)
        assertThat(api.readme(null, forgejo).value()?.markdown).isNotEmpty()
        val refs = api.refs(null, forgejo).value()
        assertThat(refs.branches).contains(repo.defaultBranch)
        assertThat(api.contents(null, forgejo, "", repo.defaultBranch).value().map { it.path }).containsAtLeast("services", "go.mod")
        val branch = refs.branches.first { '/' in it }
        val services = api.contents(null, forgejo, "services", branch).value()
        assertWithMessage("%s", "services on $branch").that(services.filter { it.type == fr.arthurbrugiere.forgeline.core.model.RepoFileType.DIR }.map { it.path }).contains("services/actions")
        assertThat(api.issues(null, forgejo).value()).isNotEmpty()
        assertThat(api.pullRequests(null, forgejo).value().all { it.isPullRequest }).isTrue()
    }

    @Test
    fun a_symlink_and_a_submodule_read_as_what_they_are() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)
        val localsend = RepoId("localsend", "localsend", ForgeInstance.Codeberg)
        val fuzzel = RepoId("dnkl", "fuzzel", ForgeInstance.Codeberg)
        val type = { files: List<fr.arthurbrugiere.forgeline.core.model.RepoFile>, path: String -> files.single { it.path == path }.type }

        val root = api.contents(null, localsend, "", api.repo(null, localsend).value().defaultBranch).value()
        assertThat(type(root, "CHANGELOG.md")).isEqualTo(fr.arthurbrugiere.forgeline.core.model.RepoFileType.SYMLINK)
        val external = api.contents(null, fuzzel, "external", api.repo(null, fuzzel).value().defaultBranch).value()
        assertThat(type(external, "external/wlr-protocols")).isEqualTo(fr.arthurbrugiere.forgeline.core.model.RepoFileType.SUBMODULE)
    }

    @Test
    fun an_issue_closed_by_a_commit_says_which() = runBlocking<Unit> {
        val issue = IssueRef(RepoId("dnkl", "foot", ForgeInstance.Codeberg), 2467)

        val items = ForgejoIssueApi(http, ForgeInstance.Codeberg).timeline(null, issue, page = 1).value().items

        val commit = items.filterIsInstance<TimelineItem.StateChanged>().firstNotNullOf { it.commit }
        assertThat(commit.sha).startsWith("f3226bc")
        assertThat(commit.message).isEqualTo("ime: ignore enter events with a NULL surface")
        assertThat(commit.webUrl).isEqualTo("https://codeberg.org/dnkl/foot/commit/${commit.sha}")
    }

    @Test
    fun a_repository_nothing_was_pushed_to_says_so() = runBlocking<Unit> {
        val empty = RepoId("Scronglus", "empty", ForgeInstance.Codeberg)

        assertThat(ForgejoRepoApi(http, ForgeInstance.Codeberg).repo(null, empty).value().isEmpty).isTrue()
        assertThat(ForgejoRepoApi(http, ForgeInstance.Codeberg).repo(null, forgejo).value().isEmpty).isFalse()
    }

    @Test
    fun a_merged_pull_request_and_its_conversation_read() = runBlocking<Unit> {
        val api = ForgejoIssueApi(http, ForgeInstance.Codeberg)
        val pull = IssueRef(forgejo, 14597)

        assertThat(api.issue(null, pull).value().pullRequest?.isMerged).isTrue()
        assertThat(api.timeline(null, pull, page = 1).value().items).isNotEmpty()
    }

    @Test
    fun a_profile_reads() = runBlocking<Unit> {
        val org = ForgejoUserApi(http, ForgeInstance.Codeberg).user(null, "forgejo").value()

        assertThat(org.isOrganization).isTrue()
        assertThat(org.publicRepos).isGreaterThan(0)
    }

    @Test
    fun public_actions_read_signed_out_and_the_run_list_stays_small() = runBlocking<Unit> {
        val website = RepoId("forgejo", "website", ForgeInstance.Codeberg)
        val api = ForgejoActionsApi(http, ForgeInstance.Codeberg)

        val runs = api.runs(null, website).value()
        assertThat(runs.size).isAtMost(20)
        val finished = runs.first { it.conclusion != null }
        assertThat(finished.webUrl).endsWith("/actions/runs/${finished.runNumber}")
        val job = api.jobs(null, website, finished.id).value().first()
        assertThat(api.job(null, website, finished.id, job.id).value().name).isEqualTo(job.name)
        val log = java.io.ByteArrayOutputStream().also { api.downloadJobLog(null, website, job.id, it).value() }.toByteArray()
        val steps = fr.arthurbrugiere.forgeline.core.forge.JobLogSteps.index(log.inputStream(), api.logFormat)
        assertWithMessage("%s", "steps of job ${job.id}").that(steps.count { it.title != null }).isAtLeast(1)
        val opened = api.openJobLog(null, website, job.id).value()
        assertThat(opened.size).isEqualTo(log.size.toLong())
        assertThat(opened.read(0L..99L).value().bytes).isEqualTo(log.copyOfRange(0, 100))
        assertThat(api.workflows(null, website).value()).isNotEmpty()
    }

    @Test
    fun a_pull_request_s_files_commits_and_checks_and_a_history_read() = runBlocking<Unit> {
        val pulls = ForgejoPullRequestApi(http, ForgeInstance.Codeberg)
        val open = ForgejoRepoApi(http, ForgeInstance.Codeberg).pullRequests(null, forgejo, IssueQuery()).value()
        val withFiles = open.take(5).map { IssueRef(forgejo, it.number, isPullRequest = true) }.firstNotNullOfOrNull { ref -> pulls.files(null, ref).value().takeIf { it.files.isNotEmpty() }?.let { ref to it } }
        assertWithMessage("%s", "files of #${open.take(5).map { it.number }}").that(withFiles).isNotNull()
        val (ref, files) = withFiles!!
        val patched = files.files.firstOrNull { it.patch != null }
        if (patched != null) {
            assertWithMessage("%s", "hunks of ${patched.path}").that(fr.arthurbrugiere.forgeline.core.model.parsePatch(patched.patch!!)).isNotEmpty()
            assertWithMessage("%s", "counts of ${patched.path}").that(patched.additions + patched.deletions).isGreaterThan(0)
        }
        val commits = pulls.commits(null, ref).value()
        assertWithMessage("commits").that(commits).isNotEmpty()
        val (checks, states) = latestCommitChecks(pulls, ref)

        val history = pulls.history(null, forgejo, ref = null, path = "go.mod").value()
        assertWithMessage("history of go.mod").that(history.commits).isNotEmpty()
        assertWithMessage("a long history has a next page").that(history.nextPage).isEqualTo(2)
        val commit = pulls.commit(null, forgejo, history.commits.first().sha).value()
        assertWithMessage("%s", "files of ${commit.commit.shortSha}").that(commit.files.map { it.path }).contains("go.mod")
        System.err.println("CODEBERG #${ref.number}: ${files.files.size} files, $checks checks, $states commits with checks")
    }

    private suspend fun latestCommitChecks(pulls: ForgejoPullRequestApi, ref: IssueRef): Pair<Int, Int> {
        repeat(3) {
            val head = pulls.commits(null, ref).value().last().sha
            val checks = pulls.checks(null, ref).value()
            val states = pulls.commitChecks(null, ref).value()
            if (pulls.commits(null, ref).value().last().sha != head) return@repeat
            if (checks.isNotEmpty()) assertWithMessage("%s", "the checks of $head").that(states).containsKey(head)
            return checks.size to states.size
        }
        error("#${ref.number} took new commits each time its checks were read")
    }

    @Test
    fun a_wiki_lists_its_pages_and_reads_one() = runBlocking<Unit> {
        val foot = RepoId("dnkl", "foot", ForgeInstance.Codeberg)
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)

        val pages = api.wikiPages(null, foot)
        assertWithMessage("%s", "pages: $pages").that(pages).isInstanceOf(fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success::class.java)
        val listed = (pages as fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success).value
        assertWithMessage("Home listed").that(listed.map { it.key }).contains("Home")
        assertWithMessage("no sidebar").that(listed.none { it.title.startsWith("_") }).isTrue()

        val home = api.wikiPage(null, foot, "Home")
        assertWithMessage("%s", "home: ${(home as? fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Failure)?.error}").that(home).isInstanceOf(fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success::class.java)
        assertWithMessage("home text").that((home as fr.arthurbrugiere.forgeline.core.forge.ForgeResult.Success).value.body).contains("Troubleshooting")
    }

    @Test
    fun a_pull_request_s_pushes_and_auto_merge_still_read() = runBlocking<Unit> {
        val items = ForgejoIssueApi(http, ForgeInstance.Codeberg).timeline(null, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("Codeberg", "pages-server", ForgeInstance.Codeberg), 543), 1).value().items
        val events = items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Event>().map { it.event }

        assertThat(events).containsAtLeast(
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.PUSHED,
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.AUTO_MERGE_ENABLED,
            fr.arthurbrugiere.forgeline.core.model.ConversationEvent.BRANCH_DELETED,
        )
    }

    @Test
    fun a_repository_s_forks_read_and_each_names_its_parent() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)
        val page = api.forks(null, forgejo, 1).value()

        assertThat(page.repos).isNotEmpty()
        val fork = api.repo(null, page.repos.first().id).value()
        assertThat(fork.isFork).isTrue()
        assertThat(fork.parent).isEqualTo(forgejo)
    }

    @Test
    fun who_starred_a_repository_reads_signed_out() = runBlocking<Unit> {
        val page = ForgejoUserApi(http, ForgeInstance.Codeberg).repoPeople(null, forgejo, fr.arthurbrugiere.forgeline.core.model.Relation.STARGAZERS, 1).value()

        assertThat(page.people.size).isAtLeast(10)
        assertThat(page.nextPage).isEqualTo(2)
    }

    @Test
    fun who_follows_someone_reads_signed_in_only() = runBlocking<Unit> {
        val users = ForgejoUserApi(http, ForgeInstance.Codeberg)
        assertThat(users.people(null, "earl-warren", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWERS, 1)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        org.junit.Assume.assumeTrue("CODEBERG_LIVE_TOKEN not set", codebergToken != null)

        assertThat(users.people(codebergToken, "earl-warren", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWERS, 1).value().people).isNotEmpty()
        assertThat(users.people(codebergToken, "earl-warren", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWING, 1)).isInstanceOf(ForgeResult.Success::class.java)
    }

    @Test
    fun two_tags_compare_into_commits_and_files() = runBlocking<Unit> {
        val comparison = ForgejoPullRequestApi(http, ForgeInstance.Codeberg).compare(null, forgejo, "v9.0.0", "v9.0.1").value()

        assertThat(comparison.aheadBy).isGreaterThan(0)
        assertThat(comparison.commits).hasSize(comparison.aheadBy)
    }

    @Test
    fun issues_and_pull_requests_still_filter_by_label_author_and_assignee() = runBlocking<Unit> {
        val api = ForgejoRepoApi(http, ForgeInstance.Codeberg)
        val labelled = api.issues(codebergToken, forgejo, IssueQuery()).value().first { it.labels.isNotEmpty() && it.author != null }
        val label = labelled.labels.first().name
        val byLabel = api.issues(codebergToken, forgejo, IssueQuery(label = label)).value()
        assertWithMessage("%s", "issues labelled $label: $byLabel").that(byLabel).isNotEmpty()
        assertWithMessage("%s", "labels of $byLabel").that(byLabel.all { issue -> issue.labels.any { it.name.equals(label, ignoreCase = true) } }).isTrue()

        val author = labelled.author!!.login
        val byAuthor = api.issues(codebergToken, forgejo, IssueQuery(open = labelled.state == fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN, author = author)).value()
        assertWithMessage("%s", "issues by $author: $byAuthor").that(byAuthor.map { it.number }).contains(labelled.number)
        assertWithMessage("%s", "authors of $byAuthor").that(byAuthor.all { it.author?.login.equals(author, ignoreCase = true) }).isTrue()

        val assigned = api.issues(codebergToken, forgejo, IssueQuery(assignee = author))
        assertWithMessage("%s", "issues assigned to $author: $assigned").that(assigned).isInstanceOf(ForgeResult.Success::class.java)

        val pull = api.pullRequests(codebergToken, forgejo, IssueQuery(open = false)).value().first { it.author != null }
        val pulls = api.pullRequests(codebergToken, forgejo, IssueQuery(open = false, author = pull.author!!.login)).value()
        assertWithMessage("%s", "pull requests by ${pull.author}: $pulls").that(pulls).isNotEmpty()
        assertWithMessage("%s", "pull request authors").that(pulls.all { it.isPullRequest && it.author?.login.equals(pull.author!!.login, ignoreCase = true) }).isTrue()
    }
}
