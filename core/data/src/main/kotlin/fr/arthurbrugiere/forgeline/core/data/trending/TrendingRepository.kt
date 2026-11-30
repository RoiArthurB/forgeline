package fr.arthurbrugiere.forgeline.core.data.trending

import fr.arthurbrugiere.forgeline.core.data.account.AccountRepository
import fr.arthurbrugiere.forgeline.core.data.account.tokenOn
import fr.arthurbrugiere.forgeline.core.data.di.Computation
import fr.arthurbrugiere.forgeline.core.data.settings.UserSettingsRepository
import fr.arthurbrugiere.forgeline.core.forge.ForgeClients
import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.TrendingRepo
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Clock
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.time.Duration.Companion.hours

data class TrendingSnapshot(
    val repos: List<TrendingRepo>,
    val fetchedAtMillis: Long?,
    val forges: List<ForgeInstance> = emptyList(),
    val unbalanced: List<TrendingRepo> = repos,
)

sealed interface RefreshResult {
    data object Refreshed : RefreshResult

    data object Fresh : RefreshResult

    data class Failed(val error: ForgeError) : RefreshResult
}

interface TrendingRepository {
    fun observe(period: TrendingPeriod): Flow<TrendingSnapshot>

    suspend fun refresh(period: TrendingPeriod, force: Boolean = false): RefreshResult

    suspend fun measure(forge: ForgeInstance): RefreshResult

    fun observeMeasuredAt(): Flow<Map<String, Long>>

    fun canMeasure(forge: ForgeInstance): Boolean
}

@Singleton
class DefaultTrendingRepository @Inject constructor(
    private val dao: TrendingDao,
    private val measurements: TrendingMeasurementDao,
    private val clients: ForgeClients,
    private val accounts: AccountRepository,
    private val clock: Clock,
    private val settings: UserSettingsRepository,
    @param:Computation private val computation: CoroutineDispatcher,
) : TrendingRepository {
    private val refreshLock = Mutex()

    private val forges: Flow<List<ForgeInstance>> = combine(accounts.accounts, settings.settings) { signedIn, settings ->
        val measured = measuredHere(signedIn.map { it.forge }, settings.measuredTrending)
        (PUBLISHED + signedIn.map { it.forge }).distinct().filter { forge ->
            if (forge in measured) clients.trendingMeter(forge) != null else clients.trending(forge) != null
        }
    }.distinctUntilChanged()

    private fun measuredHere(signedIn: List<ForgeInstance>, hosts: Set<String>) = signedIn.filter { it.host in hosts && canMeasure(it) }.toSet()

    override fun canMeasure(forge: ForgeInstance): Boolean = clients.trendingMeter(forge) != null

    private suspend fun isMeasuredHere(forge: ForgeInstance) =
        forge in measuredHere(accounts.accounts.first().map { it.forge }, settings.settings.first().measuredTrending)

    override fun observe(period: TrendingPeriod): Flow<TrendingSnapshot> =
        combine(forges, dao.observeRepos(period.name), dao.observeFetches(period.name)) { forges, repos, fetches ->
            val byForge = repos.map { it.toModel() }.groupBy { it.id.forge }
            val times = fetches.filter { fetch -> forges.any { it.host == fetch.host } }.map { it.fetchedAtMillis }
            val merged = rankByGrowth(forges.map { byForge[it].orEmpty() }, period)
            TrendingSnapshot(balanceForges(merged), times.minOrNull(), forges, merged)
        }.flowOn(computation)

    override suspend fun refresh(period: TrendingPeriod, force: Boolean): RefreshResult = refreshLock.withLock {
        val results = coroutineScope {
            forges.first().map { forge -> async { refresh(forge, period, force) } }.awaitAll()
        }
        when {
            results.any { it == RefreshResult.Refreshed } -> RefreshResult.Refreshed
            results.any { it == RefreshResult.Fresh } -> RefreshResult.Fresh
            else -> results.firstOrNull() ?: RefreshResult.Fresh
        }
    }

    private suspend fun refresh(forge: ForgeInstance, period: TrendingPeriod, force: Boolean): RefreshResult {
        if (isMeasuredHere(forge)) return RefreshResult.Fresh
        val api = clients.trending(forge) ?: return RefreshResult.Fresh
        val fetchedAt = dao.fetchedAt(forge.host, period.name)
        if (!force && fetchedAt != null && clock.millis() - fetchedAt < MAX_AGE.inWholeMilliseconds) {
            return RefreshResult.Fresh
        }
        return when (val result = api.trending(period)) {
            is ForgeResult.Failure -> RefreshResult.Failed(result.error)
            is ForgeResult.Success -> {
                if (result.value.isEmpty() && forge == ForgeInstance.GitHub) return RefreshResult.Failed(ForgeError.Http(200, "No trending repositories found"))
                dao.replace(
                    forge.host,
                    period.name,
                    result.value.mapIndexed { rank, repo -> repo.copy(id = repo.id.copy(forge = forge)).toEntity(period, rank) },
                    clock.millis(),
                )
                RefreshResult.Refreshed
            }
        }
    }

    override suspend fun measure(forge: ForgeInstance): RefreshResult {
        val meter = clients.trendingMeter(forge) ?: return RefreshResult.Failed(ForgeError.Unsupported)
        val previous = measurements.measurement(forge.host)?.state
        return when (val result = meter.measure(accounts.tokenOn(forge), previous)) {
            is ForgeResult.Failure -> RefreshResult.Failed(result.error)
            is ForgeResult.Success -> {
                val now = clock.millis()
                measurements.upsert(TrendingMeasurementEntity(forge.host, result.value.state, now))
                TrendingPeriod.entries.forEach { period ->
                    val repos = result.value.lists[period].orEmpty()
                    dao.replace(forge.host, period.name, repos.mapIndexed { rank, repo -> repo.copy(id = repo.id.copy(forge = forge)).toEntity(period, rank) }, now)
                }
                RefreshResult.Refreshed
            }
        }
    }

    override fun observeMeasuredAt(): Flow<Map<String, Long>> =
        measurements.observe().map { rows -> rows.associate { it.host to it.measuredAtMillis } }

    private companion object {
        val PUBLISHED = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab, ForgeInstance.Gitea, ForgeInstance.Tangled)

        val MAX_AGE = 1.hours
    }
}

