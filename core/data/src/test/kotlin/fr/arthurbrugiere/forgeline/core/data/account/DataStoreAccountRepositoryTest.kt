package fr.arthurbrugiere.forgeline.core.data.account

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import app.cash.turbine.test
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.OAuthTokens
import fr.arthurbrugiere.forgeline.core.model.Account
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

@OptIn(ExperimentalCoroutinesApi::class)
class DataStoreAccountRepositoryTest {
    @get:Rule
    val tmp = TemporaryFolder()

    private var now = 1_000_000L
    private val clock = object : Clock() {
        override fun instant(): Instant = Instant.ofEpochMilli(now)
        override fun getZone(): ZoneId = ZoneOffset.UTC
        override fun withZone(zone: ZoneId?) = this
    }
    private val refreshes = mutableListOf<String>()
    private var refreshAnswer: ForgeResult<OAuthTokens> = ForgeResult.Success(OAuthTokens("at-2", "rt-2", 3600))
    private val refresher = TokenRefresher { forge, refreshToken ->
        refreshes += "${forge.host}:$refreshToken"
        refreshAnswer
    }

    private val octocat = ForgeUser(login = "octocat", name = "The Octocat", avatarUrl = "https://example.com/a.png")

    private fun TestScope.dataStore(): DataStore<Preferences> =
        PreferenceDataStoreFactory.create(scope = backgroundScope) {
            tmp.newFile("accounts.preferences_pb").also { it.delete() }
        }

