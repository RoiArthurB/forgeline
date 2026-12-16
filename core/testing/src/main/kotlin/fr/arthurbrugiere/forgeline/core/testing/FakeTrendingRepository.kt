package fr.arthurbrugiere.forgeline.core.testing

import fr.arthurbrugiere.forgeline.core.data.trending.RefreshResult
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingRepository
import fr.arthurbrugiere.forgeline.core.data.trending.TrendingSnapshot
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

class FakeTrendingRepository : TrendingRepository {
    val snapshots = TrendingPeriod.entries.associateWith { MutableStateFlow(TrendingSnapshot(emptyList(), null)) }
    val byLanguage = mutableMapOf<Pair<TrendingPeriod, String>, MutableStateFlow<TrendingSnapshot>>()
    val refreshes = mutableListOf<Pair<TrendingPeriod, Boolean>>()
    val languageRefreshes = mutableListOf<String?>()
    var nextResult: RefreshResult = RefreshResult.Refreshed

    override fun observe(period: TrendingPeriod, language: String?): Flow<TrendingSnapshot> =
        if (language == null) snapshots.getValue(period) else byLanguage.getOrPut(period to language) { MutableStateFlow(TrendingSnapshot(emptyList(), null)) }

    override suspend fun refresh(period: TrendingPeriod, force: Boolean, language: String?): RefreshResult {
        refreshes += period to force
        languageRefreshes += language
        return nextResult
    }

    val measured = mutableListOf<ForgeInstance>()
    var measureResult: RefreshResult = RefreshResult.Refreshed
    val measuredAt = kotlinx.coroutines.flow.MutableStateFlow<Map<String, Long>>(emptyMap())

    override suspend fun measure(forge: ForgeInstance): RefreshResult {
        measured += forge
        return measureResult
    }

    override fun observeMeasuredAt(): Flow<Map<String, Long>> = measuredAt

    var measurable: (ForgeInstance) -> Boolean = { it.type != fr.arthurbrugiere.forgeline.core.model.ForgeType.GITHUB }

    override fun canMeasure(forge: ForgeInstance): Boolean = measurable(forge)
}
