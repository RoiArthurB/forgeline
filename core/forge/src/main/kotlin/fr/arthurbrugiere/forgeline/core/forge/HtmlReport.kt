package fr.arthurbrugiere.forgeline.core.forge

import org.jsoup.Jsoup
import org.jsoup.nodes.Element
import org.jsoup.nodes.Node
import org.jsoup.nodes.TextNode

/**
 * Reads an HTML report (Gradle's, lint's, JaCoCo's, a site's page) into the Markdown the app renders, so it shows
 * natively and nothing of it runs: no scripts, no styles, nothing fetched but the pictures it names by a full address.
 * Panels a script would show one at a time all read, one after the other. Relative links are kept as written.
 */
object HtmlReport {
    /** [html] as Markdown: blank where the page only says something once its scripts ran. */
    fun markdownOf(html: String): String {
        val body = Jsoup.parse(html).body()
        body.select(DROPPED).remove()
        val blocks = mutableListOf<String>()
        blocksOf(body, blocks)
        return blocks.joinToString("\n\n")
    }

    // What runs, is drawn or is pressed: none of it reads as words.
    private const val DROPPED = "script, style, noscript, template, svg, canvas, iframe, object, embed, button, input, select, textarea, label"

    private val BLOCKS = setOf(
        "address", "article", "aside", "blockquote", "body", "center", "dd", "details", "dialog", "div", "dl", "dt", "fieldset",
        "figcaption", "figure", "footer", "form", "h1", "h2", "h3", "h4", "h5", "h6", "header", "hr", "li", "main", "nav", "ol",
        "p", "pre", "section", "summary", "table", "ul",
    )

    private fun isBlock(node: Node): Boolean = node is Element && (node.normalName() in BLOCKS || node.children().any(::isBlock))

    private fun blocksOf(element: Element, out: MutableList<String>) {
        val inline = StringBuilder()
        fun flush() {
            add(out, tidy(inline.toString()))
            inline.clear()
        }
        for (node in element.childNodes()) {
            if (node is Element && isBlock(node)) {
                flush()
                block(node, out)
            } else {
                inline.append(inlineOf(node))
            }
        }
        flush()
    }

    private fun block(element: Element, out: MutableList<String>) {
        when (val name = element.normalName()) {
            "h1", "h2", "h3", "h4", "h5", "h6" -> oneLine(inlineOf(element)).ifEmpty { null }?.let { text ->
                // A panel named by its tab and then by its own heading says its name once.
                if (out.lastOrNull()?.trimStart('#', ' ') != text) add(out, "#".repeat(name[1].digitToInt()) + " " + text)
            }
            "pre" -> add(out, fenced(element.wholeText()))
            "hr" -> add(out, "---")
            "ul", "ol" -> list(element, out)
            "table" -> table(element, out)
            "blockquote" -> mutableListOf<String>().also { blocksOf(element, it) }.takeIf { it.isNotEmpty() }?.let { inner ->
                add(out, inner.joinToString("\n\n").lines().joinToString("\n") { "> $it".trimEnd() })
            }
            "dt", "summary" -> if (element.children().any(::isBlock)) blocksOf(element, out) else oneLine(inlineOf(element)).let { if (it.isNotEmpty()) add(out, "**$it**") }
            else -> blocksOf(element, out)
        }
    }

    private fun list(element: Element, out: MutableList<String>) {
        val items = element.children()
        // A list of links that lead nowhere is a row of tabs, which only a script answers.
        val links = element.select("a")
        if (links.isNotEmpty() && links.all { it.attr("href").trim() in setOf("", "#") } && element.text() == links.joinToString(" ") { it.text() }) return
        val lines = items.mapNotNull { item ->
            val blocks = mutableListOf<String>().also { blocksOf(item, it) }
            if (blocks.isEmpty()) return@mapNotNull null
            val marker = if (element.normalName() == "ol") "${items.indexOf(item) + 1}. " else "- "
            blocks.joinToString("\n\n").lines().mapIndexed { i, line -> if (i == 0) marker + line else (" ".repeat(marker.length) + line).trimEnd() }.joinToString("\n")
        }
        if (lines.isNotEmpty()) out += lines.joinToString("\n")
    }

