package fr.arthurbrugiere.forgeline.core.model

enum class FundingPlatform(val key: String, val displayName: String, private val address: (String) -> String) {
    GITHUB("github", "GitHub Sponsors", { "https://github.com/sponsors/$it" }),
    PATREON("patreon", "Patreon", { "https://www.patreon.com/$it" }),
    OPEN_COLLECTIVE("open_collective", "Open Collective", { "https://opencollective.com/$it" }),
    KO_FI("ko_fi", "Ko-fi", { "https://ko-fi.com/$it" }),
    TIDELIFT("tidelift", "Tidelift", { "https://tidelift.com/funding/github/$it" }),
    COMMUNITY_BRIDGE("community_bridge", "LFX Mentorship", { "https://crowdfunding.lfx.linuxfoundation.org/projects/$it" }),
    LIBERAPAY("liberapay", "Liberapay", { "https://liberapay.com/$it" }),
    ISSUEHUNT("issuehunt", "IssueHunt", { "https://issuehunt.io/r/$it" }),
    LFX_CROWDFUNDING("lfx_crowdfunding", "LFX Crowdfunding", { "https://crowdfunding.lfx.linuxfoundation.org/projects/$it" }),
    POLAR("polar", "Polar", { "https://polar.sh/$it" }),
    BUY_ME_A_COFFEE("buy_me_a_coffee", "Buy Me a Coffee", { "https://buymeacoffee.com/$it" }),
    THANKS_DEV("thanks_dev", "thanks.dev", { "https://thanks.dev/$it" }),
    CUSTOM("custom", "", { if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*:(?!\\d)").containsMatchIn(it)) it else "https://$it" }),
    ;

    fun urlFor(handle: String): String = address(handle)

    companion object {
        fun ofKey(key: String): FundingPlatform? = entries.firstOrNull { it.key == key.trim().lowercase() }
    }
}

data class FundingLink(val platform: FundingPlatform, val url: String) {
    val label: String
        get() = platform.displayName.ifEmpty {
            url.substringAfter("://").removePrefix("www.").trimEnd('/').let { if (it.length > MAX_LABEL) it.substringBefore('/') else it }
        }

    private companion object {
        const val MAX_LABEL = 32
    }
}

object FundingFile {
    val paths = listOf(".github/FUNDING.yml", "FUNDING.yml", "docs/FUNDING.yml")

    private val entry = Regex("""^([A-Za-z_]+)\s*:\s*(.*)$""")
    private val item = Regex("""^-\s*(.*)$""")
    private val safeUrl = Regex("""^https?://[^\s"'<>]+$""", RegexOption.IGNORE_CASE)

    fun parse(yaml: String): List<FundingLink> {
        val links = mutableListOf<FundingLink>()
        var listing: FundingPlatform? = null
        for (raw in yaml.lines()) {
            val line = raw.substringBeforeComment().trimEnd()
            if (line.isBlank()) continue
            val indented = line.first().isWhitespace()
            val trimmed = line.trim()
            val listed = item.find(trimmed)
            if (listed != null && listing != null) {
                links += link(listing, listed.groupValues[1])
                continue
            }
            if (indented) continue
            val match = entry.find(trimmed)
            listing = null
            if (match == null) continue
            val platform = FundingPlatform.ofKey(match.groupValues[1]) ?: continue
            val value = match.groupValues[2].trim()
            when {
                value.isEmpty() -> listing = platform
                value.startsWith("[") -> value.removePrefix("[").substringBeforeLast("]").split(',').forEach { links += link(platform, it) }
                else -> links += link(platform, value)
            }
        }
        return links.distinctBy { it.url.lowercase() }
    }

    private fun link(platform: FundingPlatform, value: String): List<FundingLink> {
        val handle = value.trim().removeSurrounding("\"").removeSurrounding("'").trim()
        if (handle.isEmpty() || handle == "~" || handle.equals("null", ignoreCase = true)) return emptyList()
        if (platform != FundingPlatform.CUSTOM && handle.any { it.isWhitespace() || it in "<>\"'" }) return emptyList()
        val url = platform.urlFor(handle)
        return if (safeUrl.matches(url)) listOf(FundingLink(platform, url)) else emptyList()
    }

    private fun String.substringBeforeComment(): String {
        var quote: Char? = null
        forEachIndexed { index, char ->
            when {
                quote != null -> if (char == quote) quote = null
                char == '"' || char == '\'' -> quote = char
                char == '#' && (index == 0 || this[index - 1].isWhitespace()) -> return substring(0, index)
            }
        }
        return this
    }
}
