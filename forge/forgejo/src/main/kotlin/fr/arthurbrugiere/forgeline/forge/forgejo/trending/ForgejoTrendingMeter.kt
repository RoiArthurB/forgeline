package fr.arthurbrugiere.forgeline.forge.forgejo.trending

import fr.arthurbrugiere.forgeline.core.forge.ForgeError
import fr.arthurbrugiere.forgeline.core.forge.ForgeResult
import fr.arthurbrugiere.forgeline.core.forge.TrendingMeasurement
import fr.arthurbrugiere.forgeline.core.forge.TrendingMeter
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.forge.common.isUnreadableAnswer
import io.ktor.client.HttpClient
import kotlinx.coroutines.CancellationException
import java.io.IOException
import java.time.Clock

class ForgejoTrendingMeter(
    private val http: HttpClient,
    private val forge: ForgeInstance,
    private val clock: Clock = Clock.systemUTC(),
    private val topPages: Int = if (forge == ForgeInstance.Codeberg) ForgejoTrendingCrawler.TOP_PAGES else SELF_HOSTED_PAGES,
    private val retryDelayMillis: Long = 10_000,
) : TrendingMeter {
    override suspend fun measure(token: String?, previousState: String?): ForgeResult<TrendingMeasurement> = try {
        val previous = previousState?.let { runCatching { json.decodeFromString<TrendingState>(it) }.getOrNull() } ?: TrendingState()
        val crawl = ForgejoTrendingCrawler(http, forge, token, topPages, clock = clock, retryDelayMillis = retryDelayMillis).crawl()
        val state = previous.record(crawl)
        val file = state.lists(crawl)
        val lists = TrendingPeriod.entries.associateWith { period -> file.list(period).map { it.toModel(forge) } }
        ForgeResult.Success(TrendingMeasurement(json.encodeToString(state), lists))
    } catch (e: CancellationException) {
        throw e
    } catch (e: IOException) {
        ForgeResult.Failure(ForgeError.Network)
    } catch (e: Exception) {
        if (e.isUnreadableAnswer()) ForgeResult.Failure(ForgeError.Unreadable) else throw e
    }

    private companion object {
        const val SELF_HOSTED_PAGES = 20
    }
}
