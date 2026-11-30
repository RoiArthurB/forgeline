package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import java.io.EOFException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

/**
 * Reads the Markdown and HTML files out of a run's artifact as it downloads: a report a workflow wrote for people to
 * read, which GitHub's API can't give as the run's summary. A tar inside it, as GitHub Pages' artifact holds its site,
 * is read too. Holds the words of the files it keeps, never the archive.
 */
object ArtifactArchive {
    /** The longest file kept: a long report is a few hundred kilobytes (GAMA-GC-Benchmark's, 62 KB). */
    const val MAX_FILE_BYTES = 512 * 1024

    /** The most files kept, the shallowest first: a module's test report alone is some 40 pages. */
    const val MAX_FILES = 200

    /** The most words kept of them all, in characters: 200 pages of test reports are well under a million. */
    const val MAX_TOTAL_CHARS = 4 * 1024 * 1024

    /** The largest archive downloaded to look for them: a report's is about a megabyte (GAMA-GC-Benchmark's, 1.1 MB). */
    const val MAX_ARCHIVE_BYTES = 25 * 1024 * 1024

    private val order = compareBy<ArtifactDocument>({ it.path.count { c -> c == '/' } }, { it.path })

    fun documentsIn(input: InputStream): List<ArtifactDocument> {
        val kept = mutableListOf<ArtifactDocument>()
        try {
            ZipInputStream(input).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    if (entry.name.endsWith(".tar", ignoreCase = true)) {
                        TarReader.read(zip) { name, size, file -> keep(kept, name, if (size > MAX_FILE_BYTES) null else file) }
                    } else {
                        keep(kept, entry.name, zip)
                    }
                }
            }
        } catch (_: ZipException) {
            // What was read before the archive broke off still reads.
        } catch (_: EOFException) {
            // As above, where it broke off inside a file.
        }
        return kept.sortedWith(order)
    }

    /** Keeps the file [name] if it reads as words; null [file] is one known to be too long. */
    private fun keep(kept: MutableList<ArtifactDocument>, name: String, file: InputStream?) {
        val path = name.removePrefix("./")
        val document = ArtifactDocument(path, "")
        if (file == null || !(document.isMarkdown || document.isHtml)) return
        val bytes = file.readNBytes(MAX_FILE_BYTES + 1)
        if (bytes.size > MAX_FILE_BYTES) return
        val text = String(bytes, Charsets.UTF_8)
        val markdown = if (document.isHtml) HtmlReport.markdownOf(text) else text
        // A page that only its scripts fill has nothing to read.
        if (document.isHtml && markdown.isBlank()) return
        kept += document.copy(markdown = markdown)
        // Only the best of them are held while the rest of the archive goes by.
        if (kept.size > MAX_FILES || kept.sumOf { it.markdown.length } > MAX_TOTAL_CHARS) {
            kept.sortWith(order)
            while (kept.size > MAX_FILES || kept.sumOf { it.markdown.length } > MAX_TOTAL_CHARS) kept.removeAt(kept.lastIndex)
        }
    }
}
