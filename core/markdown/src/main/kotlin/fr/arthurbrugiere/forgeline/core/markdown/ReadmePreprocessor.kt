package fr.arthurbrugiere.forgeline.core.markdown

import fr.arthurbrugiere.forgeline.core.model.withEmoji

data class ReadmeContext(
    val rawBaseUrl: String,
    val blobBaseUrl: String,
    val directory: String = "",
    val references: ReferenceLinks? = null,
    val lineBreaks: Boolean = false,
)

data class ReferenceLinks(
    val forgeUrl: String,
    val repo: String,
    val issuePath: String,
    val mergeRequestPath: String? = null,
)

const val DETAILS_LANGUAGE = "forgeline-details"

const val OPEN_DETAILS_LANGUAGE = "forgeline-details-open"

data class FoldedDetails(val summary: String, val body: String, val open: Boolean)

object ReadmePreprocessor {
    private val detailsTag = Regex("""<(/?)details\b([^>]*)>""", RegexOption.IGNORE_CASE)
    private val openAttribute = Regex("""(?:^|\s)open(?:\s|=|$)""", RegexOption.IGNORE_CASE)
    private val markdownLinkText = Regex("""!?\[([^\]]*)]\([^)]*\)""")
    private val emphasis = Regex("""\*\*|__|`""")
    private val backticks = Regex("""`+""")

    fun prepare(text: String, context: ReadmeContext, darkTheme: Boolean): String {
        val markdown = if ('\r' in text) text.replace("\r\n", "\n").replace('\r', '\n') else text
        if (!detailsTag.containsMatchIn(markdown)) return prepareFlat(markdown, context, darkTheme)
        val out = StringBuilder()
        val flat = StringBuilder()
        val inner = StringBuilder()
        var depth = 0
        var attributes = ""
        for (segment in splitCode(markdown)) {
            if (segment.isCode) {
                (if (depth > 0) inner else flat).append(segment.text)
                continue
            }
            var last = 0
            for (tag in detailsTag.findAll(segment.text)) {
                val before = segment.text.substring(last, tag.range.first)
                last = tag.range.last + 1
                val closing = tag.groupValues[1] == "/"
                when {
                    !closing && depth == 0 -> {
                        flat.append(before)
                        attributes = tag.groupValues[2]
                        depth = 1
                    }
                    !closing -> {
                        inner.append(before).append(tag.value)
                        depth++
                    }
                    depth == 1 -> {
                        inner.append(before)
                        out.append(prepareFlat(flat.toString(), context, darkTheme))
                        flat.clear()
                        out.append(fold(inner.toString(), openAttribute.containsMatchIn(attributes), context, darkTheme))
                        inner.clear()
                        depth = 0
                    }
                    depth > 1 -> {
                        inner.append(before).append(tag.value)
                        depth--
                    }
                    else -> flat.append(before).append(tag.value)
                }
            }
            (if (depth > 0) inner else flat).append(segment.text.substring(last))
        }
        if (depth > 0) flat.append("<details$attributes>").append(inner)
        out.append(prepareFlat(flat.toString(), context, darkTheme))
        return out.toString()
    }

    private fun fold(inner: String, open: Boolean, context: ReadmeContext, darkTheme: Boolean): String {
        val found = summary.find(inner)?.takeIf { match -> detailsTag.find(inner)?.let { it.range.first > match.range.first } ?: true }
        val title = found?.let { summaryText(it.groupValues[1], context, darkTheme) }.orEmpty()
        val rest = if (found == null) inner else inner.removeRange(found.range)
        val body = prepare(rest.trim('\n'), context, darkTheme).trim('\n')
        val longest = backticks.findAll(body).maxOfOrNull { it.value.length } ?: 0
        val fence = "`".repeat(maxOf(3, longest + 1))
        val language = if (open) OPEN_DETAILS_LANGUAGE else DETAILS_LANGUAGE
        return "\n\n$fence$language\n$title\n$body\n$fence\n\n"
    }

    private fun summaryText(html: String, context: ReadmeContext, darkTheme: Boolean): String =
        prepareFlat(html, context.copy(lineBreaks = false), darkTheme)
            .replace(markdownLinkText) { it.groupValues[1] }
            .replace(emphasis, "")
            .replace(Regex("""\s+"""), " ")
            .trim()

    fun unfold(fenced: String, language: String?): FoldedDetails? {
        val open = when (language?.trim()) {
            DETAILS_LANGUAGE -> false
            OPEN_DETAILS_LANGUAGE -> true
            else -> return null
        }
        return FoldedDetails(fenced.substringBefore('\n').trim(), fenced.substringAfter('\n', ""), open)
    }

