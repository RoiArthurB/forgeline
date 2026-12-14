package fr.arthurbrugiere.forgeline.forge.github

import com.google.common.truth.Truth.assertThat
import com.google.common.truth.Truth.assertWithMessage
import fr.arthurbrugiere.forgeline.core.forge.ActionsLogParser
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.JobLogLocator
import fr.arthurbrugiere.forgeline.core.forge.JobLogSteps
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.IssueState
import fr.arthurbrugiere.forgeline.core.model.LogFormat
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RunConclusion
import fr.arthurbrugiere.forgeline.core.model.RunStatus
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import io.ktor.client.engine.okhttp.OkHttp
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test

class GitHubLiveContractTest {
    private val client = gitHubHttpClient(OkHttp.create())
    private val pat = System.getenv("LIVE_TEST_PAT").orEmpty()
    private val publicToken = pat.ifBlank { System.getenv("GITHUB_READ_TOKEN").orEmpty() }.ifBlank { null }
    private val runToken = System.getenv("GITHUB_READ_TOKEN").orEmpty().ifBlank { pat }

    @Test
    fun the_trending_page_still_parses_for_every_period() = runBlocking {
        for (period in TrendingPeriod.entries) {
            val result = GitHubTrendingApi(client).trending(period)

            assertWithMessage("%s", "$period: $result").that(result).isInstanceOf(ForgeResult.Success::class.java)
            val repos = (result as ForgeResult.Success).value
            assertWithMessage("%s", "$period repo count").that(repos.size).isAtLeast(5)
            assertWithMessage("%s", "$period names").that(repos.all { it.id.owner.isNotBlank() && it.id.name.isNotBlank() }).isTrue()
            assertWithMessage("%s", "$period stars").that(repos.all { it.stars > 0 }).isTrue()
            assertWithMessage("%s", "$period period stars").that(repos.count { it.periodStars > 0 }).isAtLeast(repos.size / 2)
            assertWithMessage("%s", "$period descriptions").that(repos.count { it.description != null }).isAtLeast(repos.size / 2)
            assertWithMessage("%s", "$period languages").that(repos.count { it.language != null && it.languageColor != null }).isAtLeast(1)
            assertWithMessage("%s", "$period built by").that(repos.count { it.builtBy.isNotEmpty() }).isAtLeast(repos.size / 2)
        }
    }

    @Test
    fun the_repository_endpoints_still_match() = runBlocking {
        val api = GitHubRepoApi(client)
        val okhttp = RepoId("square", "okhttp")
        val token = publicToken

        val repo = api.repo(token, okhttp)
        assertWithMessage("%s", "repo: $repo").that(repo).isInstanceOf(ForgeResult.Success::class.java)
        val details = (repo as ForgeResult.Success).value
        val branch = details.defaultBranch
        assertThat(branch).isNotEmpty()
        val canonical = details.id

        val readme = api.readme(token, canonical)
        assertWithMessage("%s", "readme: $readme").that((readme as ForgeResult.Success).value?.markdown).isNotEmpty()

        val root = api.contents(token, canonical, "", branch)
        assertWithMessage("%s", "contents: $root").that((root as ForgeResult.Success).value.map { it.name }).contains("README.md")

        val file = api.fileText(token, canonical, "README.md", branch)
        assertWithMessage("%s", "file: $file").that((file as ForgeResult.Success).value).isNotEmpty()

        for (list in listOf(api.issues(token, canonical), api.pullRequests(token, canonical), api.releases(token, canonical), api.workflowRuns(token, canonical))) {
            assertWithMessage("%s", "list: $list").that(list).isInstanceOf(ForgeResult.Success::class.java)
        }
    }

    @Test
    fun the_issue_timeline_and_user_endpoints_still_match() = runBlocking {
        val token = publicToken
        val ref = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("cli", "cli"), 1)
        val issues = GitHubIssueApi(client)

        val issue = issues.issue(token, ref)
        assertWithMessage("%s", "issue: $issue").that(issue).isInstanceOf(ForgeResult.Success::class.java)
        val timeline = issues.timeline(token, ref, page = 1)
        assertWithMessage("%s", "timeline: $timeline").that(timeline).isInstanceOf(ForgeResult.Success::class.java)

