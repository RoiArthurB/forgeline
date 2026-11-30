package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.TrendingPeriod
import fr.arthurbrugiere.forgeline.core.model.TrendingRepo

interface TrendingMeter {
    suspend fun measure(token: String?, previousState: String?): ForgeResult<TrendingMeasurement>
}

data class TrendingMeasurement(val state: String, val lists: Map<TrendingPeriod, List<TrendingRepo>>)