    private fun table(element: Element, out: MutableList<String>) {
        element.children().firstOrNull { it.normalName() == "caption" }?.let { add(out, tidy(inlineOf(it))) }
        val rows = element.children()
            .flatMap { if (it.normalName() == "tr") listOf(it) else it.children().filter { row -> row.normalName() == "tr" } }
        val header = rows.firstOrNull()?.takeIf { row ->
            row.parent()?.normalName() == "thead" || row.children().let { cells -> cells.isNotEmpty() && cells.all { it.normalName() == "th" } }
        }
        // A table in a table, a list or a log in a cell: it lays the page out, or holds what a cell can't.
        val laysOut = element.select("table, pre, ul, ol, h1, h2, h3, h4, h5, h6").any { it !== element }
        when {
            laysOut -> rows.flatMap { it.children() }.forEach { blocksOf(it, out) }
            header == null -> rows.forEach { row -> add(out, row.children().map(::cell).filter { it.isNotEmpty() }.joinToString(" · ")) }
            else -> {
                val titles = header.children().map(::cell)
                if (titles.isEmpty()) return
                val lines = rows.filter { it !== header }.map { row -> row.children().map(::cell) }
                val columns = maxOf(titles.size, lines.maxOfOrNull { it.size } ?: 0)
                fun line(cells: List<String>) = (0 until columns).joinToString(" | ", "| ", " |") { cells.getOrElse(it) { "" } }
                add(out, (listOf(line(titles), line(List(columns) { "---" })) + lines.filter { it.any(String::isNotEmpty) }.map(::line)).joinToString("\n"))
            }
        }
    }

    /** A cell's words on one line, its own blocks side by side: "37" over "tests" reads "37 tests". */
    private fun cell(element: Element): String = oneLine(inlineOf(element))

    private fun inlineOf(node: Node): String = when (node) {
        is TextNode -> escape(node.wholeText.replace(LINE_BREAK, ' '))
        is Element -> when (node.normalName()) {
            "br" -> LINE_BREAK.toString()
            "img" -> picture(node)
            "a" -> link(node)
            "code", "kbd", "samp", "tt" -> code(node.text())
            "b", "strong" -> wrapped(node, "**")
            "i", "em" -> wrapped(node, "*")
            else -> childrenOf(node).let { if (node.normalName() in BLOCKS || node.normalName() in CELLS) " $it " else it }
        }
        else -> ""
    }

    private val CELLS = setOf("td", "th", "tr", "thead", "tbody", "tfoot")

    private fun childrenOf(element: Element) = element.childNodes().joinToString("", transform = ::inlineOf)

    private fun wrapped(element: Element, mark: String): String {
        val inner = tidy(childrenOf(element))
        return if (inner.isEmpty() || LINE_BREAK in inner) " $inner " else "$mark$inner$mark"
    }

    private fun link(element: Element): String {
        val inner = oneLine(childrenOf(element))
        val href = element.attr("href").trim()
        val leads = inner.isNotEmpty() && href.isNotEmpty() && !href.startsWith("#") && !href.startsWith("data:") && !href.startsWith("javascript:", ignoreCase = true)
        return if (leads) "[$inner](${address(href)})" else inner
    }

    /** A picture at a full address shows; one kept beside the page, or drawn in it, is named. */
    private fun picture(element: Element): String {
        val alt = escape(element.attr("alt").replace('\n', ' '))
        val src = element.attr("src").trim()
        return if (src.startsWith("https://")) "![$alt](${address(src)})" else alt
    }

    // Nothing in an address may end the link that holds it, nor open a tag.
    private fun address(url: String) = url.replace(" ", "%20").replace("(", "%28").replace(")", "%29").replace("<", "%3C").replace(">", "%3E")

    private fun code(text: String): String = when {
        text.isBlank() -> ""
        // The app's own reader of Markdown pairs backticks as written: words that hold one read as words.
        '`' in text -> escape(text)
        else -> "`${text.replace("|", "\\|").trim()}`"
    }

    private fun fenced(text: String): String {
        val lines = text.trim('\n').lines().map { it.trimEnd() }
        if (lines.all { it.isBlank() }) return ""
        val fence = if (lines.any { it.trimStart().startsWith("```") }) "~~~" else "```"
        return (listOf(fence) + lines.map { if (it.trimStart().startsWith(fence)) "​$it" else it } + fence).joinToString("\n")
    }

    private val special = Regex("""[\\`*_\[\]|~#!]|(?<=])\(""")

    /** Words as words: nothing in them reads as Markdown, or as a tag. */
    private fun escape(text: String): String =
        special.replace(text) { "\\${it.value}" }.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    /** A break the page asked for, until its block is written out: no white space in the page's source reads as one. */
    private const val LINE_BREAK = '\u000B'

    // Every run of white space is one space, but the breaks a page asked for.
    private fun tidy(text: String): String = text.split(LINE_BREAK)
        .joinToString(LINE_BREAK.toString()) { it.replace(spaces, " ").trim() }
        .trim(LINE_BREAK, ' ')
        .replace(leadingMark, "\\\\$1")

    private fun oneLine(text: String) = tidy(text).replace(LINE_BREAK, ' ')

    private val spaces = Regex("""[\s\p{Z}]+""")

    // What would open a list at a line's start.
    private val leadingMark = Regex("""^([-+](?= ))""")

    private fun add(out: MutableList<String>, block: String) {
        if (block.isNotBlank()) out += block.replace(LINE_BREAK.toString(), "  \n")
    }
}
