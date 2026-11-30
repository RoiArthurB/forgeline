package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.LogPart

class JobLogReader(
    val size: Long,
    private val fetch: suspend (LongRange) -> ForgeResult<LogPart>,
) {
    suspend fun read(range: LongRange): ForgeResult<LogPart> {
        if (range.isEmpty() || range.first >= size) return ForgeResult.Success(LogPart(ByteArray(0), range.first.coerceAtMost(size), size))
        return fetch(range.first.coerceAtLeast(0)..minOf(range.last, size - 1))
    }
}
