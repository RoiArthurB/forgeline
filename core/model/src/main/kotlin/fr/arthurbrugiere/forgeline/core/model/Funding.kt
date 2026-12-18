package fr.arthurbrugiere.forgeline.core.model

import org.snakeyaml.engine.v2.api.Load
import org.snakeyaml.engine.v2.api.LoadSettings
import org.snakeyaml.engine.v2.schema.CoreSchema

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

    private val safeUrl = Regex("""^https?://[^\s"'<>]+$""", RegexOption.IGNORE_CASE)

    fun parse(yaml: String): List<FundingLink> {
        val document = runCatching { Load(LoadSettings.builder().setSchema(CoreSchema()).setAllowDuplicateKeys(true).build()).loadFromString(yaml) }.getOrNull() as? Map<*, *> ?: return emptyList()
        return document.flatMap { (key, value) ->
            val platform = (key as? String)?.let(FundingPlatform::ofKey) ?: return@flatMap emptyList()
            if (value is List<*>) value.flatMap { link(platform, it) } else link(platform, value)
        }.distinctBy { it.url.lowercase() }
    }

    private fun link(platform: FundingPlatform, value: Any?): List<FundingLink> {
        if (value == null || value is Map<*, *> || value is List<*>) return emptyList()
        val handle = value.toString().trim()
        if (handle.isEmpty()) return emptyList()
        if (platform != FundingPlatform.CUSTOM && handle.any { it.isWhitespace() || it in "<>\"'" }) return emptyList()
        val url = platform.urlFor(handle)
        return if (safeUrl.matches(url)) listOf(FundingLink(platform, url)) else emptyList()
    }
}
