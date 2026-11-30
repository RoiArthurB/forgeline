package fr.arthurbrugiere.forgeline.core.model

data class RunArtifact(val id: Long, val name: String, val sizeBytes: Long, val expired: Boolean)

data class RunReport(val artifact: RunArtifact, val document: ArtifactDocument)

private val reportName = Regex("""(^|[-_. ])(report|summary)($|[-_. ])""", RegexOption.IGNORE_CASE)

const val MAX_REPORT_BYTES = 128L * 1024

const val MAX_REPORTS = 10

fun List<RunArtifact>.namedAsReports(): List<RunArtifact> = filter { reportName.containsMatchIn(it.name) }
    .sortedByDescending { it.id }
    .distinctBy { it.name }
    .filter { !it.expired && it.sizeBytes <= MAX_REPORT_BYTES }
    .sortedBy { it.name }
    .take(MAX_REPORTS)

data class ArtifactDocument(val path: String, val markdown: String) {
    val isMarkdown: Boolean get() = path.endsWith(".md", ignoreCase = true) || path.endsWith(".markdown", ignoreCase = true)
    val isHtml: Boolean get() = path.endsWith(".html", ignoreCase = true) || path.endsWith(".htm", ignoreCase = true)

    val directory: String get() = path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else "$it/" }

    internal val isIndex: Boolean get() = isHtml && path.substringAfterLast('/').substringBeforeLast('.').equals("index", ignoreCase = true)
}

private val link = Regex("""(?<!\\)]\(([^)\s]+)\)""")
private val leavesArtifact = Regex("""^([a-zA-Z][a-zA-Z0-9+.-]*:|//|#)""")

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
    for (page in filter { it.isHtml }.sortedWith(compareBy({ it.path.count { c -> c == '/' } }, { !it.isIndex }))) {
        if (page.path in reached) continue
        entries += page.path
        follow(page)
    }
    return filter { !it.isHtml || it.path in entries }
}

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
