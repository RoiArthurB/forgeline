package fr.arthurbrugiere.forgeline.forge.gitlab

import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueRef
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.parsePatch
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Test

class GitLabPublicLiveTest {
    private val http = gitlabHttpClient(OkHttp.create())
    private val token = System.getenv("GITLAB_LIVE_TOKEN").orEmpty()
    private val runner = RepoId("gitlab-org", "gitlab-runner", ForgeInstance.GitLab)

    private fun <T> ForgeResult<T>.value(): T = (this as? ForgeResult.Success)?.value ?: error("$this")

    @Test
    fun a_profile_s_calendar_still_reads_signed_out() = runBlocking<Unit> {
        val contributions = GitLabUserApi(http).contributions(null, "dzaporozhets").value()

        assertWithMessage("total").that(contributions.total).isGreaterThan(0)
    }

    @Test
    fun first_issues_read_under_a_project_s_own_label() = runBlocking<Unit> {
        val inkscape = RepoId("inkscape", "inkscape", ForgeInstance.GitLab)
        val found = GitLabSearchApi(http).firstIssues(token.ifBlank { null }, listOf(inkscape)).value()

        assertWithMessage("first issues of inkscape").that(found).isNotEmpty()
        assertWithMessage("labels").that(found.all { result -> result.issue.labels.any { fr.arthurbrugiere.forgeline.core.model.FirstIssueLabels.matches(it.name) } }).isTrue()
    }

    @Test
    fun a_topic_lists_gitlab_s_projects_tagged_with_it_most_starred_first_signed_out() = runBlocking<Unit> {
        val page = GitLabSearchApi(http).topic(null, "selfhosted").value()

        assertWithMessage("projects").that(page.items.size).isAtLeast(2)
        assertWithMessage("stars").that(page.items.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
    }

    @Test
    fun a_merge_request_s_files_commits_and_checks_read_signed_out() = runBlocking<Unit> {
        val pulls = GitLabPullRequestApi(http)
        val open = GitLabRepoApi(http).pullRequests(null, runner, IssueQuery()).value()
        val ref = IssueRef(runner, open.first().number, isPullRequest = true)

        val files = pulls.files(null, ref).value()
        assertWithMessage("%s", "files of !${ref.number}").that(files.files).isNotEmpty()
        val patched = files.files.firstOrNull { it.patch != null }
        if (patched != null) assertWithMessage("%s", "hunks of ${patched.path}").that(parsePatch(patched.patch!!)).isNotEmpty()
        val commits = pulls.commits(null, ref).value()
        assertWithMessage("commits").that(commits).isNotEmpty()
        val checks = pulls.checks(null, ref).value()
        val states = pulls.commitChecks(null, ref).value()
        if (checks.isNotEmpty()) assertWithMessage("each commit's checks").that(states).isNotEmpty()
        System.err.println("GITLAB !${ref.number}: ${files.files.size} files, ${checks.size} checks, ${states.size} commits with checks")
    }

    @Test
    fun a_history_a_commit_and_a_blame_read_signed_in() = runBlocking<Unit> {
        org.junit.Assume.assumeTrue("GITLAB_LIVE_TOKEN not set", token.isNotBlank())
        val pulls = GitLabPullRequestApi(http)
        val history = pulls.history(token, runner, ref = "main", path = "go.mod").value()
        assertWithMessage("history of go.mod").that(history.commits).isNotEmpty()
        val commit = pulls.commit(token, runner, history.commits.first().sha).value()
        assertWithMessage("%s", "files of ${commit.commit.shortSha}").that(commit.files.map { it.path }).contains("go.mod")

        val blame = pulls.blame(token, runner, "main", "go.mod").value()
        assertWithMessage("blame").that(blame).isNotEmpty()
        assertWithMessage("blame starts at the first line").that(blame.first().startLine).isEqualTo(1)
        assertWithMessage("blame is continuous").that(blame.zipWithNext().all { (a, b) -> b.startLine == a.endLine + 1 }).isTrue()
        System.err.println("GITLAB go.mod: history of ${history.commits.size}, blame in ${blame.size} runs")
    }

    @Test
    fun a_project_s_forks_read_most_starred_first_and_each_names_its_parent() = runBlocking<Unit> {
        val api = GitLabRepoApi(http)
        val page = api.forks(null, runner, 1).value()

        assertWithMessage("forks").that(page.repos.size).isAtLeast(10)
        assertWithMessage("next page").that(page.nextPage).isEqualTo(2)
        assertWithMessage("order").that(page.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        val fork = api.repo(null, page.repos.first().id).value()
        assertWithMessage("is fork").that(fork.isFork).isTrue()
        assertWithMessage("parent").that(fork.parent).isEqualTo(runner)
    }

    @Test
    fun who_starred_a_project_reads_signed_out() = runBlocking<Unit> {
        val page = GitLabUserApi(http).repoPeople(null, runner, fr.arthurbrugiere.forgeline.core.model.Relation.STARGAZERS, 1).value()

        assertWithMessage("stargazers").that(page.people.size).isAtLeast(10)
        assertWithMessage("next page").that(page.nextPage).isEqualTo(2)
    }

    @Test
    fun two_tags_compare_into_commits_and_files() = runBlocking<Unit> {
        val comparison = GitLabPullRequestApi(http).compare(null, runner, "v16.0.0", "v16.0.1").value()

        assertWithMessage("ahead").that(comparison.aheadBy).isGreaterThan(0)
        assertWithMessage("commits").that(comparison.commits).isNotEmpty()
        assertWithMessage("files").that(comparison.files.orEmpty()).isNotEmpty()
    }

    @Test
    fun issues_and_pull_requests_still_filter_by_label_author_and_assignee() = runBlocking<Unit> {
        val api = GitLabRepoApi(http)
        val labelled = api.issues(token.ifBlank { null }, runner, IssueQuery()).value().first { it.labels.isNotEmpty() && it.author != null }
        val label = labelled.labels.first().name
        val byLabel = api.issues(token.ifBlank { null }, runner, IssueQuery(label = label)).value()
        assertWithMessage("%s", "issues labelled $label: $byLabel").that(byLabel).isNotEmpty()
        assertWithMessage("%s", "labels of $byLabel").that(byLabel.all { issue -> issue.labels.any { it.name.equals(label, ignoreCase = true) } }).isTrue()

        val author = labelled.author!!.login
        val byAuthor = api.issues(token.ifBlank { null }, runner, IssueQuery(open = labelled.state == fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN, author = author)).value()
        assertWithMessage("%s", "issues by $author: $byAuthor").that(byAuthor.map { it.number }).contains(labelled.number)
        assertWithMessage("%s", "authors of $byAuthor").that(byAuthor.all { it.author?.login.equals(author, ignoreCase = true) }).isTrue()

        val assigned = api.issues(token.ifBlank { null }, runner, IssueQuery(assignee = author))
        assertWithMessage("%s", "issues assigned to $author: $assigned").that(assigned).isInstanceOf(ForgeResult.Success::class.java)

        val pull = api.pullRequests(token.ifBlank { null }, runner, IssueQuery(open = false)).value().first { it.author != null }
        val pulls = api.pullRequests(token.ifBlank { null }, runner, IssueQuery(open = false, author = pull.author!!.login)).value()
        assertWithMessage("%s", "pull requests by ${pull.author}: $pulls").that(pulls).isNotEmpty()
        assertWithMessage("%s", "pull request authors").that(pulls.all { it.isPullRequest && it.author?.login.equals(pull.author!!.login, ignoreCase = true) }).isTrue()
    }
}
