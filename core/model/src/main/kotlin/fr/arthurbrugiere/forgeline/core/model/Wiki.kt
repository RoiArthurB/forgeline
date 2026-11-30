package fr.arthurbrugiere.forgeline.core.model

data class WikiPageSummary(val key: String, val title: String)

data class WikiPage(val key: String, val title: String, val body: String, val webUrl: String)

val RepoId.wikiBaseUrl: String get() = if (forge.type == ForgeType.GITLAB) "$webUrl/-/wikis/" else "$webUrl/wiki/"

val RepoId.wikiRawBaseUrl: String
    get() = when (forge.type) {
        ForgeType.GITHUB -> "https://raw.githubusercontent.com/wiki/$owner/$name/"
        ForgeType.GITLAB -> wikiBaseUrl
        else -> "${wikiBaseUrl}raw/"
    }

fun RepoId.wikiPageOf(url: String): String? {
    val key = url.substringBefore('#').substringBefore('?').takeIf { it.startsWith(wikiBaseUrl) }?.removePrefix(wikiBaseUrl)?.trimEnd('/')
    return key?.takeIf {
        it.isNotEmpty() && !it.startsWith("_") && it != "raw" && !it.startsWith("raw/") && !it.startsWith("-/") &&
            !(forge.type == ForgeType.GITLAB && it == "pages")
    }
}

fun wikiTitleOf(key: String): String = key.substringAfterLast('/').replace('-', ' ')
