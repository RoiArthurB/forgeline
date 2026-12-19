package fr.arthurbrugiere.forgeline.tools.benchmarks

import fr.arthurbrugiere.forgeline.core.forge.ActionsLogParser
import fr.arthurbrugiere.forgeline.core.model.parsePatch
import fr.arthurbrugiere.forgeline.core.model.parseUnifiedDiff
import fr.arthurbrugiere.forgeline.core.model.previewImage
import fr.arthurbrugiere.forgeline.core.model.releaseSummary
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.intellij.markdown.flavours.gfm.GFMFlavourDescriptor
import org.intellij.markdown.parser.MarkdownParser
import org.openjdk.jmh.annotations.Benchmark
import org.openjdk.jmh.annotations.Scope
import org.openjdk.jmh.annotations.Setup
import org.openjdk.jmh.annotations.State
import org.openjdk.jmh.infra.Blackhole

@State(Scope.Benchmark)
open class TextBenchmark {
    private lateinit var log: String
    private lateinit var patch: String
    private lateinit var diff: String
    private lateinit var releaseNotes: List<String>
    private lateinit var readme: String
    private lateinit var longReadme: String
    private val markdown = MarkdownParser(GFMFlavourDescriptor())

    @Setup
    fun setUp() {
        log = Fixtures.read("logs/github_ci_job.txt").repeat(LOG_COPIES)
        patch = syntheticPatch(PATCH_HUNKS)
        diff = (1..DIFF_FILES).joinToString("\n") { "diff --git a/src/File$it.kt b/src/File$it.kt\n--- a/src/File$it.kt\n+++ b/src/File$it.kt\n" + syntheticPatch(4) }
        releaseNotes = Json.parseToJsonElement(Fixtures.read("github/repo/releases.json")).jsonArray
            .mapNotNull { it.jsonObject["body"]?.jsonPrimitive?.content }
        readme = Fixtures.read("readmes/paperclipai_paperclip.md")
        longReadme = readme.repeat(README_COPIES)
    }

    @Benchmark
    fun actionsLogTwoMegabytes() = ActionsLogParser.parse(log)

    @Benchmark
    fun patchTwentyThousandLines() = parsePatch(patch)

    @Benchmark
    fun unifiedDiffTwoHundredFiles() = parseUnifiedDiff(diff)

    @Benchmark
    fun releaseSummaries(hole: Blackhole) = releaseNotes.forEach { hole.consume(releaseSummary(it)) }

    @Benchmark
    fun releasePreviewImages(hole: Blackhole) = releaseNotes.forEach { hole.consume(previewImage(it)) }

    @Benchmark
    fun markdownReadme() = markdown.buildMarkdownTreeFromString(readme)

    @Benchmark
    fun markdownLongReadme() = markdown.buildMarkdownTreeFromString(longReadme)

    private fun syntheticPatch(hunks: Int) = buildString {
        repeat(hunks) { hunk ->
            val start = hunk * HUNK_LINES + 1
            append("@@ -$start,$HUNK_LINES +$start,$HUNK_LINES @@ fun section$hunk() {\n")
            repeat(HUNK_LINES) { line ->
                when (line % 5) {
                    0 -> append("-    val removed$line = compute($line, \"old\")\n")
                    1 -> append("+    val added$line = compute($line, \"new\")\n")
                    else -> append("     val kept$line = listOf($line, $hunk).sum()\n")
                }
            }
        }
    }

    private companion object {
        const val LOG_COPIES = 25
        const val PATCH_HUNKS = 1_000
        const val HUNK_LINES = 20
        const val DIFF_FILES = 200
        const val README_COPIES = 10
    }
}
