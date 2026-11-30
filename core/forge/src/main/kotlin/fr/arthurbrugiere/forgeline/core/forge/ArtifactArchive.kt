package fr.arthurbrugiere.forgeline.core.forge

import fr.arthurbrugiere.forgeline.core.model.ArtifactDocument
import java.io.EOFException
import java.io.InputStream
import java.util.zip.ZipException
import java.util.zip.ZipInputStream

object ArtifactArchive {
    const val MAX_FILE_BYTES = 512 * 1024

    const val MAX_FILES = 200

    const val MAX_TOTAL_CHARS = 4 * 1024 * 1024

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
        } catch (_: EOFException) {
        }
        return kept.sortedWith(order)
    }

    private fun keep(kept: MutableList<ArtifactDocument>, name: String, file: InputStream?) {
        val path = name.removePrefix("./")
        val document = ArtifactDocument(path, "")
        if (file == null || !(document.isMarkdown || document.isHtml)) return
        val bytes = file.readNBytes(MAX_FILE_BYTES + 1)
        if (bytes.size > MAX_FILE_BYTES) return
        val text = String(bytes, Charsets.UTF_8)
        val markdown = if (document.isHtml) HtmlReport.markdownOf(text) else text
        if (document.isHtml && markdown.isBlank()) return
        kept += document.copy(markdown = markdown)
        if (kept.size > MAX_FILES || kept.sumOf { it.markdown.length } > MAX_TOTAL_CHARS) {
            kept.sortWith(order)
            while (kept.size > MAX_FILES || kept.sumOf { it.markdown.length } > MAX_TOTAL_CHARS) kept.removeAt(kept.lastIndex)
        }
    }
}
