package fr.arthurbrugiere.forgeline.core.forge

import com.google.common.truth.Truth.assertThat
import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class ArtifactArchiveTest {
    private fun zip(vararg files: Pair<String, String>): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            for ((path, text) in files) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(text.toByteArray())
                zip.closeEntry()
            }
        }
    }.toByteArray()

    @Test
    fun an_artifact_s_markdown_files_are_read_and_the_rest_left() {
        val archive = zip(
            "all-results/gha-1-ants-r0.jsonl" to "{}",
            "report/summary.csv" to "config,sim time",
            "report/report.md" to "# GAMA garbage-collector benchmark",
            "notes/README.MD" to "Notes",
            "docs/" to "",
        )

        val documents = ArtifactArchive.documentsIn(archive.inputStream())

        assertThat(documents).containsExactly(
            ArtifactDocument("notes/README.MD", "Notes"),
            ArtifactDocument("report/report.md", "# GAMA garbage-collector benchmark"),
        ).inOrder()
    }

    @Test
    fun a_file_too_long_to_read_on_a_phone_is_left_out_and_so_are_files_past_the_most_kept() {
        val archive = zip(
            "huge.md" to "x".repeat(ArtifactArchive.MAX_FILE_BYTES + 1),
            *(1..ArtifactArchive.MAX_FILES + 5).map { "page$it.md" to "Page $it" }.toTypedArray(),
        )

        val documents = ArtifactArchive.documentsIn(archive.inputStream())

        assertThat(documents.map { it.path }).doesNotContain("huge.md")
        assertThat(documents).hasSize(ArtifactArchive.MAX_FILES)
    }

    @Test
    fun what_isn_t_an_archive_reads_as_none() {
        assertThat(ArtifactArchive.documentsIn("not a zip".byteInputStream())).isEmpty()
    }

    @Test
    fun an_html_page_is_read_into_markdown_and_one_only_scripts_fill_is_left() {
        val archive = zip("tests/index.html" to "<h1>All Results</h1>", "app.htm" to "<script>run()</script>")

        assertThat(ArtifactArchive.documentsIn(archive.inputStream())).containsExactly(ArtifactDocument("tests/index.html", "# All Results"))
    }

    private fun tar(vararg files: Triple<String, String, Char>): ByteArray = ByteArrayOutputStream().also { out ->
        for ((name, text, type) in files) {
            val header = ByteArray(512)
            fun put(at: Int, value: String) = value.toByteArray().copyInto(header, at)
            put(0, name.take(100))
            val content = text.toByteArray()
            put(124, "%011o".format(content.size))
            put(156, type.toString())
            put(257, "ustar  ")
            put(148, "        ")
            put(148, "%06o".format(header.sumOf { it.toInt() and 0xFF }) + "\u0000 ")
            out.write(header)
            out.write(content)
            out.write(ByteArray((512 - content.size % 512) % 512))
        }
        out.write(ByteArray(1024))
    }.toByteArray()

    private fun zipOf(name: String, content: ByteArray): ByteArray = ByteArrayOutputStream().also { out ->
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry(name))
            zip.write(content)
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("after.md"))
            zip.write("After".toByteArray())
            zip.closeEntry()
        }
    }.toByteArray()

    @Test
    fun the_site_in_github_pages_artifact_is_read_out_of_its_tar() {
        val long = "docs/" + "a".repeat(120) + "/page.html"
        val posix = "docs/" + "é".repeat(60) + ".md"
        val record = " path=$posix\n".let { rest -> (rest.toByteArray().size + 3).toString() + rest }
        val site = tar(
            Triple("./", "", '5'),
            Triple("./gitlab/trending.json", "x".repeat(700), '0'),
            Triple("./index.html", "<h1>Forgeline</h1>", '0'),
            Triple("././@LongLink", "$long\u0000", 'L'),
            Triple(long, "<p>Long</p>", '0'),
            Triple("PaxHeader", record, 'x'),
            Triple("short.md", "Posix", '0'),
            Triple("linked.md", "", '2'),
        )

        assertThat(ArtifactArchive.documentsIn(zipOf("artifact.tar", site).inputStream())).containsExactly(
            ArtifactDocument("after.md", "After"),
            ArtifactDocument("index.html", "# Forgeline"),
            ArtifactDocument(posix, "Posix"),
            ArtifactDocument(long, "Long"),
        ).inOrder()
    }

    @Test
    fun a_tar_that_breaks_off_or_isn_t_one_leaves_the_rest_of_the_archive_to_read() {
        val whole = tar(Triple("a.md", "A", '0'), Triple("b.md", "B".repeat(600), '0'))

        val brokenOff = ArtifactArchive.documentsIn(zipOf("site.tar", whole.copyOf(512 + 512 + 100)).inputStream())
        val notOne = ArtifactArchive.documentsIn(zipOf("site.tar", ByteArray(2048) { 7 }).inputStream())

        assertThat(brokenOff.map { it.path }).containsExactly("a.md", "after.md")
        assertThat(notOne.map { it.path }).containsExactly("after.md")
    }

    @Test
    fun an_archive_that_breaks_off_inside_a_file_still_gives_what_came_before() {
        val archive = zip("a.md" to "A", "b.md" to (1..20_000).joinToString(" "))

        assertThat(ArtifactArchive.documentsIn(archive.copyOf(archive.size / 2).inputStream())).contains(ArtifactDocument("a.md", "A"))
    }

    @Test
    fun the_words_held_at_once_are_bounded() {
        val archive = zip(*(1..10).map { "page$it.md" to "x".repeat(ArtifactArchive.MAX_FILE_BYTES) }.toTypedArray())

        assertThat(ArtifactArchive.documentsIn(archive.inputStream()).sumOf { it.markdown.length }).isAtMost(ArtifactArchive.MAX_TOTAL_CHARS)
    }

    @Test
    fun an_archive_that_unpacks_past_the_most_read_is_left_there() {
        val archive = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { zip ->
                fun file(name: String, megabytes: Int) {
                    zip.putNextEntry(ZipEntry(name))
                    repeat(megabytes) { zip.write(ByteArray(1024 * 1024)) }
                    zip.closeEntry()
                }
                file("before.md", 0)
                file("bomb.bin", ArtifactArchive.MAX_UNPACKED_BYTES / (1024 * 1024) + 1)
                file("after.md", 0)
            }
        }.toByteArray()

        assertThat(ArtifactArchive.documentsIn(archive.inputStream()).map { it.path }).containsExactly("before.md")
    }
}
