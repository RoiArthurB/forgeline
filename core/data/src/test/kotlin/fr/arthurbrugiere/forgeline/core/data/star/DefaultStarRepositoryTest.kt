package fr.arthurbrugiere.forgeline.core.data.star

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.RepoViewer
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.NewRepo
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.WatchLevel
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeStarApi
import kotlinx.coroutines.test.runTest
import org.junit.Test

class DefaultStarRepositoryTest {
    private val accounts = FakeAccountRepository()
    private val api = FakeStarApi()
    private val repository = DefaultStarRepository(accounts, FakeForgeClients(stars = api))
    private val repo = RepoId("paperclipai", "paperclip")

    private suspend fun signIn() = accounts.signIn(ForgeInstance.GitHub, ForgeUser("octocat", null, null), "ghp_token")

    @Test
    fun signed_out_nothing_is_known_as_starred_and_nothing_is_called() = runTest {
        assertThat(repository.starredStatus(listOf(repo))).isEmpty()
        assertThat(repository.setStarred(repo, true)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.tokensSeen).isEmpty()
    }

    @Test
    fun a_repositorys_page_hears_whether_it_is_starred_and_watched() = runTest {
        assertThat(repository.viewer(repo)).isEqualTo(RepoViewer(starred = null, watching = null))
        assertThat(api.tokensSeen).isEmpty()

        signIn()
        api.starred += repo
        assertThat(repository.viewer(repo)).isEqualTo(RepoViewer(starred = true, watching = false))

        api.failure = ForgeError.Network
        assertThat(repository.viewer(repo)).isEqualTo(RepoViewer(starred = null, watching = null))
    }

    @Test
    fun signed_in_uses_the_active_account_token() = runTest {
        signIn()
        api.starred += repo

        assertThat(repository.starredStatus(listOf(repo))).containsExactly(repo, true)
        assertThat(repository.setStarred(repo, false)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(api.starred).isEmpty()
        assertThat(api.tokensSeen.distinct()).containsExactly("ghp_token")
    }

    @Test
    fun a_failed_status_lookup_means_unknown_rather_than_unstarred() = runTest {
        signIn()
        api.failure = ForgeError.Network

        assertThat(repository.starredStatus(listOf(repo))).isEmpty()
    }

    @Test
    fun each_forge_answers_for_its_own_repositories() = runTest {
        signIn()
        val cb = RepoId("forgejo", "forgejo", ForgeInstance.Codeberg)
        val codeberg = FakeStarApi()
        val repository = DefaultStarRepository(accounts, FakeForgeClients(stars = api).apply { put(ForgeInstance.Codeberg, FakeForgeClients(stars = codeberg)) })

        val status = repository.starredStatus(listOf(repo, cb))

        assertThat(status.keys).doesNotContain(cb)
        assertThat(codeberg.tokensSeen).isEmpty()
    }

    @Test
    fun signed_out_nothing_is_watched_or_forked_and_nothing_is_called() = runTest {
        assertThat(repository.isWatching(repo)).isNull()
        assertThat(repository.setWatching(repo, true)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(repository.fork(repo)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.tokensSeen).isEmpty()
    }

    @Test
    fun watching_is_read_and_set_with_the_account_s_token() = runTest {
        signIn()

        assertThat(repository.isWatching(repo)).isFalse()
        assertThat(repository.setWatching(repo, true)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(repository.isWatching(repo)).isTrue()
        assertThat(api.tokensSeen.distinct()).containsExactly("ghp_token")
    }

    @Test
    fun a_forge_that_can_t_say_what_is_watched_leaves_it_unknown() = runTest {
        signIn()
        api.failure = ForgeError.Unsupported

        assertThat(repository.isWatching(repo)).isNull()
    }

    @Test
    fun a_fork_says_where_it_is() = runTest {
        signIn()
        api.forkedTo = RepoId("octocat", "paperclip")

        assertThat(repository.fork(repo)).isEqualTo(ForgeResult.Success(RepoId("octocat", "paperclip")))
    }

    @Test
    fun a_new_repository_is_made_with_the_forge_s_token_and_needs_a_sign_in() = runTest {
        val repo = NewRepo("notes", isPrivate = true)
        assertThat(repository.createRepo(ForgeInstance.GitHub, repo)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(api.tokensSeen).isEmpty()

        signIn()

        assertThat(repository.createRepo(ForgeInstance.GitHub, repo)).isEqualTo(ForgeResult.Success(RepoId("me", "notes", ForgeInstance.GitHub)))
        assertThat(api.created).containsExactly(repo)
        assertThat(api.tokensSeen).containsExactly("ghp_token")
    }

    @Test
    fun the_watch_levels_offered_are_the_forge_s_own() {
        val levelled = FakeStarApi(listOf(WatchLevel.WATCHING, WatchLevel.PARTICIPATING, WatchLevel.IGNORING))
        val clients = FakeForgeClients(stars = levelled).apply { put(ForgeInstance.Codeberg, FakeForgeClients(stars = FakeStarApi())) }
        val repository = DefaultStarRepository(accounts, clients)

        assertThat(repository.watchLevels(ForgeInstance.GitHub)).containsExactly(WatchLevel.WATCHING, WatchLevel.PARTICIPATING, WatchLevel.IGNORING).inOrder()
        assertThat(repository.watchLevels(ForgeInstance.Codeberg)).isEmpty()
    }

    @Test
    fun signed_out_no_watch_level_is_set_and_nothing_is_called() = runTest {
        val levelled = FakeStarApi(listOf(WatchLevel.WATCHING, WatchLevel.IGNORING))
        val repository = DefaultStarRepository(accounts, FakeForgeClients(stars = levelled))

        assertThat(repository.setWatchLevel(repo, WatchLevel.IGNORING)).isEqualTo(ForgeResult.Failure(ForgeError.Unauthorized))
        assertThat(levelled.levels).isEmpty()
        assertThat(levelled.tokensSeen).isEmpty()
    }

    @Test
    fun a_watch_level_is_set_with_the_account_s_token_and_read_back_on_the_page() = runTest {
        val levelled = FakeStarApi(listOf(WatchLevel.WATCHING, WatchLevel.PARTICIPATING, WatchLevel.IGNORING))
        val repository = DefaultStarRepository(accounts, FakeForgeClients(stars = levelled))
        signIn()

        assertThat(repository.setWatchLevel(repo, WatchLevel.IGNORING)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(repository.viewer(repo)).isEqualTo(RepoViewer(starred = false, watching = false, watchLevel = WatchLevel.IGNORING))

        assertThat(repository.setWatchLevel(repo, WatchLevel.WATCHING)).isEqualTo(ForgeResult.Success(Unit))
        assertThat(repository.viewer(repo)).isEqualTo(RepoViewer(starred = false, watching = true, watchLevel = WatchLevel.WATCHING))
        assertThat(levelled.tokensSeen.distinct()).containsExactly("ghp_token")
    }

    @Test
    fun a_failed_watch_level_change_is_passed_on() = runTest {
        val levelled = FakeStarApi(listOf(WatchLevel.WATCHING)).apply { failure = ForgeError.Http(403, "Forbidden") }
        signIn()

        val result = DefaultStarRepository(accounts, FakeForgeClients(stars = levelled)).setWatchLevel(repo, WatchLevel.WATCHING)

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Http(403, "Forbidden")))
    }
}
