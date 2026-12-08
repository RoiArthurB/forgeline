package fr.arthurbrugiere.forgeline.core.model

enum class ForgeType {
    GITHUB,
    FORGEJO,
    GITLAB,

    GITEA,

    TANGLED,

    SOURCEHUT;

    val numbersMergeRequestsApart: Boolean get() = this == GITLAB || this == SOURCEHUT

    val hidesIssuesWhenOff: Boolean get() = this == SOURCEHUT

    val opensPullRequests: Boolean get() = this != SOURCEHUT

    val speaksForgejo: Boolean get() = this == FORGEJO || this == GITEA

    val curatesTrending: Boolean get() = this == TANGLED

    val isSocial: Boolean get() = this != SOURCEHUT

    val listsFollowers: Boolean get() = this != TANGLED && this != SOURCEHUT

    val listsFollowersSignedOut: Boolean get() = this == GITHUB

    val listsStargazers: Boolean get() = this == GITLAB || speaksForgejo

    val listsContributors: Boolean get() = this == GITHUB

    val hasNotifications: Boolean get() = this != TANGLED && this != SOURCEHUT

    val createsRepos: Boolean get() = this == GITHUB || this == GITLAB || speaksForgejo

    val offersLicenses: Boolean get() = this == GITHUB || speaksForgejo
}

data class ForgeInstance(val type: ForgeType, val host: String) {
    val webUrl: String get() = "https://$host"

    val server: String get() = host.substringBefore('/')

    fun pathOf(urlHost: String?, path: String): String? {
        if (urlHost?.lowercase()?.removePrefix("www.") != server) return null
        val base = host.substringAfter('/', "")
        if (base.isEmpty()) return path
        val prefix = "/$base"
        return when {
            path.trimEnd('/').equals(prefix, ignoreCase = true) -> path.substring(prefix.length)
            path.startsWith("$prefix/", ignoreCase = true) -> path.substring(prefix.length)
            else -> null
        }
    }

    val displayName: String
        get() = when (this) {
            GitHub -> "GitHub"
            Codeberg -> "Codeberg"
            GitLab -> "GitLab"
            Gitea -> "Gitea"
            Tangled -> "Tangled"
            SourceHut -> "SourceHut"
            else -> host
        }

    val isBrowsable: Boolean get() = true

    companion object {
        val GitHub = ForgeInstance(ForgeType.GITHUB, "github.com")
        val Codeberg = ForgeInstance(ForgeType.FORGEJO, "codeberg.org")
        val GitLab = ForgeInstance(ForgeType.GITLAB, "gitlab.com")
        val Gitea = ForgeInstance(ForgeType.GITEA, "gitea.com")
        val Tangled = ForgeInstance(ForgeType.TANGLED, "tangled.org")
        val SourceHut = ForgeInstance(ForgeType.SOURCEHUT, "git.sr.ht")

        fun of(host: String): ForgeInstance {
            val lower = host.lowercase().removePrefix("www.")
            return when (lower) {
                GitHub.host -> GitHub
                GitLab.host -> GitLab
                Codeberg.host -> Codeberg
                Gitea.host -> Gitea
                Tangled.host, "tangled.sh" -> Tangled
                SourceHut.host, "sr.ht" -> SourceHut
                else -> ForgeInstance(KnownForges.typeOf(lower) ?: ForgeType.FORGEJO, lower)
            }
        }
    }
}

data class ForgeUser(
    val login: String,
    val name: String?,
    val avatarUrl: String?,
)

data class Account(
    val id: String,
    val forge: ForgeInstance,
    val user: ForgeUser,
) {
    companion object {
        fun idFor(forge: ForgeInstance, login: String): String =
            "${forge.type.name.lowercase()}:${forge.host}:${login.lowercase()}"
    }
}