    private fun prepareFlat(markdown: String, context: ReadmeContext, darkTheme: Boolean): String =
        splitCode(markdown).joinToString("") { segment ->
            if (segment.isCode) segment.text else convertProse(titleAlerts(segment.text).withEmoji(), context, darkTheme)
        }.let { if (context.lineBreaks) breakLines(it) else it }

    private val alert = Regex("""(?im)^( {0,3}>[ \t]*)\[!(NOTE|TIP|IMPORTANT|WARNING|CAUTION)][ \t]*$""")

    private val alertTitles = mapOf(
        "NOTE" to "ℹ️ Note",
        "TIP" to "💡 Tip",
        "IMPORTANT" to "❗ Important",
        "WARNING" to "⚠️ Warning",
        "CAUTION" to "🛑 Caution",
    )

    private fun titleAlerts(text: String): String {
        if ("[!" !in text) return text
        return text.replace(alert) { match -> "${match.groupValues[1]}**${alertTitles.getValue(match.groupValues[2].uppercase())}**  " }
    }

    private fun breakLines(markdown: String): String {
        if ('\n' !in markdown) return markdown
        val lines = markdown.split('\n')
        var inFence: String? = null
        return lines.mapIndexed { i, line ->
            val marker = fence.find(line)?.groupValues?.get(1)
            val prose = inFence == null && marker == null
            if (inFence == null && marker != null) inFence = marker else if (inFence != null && marker == inFence) inFence = null
            val next = lines.getOrNull(i + 1)
            val breaks = prose && line.isNotBlank() && !next.isNullOrBlank() && fence.find(next) == null && !line.endsWith("  ") && !line.endsWith("\\")
            if (breaks) "$line  " else line
        }.joinToString("\n")
    }

    private data class Segment(val text: String, val isCode: Boolean)

    private val fence = Regex("""^ {0,3}(```|~~~)""")
    private val inlineCode = Regex("""(`+)(?:(?!\1).)+?\1(?!`)""")

    private fun splitCode(markdown: String): List<Segment> {
        val blocks = mutableListOf<Segment>()
        val current = StringBuilder()
        var inFence: String? = null
        for (line in markdown.split('\n').let { lines -> lines.mapIndexed { i, l -> if (i < lines.lastIndex) "$l\n" else l } }) {
            val marker = fence.find(line)?.groupValues?.get(1)
            when {
                inFence == null && marker != null -> {
                    if (current.isNotEmpty()) blocks += Segment(current.toString(), false).also { current.clear() }
                    inFence = marker
                    current.append(line)
                }
                inFence != null -> {
                    current.append(line)
                    if (marker == inFence) {
                        blocks += Segment(current.toString(), true).also { current.clear() }
                        inFence = null
                    }
                }
                else -> current.append(line)
            }
        }
        if (current.isNotEmpty()) blocks += Segment(current.toString(), inFence != null)

        return blocks.flatMap { block ->
            if (block.isCode) {
                listOf(block)
            } else {
                buildList {
                    var last = 0
                    for (match in inlineCode.findAll(block.text)) {
                        if (match.range.first > last) add(Segment(block.text.substring(last, match.range.first), false))
                        add(Segment(match.value, true))
                        last = match.range.last + 1
                    }
                    if (last < block.text.length) add(Segment(block.text.substring(last), false))
                }
            }
        }
    }

