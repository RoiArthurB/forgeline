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
        for ((index, time) in starts.withIndex()) {
            val (lo, hi) = bounds(time)
            val lines = mutableListOf<StampedLine>()
            var opening: StampedLine? = null
            var from = maxOf(lo, previous + 1)
            var until = minOf(maxOf(hi, from) + LOOK_AHEAD_BYTES, reader.size)
            for (look in 1..MAX_LOOKS) {
                val part = when (val read = reader.read(from until until)) {
                    is ForgeResult.Failure -> return read
                    is ForgeResult.Success -> read.value
                }
                val more = stampedLines(part.bytes, part.start, keepFirst = from == 0L)
                lines += more
                opening = lines.filter { JobLogSteps.opening(it.content, format) != null }.openingOf(time, starts.getOrNull(index + 1))
                val last = more.lastOrNull()
                if (opening != null || last == null || until >= reader.size || last.time >= time.plusMillis(SECOND_MILLIS + LATE_MILLIS)) break
                from = last.start + 1
                until = minOf(until + LOOK_AHEAD_BYTES, reader.size)
            }
            val start = opening?.start ?: lines.firstOrNull { it.time >= time }?.start ?: hi
            found += start
            previous = start
        }
        return ForgeResult.Success(found)
    }

    private fun List<StampedLine>.openingOf(time: Instant, next: Instant?): StampedLine? {
        firstOrNull { it.within(time, SECOND_MILLIS) }?.let { return it }
        val late = firstOrNull { it.within(time, SECOND_MILLIS + LATE_MILLIS) } ?: return null
        val nextHasItsOwn = next == null || late.time < next || any { it.start > late.start && it.within(next, SECOND_MILLIS + LATE_MILLIS) }
        return late.takeIf { nextHasItsOwn }
    }

    private fun StampedLine.within(from: Instant, millis: Long) = time >= from && time < from.plusMillis(millis)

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
        const val SECOND_MILLIS = 1_000L
        const val LATE_MILLIS = 100L
        const val MAX_LOOKS = 16
        const val LOOK_AHEAD_BYTES = 64 * 1024L
    }
}
