package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.LogFormat
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.time.Instant
import java.util.TreeMap

class JobLogLocator(
    private val reader: JobLogReader,
    private val format: LogFormat,
    private val partBytes: Int = 16 * 1024,
    private val ways: Int = 8,
) {
    private val known = TreeMap<Long, Instant>()

    suspend fun locate(starts: List<Instant>): ForgeResult<List<Long>> {
        repeat(MAX_ROUNDS) {
            val wide = starts.distinct().filter { bounds(it).let { (lo, hi) -> hi - lo > partBytes } }
            if (wide.isEmpty()) return finish(starts)
            val offsets = wide.flatMap { time ->
                val (lo, hi) = bounds(time)
                (1 until ways).map { lo + (hi - lo) * it / ways }
            }.distinct()
            val before = known.size
            when (val read = readTimes(offsets)) {
                is ForgeResult.Failure -> return read
                is ForgeResult.Success -> Unit
            }
            if (known.size == before) return ForgeResult.Failure(ForgeError.Unreadable)
        }
        return ForgeResult.Failure(ForgeError.Unreadable)
    }

    private fun bounds(time: Instant): Pair<Long, Long> {
        val lo = known.entries.lastOrNull { it.value < time }?.key?.plus(1) ?: 0L
        val hi = known.entries.firstOrNull { it.value >= time }?.key ?: reader.size
        return lo to hi
    }

    private suspend fun readTimes(offsets: List<Long>): ForgeResult<Unit> = coroutineScope {
        val gate = Semaphore(PARALLEL_READS)
        val reads = offsets.map { offset -> async { gate.withPermit { reader.read(offset until offset + partBytes) } } }.awaitAll()
        reads.forEach { read ->
            when (read) {
                is ForgeResult.Failure -> return@coroutineScope read
                is ForgeResult.Success -> stampedLines(read.value.bytes, read.value.start).firstOrNull()?.let { (start, time, _) -> known[start] = time }
            }
        }
        ForgeResult.Success(Unit)
    }

    private suspend fun finish(starts: List<Instant>): ForgeResult<List<Long>> {
        val found = mutableListOf<Long>()
        var previous = -1L
        for (time in starts) {
            val (lo, hi) = bounds(time)
            val read = reader.read(lo until minOf(hi + LOOK_AHEAD_BYTES, reader.size))
            val bytes = when (read) {
                is ForgeResult.Failure -> return read
                is ForgeResult.Success -> read.value
            }
            val lines = stampedLines(bytes.bytes, bytes.start, keepFirst = lo == 0L).filter { it.start > previous }
            val first = lines.firstOrNull { it.time >= time }
            val opening = lines.firstOrNull { it.time >= time && it.time < time.plusSeconds(1) && JobLogSteps.opening(it.content, format) != null }
            val start = opening?.start ?: first?.start ?: hi
            found += start
            previous = start
        }
        return ForgeResult.Success(found)
    }

    private data class StampedLine(val start: Long, val time: Instant, val content: String)

    private fun stampedLines(bytes: ByteArray, start: Long, keepFirst: Boolean = start == 0L): List<StampedLine> {
        val lines = mutableListOf<StampedLine>()
        var first = true
        val splitter = LineSplitter(start) { lineStart, raw ->
            if (first && !keepFirst) {
                first = false
                return@LineSplitter
            }
            first = false
            ActionsLogParser.timeOf(raw)?.let { lines += StampedLine(lineStart, it, ActionsLogParser.contentOf(raw)) }
        }
        splitter.feed(bytes)
        if (start + bytes.size >= reader.size) splitter.finish()
        return lines
    }

    private companion object {
        const val MAX_ROUNDS = 12
        const val PARALLEL_READS = 8
        const val LOOK_AHEAD_BYTES = 64 * 1024L
    }
}