val TrendingPeriod.minStars: Int
    get() = when (this) {
        TrendingPeriod.DAILY -> 5
        TrendingPeriod.WEEKLY -> 10
        TrendingPeriod.MONTHLY -> 20
    }

const val PER_FORGE = 10

const val MAX_ACTIVE_EXTRA = 2
const val ACTIVE_STEP = 5

fun balanceForges(page: List<TrendingRepo>): List<TrendingRepo> {
    val sizes = page.groupingBy { it.id.forge }.eachCount()
    if (sizes.size < 2) return page
    val quotas = sizes.mapValues { (_, size) -> PER_FORGE + ((size - PER_FORGE) / ACTIVE_STEP).coerceIn(0, MAX_ACTIVE_EXTRA) }
    val shown = mutableMapOf<ForgeInstance, Int>()
    return page.filter { repo ->
        val rank = shown.merge(repo.id.forge, 1, Int::plus)!!
        rank <= quotas.getValue(repo.id.forge)
    }
}

val TrendingRepo.growth: Double
    get() = periodStars.toDouble() / ((stars - periodStars).coerceAtLeast(0) + GROWTH_PRIOR)

const val GROWTH_PRIOR = 50

val TrendingPeriod.minGrowth: Double
    get() = when (this) {
        TrendingPeriod.DAILY -> 0.0025
        TrendingPeriod.WEEKLY -> 0.01
        TrendingPeriod.MONTHLY -> 0.03
    }

fun TrendingRepo.isTrending(period: TrendingPeriod): Boolean =
    id.forge.type.curatesTrending || (periodStars >= period.minStars && growth >= period.minGrowth)

fun rankByGrowth(rankings: List<List<TrendingRepo>>, period: TrendingPeriod): List<TrendingRepo> =
    rankings.flatMap { list ->
        val median = list.map { it.growth }.median().coerceAtLeast(MIN_MEDIAN_GROWTH)
        list.filter { it.isTrending(period) }.map { it to it.growth / median }
    }.sortedByDescending { (_, score) -> score }.map { (repo, _) -> repo }

const val MIN_MEDIAN_GROWTH = 0.001

private fun List<Double>.median(): Double {
    if (isEmpty()) return 0.0
    val sorted = sorted()
    val middle = size / 2
    return if (size % 2 == 1) sorted[middle] else (sorted[middle - 1] + sorted[middle]) / 2
}
