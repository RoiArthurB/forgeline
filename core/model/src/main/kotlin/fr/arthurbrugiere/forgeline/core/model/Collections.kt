package fr.arthurbrugiere.forgeline.core.model

data class RepoCollection(
    val id: String,
    val name: String,
    val repoCount: Int,
    val importedFrom: String? = null,
)

data class StarList(val id: String, val name: String, val description: String?, val repos: List<RepoSummary>)
