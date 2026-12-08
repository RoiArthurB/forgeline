package fr.arthurbrugiere.forgeline.core.data.repo

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.database.ForgelineDatabase
import fr.arthurbrugiere.forgeline.core.data.issue.DefaultIssueRepository
import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoApi
import fr.arthurbrugiere.forgeline.core.model.ConversationFilter
import fr.arthurbrugiere.forgeline.core.model.FileEdit
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.IssueQuery
import fr.arthurbrugiere.forgeline.core.model.Readme
import fr.arthurbrugiere.forgeline.core.model.RepoAccess
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.RepoRights
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeIssueApi
import fr.arthurbrugiere.forgeline.core.testing.FakePullRequestApi
import fr.arthurbrugiere.forgeline.core.testing.FakeRepoApi
import fr.arthurbrugiere.forgeline.core.testing.Rendezvous
import fr.arthurbrugiere.forgeline.core.testing.issueSummary
import fr.arthurbrugiere.forgeline.core.testing.repoDetails
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@RunWith(RobolectricTestRunner::class)
class DefaultRepoRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ForgelineDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val api = FakeRepoApi()
    private val accounts = FakeAccountRepository()
    private var now = Instant.parse("2026-09-26T08:00:00Z")
    private val clock = object : Clock() {
        override fun instant(): Instant = now
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
    }
    private val repository = DefaultRepoRepository(database.repoDao(), FakeForgeClients(repos = api), accounts, clock)

    private val id = RepoId("octo", "repo")
    private val readme = Readme("README.md", "# Hello")

    @After
    fun closeDatabase() = database.close()

    @Test
    fun nothing_is_known_before_the_first_refresh() = runTest {
        val snapshot = repository.observe(id).first()

        assertThat(snapshot.details).isNull()
        assertThat(snapshot.fetchedAtMillis).isNull()
    }

    @Test
    fun refresh_caches_details_and_readme() = runTest {
        api.details[id] = repoDetails("octo/repo")
        api.readmes[id] = readme

        assertThat(repository.refresh(id)).isEqualTo(RefreshResult.Refreshed)

        val snapshot = repository.observe(id).first()
        assertThat(snapshot.details).isEqualTo(repoDetails("octo/repo"))
        assertThat(snapshot.readme).isEqualTo(readme)
        assertThat(snapshot.fetchedAtMillis).isEqualTo(now.toEpochMilli())
    }

    @Test
    fun only_the_repositories_opened_last_are_kept() = runTest {
        val opened = (1..DefaultRepoRepository.STORED_REPOS + 3).map { RepoId("octo", "repo$it") }
        opened.forEach { repo ->
            api.details[repo] = repoDetails(repo.fullName)
            now = now.plusSeconds(1)
            repository.refresh(repo)
        }

        assertThat(opened.take(3).map { repository.observe(it).first().details }).containsExactly(null, null, null)
        assertThat(repository.observe(opened[3]).first().details).isNotNull()
        assertThat(repository.observe(opened.last()).first().details).isNotNull()
    }

    @Test
    fun a_repo_without_readme_is_remembered_as_such() = runTest {
        api.details[id] = repoDetails("octo/repo")
        api.readmes[id] = null

        repository.refresh(id)

        val snapshot = repository.observe(id).first()
        assertThat(snapshot.readme).isNull()
        assertThat(snapshot.details).isNotNull()
    }

    @Test
    fun a_renamed_repo_is_followed_by_its_canonical_name() = runTest {
        val moved = RepoId("newowner", "repo")
        api.details[id] = repoDetails("newowner/repo")
        api.readmes[moved] = readme

        repository.refresh(id)

        assertThat(api.calls).containsAtLeast("repo:octo/repo", "readme:newowner/repo")
        assertThat(api.calls.last()).isEqualTo("readme:newowner/repo")
        assertThat(repository.observe(id).first().readme).isEqualTo(readme)
    }

    @Test
    fun a_recent_cache_is_not_refetched_unless_forced() = runTest {
        api.details[id] = repoDetails("octo/repo")
        repository.refresh(id)
        now = now.plusSeconds(10 * 60)

        assertThat(repository.refresh(id)).isEqualTo(RefreshResult.Fresh)
        assertThat(repository.refresh(id, force = true)).isEqualTo(RefreshResult.Refreshed)
    }

    @Test
    fun a_failed_refresh_keeps_the_cache() = runTest {
        api.details[id] = repoDetails("octo/repo")
        api.readmes[id] = readme
        repository.refresh(id)
        api.failure = ForgeError.Network

        assertThat(repository.refresh(id, force = true)).isEqualTo(RefreshResult.Failed(ForgeError.Network))
        assertThat(repository.observe(id).first().readme).isEqualTo(readme)
    }

    @Test
    fun signed_in_calls_use_the_token_and_signed_out_calls_are_anonymous() = runTest {
        api.details[id] = repoDetails("octo/repo")
        repository.refresh(id, force = true)
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        repository.refresh(id, force = true)

        assertThat(api.tokens.first()).isNull()
        assertThat(api.tokens.last()).isEqualTo("ghp_token")
    }

    @Test
    fun a_file_is_committed_only_when_signed_in_and_the_commit_is_announced() = runTest {
        val change = FileEdit("README.md", "main", "hello", "Fix")
        assertThat(repository.commitFile(id, change)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.calls).isEmpty()

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        val announced = async(start = CoroutineStart.UNDISPATCHED) { repository.fileCommits.first() }
        val result = repository.commitFile(id, change)

        assertThat(result).isEqualTo(ForgeResult.Success(Unit))
        assertThat(api.calls).containsExactly("commitFile:octo/repo:README.md@main")
        assertThat(api.tokens).containsExactly("ghp_token")
        assertThat(announced.await()).isEqualTo(id to change)
    }

    @Test
    fun a_refused_commit_is_not_announced() = runTest {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        api.failure = ForgeError.Http(409, "Conflict")
        val announced = async(start = CoroutineStart.UNDISPATCHED) { withTimeoutOrNull(1_000) { repository.fileCommits.first() } }

        assertThat(repository.commitFile(id, FileEdit("README.md", "main", "hello", "Fix"))).isEqualTo(ForgeResult.Failure(ForgeError.Http(409, "Conflict")))
        assertThat(announced.await()).isNull()
    }

    @Test
    fun closed_lists_searches_and_pinned_issues_pass_through_to_the_forge() = runTest {
        val closed = issueSummary(3, "Old crash", state = fr.arthurbrugiere.forgeline.core.model.IssueState.CLOSED)
        api.issues = listOf(issueSummary(1, "Crash on start"), issueSummary(2, "Slow list"), closed)
        api.pinned = listOf(issueSummary(2, "Slow list"))

        assertThat(repository.issues(id, IssueQuery(open = false))).isEqualTo(ForgeResult.Success(listOf(closed)))
        assertThat(repository.issues(id, IssueQuery(text = "crash"))).isEqualTo(ForgeResult.Success(listOf(issueSummary(1, "Crash on start"))))
        repository.pullRequests(id, IssueQuery(open = false, text = "fix"))
        assertThat(repository.pinnedIssues(id)).isEqualTo(ForgeResult.Success(listOf(issueSummary(2, "Slow list"))))

        assertThat(api.calls).containsAtLeast("issues:octo/repo closed", "issues:octo/repo \"crash\"", "pulls:octo/repo closed \"fix\"", "pinned:octo/repo").inOrder()
    }

    private fun release(tag: String, prerelease: Boolean = false) = fr.arthurbrugiere.forgeline.core.model.Release(tag, null, "Notes of $tag", null, prerelease, null)

    @Test
    fun a_release_seen_in_its_list_opens_without_asking_the_forge() = runTest {
        api.releases = listOf(release("v2").copy(isLatest = true), release("v1"))
        assertThat(repository.cachedRelease(id, "v2")).isNull()

        repository.releases(id)

        assertThat(repository.cachedRelease(id, "v2")).isEqualTo(release("v2").copy(isLatest = true))
        assertThat(repository.cachedRelease(id, "v1")).isEqualTo(release("v1"))
        assertThat(repository.cachedRelease(id, "v0")).isNull()
        assertThat(api.calls.none { it.startsWith("release:") }).isTrue()
    }

    @Test
    fun a_release_loaded_alone_keeps_what_only_the_list_knew_of_it() = runTest {
        api.releases = listOf(release("v2").copy(isLatest = true), release("v1"))
        repository.releases(id)

        val reloaded = (repository.release(id, "v2") as ForgeResult.Success).value

        assertThat(reloaded.isLatest).isTrue()
        assertThat((repository.release(id, "v1") as ForgeResult.Success).value.isLatest).isFalse()
        assertThat(api.calls).containsAtLeast("release:octo/repo@v2", "release:octo/repo@v1")
    }

    @Test
    fun a_release_takes_reactions_only_signed_in_where_its_forge_has_them() = runTest {
        api.releaseReactions = listOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART)

        assertThat(repository.releaseReactions(ForgeInstance.GitHub)).isEmpty()
        assertThat(repository.toggleReleaseReaction(id, "v1", fr.arthurbrugiere.forgeline.core.model.Reaction.HEART)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.calls.none { it.startsWith("react:") }).isTrue()

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "gh_token")
        assertThat(repository.releaseReactions(ForgeInstance.GitHub)).containsExactly(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART)
    }

    @Test
    fun a_release_is_published_only_signed_in_and_with_the_account_s_token() = runTest {
        val draft = fr.arthurbrugiere.forgeline.core.model.ReleaseDraft("v3", "main", "Three")

        assertThat(repository.createRelease(id, draft)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.calls.none { it.startsWith("createRelease:") }).isTrue()

        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "gh_token")

        val changed = backgroundScope.async(start = kotlinx.coroutines.CoroutineStart.UNDISPATCHED) { repository.releasesChanged.first() }

        assertThat(repository.createRelease(id, draft)).isEqualTo(ForgeResult.Success("v3"))
        assertThat(api.calls).contains("createRelease:octo/repo@v3<-main")
        assertThat(api.tokens.last()).isEqualTo("gh_token")
        assertThat(changed.await()).isEqualTo(id)
    }

    @Test
    fun an_edited_release_is_kept_as_edited_and_a_deleted_one_forgotten() = runTest {
        api.releases = listOf(release("v2"), release("v1"))
        repository.releases(id)
        assertThat(repository.updateRelease(id, fr.arthurbrugiere.forgeline.core.model.ReleaseDraft("v2", "", "Two", "New notes", isPrerelease = true)))
            .isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "gh_token")

        assertThat(repository.updateRelease(id, fr.arthurbrugiere.forgeline.core.model.ReleaseDraft("v2", "", "Two", "New notes", isPrerelease = true))).isEqualTo(ForgeResult.Success(Unit))
        assertThat(repository.deleteRelease(id, "v1")).isEqualTo(ForgeResult.Success(Unit))

        assertThat(api.calls).containsAtLeast("updateRelease:octo/repo@v2:Two:true", "deleteRelease:octo/repo@v1").inOrder()
        val edited = repository.cachedRelease(id, "v2")
        assertThat(edited?.name).isEqualTo("Two")
        assertThat(edited?.body).isEqualTo("New notes")
        assertThat(edited?.isPrerelease).isTrue()
        assertThat(repository.cachedRelease(id, "v1")).isNull()
    }

    @Test
    fun a_reaction_given_to_a_release_is_kept_with_it_for_when_it_opens_again() = runTest {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "gh_token")
        api.releases = listOf(release("v2"), release("v1"))
        repository.releases(id)
        api.releaseReactionCounts = mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART to 3)

        val counts = repository.toggleReleaseReaction(id, "v2", fr.arthurbrugiere.forgeline.core.model.Reaction.HEART)

        assertThat(counts).isEqualTo(ForgeResult.Success(mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART to 3)))
        assertThat(api.calls).contains("react:octo/repo@v2:HEART")
        assertThat(api.tokens.last()).isEqualTo("gh_token")
        assertThat(repository.cachedRelease(id, "v2")?.reactions).isEqualTo(mapOf(fr.arthurbrugiere.forgeline.core.model.Reaction.HEART to 3))
        assertThat(repository.cachedRelease(id, "v1")?.reactions).isEmpty()
    }

    @Test
    fun a_release_never_listed_is_asked_of_the_forge_then_kept() = runTest {
        api.releases = listOf(release("v1"))

        assertThat(repository.release(id, "v1")).isEqualTo(ForgeResult.Success(release("v1")))
        assertThat(repository.cachedRelease(id, "v1")).isEqualTo(release("v1"))
        assertThat(repository.release(id, "nope")).isEqualTo(ForgeResult.Failure(ForgeError.Http(404, "Not Found")))
    }

    @Test
    fun forks_are_asked_of_the_forge_with_the_account_s_token() = runTest {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        val fork = fr.arthurbrugiere.forgeline.core.model.RepoSummary(RepoId("ana", "repo"), null, null, 3, 0, true, null)
        api.forks = listOf(fork)

        val page = repository.forks(id, 2)

        assertThat(page).isEqualTo(ForgeResult.Success(fr.arthurbrugiere.forgeline.core.model.RepoPage(listOf(fork), null)))
        assertThat(api.calls).contains("forks:octo/repo:2")
        assertThat(api.tokens.last()).isEqualTo("ghp_token")
    }

    @Test
    fun lists_pass_through_to_the_forge() = runTest {
        api.issues = emptyList()

        assertThat(repository.issues(id)).isEqualTo(ForgeResult.Success(emptyList<Any>()))
        repository.pullRequests(id)
        repository.releases(id)
        repository.workflowRuns(id)
        repository.contents(id, "src", "main")
        repository.fileText(id, "src/a.kt", "main")

        assertThat(api.calls).containsExactly(
            "issues:octo/repo", "pulls:octo/repo", "releases:octo/repo", "runs:octo/repo",
            "contents:octo/repo:src@main", "file:octo/repo:src/a.kt@main",
        ).inOrder()
    }

    @Test
    fun a_codeberg_repository_is_read_from_codeberg_with_its_account() = runTest {
        val cb = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val codeberg = FakeRepoApi().apply { details[cb] = repoDetails("forgejo/forgejo").copy(id = cb) }
        val clients = FakeForgeClients(repos = api).apply { put(ForgeInstance.Codeberg, FakeForgeClients(repos = codeberg)) }
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "gh_token")
        accounts.signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "cb_token")
        val repository = DefaultRepoRepository(database.repoDao(), clients, accounts, clock)

        repository.refresh(cb, force = true)

        assertThat(codeberg.calls.first()).isEqualTo("repo:forgejo/forgejo")
        assertThat(codeberg.tokens.first()).isEqualTo("cb_token")
        assertThat(api.calls).isEmpty()
        assertThat(repository.observe(cb).first().details?.id).isEqualTo(cb)
        assertThat(repository.observe(RepoId("forgejo", "forgejo")).first().details).isNull()
    }

    @Test
    fun a_repository_with_its_issues_switched_off_is_remembered_as_such() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(hasIssues = false)

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.hasIssues).isFalse()
    }

    @Test
    fun a_repository_with_its_ci_switched_off_is_remembered_as_such() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(hasActions = false)

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.hasActions).isFalse()
    }

    @Test
    fun a_repository_its_forge_cannot_list_conversations_or_releases_of_is_remembered_as_such() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(listsConversations = false, listsReleases = false)

        repository.refresh(id)

        val details = repository.observe(id).first().details
        assertThat(details?.listsConversations).isFalse()
        assertThat(details?.listsReleases).isFalse()
    }

    @Test
    fun a_fork_remembers_what_it_was_forked_from_and_a_mirror_what_it_copies() = runTest {
        val fork = RepoId("someone", "repo")
        api.details[fork] = repoDetails("someone/repo").copy(isFork = true, parent = id, mirrorOf = "https://codeberg.org/octo/repo")

        repository.refresh(fork)

        val details = repository.observe(fork).first().details
        assertThat(details?.parent).isEqualTo(id)
        assertThat(details?.mirrorOf).isEqualTo("https://codeberg.org/octo/repo")
    }

    @Test
    fun a_repository_cached_before_forks_named_their_parent_opens_without_one() = runTest {
        api.details[id] = repoDetails("octo/repo")

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.parent).isNull()
    }

    @Test
    fun a_repositorys_details_and_readme_are_asked_together() = runTest {
        api.details[id] = repoDetails("octo/repo")
        api.readmes[id] = readme
        val together = Rendezvous(2)
        val meeting = object : RepoApi by api {
            override suspend fun repoAndRights(token: String?, id: RepoId) = together.arrive("repo").let { api.repoAndRights(token, id) }
            override suspend fun readme(token: String?, id: RepoId, ref: String?) = together.arrive("readme").let { api.readme(token, id, ref) }
        }
        val repository = DefaultRepoRepository(database.repoDao(), FakeForgeClients(repos = meeting), accounts, clock)

        assertThat(repository.refresh(id)).isEqualTo(RefreshResult.Refreshed)
        assertThat(repository.observe(id).first().readme).isEqualTo(readme)
    }

    @Test
    fun lists_are_remembered_for_the_session_once_the_forge_has_answered() = runTest {
        api.issues = listOf(issueSummary(1, "Bug"))
        api.releases = listOf(release("v1"))
        assertThat(repository.rememberedIssues(id)).isNull()

        repository.issues(id)
        repository.pullRequests(id)
        repository.releases(id)
        repository.contents(id, "", "main")

        assertThat(repository.rememberedIssues(id)).containsExactly(issueSummary(1, "Bug"))
        assertThat(repository.rememberedPullRequests(id)).isEmpty()
        assertThat(repository.rememberedReleases(id)).hasSize(1)
        assertThat(repository.rememberedContents(id, "", "main")).isEmpty()
        assertThat(repository.rememberedIssues(id, IssueQuery(open = false))).isNull()
        assertThat(repository.rememberedContents(id, "docs", "main")).isNull()
        assertThat(repository.rememberedContents(id, "", "dev")).isNull()
        assertThat(repository.rememberedIssues(RepoId("octo", "other"))).isNull()
    }

    @Test
    fun a_list_that_failed_is_not_remembered_and_leaves_what_was() = runTest {
        api.issues = listOf(issueSummary(1, "Bug"))
        repository.issues(id)
        api.failure = ForgeError.Network

        repository.issues(id)
        repository.pullRequests(id)

        assertThat(repository.rememberedIssues(id)).containsExactly(issueSummary(1, "Bug"))
        assertThat(repository.rememberedPullRequests(id)).isNull()
    }

    @Test
    fun what_one_account_listed_is_not_shown_to_another() = runTest {
        val account = accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "one")
        api.issues = listOf(issueSummary(1, "Private bug"))
        repository.issues(id)

        accounts.signOut(account.id)
        repository.releases(id)

        assertThat(repository.rememberedIssues(id)).isNull()
    }

    @Test
    fun how_many_issues_and_pull_requests_are_open_is_kept_with_a_repository() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(openIssues = 12, openPulls = 3)

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.openIssues).isEqualTo(12)
        assertThat(repository.observe(id).first().details?.openPulls).isEqualTo(3)
    }

    @Test
    fun whether_a_repository_holds_discussions_and_a_wiki_is_kept_with_it() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(hasDiscussions = true, hasWiki = true)

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.hasDiscussions).isTrue()
        assertThat(repository.observe(id).first().details?.hasWiki).isTrue()
    }

    @Test
    fun a_repository_nothing_was_pushed_to_is_kept_as_such() = runTest {
        api.details[id] = repoDetails("octo/repo").copy(isEmpty = true)

        repository.refresh(id)

        assertThat(repository.observe(id).first().details?.isEmpty).isTrue()
    }

    @Test
    fun what_a_list_said_of_a_discussion_is_remembered_to_head_its_page() = runTest {
        val listed = fr.arthurbrugiere.forgeline.core.testing.discussionSummary(7, "How do I page?")
        api.discussionPages[null] = fr.arthurbrugiere.forgeline.core.model.DiscussionPage(listOf(listed), next = "c1")
        assertThat(repository.rememberedDiscussion(id, 7)).isNull()

        val page = (repository.discussions(id) as ForgeResult.Success).value

        assertThat(page.next).isEqualTo("c1")
        assertThat(repository.rememberedDiscussion(id, 7)).isEqualTo(listed)
        assertThat(repository.rememberedDiscussion(id, 8)).isNull()
    }

    @Test
    fun a_discussion_read_is_remembered_as_it_was_read() = runTest {
        val read = fr.arthurbrugiere.forgeline.core.testing.discussionSummary(7, "How do I page?", comments = 3)
        api.discussions[7] = fr.arthurbrugiere.forgeline.core.model.Discussion(read, "Body", emptyList())

        repository.discussion(id, 7)

        assertThat(repository.rememberedDiscussion(id, 7)).isEqualTo(read)
    }

    @Test
    fun a_discussion_read_ahead_is_kept_for_its_page_and_not_read_again_while_it_is_as_new_as_its_thread() = runTest {
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        api.discussions[7] = fr.arthurbrugiere.forgeline.core.model.Discussion(fr.arthurbrugiere.forgeline.core.testing.discussionSummary(7, "How do I page?"), "Body", emptyList())
        assertThat(repository.cachedDiscussion(id, 7)).isNull()

        assertThat(repository.prefetchDiscussion(id, 7, now.minusSeconds(60))).isTrue()
        assertThat(repository.cachedDiscussion(id, 7)?.body).isEqualTo("Body")
        val reads = api.calls.count { it.startsWith("discussion:") }
        assertThat(repository.prefetchDiscussion(id, 7, now.minusSeconds(120))).isTrue()
        assertThat(api.calls.count { it.startsWith("discussion:") }).isEqualTo(reads)
        now = now.plusSeconds(600)
        assertThat(repository.prefetchDiscussion(id, 7, now.minusSeconds(60))).isTrue()
        assertThat(api.calls.count { it.startsWith("discussion:") }).isEqualTo(reads + 1)
    }

    @Test
    fun signed_out_nothing_is_read_ahead() = runTest {
        api.discussions[7] = fr.arthurbrugiere.forgeline.core.model.Discussion(fr.arthurbrugiere.forgeline.core.testing.discussionSummary(7, "How do I page?"), "Body", emptyList())

        assertThat(repository.prefetchDiscussion(id, 7, now)).isFalse()
        assertThat(repository.cachedDiscussion(id, 7)).isNull()
    }

    @Test
    fun what_the_account_may_do_comes_with_the_details_and_is_not_asked_again() = runTest {
        val issueApi = FakeIssueApi()
        val rights = RepoRightsCache()
        val clients = FakeForgeClients(repos = api, issues = issueApi)
        val repository = DefaultRepoRepository(database.repoDao(), clients, accounts, clock, rights)
        val conversations = DefaultIssueRepository(clients, accounts, database.conversationDao(), clock, rights)
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        api.details[id] = repoDetails("octo/repo")
        api.rights[id] = RepoRights(RepoAccess.ADMIN)

        repository.refresh(id)

        assertThat(conversations.access(id)).isEqualTo(RepoAccess.ADMIN)
        assertThat(api.calls.filter { it.startsWith("repo:") }).containsExactly("repo:octo/repo")
        assertThat(issueApi.calls).isEmpty()
    }

    @Test
    fun signed_out_nothing_is_remembered_for_an_account() = runTest {
        val issueApi = FakeIssueApi()
        val rights = RepoRightsCache()
        val clients = FakeForgeClients(repos = api, issues = issueApi)
        val repository = DefaultRepoRepository(database.repoDao(), clients, accounts, clock, rights)
        api.details[id] = repoDetails("octo/repo")
        api.rights[id] = RepoRights(RepoAccess.ADMIN)

        repository.refresh(id)
        accounts.signIn(ForgeInstance.GitHub, ForgeUser("me", null, null), "ghp_token")
        issueApi.access[id] = RepoAccess.WRITE

        assertThat(DefaultIssueRepository(clients, accounts, database.conversationDao(), clock, rights).access(id)).isEqualTo(RepoAccess.WRITE)
        assertThat(issueApi.calls).containsExactly("access:octo/repo")
    }

    @Test
    fun the_filters_offered_are_the_forge_s_own() {
        api.conversationFilters = ConversationFilter.entries.toSet()
        val clients = FakeForgeClients(repos = api).apply { put(ForgeInstance.SourceHut, FakeForgeClients(repos = FakeRepoApi())) }
        val repository = DefaultRepoRepository(database.repoDao(), clients, accounts, clock)

        assertThat(repository.conversationFilters(ForgeInstance.GitHub)).containsExactlyElementsIn(ConversationFilter.entries)
        assertThat(repository.conversationFilters(ForgeInstance.SourceHut)).isEmpty()
    }

    @Test
    fun a_filtered_list_is_asked_with_its_filters_and_remembered_apart_from_the_whole_list() = runTest {
        api.issues = listOf(issueSummary(1, "Bug"))
        repository.issues(id)
        api.issues = listOf(issueSummary(2, "Crash"))

        val filtered = IssueQuery(label = "bug", author = "octocat", assignee = "hubot")
        assertThat(repository.issues(id, filtered)).isEqualTo(ForgeResult.Success(listOf(issueSummary(2, "Crash"))))
        repository.pullRequests(id, IssueQuery(author = "octocat"))

        assertThat(api.calls).containsAtLeast("issues:octo/repo label:bug author:octocat assignee:hubot", "pulls:octo/repo author:octocat").inOrder()
        assertThat(repository.rememberedIssues(id)).containsExactly(issueSummary(1, "Bug"))
        assertThat(repository.rememberedIssues(id, filtered)).containsExactly(issueSummary(2, "Crash"))
        assertThat(repository.rememberedIssues(id, IssueQuery(label = "bug"))).isNull()
        assertThat(repository.rememberedPullRequests(id)).isNull()
    }

    @Test
    fun a_forge_whose_history_has_no_paths_keeps_history_at_the_root_only() {
        val clients = FakeForgeClients(repos = api).apply {
            put(ForgeInstance.SourceHut, FakeForgeClients(repos = FakeRepoApi(), pulls = FakePullRequestApi(historiesPaths = false)))
        }
        val repository = DefaultRepoRepository(database.repoDao(), clients, accounts, clock)

        assertThat(repository.hasHistory(ForgeInstance.GitHub)).isTrue()
        assertThat(repository.hasPathHistory(ForgeInstance.GitHub)).isTrue()
        assertThat(repository.hasHistory(ForgeInstance.SourceHut)).isTrue()
        assertThat(repository.hasPathHistory(ForgeInstance.SourceHut)).isFalse()
    }

    @Test
    fun funding_comes_from_the_forge_when_it_says_so() = runTest {
        val sponsor = fr.arthurbrugiere.forgeline.core.model.FundingLink(fr.arthurbrugiere.forgeline.core.model.FundingPlatform.GITHUB, "https://github.com/sponsors/octo")
        api.fundingLinks = ForgeResult.Success(listOf(sponsor))
        api.files[id to ".github/FUNDING.yml"] = "liberapay: octo"

        assertThat(repository.funding(id, "main")).containsExactly(sponsor)
        assertThat(api.calls.filter { it.startsWith("file:") }).isEmpty()
    }

    @Test
    fun otherwise_funding_is_read_from_the_first_funding_file_that_names_someone() = runTest {
        api.files[id to ".github/FUNDING.yml"] = "# nothing yet"
        api.files[id to "FUNDING.yml"] = "liberapay: octo\ncustom: https://example.org/give"
        api.files[id to "docs/FUNDING.yml"] = "patreon: never-read"

        val links = repository.funding(id, "trunk")

        assertThat(links.map { it.url }).containsExactly("https://liberapay.com/octo", "https://example.org/give").inOrder()
        assertThat(api.calls.filter { it.startsWith("file:") }).containsExactly("file:octo/repo:.github/FUNDING.yml@trunk", "file:octo/repo:FUNDING.yml@trunk").inOrder()
    }

    @Test
    fun no_funding_file_means_no_links() = runTest {
        assertThat(repository.funding(id, "main")).isEmpty()
        api.failure = fr.arthurbrugiere.forgeline.core.forge.ForgeError.Http(404, "missing")
        assertThat(repository.funding(id, "main")).isEmpty()
    }
}
