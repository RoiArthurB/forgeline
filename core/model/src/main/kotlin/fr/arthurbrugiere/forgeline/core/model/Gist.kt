package fr.arthurbrugiere.forgeline.core.model

import java.time.Instant

data class GistSummary(
    val id: String,
    val owner: String,
    val description: String?,
    val fileNames: List<String>,
    val language: String?,
    val isPublic: Boolean,
    val comments: Int,
    val updatedAt: Instant?,
) {
    val title: String get() = description ?: fileNames.firstOrNull() ?: id
}

data class GistPage(val gists: List<GistSummary>, val nextPage: Int?)

data class GistFile(val name: String, val language: String?, val text: String?, val isTruncated: Boolean, val rawUrl: String?)

data class Gist(val summary: GistSummary, val files: List<GistFile>, val webUrl: String)
