package fr.arthurbrugiere.forgeline.core.model

/** A file a run kept, as its forge lists it: [sizeBytes] is its archive's size, and an [expired] one can't be had any more. */
data class RunArtifact(val id: Long, val name: String, val sizeBytes: Long, val expired: Boolean)

/** A run's report, shown with the run: the one Markdown file [artifact] holds. */
data class RunReport(val artifact: RunArtifact, val document: ArtifactDocument)

// "report" or "summary", a word of the name: trending-report, emulator-report-34, test_summary.
private val reportName = Regex("""(^|[-_. ])(report|summary)($|[-_. ])""", RegexOption.IGNORE_CASE)

/** The largest archive read without being asked to: a report in words is a few kilobytes, one with its data is opened. */
const val MAX_REPORT_BYTES = 128L * 1024

/** The most reports read with a run. */
const val MAX_REPORTS = 10

/**
 * The artifacts named as reports and small enough to read with their run. A run started again keeps its earlier
 * attempts' artifacts: of those that share a name, the latest.
 */
fun List<RunArtifact>.namedAsReports(): List<RunArtifact> = filter { reportName.containsMatchIn(it.name) }
    .sortedByDescending { it.id }
    .distinctBy { it.name }
    .filter { !it.expired && it.sizeBytes <= MAX_REPORT_BYTES }
    .sortedBy { it.name }
    .take(MAX_REPORTS)

/** A file to read found in an artifact: where it is in it, and its words, in Markdown whichever way it was written. */
data class ArtifactDocument(val path: String, val markdown: String) {
    val isMarkdown: Boolean get() = path.endsWith(".md", ignoreCase = true) || path.endsWith(".markdown", ignoreCase = true)
    val isHtml: Boolean get() = path.endsWith(".html", ignoreCase = true) || path.endsWith(".htm", ignoreCase = true)

    /** The folder it is in, ending with `/`; empty at the top. */
    val directory: String get() = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

    internal val isIndex: Boolean get() = isHtml && path.substringAfterLast('/').substringBeforeLast('.').equals("index", ignoreCase = true)
}

// A link in an HTML document's words: its address holds no parenthesis.
private val link = Regex("""(?<!\\)]\(([^)\s]+)\)""")
private val leavesArtifact = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*:|//|#)""")

/**
 * The documents to pick from: those no other leads to. A report's pages are reached from its index, so only the index
 * is named; every Markdown file is.
 */
fun List<ArtifactDocument>.entryPoints(): List<ArtifactDocument> {
    val byPath = associateBy { it.path }
    val reached = mutableSetOf<String>()
    fun follow(from: ArtifactDocument) {
        val left = ArrayDeque(listOf(from))
        while (left.isNotEmpty()) {
            val page = left.removeLast()
            if (!reached.add(page.path)) continue
            link.findAll(page.markdown).mapNotNullTo(left) { byPath.leadingTo(page, it.groupValues[1]) }
        }
    }
    val entries = mutableSetOf<String>()
    // An index speaks for what is beside it, wherever it comes by name.
    for (page in filter { it.isHtml }.sortedWith(compareBy({ it.path.count { c -> c == '/' } }, { !it.isIndex }))) {
        if (page.path in reached) continue
        entries += page.path
        follow(page)
    }
    return filter { !it.isHtml || it.path in entries }
}

/** The document a link to [path], within the artifact, leads to: a folder's is its index. */
fun List<ArtifactDocument>.leadingTo(path: String): ArtifactDocument? = associateBy { it.path }.at(path)

private fun Map<String, ArtifactDocument>.leadingTo(from: ArtifactDocument, href: String): ArtifactDocument? {
    if (leavesArtifact.containsMatchIn(href)) return null
    val parts = ArrayDeque<String>()
    for (part in (if (href.startsWith("/")) href else from.directory + href).substringBefore('#').substringBefore('?').split('/')) {
        when (part) {
            "", "." -> Unit
            ".." -> parts.removeLastOrNull()
            else -> parts.addLast(part)
        }
    }
    return at(parts.joinToString("/"))
}

private fun Map<String, ArtifactDocument>.at(address: String): ArtifactDocument? {
    val plain = address.substringBefore('#').substringBefore('?')
    val path = runCatching { java.net.URLDecoder.decode(plain.replace("+", "%2B"), "UTF-8") }.getOrDefault(plain).trim('/')
    val folder = if (path.isEmpty()) "" else "$path/"
    return this[path] ?: this["${folder}index.html"] ?: this["${folder}index.htm"]
}