    private val comment = Regex("""<!--[\s\S]*?-->""")
    private val picture = Regex("""<picture\b[^>]*>([\s\S]*?)</picture>""", RegexOption.IGNORE_CASE)
    private val source = Regex("""<source\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val img = Regex("""<img\b[^>]*>""", RegexOption.IGNORE_CASE)
    private val video = Regex("""<video\b([^>]*)>([\s\S]*?)</video>|<video\b([^>]*)/>""", RegexOption.IGNORE_CASE)
    private val anchor = Regex("""<a\b([^>]*)>([\s\S]*?)</a>""", RegexOption.IGNORE_CASE)
    private val heading = Regex("""<h([1-6])\b[^>]*>([\s\S]*?)</h\1>""", RegexOption.IGNORE_CASE)
    private val lineBreak = Regex("""<br\s*/?>""", RegexOption.IGNORE_CASE)
    private val bold = Regex("""<(b|strong)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val italic = Regex("""<(i|em)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val code = Regex("""<(code|kbd)\b[^>]*>([\s\S]*?)</\1>""", RegexOption.IGNORE_CASE)
    private val summary = Regex("""<summary\b[^>]*>([\s\S]*?)</summary>""", RegexOption.IGNORE_CASE)
    private val blockTag = Regex("""</?(p|div|center|details|table|tr|td|th|tbody|thead)\b[^>]*>""", RegexOption.IGNORE_CASE)

    private val anyTag = Regex("""</?[a-zA-Z][a-zA-Z0-9-]*(?:\s[^>]*)?/?>""")
    private val htmlLine = Regex("""(?m)^[ \t]+(?=<)""")
    private val blankLine = Regex("""(?m)^[ \t]+$""")
    private val entity = Regex("""&(#x[0-9a-fA-F]+|#[0-9]+|[a-zA-Z]+);""")

    private val namedEntities = mapOf(
        "nbsp" to "\u00A0", "middot" to "·", "mdash" to "—", "ndash" to "–", "hellip" to "…",
        "copy" to "©", "reg" to "®", "trade" to "™", "laquo" to "«", "raquo" to "»",
        "rarr" to "→", "larr" to "←", "uarr" to "↑", "darr" to "↓", "bull" to "•", "quot" to "\"", "apos" to "'",
        "lt" to "\\<", "gt" to "\\>", "amp" to "&",
    )
    private val extraBlankLines = Regex("""\n{3,}""")

    private fun convertProse(text: String, context: ReadmeContext, darkTheme: Boolean): String {
        val references = context.references?.takeIf { '#' in text || (it.mergeRequestPath != null && '!' in text) }
        if ('<' !in text && '[' !in text && '&' !in text && references == null) return text
        var out = text
        if ('<' in out) {
            out = out.replace(comment, "")
            out = out.replace(htmlLine, "")
            out = out.replace(picture) { pictureToMarkdown(it.groupValues[1], darkTheme, context) }
            out = out.replace(img) { imgToMarkdown(it.value, context) }
            out = out.replace(video) { videoToMarkdown(it.value, context) }
            out = out.replace(anchor) { match ->
                val href = attribute(match.groupValues[1], "href")
                val inner = match.groupValues[2].trim()
                if (href == null) inner else "[$inner](${resolveLink(href, context)})"
            }
            out = out.replace(heading) { "#".repeat(it.groupValues[1].toInt()) + " " + it.groupValues[2].trim() }
            out = out.replace(lineBreak, "  \n")
            out = out.replace(bold) { "**${it.groupValues[2]}**" }
            out = out.replace(italic) { "*${it.groupValues[2]}*" }
            out = out.replace(code) { "`${it.groupValues[2]}`" }
            out = out.replace(summary) { "**${it.groupValues[1].trim()}**" }
            out = out.replace(blockTag, "\n\n")
            out = out.replace(anyTag, "")
            out = out.replace(blankLine, "")
            out = out.replace(extraBlankLines, "\n\n")
            if (text.none { it == '\n' }) out = out.trim()
        }
        if (references != null) out = linkReferences(out, references)
        if ('&' in out) out = out.replace(entity) { decodeTextEntity(it) }
        return rewriteMarkdownUrls(out, context)
    }

    private val linkedAlready = Regex("""!?\[(?:[^\]\\]|\\.)*]\([^)]*\)|\[[^\]]*]\[[^\]]*]|<[^>\s]+>|\b[a-zA-Z][a-zA-Z0-9+.-]*://\S+|(?m)^ {0,3}\[[^\]]+]:.*$""")

    private val reference = Regex("""(?<![\w/&#!.-])((?:[A-Za-z0-9][\w.-]*/)+[\w.-]+)?([#!])([1-9]\d{0,8})(?![\w])""")

    private fun linkReferences(text: String, references: ReferenceLinks): String {
        val out = StringBuilder()
        var last = 0
        for (kept in linkedAlready.findAll(text)) {
            out.append(linkReferencesIn(text.substring(last, kept.range.first), references)).append(kept.value)
            last = kept.range.last + 1
        }
        return out.append(linkReferencesIn(text.substring(last), references)).toString()
    }

    private fun linkReferencesIn(text: String, references: ReferenceLinks): String = text.replace(reference) { match ->
        val (repo, mark, number) = match.destructured
        val path = if (mark == "!") references.mergeRequestPath ?: return@replace match.value else references.issuePath
        "[${match.value}](${references.forgeUrl}/${repo.ifEmpty { references.repo }}$path$number)"
    }

    private fun decodeTextEntity(match: MatchResult): String {
        val name = match.groupValues[1]
        val codePoint = when {
            name.startsWith("#x") || name.startsWith("#X") -> name.drop(2).toIntOrNull(16)
            name.startsWith("#") -> name.drop(1).toIntOrNull()
            else -> return namedEntities[name] ?: match.value
        }
        if (codePoint == null || !Character.isValidCodePoint(codePoint)) return match.value
        val decoded = String(Character.toChars(codePoint))
        return if (decoded == "<" || decoded == ">") "\\$decoded" else decoded
    }

    private fun videoToMarkdown(tag: String, context: ReadmeContext): String {
        val src = attribute(tag.substringBefore('>'), "src") ?: source.find(tag)?.let { attribute(it.value, "src") } ?: return ""
        return "[▶ Watch video](${resolveLink(src, context)})"
    }

    private fun pictureToMarkdown(inner: String, darkTheme: Boolean, context: ReadmeContext): String {
        val fallback = img.find(inner)?.value
        val wanted = if (darkTheme) "dark" else "light"
        val themed = source.findAll(inner)
            .firstOrNull { attribute(it.value, "media")?.contains(wanted, ignoreCase = true) == true }
            ?.let { attribute(it.value, "srcset")?.substringBefore(' ') }
        val alt = fallback?.let { attribute(it, "alt") }.orEmpty()
        val src = themed ?: fallback?.let { attribute(it, "src") } ?: return ""
        return "![$alt](${resolveImage(src, context)})"
    }

    private fun imgToMarkdown(tag: String, context: ReadmeContext): String {
        val src = attribute(tag, "src") ?: return ""
        return "![${attribute(tag, "alt").orEmpty()}](${resolveImage(src, context)})"
    }

    private fun attribute(tag: String, name: String): String? =
        Regex("""\b$name\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s>]+))""", RegexOption.IGNORE_CASE).find(tag)
            ?.groupValues?.drop(1)?.firstOrNull { it.isNotEmpty() }
            ?.let(::decodeEntities)

    private fun decodeEntities(value: String): String = value
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")

    private val markdownImage = Regex("""!\[([^\]]*)]\(\s*([^)\s]+)(\s+"[^"]*")?\s*\)""")

    private val markdownLink = Regex("""(?<!!)\[((?:!\[[^\]]*]\([^)]*\)|[^\]])*)]\(\s*([^)\s]+)(\s+"[^"]*")?\s*\)""")
    private val referenceDefinition = Regex("""(?m)^( {0,3}\[[^\]]+]:\s*)(\S+)""")
    private val imageExtension = Regex("""\.(png|jpe?g|gif|svg|webp|avif)(\?.*)?$""", RegexOption.IGNORE_CASE)

    private val linkedPicture = Regex("""(?<!!)\[\s*(!\[[^\]]*]\(\s*[^)\s]+(?:\s+"[^"]*")?\s*\))\s*]\(\s*([^)\s]+)(?:\s+"[^"]*")?\s*\)""")

    private fun rewriteMarkdownUrls(text: String, context: ReadmeContext): String {
        if ("](" !in text && "]:" !in text) return text
        return text
            .replace(linkedPicture) { if (imageExtension.containsMatchIn(it.groupValues[2])) it.groupValues[1] else it.value }
            .replace(markdownImage) { "![${it.groupValues[1]}](${resolveImage(it.groupValues[2], context)}${it.groupValues[3]})" }
            .replace(markdownLink) { "[${it.groupValues[1]}](${resolveLink(it.groupValues[2], context)}${it.groupValues[3]})" }
            .replace(referenceDefinition) {
                val url = it.groupValues[2]
                val resolved = if (imageExtension.containsMatchIn(url)) resolveImage(url, context) else resolveLink(url, context)
                it.groupValues[1] + resolved
            }
    }

    private val scheme = Regex("""^[a-zA-Z][a-zA-Z0-9+.-]*:""")
    private val gitHubBlob = Regex("""^https://github\.com/([^/]+)/([^/]+)/blob/(.+?)(\?raw=true)?$""")

    private fun resolveImage(url: String, context: ReadmeContext): String {
        gitHubBlob.find(url)?.let { match ->
            val (owner, repo, path) = match.destructured
            return "https://raw.githubusercontent.com/$owner/$repo/$path"
        }
        return resolve(url, context.rawBaseUrl, context)
    }

    private fun resolveLink(url: String, context: ReadmeContext): String = resolve(url, context.blobBaseUrl, context)

    private fun resolve(url: String, base: String, context: ReadmeContext): String {
        if (scheme.containsMatchIn(url) || url.startsWith("#") || url.startsWith("//")) return url
        val path = if (url.startsWith("/")) url.trimStart('/') else normalize(context.directory + url)
        return base + path
    }

    private fun normalize(path: String): String {
        val parts = ArrayDeque<String>()
        for (part in path.split('/')) {
            when (part) {
                "", "." -> Unit
                ".." -> parts.removeLastOrNull()
                else -> parts.addLast(part)
            }
        }
        return parts.joinToString("/") + if (path.endsWith("/")) "/" else ""
    }
}
