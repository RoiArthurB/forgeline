package fr.arthurbrugiere.forgeline.core.forge

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.LogEntry
import fr.arthurbrugiere.forgeline.core.model.LogFormat
import fr.arthurbrugiere.forgeline.core.model.LogPart
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.Instant

class JobLogLocatorTest {
    private fun bytes(name: String) = requireNotNull(javaClass.getResource("/logs/$name")) { name }.readBytes()

    private class Storage(val log: ByteArray) {
        var reads = 0
        var bytesRead = 0L
        val reader = JobLogReader(log.size.toLong()) { range ->
            reads++
            bytesRead += range.last - range.first + 1
            ForgeResult.Success(LogPart(log.copyOfRange(range.first.toInt(), range.last.toInt() + 1), range.first, log.size.toLong()))
        }
    }

    private fun <T> ForgeResult<T>.value(): T = (this as ForgeResult.Success).value

    @Test
    fun steps_are_found_from_the_seconds_the_forge_tells() = runTest {
        val log = bytes("github_ci_job.txt")
        val ran = listOf("02:36:20", "02:36:23", "02:36:23", "02:36:38", "02:40:17", "02:40:29", "02:40:29", "02:40:29")
            .map { Instant.parse("2026-10-17T${it}Z") }

        val found = JobLogLocator(Storage(log).reader, LogFormat.GITHUB, partBytes = 2048).locate(ran).value()

        val expected = JobLogSteps.index(log.inputStream(), LogFormat.GITHUB).drop(1).map { it.start }
        assertThat(found).containsExactlyElementsIn(expected).inOrder()
    }

    private suspend fun located(log: String, vararg starts: String): List<String> {
        val bytes = log.toByteArray()
        val found = JobLogLocator(Storage(bytes).reader, LogFormat.GITHUB).locate(starts.map { Instant.parse("2026-12-01T05:22:${it}Z") }).value()
        return found.map { String(bytes, it.toInt(), bytes.size - it.toInt()).substringBefore('\n').substringAfter(' ') }
    }

    @Test
    fun a_step_that_writes_a_moment_past_its_second_is_still_found() = runTest {
        val log = """
            |2026-12-01T05:22:06.1580768Z Download action repository 'actions/checkout'
            |2026-12-01T05:22:08.7395358Z Download action repository 'actions/upload-artifact'
            |2026-12-01T05:22:08.9463208Z Complete job name: JVM tests, lint, build
            |2026-12-01T05:22:09.0150226Z ##[group]Run actions/checkout
            |2026-12-01T05:22:09.0150976Z with:
            |2026-12-01T05:22:10.9041687Z ##[group]Run actions/setup-java
            |2026-12-01T05:22:10.9042000Z with:
            |2026-12-01T05:22:11.0207698Z ##[group]Run gradle/actions/setup-gradle
            |2026-12-01T05:22:11.0208000Z with:
            |2026-12-01T05:22:27.6906675Z ##[group]Run ./gradlew spotlessCheck
            |
        """.trimMargin()

        assertThat(located(log, "08", "10", "10", "27"))
            .containsExactly("##[group]Run actions/checkout", "##[group]Run actions/setup-java", "##[group]Run gradle/actions/setup-gradle", "##[group]Run ./gradlew spotlessCheck").inOrder()
    }

    @Test
    fun late_steps_one_after_the_other_each_keep_their_own_opening() = runTest {
        val log = """
            |2026-12-01T05:22:10.2000000Z Complete job name: check
            |2026-12-01T05:22:11.0100000Z ##[group]Run first
            |2026-12-01T05:22:11.0200000Z ##[group]Run second
            |2026-12-01T05:22:11.5000000Z ##[group]Run third
            |
        """.trimMargin()

        assertThat(located(log, "10", "10", "11")).containsExactly("##[group]Run first", "##[group]Run second", "##[group]Run third").inOrder()
    }

    @Test
    fun a_step_without_an_opening_leaves_the_next_step_its_own() = runTest {
        val log = """
            |2026-12-01T05:22:09.5000000Z Complete job name: check
            |2026-12-01T05:22:10.4000000Z ##[command]/usr/bin/docker create
            |2026-12-01T05:22:11.0200000Z ##[group]Run actions/checkout
            |2026-12-01T05:22:11.0300000Z with:
            |2026-12-01T05:22:15.2000000Z ##[group]Run ./gradlew check
            |
        """.trimMargin()

        assertThat(located(log, "10", "11", "15")).containsExactly("##[command]/usr/bin/docker create", "##[group]Run actions/checkout", "##[group]Run ./gradlew check").inOrder()
    }

    @Test
    fun a_long_log_is_searched_reading_a_little_of_it() = runTest {
        val log = longLog()
        val storage = Storage(log)
        val starts = listOf("10:00:01", "10:03:00", "10:03:00").map { Instant.parse("2026-10-17T${it}Z") }

        val found = JobLogLocator(storage.reader, LogFormat.GITHUB).locate(starts).value()

        assertThat(found).containsExactlyElementsIn(JobLogSteps.index(log.inputStream(), LogFormat.GITHUB).drop(1).map { it.start }).inOrder()
        assertThat(log.size).isGreaterThan(5_000_000)
        assertThat(storage.reads).isLessThan(80)
        assertThat(storage.bytesRead).isLessThan(log.size / 4L)
    }