    @Test
    fun starts_signed_out() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)

        assertThat(repository.activeAccount.first()).isNull()
    }

    @Test
    fun sign_in_activates_the_account_and_keeps_its_token() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)

        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_secret")

        assertThat(account).isEqualTo(Account("github:github.com:octocat", ForgeInstance.GitHub, octocat))
        assertThat(repository.activeAccount.first()).isEqualTo(account)
        assertThat(repository.token(account.id)).isEqualTo("ghp_secret")
    }

    @Test
    fun choosing_who_acts_leaves_the_active_account_as_it_is() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val work = repository.signIn(ForgeInstance.GitHub, ForgeUser("work", null, null), "ghp_work")
        val mine = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_mine")

        repository.actAs(work.id)

        assertThat(repository.activeAccount.first()).isEqualTo(mine)
    }

    @Test
    fun the_account_chosen_to_act_on_a_forge_is_kept_one_a_forge() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val work = repository.signIn(ForgeInstance.GitHub, ForgeUser("work", null, null), "ghp_work")
        val mine = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_mine")
        val codeberg = repository.signIn(ForgeInstance.Codeberg, octocat, "cb")

        assertThat(repository.acting.first()).containsExactly(mine.id, codeberg.id)

        repository.actAs(work.id)
        assertThat(repository.acting.first()).containsExactly(work.id, codeberg.id)
        assertThat(repository.accountOn(ForgeInstance.GitHub)).isEqualTo(work)

        repository.signOut(work.id)
        assertThat(repository.acting.first()).containsExactly(codeberg.id)
        assertThat(repository.accountOn(ForgeInstance.GitHub)).isEqualTo(mine)
    }

    private class CountingCipher : TokenCipher {
        var decryptions = 0

        override fun encrypt(plaintext: String) = ReversingCipher.encrypt(plaintext)

        override fun decrypt(ciphertext: String): String {
            decryptions++
            return ReversingCipher.decrypt(ciphertext)
        }
    }

    @Test
    fun a_token_is_decrypted_once_not_for_every_request() = runTest {
        val cipher = CountingCipher()
        val repository = DataStoreAccountRepository(dataStore(), cipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_secret")

        repeat(5) { assertThat(repository.token(account.id)).isEqualTo("ghp_secret") }

        assertThat(cipher.decryptions).isAtMost(1)
    }

    @Test
    fun signing_in_again_reads_the_new_token_not_the_one_remembered() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), CountingCipher(), refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_old")
        repository.token(account.id)

        repository.signIn(ForgeInstance.GitHub, octocat, "ghp_new")

        assertThat(repository.token(account.id)).isEqualTo("ghp_new")
    }

    @Test
    fun a_signed_out_account_s_token_is_no_longer_remembered() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), CountingCipher(), refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_secret")
        repository.token(account.id)

        repository.signOut(account.id)

        assertThat(repository.token(account.id)).isNull()
        assertThat(repository.rememberedTokens).isEqualTo(0)
    }

    @Test
    fun tokens_are_stored_encrypted() = runTest {
        val store = dataStore()
        DataStoreAccountRepository(store, ReversingCipher, refresher, clock, backgroundScope).signIn(ForgeInstance.GitHub, octocat, "ghp_secret")

        val raw = store.data.first().asMap().values.joinToString()
        assertThat(raw).doesNotContain("ghp_secret")
        assertThat(raw).contains("terces_phg")
    }

    @Test
    fun signing_in_again_updates_the_account_instead_of_duplicating_it() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        repository.signIn(ForgeInstance.GitHub, octocat, "old")

        val renamed = octocat.copy(name = "Mona")
        val account = repository.signIn(ForgeInstance.GitHub, renamed, "new")

        assertThat(repository.accounts.first()).containsExactly(account)
        assertThat(account.user.name).isEqualTo("Mona")
        assertThat(repository.token(account.id)).isEqualTo("new")
    }

    @Test
    fun sign_out_forgets_the_account_and_its_token() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_secret")

        repository.activeAccount.test {
            assertThat(awaitItem()).isEqualTo(account)
            repository.signOut(account.id)
            assertThat(awaitItem()).isNull()
        }
        assertThat(repository.token(account.id)).isNull()
    }

    @Test
    fun signing_out_the_active_account_falls_back_to_another_one() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val first = repository.signIn(ForgeInstance.GitHub, octocat, "a")
        val second = repository.signIn(ForgeInstance.GitHub, ForgeUser("hubot", null, null), "b")

        repository.signOut(second.id)

        assertThat(repository.activeAccount.first()).isEqualTo(first)
    }

    @Test
    fun an_undecryptable_token_reads_as_missing() = runTest {
        val store = dataStore()
        val account = DataStoreAccountRepository(store, ReversingCipher, refresher, clock, backgroundScope).signIn(ForgeInstance.GitHub, octocat, "x")

        val repository = DataStoreAccountRepository(store, BrokenCipher, refresher, clock, backgroundScope)

        assertThat(repository.token(account.id)).isNull()
    }

    private object ReversingCipher : TokenCipher {
        override fun encrypt(plaintext: String) = plaintext.reversed()

        override fun decrypt(ciphertext: String) = ciphertext.reversed()
    }

    private object BrokenCipher : TokenCipher {
        override fun encrypt(plaintext: String) = error("no key")

        override fun decrypt(ciphertext: String) = throw java.security.GeneralSecurityException("key invalidated")
    }

    @Test
    fun an_expiring_token_is_refreshed_once_and_kept() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now + 3_600_000)

        assertThat(repository.token(account.id)).isEqualTo("at-1")
        assertThat(refreshes).isEmpty()

        now += 3_600_000 - 30_000
        assertThat(repository.token(account.id)).isEqualTo("at-2")
        assertThat(repository.token(account.id)).isEqualTo("at-2")
        assertThat(refreshes).containsExactly("codeberg.org:rt-1")

        now += 3_600_000
        refreshAnswer = ForgeResult.Success(OAuthTokens("at-3", null, 3600))
        assertThat(repository.token(account.id)).isEqualTo("at-3")
        assertThat(refreshes.last()).isEqualTo("codeberg.org:rt-2")
    }

    @Test
    fun a_token_that_never_expires_is_never_refreshed() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_1")

        now += 365L * 24 * 3_600_000
        assertThat(repository.token(account.id)).isEqualTo("ghp_1")
        assertThat(refreshes).isEmpty()
    }

    @Test
    fun a_failed_refresh_hands_back_the_old_token() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)
        refreshAnswer = ForgeResult.Failure(ForgeError.Network)

        assertThat(repository.token(account.id)).isEqualTo("at-1")
    }

    @Test
    fun a_caller_that_goes_away_while_the_forge_renews_the_token_doesnt_lose_what_it_answers() = runTest {
        val answered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = TokenRefresher { forge, refreshToken ->
            refreshes += "${forge.host}:$refreshToken"
            answered.await()
            refreshAnswer
        }
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, slow, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)
        val caller = launch { repository.token(account.id) }
        runCurrent()

        caller.cancel()
        answered.complete(Unit)
        advanceUntilIdle()

        assertThat(repository.token(account.id)).isEqualTo("at-2")
        assertThat(refreshes).containsExactly("codeberg.org:rt-1")
    }

    @Test
    fun calls_arriving_together_share_one_refresh() = runTest {
        val answered = kotlinx.coroutines.CompletableDeferred<Unit>()
        val slow = TokenRefresher { forge, refreshToken ->
            refreshes += "${forge.host}:$refreshToken"
            answered.await()
            refreshAnswer
        }
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, slow, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)

        val tokens = (1..6).map { async { repository.token(account.id) } }
        runCurrent()
        answered.complete(Unit)
        advanceUntilIdle()

        assertThat(tokens.map { it.await() }).containsExactly("at-2", "at-2", "at-2", "at-2", "at-2", "at-2")
        assertThat(refreshes).containsExactly("codeberg.org:rt-1")
    }

    @Test
    fun a_refresh_token_the_forge_refuses_ends_the_sign_in() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)
        assertThat(repository.signInEnded.first()).isEmpty()
        refreshAnswer = ForgeResult.Failure(ForgeError.Http(400, "token was already used"))

        assertThat(repository.token(account.id)).isEqualTo("at-1")

        assertThat(repository.signInEnded.first()).containsExactly(account.id)
    }

    @Test
    fun a_forge_that_cannot_be_reached_or_is_busy_does_not_end_the_sign_in() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)

        listOf(ForgeError.Network, ForgeError.RateLimited(null), ForgeError.Http(503, "busy"), ForgeError.Unreadable).forEach { error ->
            refreshAnswer = ForgeResult.Failure(error)
            repository.token(account.id)
        }

        assertThat(repository.signInEnded.first()).isEmpty()
    }

    @Test
    fun an_expired_token_with_nothing_to_renew_it_has_ended_but_not_one_about_to_expire() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", expiresAtMillis = now + 30_000)

        assertThat(repository.token(account.id)).isEqualTo("at-1")
        assertThat(repository.signInEnded.first()).isEmpty()

        now += 60_000
        assertThat(repository.token(account.id)).isEqualTo("at-1")
        assertThat(repository.signInEnded.first()).containsExactly(account.id)
        assertThat(refreshes).isEmpty()
    }

    @Test
    fun signing_in_again_or_a_renewal_that_works_or_signing_out_clears_it() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now)
        refreshAnswer = ForgeResult.Failure(ForgeError.Http(400, "token was already used"))
        repository.token(account.id)
        assertThat(repository.signInEnded.first()).containsExactly(account.id)

        repository.signIn(ForgeInstance.Codeberg, octocat, "at-9", refreshToken = "rt-9", expiresAtMillis = now + 3_600_000)
        assertThat(repository.signInEnded.first()).isEmpty()

        now += 3_600_000
        repository.token(account.id)
        assertThat(repository.signInEnded.first()).containsExactly(account.id)
        refreshAnswer = ForgeResult.Success(OAuthTokens("at-2", "rt-2", 3600))
        assertThat(repository.token(account.id)).isEqualTo("at-2")
        assertThat(repository.signInEnded.first()).isEmpty()

        refreshAnswer = ForgeResult.Failure(ForgeError.Http(401, "no"))
        now += 3_600_000
        repository.token(account.id)
        assertThat(repository.signInEnded.first()).containsExactly(account.id)
        repository.signOut(account.id)
        assertThat(repository.signInEnded.first()).isEmpty()
    }

    @Test
    fun a_token_that_cannot_be_read_on_this_device_ends_the_sign_in_instead_of_failing_silently() = runTest {
        val store = dataStore()
        val account = DataStoreAccountRepository(store, ReversingCipher, refresher, clock, backgroundScope)
            .signIn(ForgeInstance.GitHub, octocat, "ghp_secret")
        val repository = DataStoreAccountRepository(store, BrokenCipher, refresher, clock, backgroundScope)
        assertThat(repository.signInEnded.first()).isEmpty()

        assertThat(repository.token(account.id)).isNull()

        assertThat(repository.signInEnded.first()).containsExactly(account.id)
    }

    @Test
    fun a_token_that_is_read_fine_ends_nothing() = runTest {
        val repository = DataStoreAccountRepository(dataStore(), ReversingCipher, refresher, clock, backgroundScope)
        val account = repository.signIn(ForgeInstance.GitHub, octocat, "ghp_secret")

        assertThat(repository.token(account.id)).isEqualTo("ghp_secret")

        assertThat(repository.signInEnded.first()).isEmpty()
    }

    @Test
    fun a_keystore_that_breaks_while_reading_a_token_ends_the_sign_in_rather_than_the_app() = runTest {
        val store = dataStore()
        val account = DataStoreAccountRepository(store, ReversingCipher, refresher, clock, backgroundScope).signIn(ForgeInstance.GitHub, octocat, "tok")
        for (broken in listOf(java.security.ProviderException("Keystore operation failed"), IndexOutOfBoundsException("short"))) {
            val repository = DataStoreAccountRepository(
                store,
                object : TokenCipher {
                    override fun encrypt(plaintext: String) = plaintext

                    override fun decrypt(ciphertext: String) = throw broken
                },
                refresher, clock, backgroundScope,
            )

            assertThat(repository.token(account.id)).isNull()
        }
    }

    @Test
    fun a_renewed_token_the_keystore_can_t_keep_is_used_all_the_same() = runTest {
        val store = dataStore()
        val account = DataStoreAccountRepository(store, ReversingCipher, refresher, clock, backgroundScope)
            .signIn(ForgeInstance.Codeberg, octocat, "at-1", refreshToken = "rt-1", expiresAtMillis = now + 1_000)
        val repository = DataStoreAccountRepository(
            store,
            object : TokenCipher {
                override fun encrypt(plaintext: String) = throw java.security.ProviderException("Keystore")

                override fun decrypt(ciphertext: String) = ciphertext.reversed()
            },
            refresher, clock, backgroundScope,
        )

        assertThat(repository.token(account.id)).isEqualTo("at-2")
    }
}