        val users = GitHubUserApi(client)
        val octocat = users.user(token, "octocat")
        assertWithMessage("%s", "user: $octocat").that((octocat as ForgeResult.Success).value.login).isEqualTo("octocat")
        assertWithMessage("repos").that((users.repos(token, "octocat") as ForgeResult.Success).value).isNotEmpty()
        assertWithMessage("starred").that(users.starred(token, "octocat")).isInstanceOf(ForgeResult.Success::class.java)
    }

    @Test
    fun milestones_still_read_with_their_progress_and_their_issues() = runBlocking {
        val cli = RepoId("cli", "cli")
        val go = RepoId("golang", "go")
        val closed = GitHubIssueApi(client).milestoneDetails(publicToken, go, fr.arthurbrugiere.forgeline.core.model.MilestoneState.CLOSED)
        assertWithMessage("%s", "milestones: $closed").that(closed).isInstanceOf(ForgeResult.Success::class.java)
        val counted = (closed as ForgeResult.Success).value.first { (it.total ?: 0) > 0 }
        assertWithMessage("state").that(counted.state).isEqualTo(fr.arthurbrugiere.forgeline.core.model.MilestoneState.CLOSED)

        val issues = GitHubRepoApi(client).issues(publicToken, go, fr.arthurbrugiere.forgeline.core.model.IssueQuery(open = false, milestone = counted.title))
        assertWithMessage("%s", "issues of ${counted.title}: $issues").that((issues as ForgeResult.Success).value).isNotEmpty()

        val token = publicToken ?: return@runBlocking
        val labels = GitHubIssueApi(client).repoLabels(token, cli)
        assertWithMessage("%s", "labels: $labels").that((labels as ForgeResult.Success).value.map { it.name }).contains("bug")
    }

    @Test
    fun issue_forms_still_come_beside_markdown_templates() = runBlocking {
        assumeTrue("neither GITHUB_READ_TOKEN nor LIVE_TEST_PAT set", runToken.isNotBlank())

        val result = GitHubIssueApi(client).issueTemplates(runToken, RepoId("facebook", "react"))

        val templates = (result as? ForgeResult.Success)?.value
        assertWithMessage("%s", "templates: $result").that(templates).isNotNull()
        val forms = templates!!.filter { it.key.endsWith(".yml") || it.key.endsWith(".yaml") }
        assertWithMessage("%s", "forms: ${templates.map { it.key }}").that(forms).isNotEmpty()
        assertWithMessage("form bodies").that(forms.all { it.body.orEmpty().startsWith("### ") }).isTrue()
        assertWithMessage("markdown templates").that(templates.any { it.key.endsWith(".md") }).isTrue()
        val chooser = (GitHubIssueApi(client).issueChooser(runToken, RepoId("facebook", "react")) as? ForgeResult.Success)?.value
        assertWithMessage("%s", "chooser links: $chooser").that(chooser?.links).isNotEmpty()
    }

    @Test
    fun a_run_s_report_reads_from_its_artifact() = runBlocking {
        assumeTrue("neither GITHUB_READ_TOKEN nor LIVE_TEST_PAT set", runToken.isNotBlank())
        val forgeline = RepoId("RoiArthurB", "forgeline")
        val actions = GitHubActionsApi(client)
        val runs = GitHubRepoApi(client).workflowRuns(runToken, forgeline).read("runs").filter { it.status == RunStatus.COMPLETED }
        val report = runs.firstNotNullOfOrNull { run ->
            actions.artifacts(runToken, forgeline, run.id).read("artifacts of ${run.id}").firstOrNull { it.name in setOf("live-report", "test-report") && !it.expired }
        }
        assertWithMessage("a report kept").that(report).isNotNull()

        val read = actions.artifactDocuments(runToken, forgeline, report!!).read("documents")

        assertWithMessage("paths").that(read.map { it.path }).containsExactly("report.md")
        assertWithMessage("report").that(read.single().markdown).containsMatch("^# (Live API contract|JVM tests, lint, build)\n")
    }

    @Test
    fun a_pull_request_s_review_threads_still_read() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val pull = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 1265, isPullRequest = true)

        val threads = GitHubPullRequestApi(client).threads(pat, pull)

        assertWithMessage("%s", "threads: $threads").that(threads).isInstanceOf(ForgeResult.Success::class.java)
        val read = (threads as ForgeResult.Success).value
        assertWithMessage("threads").that(read.size).isAtLeast(5)
        assertWithMessage("remarks").that(read.flatMap { it.comments }.all { it.id > 0 && it.body.isNotBlank() }).isTrue()
        val viewed = GitHubPullRequestApi(client).viewedFiles(pat, pull)
        assertWithMessage("%s", "viewed: $viewed").that(viewed).isInstanceOf(ForgeResult.Success::class.java)
    }

    @Test
    fun a_conversation_s_comments_still_say_whether_they_can_be_hidden() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val page = GitHubIssueApi(client).timeline(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 765), 1)

        assertWithMessage("%s", "timeline: $page").that(page).isInstanceOf(ForgeResult.Success::class.java)
        val comments = (page as ForgeResult.Success).value.items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Comment>()
        assertWithMessage("comments").that(comments).isNotEmpty()
        assertWithMessage("comment nodes").that(comments.all { it.nodeId != null }).isTrue()
        assertWithMessage("may hide").that(comments.all { it.canHide }).isTrue()
    }

    @Test
    fun triage_events_still_read_with_what_graphql_adds() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubIssueApi(client)
        fun events(owner: String, name: String, number: Int): List<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Event> {
            val page = runBlocking { api.timeline(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId(owner, name), number), 1) }
            assertWithMessage("%s", "timeline of $owner/$name#$number: $page").that(page).isInstanceOf(ForgeResult.Success::class.java)
            return (page as ForgeResult.Success).value.items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.Event>()
        }
        val board = events("gama-platform", "gama", 1295)
        assertWithMessage("added to a project").that(board.map { it.event }).contains(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.ADDED_TO_PROJECT)
        assertWithMessage("its column").that(board.map { it.event to it.subject }).contains(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.PROJECT_STATUS_CHANGED to "Todo")

        val split = events("gama-platform", "gama", 1248)
        assertWithMessage("typed").that(split.map { it.event to it.subject }).contains(fr.arthurbrugiere.forgeline.core.model.ConversationEvent.TYPE_SET to "Bug")
        assertWithMessage("sub-issue").that(split.first { it.event == fr.arthurbrugiere.forgeline.core.model.ConversationEvent.SUB_ISSUE_ADDED }.target?.number).isEqualTo(1249)

        val duplicate = events("zed-industries", "zed", 66369).first { it.event == fr.arthurbrugiere.forgeline.core.model.ConversationEvent.DUPLICATE_ADDED }
        assertWithMessage("its duplicate").that(duplicate.target?.number).isEqualTo(66400)
    }

    @Test
    fun the_boards_an_issue_is_on_still_read_with_their_columns() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val read = GitHubIssueApi(client).projects(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 1295))
        assumeTrue("LIVE_TEST_PAT can't read projects: $read", read is ForgeResult.Success)

        val boards = (read as ForgeResult.Success).value
        assertWithMessage("boards").that(boards).isNotEmpty()
        assertWithMessage("columns").that(boards.first().statuses.map { it.name }).contains("Todo")
    }

    @Test
    fun issue_types_still_read() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubIssueApi(client)
        val gama = RepoId("gama-platform", "gama")

        val types = api.issueTypes(pat, gama)
        val issue = api.issue(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(gama, 1239))

        assertWithMessage("%s", "types: $types").that((types as ForgeResult.Success).value.map { it.name }).containsAtLeast("Task", "Bug", "Feature")
        assertWithMessage("type of #1239").that((issue as ForgeResult.Success).value.type?.name).isEqualTo("Bug")
    }

    @Test
    fun sub_issues_and_their_parent_still_read() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubIssueApi(client)

        val epic = api.subIssues(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("cli", "cli"), 10093))
        val child = api.subIssues(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("cli", "cli"), 14512))

        assertWithMessage("%s", "epic: $epic").that((epic as ForgeResult.Success).value.children.map { it.ref.number }).contains(14512)
        assertWithMessage("%s", "child: $child").that((child as ForgeResult.Success).value.parent?.ref?.number).isEqualTo(10093)
    }

    @Test
    fun the_pull_requests_that_close_an_issue_are_still_told() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val pulls = GitHubIssueApi(client).closingPulls(pat, fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 999))

        assertWithMessage("%s", "closing: $pulls").that(pulls).isInstanceOf(ForgeResult.Success::class.java)
        assertWithMessage("#1020").that((pulls as ForgeResult.Success).value.map { it.ref.number }).contains(1020)
    }

    @Test
    fun an_issue_closed_by_a_commit_still_says_which() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val issue = fr.arthurbrugiere.forgeline.core.model.IssueRef(RepoId("gama-platform", "gama"), 1118)

        val page = GitHubIssueApi(client).timeline(pat, issue, 1)

        assertWithMessage("%s", "timeline: $page").that(page).isInstanceOf(ForgeResult.Success::class.java)
        val closed = (page as ForgeResult.Success).value.items.filterIsInstance<fr.arthurbrugiere.forgeline.core.model.TimelineItem.StateChanged>().mapNotNull { it.commit }
        assertWithMessage("closing commit").that(closed.map { it.sha.take(7) }).contains("c2a0103")
        assertWithMessage("its message").that(closed.first { it.sha.startsWith("c2a0103") }.message).startsWith("Detect duplicate default facet definitions")
    }

    @Test
    fun a_discussion_still_says_what_it_is_named_by_and_what_the_reader_may_do() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubRepoApi(client)
        val next = RepoId("vercel", "next.js")
        val listed = (api.discussions(pat, next) as? ForgeResult.Success)?.value?.items?.firstOrNull { it.comments > 0 }
        assertWithMessage("a discussion with comments").that(listed).isNotNull()

        val read = api.discussion(pat, next, listed!!.number)

        assertWithMessage("%s", "discussion: $read").that(read).isInstanceOf(ForgeResult.Success::class.java)
        val discussion = (read as ForgeResult.Success).value
        assertWithMessage("id").that(discussion.id).isNotEmpty()
        assertWithMessage("answers to pick").that(discussion.comments.none { it.canMarkAnswer || it.canUnmarkAnswer }).isTrue()
        assertWithMessage("followable").that(discussion.subscribed).isNotNull()
        assertWithMessage("nothing to rewrite").that(discussion.canEdit || discussion.canDelete || discussion.comments.any { it.canEdit || it.canDelete }).isFalse()
        if (!discussion.locked) {
            assertWithMessage("can react").that(discussion.reactions.canReact).isTrue()
            assertWithMessage("can upvote").that(discussion.canUpvote).isTrue()
        }
    }

    @Test
    fun a_repository_s_discussion_categories_still_read() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val categories = GitHubRepoApi(client).discussionCategories(pat, RepoId("vercel", "next.js"))

        assertWithMessage("%s", "categories: $categories").that(categories).isInstanceOf(ForgeResult.Success::class.java)
        val read = (categories as ForgeResult.Success).value
        assertWithMessage("some").that(read).isNotEmpty()
        assertWithMessage("one takes an answer").that(read.any { it.isAnswerable }).isTrue()
    }

    @Test
    fun a_long_discussion_s_later_comments_and_replies_still_read() = runBlocking<Unit> {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubRepoApi(client)
        val next = RepoId("vercel", "next.js")
        var page = (api.discussions(pat, next) as? ForgeResult.Success)?.value
        var long = page?.items?.firstOrNull { it.comments > 50 }
        repeat(5) { if (long == null && page?.next != null) page = (api.discussions(pat, next, page?.next) as? ForgeResult.Success)?.value.also { long = it?.items?.firstOrNull { d -> d.comments > 50 } } }
        assertWithMessage("a discussion past 50 comments").that(long).isNotNull()
        val discussion = (api.discussion(pat, next, long!!.number) as ForgeResult.Success).value
        assertWithMessage("cursor").that(discussion.commentsAfter).isNotNull()

        val later = api.discussionComments(pat, discussion.id!!, discussion.commentsAfter!!)

        assertWithMessage("%s", "later comments: $later").that(later).isInstanceOf(ForgeResult.Success::class.java)
        assertWithMessage("new ones").that((later as ForgeResult.Success).value.items.map { it.id }.intersect(discussion.comments.map { it.id }.toSet())).isEmpty()
        (discussion.comments + later.value.items).firstOrNull { it.repliesAfter != null }?.let { comment ->
            val replies = api.discussionReplies(pat, comment.id, comment.repliesAfter!!)
            assertWithMessage("%s", "later replies: $replies").that(replies).isInstanceOf(ForgeResult.Success::class.java)
        }
    }

    @Test
    fun the_authenticated_user_endpoint_still_matches() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val result = GitHubAuthApi(client, clientId = "").fetchAuthenticatedUser(pat)

        assertThat(result).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((result as ForgeResult.Success).value.login).isNotEmpty()
    }

    @Test
    fun the_notifications_endpoint_still_matches() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val result = GitHubNotificationsApi(client).threads(pat, ifModifiedSince = null, maxPages = 1)

        assertWithMessage("%s", "notifications: $result").that(result).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((result as ForgeResult.Success).value.lastModified).isNotNull()
    }

    @Test
    fun the_starred_status_query_still_works() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val linux = RepoId("torvalds", "linux")

        val result = GitHubStarApi(client).starredStatus(pat, listOf(linux))

        assertThat(result).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((result as ForgeResult.Success).value).containsKey(linux)
    }

    @Test
    fun whether_a_repository_is_starred_and_watched_is_still_one_query() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val viewer = GitHubStarApi(client).viewer(pat, RepoId("torvalds", "linux"))

        assertThat(viewer.starred).isNotNull()
        assertThat(viewer.watching).isNotNull()
    }

    @Test
    fun the_received_events_feed_still_parses() = runBlocking {
        val result = GitHubFeedApi(client).receivedEvents(publicToken, "torvalds")

        assertWithMessage("%s", "received events: $result").that(result).isInstanceOf(ForgeResult.Success::class.java)
        val page = (result as ForgeResult.Success).value
        assertThat(page.events).isNotEmpty()
        assertThat(page.nextPage).isAnyOf(null, 2)
    }

    @Test
    fun search_still_matches() = runBlocking {
        val api = GitHubSearchApi(client)
        val token = publicToken

        val repos = api.repositories(token, "repo:torvalds/linux")
        assertWithMessage("%s", "repositories: $repos").that(repos).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((repos as ForgeResult.Success).value.items.map { it.id }).contains(RepoId("torvalds", "linux"))

        val issues = api.issues(token, "repo:JetBrains/kotlin is:pr is:merged")
        assertWithMessage("%s", "issues: $issues").that(issues).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((issues as ForgeResult.Success).value.items.first().issue.state).isEqualTo(IssueState.MERGED)

        val users = api.users(token, "user:github")
        assertWithMessage("%s", "users: $users").that(users).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((users as ForgeResult.Success).value.items.single().isOrganization).isTrue()
    }

    @Test
    fun the_signed_in_person_s_star_lists_still_read() = runBlocking {
        org.junit.Assume.assumeTrue("needs LIVE_TEST_PAT", pat.isNotBlank())
        val lists = GitHubUserApi(client).starLists(pat)
        assertWithMessage("%s", "lists: $lists").that(lists).isInstanceOf(ForgeResult.Success::class.java)
        (lists as ForgeResult.Success).value.forEach { list -> assertThat(list.repos.all { it.id.forge == fr.arthurbrugiere.forgeline.core.model.ForgeInstance.GitHub }).isTrue() }
    }

    @Test
    fun a_person_s_contribution_calendar_still_reads() = runBlocking {
        org.junit.Assume.assumeTrue("needs LIVE_TEST_PAT", pat.isNotBlank())
        val contributions = GitHubUserApi(client).contributions(pat, "torvalds")
        assertWithMessage("%s", "contributions: $contributions").that(contributions).isInstanceOf(ForgeResult.Success::class.java)
        val days = (contributions as ForgeResult.Success).value.days
        assertThat(days.size).isAtLeast(360)
        assertThat(days.values.sum()).isGreaterThan(0)
    }

    @Test
    fun a_repository_s_funding_links_and_a_sponsors_listing_still_read() = runBlocking {
        org.junit.Assume.assumeTrue("needs LIVE_TEST_PAT", pat.isNotBlank())
        val funding = GitHubRepoApi(client).fundingLinks(runToken, RepoId("vuejs", "core"))
        assertWithMessage("%s", "funding: $funding").that(funding).isInstanceOf(ForgeResult.Success::class.java)
        val links = (funding as ForgeResult.Success).value
        assertThat(links.map { it.platform }).contains(fr.arthurbrugiere.forgeline.core.model.FundingPlatform.GITHUB)
        assertThat(links.all { it.url.startsWith("https://") }).isTrue()

        val profile = GitHubUserApi(client).user(pat, "sindresorhus")
        assertWithMessage("%s", "profile: $profile").that(profile).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((profile as ForgeResult.Success).value.sponsorsUrl).isEqualTo("https://github.com/sponsors/sindresorhus")
    }

    @Test
    fun first_issues_of_several_repositories_come_from_one_search() = runBlocking {
        val repos = listOf(RepoId("home-assistant", "core"), RepoId("godotengine", "godot"), RepoId("rust-lang", "rust"))
        val found = GitHubSearchApi(client).firstIssues(publicToken, repos)
        assertWithMessage("%s", "first issues: $found").that(found).isInstanceOf(ForgeResult.Success::class.java)
        val issues = (found as ForgeResult.Success).value
        assertThat(issues).isNotEmpty()
        assertThat(issues.map { it.repo }.toSet()).isNotEmpty()
        assertThat(repos).containsAtLeastElementsIn(issues.map { it.repo }.toSet())
        assertThat(issues.all { result -> result.issue.labels.any { fr.arthurbrugiere.forgeline.core.model.FirstIssueLabels.matches(it.name) } }).isTrue()
    }

    @Test
    fun a_topic_still_lists_its_repositories_most_starred_first() = runBlocking {
        val topic = GitHubSearchApi(client).topic(publicToken, "kotlin")
        assertWithMessage("%s", "topic: $topic").that(topic).isInstanceOf(ForgeResult.Success::class.java)
        val stars = (topic as ForgeResult.Success).value.items.map { it.stars }
        assertThat(stars.size).isAtLeast(10)
        assertThat(stars).isInOrder(Comparator.reverseOrder<Int>())
    }

    @Test
    fun the_starred_repositories_queries_are_still_accepted() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val started = System.currentTimeMillis()
        val activity = GitHubFeedApi(client).starredActivity(pat, java.time.Instant.now().minus(java.time.Duration.ofDays(30)))
        val took = System.currentTimeMillis() - started

        assertWithMessage("%s", "starred activity: $activity").that(activity).isInstanceOf(ForgeResult.Success::class.java)
        System.err.println("STARRED ${(activity as ForgeResult.Success).value.size} events in $took ms")
        activity.value.sortedByDescending { it.createdAt }.take(8).forEach { System.err.println("STARRED ${it.createdAt} ${it.repo.fullName} ${it.action} by ${it.actor.login}") }
    }

    @Test
    fun the_signed_in_person_s_work_still_reads() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val me = (GitHubAuthApi(client, clientId = "").fetchAuthenticatedUser(pat) as ForgeResult.Success).value

        for (kind in fr.arthurbrugiere.forgeline.core.model.WorkKind.entries) {
            val found = GitHubSearchApi(client).work(pat, me.login, kind)
            assertWithMessage("%s", "$kind: $found").that(found).isInstanceOf(ForgeResult.Success::class.java)
            val items = (found as ForgeResult.Success).value
            assertWithMessage("%s", "$kind open").that(items.all { it.issue.state == IssueState.OPEN }).isTrue()
            if (kind != fr.arthurbrugiere.forgeline.core.model.WorkKind.ASSIGNED) assertWithMessage("%s", "$kind pull requests").that(items.all { it.issue.isPullRequest }).isTrue()
        }
    }

    private fun <T> ForgeResult<T>.read(what: String): T {
        assertWithMessage("%s", "$what: $this").that(this).isInstanceOf(ForgeResult.Success::class.java)
        return (this as ForgeResult.Success).value
    }

    @Test
    fun a_pull_request_s_files_commits_and_checks_and_a_history_still_match() = runBlocking {
        val repo = RepoId("octocat", "Hello-World")
        val token = publicToken
        val pulls = GitHubPullRequestApi(client)
        val open = GitHubRepoApi(client).pullRequests(token, repo, fr.arthurbrugiere.forgeline.core.model.IssueQuery()).read("pull requests")
        assumeTrue("no open pull request to read", open.isNotEmpty())
        val (ref, files) = open.take(5).firstNotNullOfOrNull { pull ->
            val ref = fr.arthurbrugiere.forgeline.core.model.IssueRef(repo, pull.number, isPullRequest = true)
            pulls.files(token, ref).read("files of #${pull.number}").takeIf { it.files.isNotEmpty() }?.let { ref to it }
        } ?: throw AssertionError("none of #${open.take(5).map { it.number }} changes a file")
        val patched = files.files.firstOrNull { it.patch != null }
        if (patched != null) assertWithMessage("%s", "hunks of ${patched.path}").that(fr.arthurbrugiere.forgeline.core.model.parsePatch(patched.patch!!)).isNotEmpty()
        val commits = pulls.commits(token, ref).read("commits")
        assertWithMessage("commits").that(commits).isNotEmpty()
        val checks = pulls.checks(token, ref).read("checks")
        checks.firstNotNullOfOrNull { it.checkId }?.let { id ->
            assertWithMessage("%s", "report of check $id").that(pulls.checkReport(token, repo, id).read("check report").name).isNotEmpty()
        }
        if (token != null && checks.isNotEmpty()) {
            assertWithMessage("each commit's checks").that(pulls.commitChecks(token, ref).read("commit checks")).containsKey(commits.last().sha)
        }

        val history = pulls.history(token, repo, ref = null, path = null).read("history")
        assertWithMessage("history").that(history.commits).isNotEmpty()
        val commit = pulls.commit(token, repo, history.commits.first().sha).read("commit")
        assertThat(commit.commit.sha).isEqualTo(history.commits.first().sha)
        System.err.println("GITHUB #${ref.number}: ${files.files.size} files, history of ${history.commits.size}, next page ${history.nextPage}")
    }

    @Test
    fun a_repository_s_settings_still_read_signed_in() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val settings = GitHubRepoSettingsApi(client).settings(pat, RepoId("octocat", "Hello-World")).read("settings")

        assertThat(settings.defaultBranch).isEqualTo("master")
        assertWithMessage("%s", "switches: ${settings.switches}").that(settings.switches.keys)
            .containsAtLeast(fr.arthurbrugiere.forgeline.core.model.RepoSwitch.ISSUES, fr.arthurbrugiere.forgeline.core.model.RepoSwitch.WIKI)
        System.err.println("GITHUB settings: $settings")
        val pages = GitHubRepoSettingsApi(client).pages(pat, RepoId("octocat", "Hello-World"))
        System.err.println("GITHUB pages: $pages")
        assertWithMessage("%s", "pages: $pages").that(pages).isNotEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unreadable))
    }

    @Test
    fun blame_still_reads_signed_in() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val blame = GitHubPullRequestApi(client).blame(pat, RepoId("octocat", "Hello-World"), "master", "README").read("blame")

        assertWithMessage("blame").that(blame).isNotEmpty()
        assertThat(blame.first().startLine).isEqualTo(1)
    }

    @Test
    fun a_job_log_is_read_in_parts_and_its_steps_found_from_their_times() = runBlocking {
        assumeTrue("neither GITHUB_READ_TOKEN nor LIVE_TEST_PAT set", runToken.isNotBlank())
        val forgeline = RepoId("RoiArthurB", "forgeline")
        val actions = GitHubActionsApi(client)
        val job = GitHubRepoApi(client).workflowRuns(runToken, forgeline).read("runs")
            .filter { it.workflowName == "CI" && it.conclusion == RunConclusion.SUCCESS }
            .firstNotNullOf { run -> actions.jobs(runToken, forgeline, run.id).read("jobs of ${run.id}").firstOrNull { it.steps.size > 3 } }

        val opened = actions.openJobLog(runToken, forgeline, job.id)
        assertWithMessage("%s", "open: $opened").that(opened).isInstanceOf(ForgeResult.Success::class.java)
        val reader = (opened as ForgeResult.Success).value
        assertThat(reader.size).isGreaterThan(1_000L)
        val head = (reader.read(0L..99L) as ForgeResult.Success).value
        assertThat(head.bytes.size).isEqualTo(100)

        val ran = job.steps.sortedBy { it.number }.filter { it.startedAt != null && it.conclusion != RunConclusion.SKIPPED }
        val starts = (JobLogLocator(reader, LogFormat.GITHUB).locate(ran.drop(1).map { it.startedAt!! }) as ForgeResult.Success).value
        for (start in starts) {
            val line = String((reader.read(start until start + 200) as ForgeResult.Success).value.bytes).substringBefore('\n')
            assertWithMessage("%s", "step at $start: $line").that(JobLogSteps.opening(ActionsLogParser.contentOf(line), LogFormat.GITHUB)).isNotNull()
        }
    }

    @Test
    fun a_wiki_page_still_reads_from_the_wiki_s_repository() = runBlocking {
        val page = GitHubRepoApi(client).wikiPage(null, RepoId("gama-platform", "gama"), "Home")

        assertWithMessage("%s", "page: $page").that(page).isInstanceOf(ForgeResult.Success::class.java)
        assertThat((page as ForgeResult.Success).value.body).contains("GAMA")
    }

    @Test
    fun a_profile_s_and_an_organisation_s_settings_read() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val api = GitHubOwnerSettingsApi(client)
        val profile = (api.settings(pat, fr.arthurbrugiere.forgeline.core.model.Owner.Me) as ForgeResult.Success).value
        assertWithMessage("%s", "profile: $profile").that(profile.texts.keys).contains(fr.arthurbrugiere.forgeline.core.model.OwnerText.NAME)
        assertWithMessage("%s", "profile: $profile").that(profile.links).isNotNull()
        assertWithMessage("%s", "status: $profile").that(profile.status).isNotNull()

        val github = api.settings(pat, fr.arthurbrugiere.forgeline.core.model.Owner.Organization("github"))
        assertWithMessage("%s", "github: $github").that((github as ForgeResult.Success).value.texts[fr.arthurbrugiere.forgeline.core.model.OwnerText.NAME]).isEqualTo("GitHub")
        assertWithMessage("owns github").that(api.administers(pat, "github")).isNotEqualTo(ForgeResult.Success(true))
        val blocked = api.blocked(pat, fr.arthurbrugiere.forgeline.core.model.Owner.Me)
        assertWithMessage("%s", "blocked: $blocked").that(blocked is ForgeResult.Success || blocked == ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized)).isTrue()
    }

    @Test
    fun a_repository_s_forks_read_most_starred_first_and_each_names_its_parent() = runBlocking {
        val okhttp = GitHubRepoApi(client).repo(publicToken, RepoId("square", "okhttp")).read("repo").id
        val page = GitHubRepoApi(client).forks(publicToken, okhttp, 1).read("forks")

        assertWithMessage("%s", "forks: $page").that(page.repos.size).isAtLeast(10)
        assertThat(page.nextPage).isEqualTo(2)
        assertThat(page.repos.map { it.stars }).isInOrder(Comparator.reverseOrder<Int>())
        val fork = GitHubRepoApi(client).repo(publicToken, page.repos.first().id).read("fork")
        assertThat(fork.isFork).isTrue()
        assertThat(fork.parent).isEqualTo(okhttp)
    }

    @Test
    fun who_follows_someone_whom_they_follow_and_who_wrote_a_repository_read() = runBlocking {
        val users = GitHubUserApi(client)
        val followers = users.people(publicToken, "octocat", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWERS, 1).read("followers")
        assertWithMessage("%s", "followers: $followers").that(followers.people.size).isAtLeast(10)
        assertThat(followers.nextPage).isEqualTo(2)
        val following = users.people(publicToken, "octocat", fr.arthurbrugiere.forgeline.core.model.Relation.FOLLOWING, 1).read("following")
        assertWithMessage("%s", "following: $following").that(following.people).isNotEmpty()

        val okhttp = RepoId("cli", "cli")
        val contributors = users.repoPeople(publicToken, okhttp, fr.arthurbrugiere.forgeline.core.model.Relation.CONTRIBUTORS, 1).read("contributors")
        assertWithMessage("%s", "contributors: $contributors").that(contributors.people.size).isAtLeast(10)
        assertThat(contributors.people.map { it.contributions ?: 0 }.first()).isGreaterThan(100)
    }

    @Test
    fun who_starred_a_repository_is_refused_to_anyone_outside_it() = runBlocking {
        val users = GitHubUserApi(client)
        val stargazers = fr.arthurbrugiere.forgeline.core.model.Relation.STARGAZERS
        val cli = RepoId("cli", "cli")
        val signedOut = users.repoPeople(null, cli, stargazers, 1)
        val sharedLimitSpent = (signedOut as? ForgeResult.Failure)?.error is fr.arthurbrugiere.forgeline.core.forge.ForgeError.RateLimited
        if (!sharedLimitSpent) assertThat(signedOut).isEqualTo(ForgeResult.Failure(fr.arthurbrugiere.forgeline.core.forge.ForgeError.Unauthorized))
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())

        val stranger = users.repoPeople(pat, cli, stargazers, 1)
        assertWithMessage("%s", "a stranger reading cli/cli: $stranger").that(stranger).isInstanceOf(ForgeResult.Failure::class.java)
    }

    @Test
    fun a_person_s_gists_list_and_one_reads_file_by_file() = runBlocking {
        val users = GitHubUserApi(client)
        val page = users.gists(publicToken, "octocat", 1).read("gists")
        assertWithMessage("%s", "gists: $page").that(page.gists).isNotEmpty()
        assertThat(page.gists.all { it.owner.equals("octocat", ignoreCase = true) && it.fileNames.isNotEmpty() }).isTrue()

        val gist = users.gist(publicToken, page.gists.first().id).read("gist")
        assertWithMessage("%s", "gist: $gist").that(gist.files).isNotEmpty()
        assertThat(gist.files.any { it.text != null }).isTrue()
        assertThat(gist.webUrl).startsWith("https://gist.github.com/")
    }

    @Test
    fun two_tags_compare_into_commits_and_files() = runBlocking {
        val comparison = GitHubPullRequestApi(client).compare(publicToken, RepoId("cli", "cli"), "v2.40.0", "v2.40.1").read("compare")

        assertWithMessage("%s", "compare: $comparison").that(comparison.aheadBy).isGreaterThan(0)
        assertThat(comparison.behindBy).isEqualTo(0)
        assertThat(comparison.commits).isNotEmpty()
        assertThat(comparison.files.orEmpty()).isNotEmpty()
    }

    @Test
    fun how_much_a_repository_notifies_the_signed_in_person_still_reads() = runBlocking {
        assumeTrue("LIVE_TEST_PAT not set", pat.isNotBlank())
        val level = GitHubStarApi(client).watchLevel(pat, RepoId("cli", "cli"))

        assertWithMessage("%s", "watch level: $level").that(level).isInstanceOf(ForgeResult.Success::class.java)
    }

    @Test
    fun issues_and_pull_requests_still_filter_by_label_author_and_assignee() = runBlocking<Unit> {
        val api = GitHubRepoApi(client)
        val labelled = api.issues(publicToken, RepoId("cli", "cli"), IssueQuery()).read("issues").first { it.labels.isNotEmpty() && it.author != null }
        val label = labelled.labels.first().name
        val byLabel = api.issues(publicToken, RepoId("cli", "cli"), IssueQuery(label = label)).read("issues")
        assertWithMessage("%s", "issues labelled $label: $byLabel").that(byLabel).isNotEmpty()
        assertWithMessage("%s", "labels of $byLabel").that(byLabel.all { issue -> issue.labels.any { it.name.equals(label, ignoreCase = true) } }).isTrue()

        val author = labelled.author!!.login
        val byAuthor = api.issues(publicToken, RepoId("cli", "cli"), IssueQuery(open = labelled.state == fr.arthurbrugiere.forgeline.core.model.IssueState.OPEN, author = author)).read("issues")
        assertWithMessage("%s", "issues by $author: $byAuthor").that(byAuthor.map { it.number }).contains(labelled.number)
        assertWithMessage("%s", "authors of $byAuthor").that(byAuthor.all { it.author?.login.equals(author, ignoreCase = true) }).isTrue()

        val assigned = api.issues(publicToken, RepoId("cli", "cli"), IssueQuery(assignee = author))
        assertWithMessage("%s", "issues assigned to $author: $assigned").that(assigned).isInstanceOf(ForgeResult.Success::class.java)

        val closed = api.pullRequests(publicToken, RepoId("cli", "cli"), IssueQuery(open = false)).read("issues")
        val regular = closed.mapNotNull { it.author?.login }.groupingBy { it }.eachCount().maxBy { it.value }.key
        val pulls = api.pullRequests(publicToken, RepoId("cli", "cli"), IssueQuery(open = false, author = regular)).read("issues")
        assertWithMessage("%s", "pull requests by $regular: $pulls").that(pulls).isNotEmpty()
        val forSomeoneElse = pulls.filterNot { it.author?.login.equals(regular, ignoreCase = true) || it.author?.login == "Copilot" }
        assertWithMessage("%s", "pull requests by $regular, or by Copilot for them: $pulls").that(forSomeoneElse).isEmpty()
        assertThat(pulls.all { it.isPullRequest }).isTrue()
    }
}