    @Test
    fun a_log_without_times_cannot_be_searched() = runTest {
        val log = (1..5_000).joinToString("\n") { "line $it" }.toByteArray()

        val result = JobLogLocator(Storage(log).reader, LogFormat.GITHUB, partBytes = 1024).locate(listOf(Instant.parse("2026-10-17T10:00:00Z")))

        assertThat(result).isEqualTo(ForgeResult.Failure(ForgeError.Unreadable))
    }

    @Test
    fun a_step_is_read_from_its_end_back_without_losing_or_repeating_a_line() = runTest {
        val log = bytes("github_ci_job.txt")
        val reader = Storage(log).reader
        val check = JobLogSteps.index(log.inputStream(), LogFormat.GITHUB)[4]
        assertThat(check.lines).isGreaterThan(JobLogWindow.LINES)

        val last = JobLogWindow.before(reader, check, check.end, LogFormat.GITHUB).value()
        val earlier = JobLogWindow.before(reader, check, last.start, LogFormat.GITHUB).value()

        fun texts(entries: List<LogEntry>) = entries.flatMap { if (it is LogEntry.Group) listOf(it.title) + it.lines.map { line -> line.text } else listOf((it as LogEntry.Line).text) }
        val whole = ActionsLogParser.parse(String(log.copyOfRange(check.start.toInt(), check.end.toInt()))).entries
        assertThat(earlier.start).isEqualTo(check.start)
        assertThat(texts(earlier.entries) + texts(last.entries)).containsExactlyElementsIn(texts(whole)).inOrder()
        assertThat(texts(last.entries).last()).isEqualTo("Configuration cache entry stored.")
    }

    @Test
    fun a_gitlab_step_reads_without_its_lines_stamps_and_with_its_split_lines_joined() = runTest {
        val log = bytes("gitlab_failed_job.txt")
        val prepare = JobLogSteps.index(log.inputStream(), LogFormat.GITLAB)[1]

        val read = JobLogWindow.before(Storage(log).reader, prepare, prepare.end, LogFormat.GITLAB).value()

        val texts = read.entries.map { JobLogSteps.stripAnsi((it as LogEntry.Line).text) }
        assertThat(texts.first()).isEqualTo("Preparing the \"docker\" executor")
        assertThat(texts[1]).isEqualTo("Using Docker executor with image briar/ci-image-android-emulator:trixie ...")
        assertThat(texts).hasSize(5)
        assertThat(read.lines).isEqualTo(prepare.lines)
    }

    @Test
    fun a_step_is_found_past_one_that_printed_much_within_its_second() = runTest {
        val printed = (0 until 4_000).joinToString("\n") { "2026-12-01T05:22:10.31%05dZ a line of a file printed all at once, long enough to fill the log".format(it) }
        val log = "2026-12-01T05:22:09.5000000Z Complete job name: check\n2026-12-01T05:22:10.3000000Z ##[group]Run cat big.txt\n$printed\n" +
            "2026-12-01T05:22:10.3922970Z ##[group]Run actions/github-script\n2026-12-01T05:22:10.5708627Z ##[group]Run actions/upload-artifact\n2026-12-01T05:22:12.7000000Z Post job cleanup.\n"
        assertThat(printed.length).isGreaterThan(300_000)

        assertThat(located(log, "10", "10", "10", "12"))
            .containsExactly("##[group]Run cat big.txt", "##[group]Run actions/github-script", "##[group]Run actions/upload-artifact", "Post job cleanup.").inOrder()
    }

    @Test
    fun a_step_without_an_opening_never_has_the_whole_log_read_for_it() = runTest {
        val line = "a line of a file printed all at once, long enough to fill the log"
        val log = (0 until 100_000).joinToString("\n") { "2026-12-01T05:22:10.3%06dZ $line".format(it) }.toByteArray()
        val storage = Storage(log)

        JobLogLocator(storage.reader, LogFormat.GITHUB).locate(listOf(Instant.parse("2026-12-01T05:22:10Z"))).value()

        assertThat(log.size).isGreaterThan(8_000_000)
        assertThat(storage.bytesRead).isLessThan(3_000_000)
    }

    private fun longLog(): ByteArray {
        val out = StringBuilder()
        fun line(time: String, text: String) = out.append("2026-10-17T").append(time).append("Z ").append(text).append('\n')
        repeat(30) { line("10:00:00.${"%07d".format(it)}", "setting up $it") }
        line("10:00:01.1000000", "##[group]Run ./gradlew build")
        line("10:00:01.1000001", "##[endgroup]")
        for (i in 0 until 60_000) {
            val millis = 1_200 + i * 3L
            val time = "10:%02d:%02d.%07d".format(millis / 60_000, millis / 1_000 % 60, millis % 1_000 * 10_000)
            line(time, "Task :module$i:compileKotlin UP-TO-DATE, a line long enough to look like a build's")
        }
        line("10:03:00.5000000", "Post job cleanup.")
        line("10:03:00.6000000", "Post job cleanup.")
        return out.toString().toByteArray()
    }
}
