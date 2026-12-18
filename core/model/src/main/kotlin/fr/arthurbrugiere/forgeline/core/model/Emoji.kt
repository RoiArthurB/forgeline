package fr.arthurbrugiere.forgeline.core.model

object Emoji {
    private val shortcode = Regex("""(?<![\w/]):([a-z0-9_+-]+):(?!\w)""")

    private val codes: Map<String, String> by lazy {
        val stream = Emoji::class.java.getResourceAsStream("/emoji/shortcodes.tsv") ?: return@lazy emptyMap()
        stream.bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { line -> line.split('\t', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
        }
    }

    fun warm(): Int = codes.size

    fun of(code: String): String? = codes[code.trim(':')]

    fun replaceIn(text: String): String {
        if (text.indexOf(':') < 0) return text
        return shortcode.replace(text) { match -> codes[match.groupValues[1]] ?: match.value }
    }
}

fun String.withEmoji(): String = Emoji.replaceIn(this)
