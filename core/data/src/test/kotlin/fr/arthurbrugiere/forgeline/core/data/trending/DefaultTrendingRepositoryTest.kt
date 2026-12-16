package fr.arthurbrugiere.forgeline.core.data.trending

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.data.database.ForgelineDatabase
import fr.arthurbrugiere.forgeline.core.data.database.UserStateDatabase
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.TrendingMeasurement
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.ForgeUser
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.testing.FakeAccountRepository
import fr.arthurbrugiere.forgeline.core.testing.FakeForgeClients
import fr.arthurbrugiere.forgeline.core.testing.FakeTrendingApi
import fr.arthurbrugiere.forgeline.core.testing.FakeTrendingMeter
import fr.arthurbrugiere.forgeline.core.testing.FakeUserSettingsRepository
import fr.arthurbrugiere.forgeline.core.testing.RecordingDispatcher
import fr.arthurbrugiere.forgeline.core.testing.trendingRepo
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.minutes

@RunWith(RobolectricTestRunner::class)
class DefaultTrendingRepositoryTest {
    private val database = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), ForgelineDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val state = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext(), UserStateDatabase::class.java)
        .allowMainThreadQueries()
        .build()
    private val api = FakeTrendingApi()
    private var now = Instant.parse("2026-09-26T08:00:00Z")
    private val clock = object : Clock() {
        override fun instant(): Instant = now
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId?) = this
    }
    private val clients = FakeForgeClients(trending = api)
    private val accounts = FakeAccountRepository()
    private val settings = FakeUserSettingsRepository()
    private val computation = RecordingDispatcher()
    private val repository = DefaultTrendingRepository(database.trendingDao(), state.trendingMeasurementDao(), clients, accounts, clock, settings, computation)
    private val codebergApi = FakeTrendingApi(ForgeInstance.Codeberg).also { clients.put(ForgeInstance.Codeberg, FakeForgeClients(trending = it)) }

    private val paperclip = trendingRepo("paperclipai/paperclip").copy(
        builtBy = listOf(ForgeUser("cryppadotta", null, "https://avatars.example/1")),
        languageColor = "#3178c6",
    )
    private val hindsight = trendingRepo("vectorize-io/hindsight", description = null)

    @After
    fun closeDatabase() {
        database.close()
        state.close()
    }

    @Test
    fun the_page_is_merged_off_the_thread_that_reads_it() = runTest {
        repository.observe(TrendingPeriod.DAILY).first()

        assertThat(computation.uses.get()).isGreaterThan(0)
    }

    @Test
    fun nothing_is_cached_at_first() = runTest {
        val snapshot = repository.observe(TrendingPeriod.DAILY).first()

        assertThat(snapshot.repos).isEmpty()
        assertThat(snapshot.fetchedAtMillis).isNull()
    }

    @Test
    fun refresh_caches_the_repos_in_rank_order_with_every_field() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip, hindsight))

        assertThat(repository.refresh(TrendingPeriod.DAILY)).isEqualTo(RefreshResult.Refreshed)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos).containsExactly(paperclip, hindsight).inOrder()
        assertThat(snapshot.fetchedAtMillis).isEqualTo(now.toEpochMilli())
    }

    @Test
    fun periods_are_cached_separately() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        api.results[TrendingPeriod.WEEKLY] = ForgeResult.Success(listOf(hindsight))

        repository.refresh(TrendingPeriod.DAILY)
        repository.refresh(TrendingPeriod.WEEKLY)

        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(paperclip)
        assertThat(repository.observe(TrendingPeriod.WEEKLY).first().repos).containsExactly(hindsight)
    }

    @Test
    fun a_recent_cache_is_not_refetched_unless_forced() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        repository.refresh(TrendingPeriod.DAILY)
        now = now.plusSeconds(30.minutes.inWholeSeconds)

        assertThat(repository.refresh(TrendingPeriod.DAILY)).isEqualTo(RefreshResult.Fresh)
        assertThat(repository.refresh(TrendingPeriod.DAILY, force = true)).isEqualTo(RefreshResult.Refreshed)
        assertThat(api.calls).hasSize(2)
    }

    @Test
    fun a_cache_older_than_an_hour_is_refetched() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        repository.refresh(TrendingPeriod.DAILY)
        now = now.plusSeconds(61.minutes.inWholeSeconds)

        assertThat(repository.refresh(TrendingPeriod.DAILY)).isEqualTo(RefreshResult.Refreshed)
    }

    @Test
    fun a_new_ranking_fully_replaces_the_old_one() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip, hindsight))
        repository.refresh(TrendingPeriod.DAILY)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(hindsight))

        repository.refresh(TrendingPeriod.DAILY, force = true)

        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(hindsight)
    }

    @Test
    fun a_failed_refresh_keeps_the_cache() = runTest {
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Failure(ForgeError.Network)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        repository.refresh(TrendingPeriod.DAILY)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Failure(ForgeError.Network)

        assertThat(repository.refresh(TrendingPeriod.DAILY, force = true)).isEqualTo(RefreshResult.Failed(ForgeError.Network))
        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(paperclip)
    }

    @Test
    fun an_empty_ranking_never_wipes_the_cache() = runTest {
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Failure(ForgeError.Network)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        repository.refresh(TrendingPeriod.DAILY)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(emptyList())

        val result = repository.refresh(TrendingPeriod.DAILY, force = true)

        assertThat(result).isInstanceOf(RefreshResult.Failed::class.java)
        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(paperclip)
    }

    private suspend fun signInToCodeberg() = accounts.signIn(ForgeInstance.Codeberg, ForgeUser("me", null, null), "token")

    @Test
    fun codeberg_and_gitlab_published_lists_join_without_an_account() = runTest {
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg)
        val gitlabApi = FakeTrendingApi(ForgeInstance.GitLab).also { clients.put(ForgeInstance.GitLab, FakeForgeClients(trending = it)) }
        val tool = trendingRepo("group/sub/tool", forge = ForgeInstance.GitLab)
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(zig))
        gitlabApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(tool))
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))

        repository.refresh(TrendingPeriod.DAILY)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos).containsExactly(paperclip, zig, tool).inOrder()
        assertThat(snapshot.forges).containsExactly(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab).inOrder()
    }

    @Test
    fun a_language_shows_github_s_own_page_of_it_and_the_other_forges_narrowed_to_it() = runTest {
        val ripgrep = trendingRepo("BurntSushi/ripgrep").copy(language = "Rust")
        val helix = trendingRepo("helix-editor/helix").copy(language = "Rust")
        val forgejoRs = trendingRepo("forgejo/runner-rs", forge = ForgeInstance.Codeberg).copy(language = "rust")
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg).copy(language = "Zig")
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        api.byLanguage[TrendingPeriod.DAILY to "Rust"] = ForgeResult.Success(listOf(ripgrep, helix))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(forgejoRs, zig))

        assertThat(repository.refresh(TrendingPeriod.DAILY, language = "Rust")).isEqualTo(RefreshResult.Refreshed)

        val rust = repository.observe(TrendingPeriod.DAILY, "Rust").first()
        assertThat(rust.unbalanced.map { it.id.fullName }).containsExactly("BurntSushi/ripgrep", "helix-editor/helix", "forgejo/runner-rs")
        assertThat(api.languageCalls).containsExactly(TrendingPeriod.DAILY to "Rust")
        assertThat(api.calls).isEmpty()
        assertThat(codebergApi.calls).containsExactly(TrendingPeriod.DAILY)
        assertThat(repository.observe(TrendingPeriod.DAILY).first().unbalanced.map { it.id.fullName }).containsExactly("ziglang/zig", "forgejo/runner-rs")
    }

    @Test
    fun the_languages_offered_are_those_in_every_forges_full_list() = runTest {
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg).copy(language = "Zig")
        val shell = trendingRepo("a/dots").copy(language = "Shell")
        val noLanguage = trendingRepo("a/notes").copy(language = null)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(shell, paperclip, noLanguage))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(zig))

        repository.refresh(TrendingPeriod.DAILY)

        assertThat(repository.observe(TrendingPeriod.DAILY, "Zig").first().languages).containsExactly("Kotlin", "Shell", "Zig").inOrder()
    }

    @Test
    fun a_language_page_is_cached_apart_and_kept_even_when_empty() = runTest {
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        repository.refresh(TrendingPeriod.DAILY)

        assertThat(repository.refresh(TrendingPeriod.DAILY, language = "Nix")).isEqualTo(RefreshResult.Refreshed)
        assertThat(repository.refresh(TrendingPeriod.DAILY, language = "Nix")).isEqualTo(RefreshResult.Fresh)

        val nix = repository.observe(TrendingPeriod.DAILY, "Nix").first()
        assertThat(nix.repos).isEmpty()
        assertThat(nix.fetchedAtMillis).isNotNull()
        assertThat(api.languageCalls).containsExactly(TrendingPeriod.DAILY to "Nix")
        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(paperclip)
    }

    @Test
    fun gitea_com_s_published_list_joins_without_an_account() = runTest {
        val giteaApi = FakeTrendingApi(ForgeInstance.Gitea).also { clients.put(ForgeInstance.Gitea, FakeForgeClients(trending = it)) }
        val cli = trendingRepo("gitea/cli", forge = ForgeInstance.Gitea)
        giteaApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(cli))
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))

        repository.refresh(TrendingPeriod.DAILY)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos).contains(cli)
        assertThat(snapshot.forges).contains(ForgeInstance.Gitea)
    }

    @Test
    fun a_codeberg_account_mixes_codeberg_in_by_growth_against_its_forge() = runTest {
        signInToCodeberg()
        val gh1 = trendingRepo("a/gh1", stars = 20_000, periodStars = 1_800)
        val gh2 = trendingRepo("a/gh2", stars = 60_000, periodStars = 1_200)
        val gh3 = trendingRepo("a/gh3", stars = 30_000, periodStars = 150)
        val cb1 = trendingRepo("b/cb1", stars = 1_000, periodStars = 12, forge = ForgeInstance.Codeberg)
        val zig = trendingRepo("ziglang/zig", stars = 7_000, periodStars = 9, forge = ForgeInstance.Codeberg)
        val cb3 = trendingRepo("b/cb3", stars = 300, periodStars = 5, forge = ForgeInstance.Codeberg)
        val cb4 = trendingRepo("b/cb4", stars = 2_000, periodStars = 6, forge = ForgeInstance.Codeberg)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(gh1, gh2, gh3))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(cb1, zig, cb4, cb3))

        assertThat(repository.refresh(TrendingPeriod.DAILY)).isEqualTo(RefreshResult.Refreshed)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos).containsExactly(gh1, cb3, cb1, gh2, cb4, gh3).inOrder()
        assertThat(snapshot.forges).containsExactly(ForgeInstance.GitHub, ForgeInstance.Codeberg).inOrder()
    }

    @Test
    fun repositories_under_the_periods_floor_stay_off_the_page() = runTest {
        val big = trendingRepo("b/big", periodStars = 14, forge = ForgeInstance.Codeberg)
        val floor = trendingRepo("b/floor", periodStars = TrendingPeriod.DAILY.minStars, forge = ForgeInstance.Codeberg)
        val lone = trendingRepo("b/lone", periodStars = 2, forge = ForgeInstance.Codeberg)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(big, floor, lone))
        codebergApi.results[TrendingPeriod.WEEKLY] = ForgeResult.Success(listOf(big, floor))

        repository.refresh(TrendingPeriod.DAILY)
        repository.refresh(TrendingPeriod.WEEKLY)

        val daily = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(daily.repos).containsAtLeast(big, floor)
        assertThat(daily.repos).doesNotContain(lone)
        assertThat(daily.unbalanced).doesNotContain(lone)
        assertThat(repository.observe(TrendingPeriod.WEEKLY).first().repos.filter { it.id.forge == ForgeInstance.Codeberg }).containsExactly(big)
    }

    @Test
    fun tangled_s_own_pick_is_shown_whole_whatever_stars_it_gained() = runTest {
        val tangledApi = FakeTrendingApi(ForgeInstance.Tangled).also { clients.put(ForgeInstance.Tangled, FakeForgeClients(trending = it)) }
        val picked = listOf(12, 3, 1, 0, 0).mapIndexed { i, stars -> trendingRepo("t/pick$i", periodStars = stars, forge = ForgeInstance.Tangled) }
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        tangledApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(picked)

        repository.refresh(TrendingPeriod.DAILY)

        val daily = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(daily.repos.filter { it.id.forge == ForgeInstance.Tangled }).containsExactlyElementsIn(picked).inOrder()
        assertThat(daily.unbalanced.filter { it.id.forge == ForgeInstance.Tangled }).containsExactlyElementsIn(picked).inOrder()
    }

    @Test
    fun the_mixed_page_is_shared_out_between_forges_and_keeps_every_list_whole_aside() = runTest {
        val gitHub = (1..25).map { trendingRepo("a/gh$it", periodStars = 3000 - it * 100) }
        val codeberg = (1..8).map { trendingRepo("b/cb$it", periodStars = 20 - it, forge = ForgeInstance.Codeberg) }
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(gitHub)
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(codeberg)

        repository.refresh(TrendingPeriod.DAILY)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos.count { it.id.forge == ForgeInstance.GitHub }).isEqualTo(PER_FORGE + MAX_ACTIVE_EXTRA)
        assertThat(snapshot.repos.count { it.id.forge == ForgeInstance.Codeberg }).isEqualTo(8)
        assertThat(snapshot.unbalanced.filter { it.id.forge == ForgeInstance.GitHub }).isEqualTo(gitHub)
    }

    @Test
    fun one_forge_failing_keeps_the_other_and_the_page_doesnt_fail() = runTest {
        signInToCodeberg()
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Failure(ForgeError.Http(404, null))

        assertThat(repository.refresh(TrendingPeriod.DAILY)).isEqualTo(RefreshResult.Refreshed)
        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).containsExactly(paperclip)

        api.results[TrendingPeriod.DAILY] = ForgeResult.Failure(ForgeError.Network)
        assertThat(repository.refresh(TrendingPeriod.DAILY, force = true)).isInstanceOf(RefreshResult.Failed::class.java)
    }

    @Test
    fun each_forges_rows_are_kept_apart() = runTest {
        signInToCodeberg()
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg)
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(zig))
        repository.refresh(TrendingPeriod.DAILY)
        now = now.plusSeconds(30.minutes.inWholeSeconds)

        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(trendingRepo("paperclipai/paperclip", forge = ForgeInstance.Codeberg)))
        repository.refresh(TrendingPeriod.DAILY, force = true)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.repos.map { it.id.key }).containsExactly("github.com/paperclipai/paperclip", "codeberg.org/paperclipai/paperclip")
        assertThat(snapshot.fetchedAtMillis).isEqualTo(now.toEpochMilli())
    }

    @Test
    fun signing_out_of_codeberg_while_measuring_it_goes_back_to_the_published_list() = runTest {
        val account = signInToCodeberg()
        clients.put(ForgeInstance.Codeberg, FakeForgeClients(trending = codebergApi, trendingMeter = FakeTrendingMeter()))
        settings.setTrendingMeasured(ForgeInstance.Codeberg.host, true)
        val zig = trendingRepo("ziglang/zig", forge = ForgeInstance.Codeberg)
        codebergApi.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(zig))
        repository.refresh(TrendingPeriod.DAILY)
        assertThat(codebergApi.calls).isEmpty()

        accounts.signOut(account.id)
        repository.refresh(TrendingPeriod.DAILY)

        assertThat(codebergApi.calls).isNotEmpty()
        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).contains(zig)
    }

    private val selfHosted = ForgeInstance(ForgeType.FORGEJO, "git.example.org")
    private val meter = FakeTrendingMeter().also { clients.put(selfHosted, FakeForgeClients(trending = null, trendingMeter = it)) }

    @Test
    fun a_server_measured_on_the_phone_joins_the_page_with_what_it_measured() = runTest {
        accounts.signIn(selfHosted, ForgeUser("me", null, null), "t-home")
        val tool = trendingRepo("team/tool", periodStars = 5, forge = selfHosted)
        meter.next = ForgeResult.Success(TrendingMeasurement("day-1", mapOf(TrendingPeriod.DAILY to listOf(tool))))
        api.results[TrendingPeriod.DAILY] = ForgeResult.Success(listOf(paperclip))
        assertThat(repository.observe(TrendingPeriod.DAILY).first().forges).containsExactly(ForgeInstance.GitHub, ForgeInstance.Codeberg)

        settings.setTrendingMeasured(selfHosted.host, true)
        assertThat(repository.measure(selfHosted)).isEqualTo(RefreshResult.Refreshed)
        repository.refresh(TrendingPeriod.DAILY)

        val snapshot = repository.observe(TrendingPeriod.DAILY).first()
        assertThat(snapshot.forges).containsExactly(ForgeInstance.GitHub, ForgeInstance.Codeberg, selfHosted).inOrder()
        assertThat(snapshot.repos).containsExactly(paperclip, tool)
        assertThat(meter.calls.single()).isEqualTo("t-home" to null)
        assertThat(repository.observeMeasuredAt().first()).containsExactly(selfHosted.host, now.toEpochMilli())
    }

    @Test
    fun asking_to_measure_a_forge_that_can_t_be_keeps_its_published_list() = runTest {
        val tangled = ForgeInstance(ForgeType.TANGLED, "tangled.org")
        clients.put(tangled, FakeForgeClients(trending = FakeTrendingApi(), trendingMeter = null))
        accounts.signIn(tangled, ForgeUser("me", null, null), "t")
        assertThat(repository.canMeasure(tangled)).isFalse()
        assertThat(repository.canMeasure(selfHosted)).isTrue()

        settings.setTrendingMeasured(tangled.host, true)

        assertThat(repository.observe(TrendingPeriod.DAILY).first().forges).contains(tangled)
    }

    @Test
    fun each_measurement_is_handed_the_history_the_last_one_kept() = runTest {
        accounts.signIn(selfHosted, ForgeUser("me", null, null), "t")
        settings.setTrendingMeasured(selfHosted.host, true)
        meter.next = ForgeResult.Success(TrendingMeasurement("day-1", emptyMap()))
        repository.measure(selfHosted)
        meter.next = ForgeResult.Success(TrendingMeasurement("day-2", emptyMap()))

        repository.measure(selfHosted)

        assertThat(meter.calls.map { it.second }).containsExactly(null, "day-1").inOrder()
    }

    @Test
    fun a_failed_measurement_keeps_the_history_and_the_lists() = runTest {
        accounts.signIn(selfHosted, ForgeUser("me", null, null), "t")
        settings.setTrendingMeasured(selfHosted.host, true)
        val tool = trendingRepo("team/tool", forge = selfHosted)
        meter.next = ForgeResult.Success(TrendingMeasurement("day-1", mapOf(TrendingPeriod.DAILY to listOf(tool))))
        repository.measure(selfHosted)
        meter.next = ForgeResult.Failure(ForgeError.Network)

        assertThat(repository.measure(selfHosted)).isEqualTo(RefreshResult.Failed(ForgeError.Network))

        assertThat(repository.observe(TrendingPeriod.DAILY).first().repos).contains(tool)
        meter.next = ForgeResult.Success(TrendingMeasurement("day-2", emptyMap()))
        repository.measure(selfHosted)
        assertThat(meter.calls.last().second).isEqualTo("day-1")
    }

    @Test
    fun codeberg_measured_on_the_phone_no_longer_reads_the_published_list() = runTest {
        signInToCodeberg()
        val codebergMeter = FakeTrendingMeter()
        clients.put(ForgeInstance.Codeberg, FakeForgeClients(trending = codebergApi, trendingMeter = codebergMeter))
        settings.setTrendingMeasured(ForgeInstance.Codeberg.host, true)

        repository.refresh(TrendingPeriod.DAILY, force = true)

        assertThat(codebergApi.calls).isEmpty()
        assertThat(repository.observe(TrendingPeriod.DAILY).first().forges).contains(ForgeInstance.Codeberg)
    }
}
