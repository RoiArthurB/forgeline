package fr.arthurbrugiere.forgeline.core.model

sealed interface FeedSource {
    val key: String

    data class Repo(val repo: RepoId) : FeedSource {
        override val key: String get() = "repo:${repo.key}"
    }

    data class Person(val forge: ForgeInstance, val login: String) : FeedSource {
        override val key: String get() = "person:${forge.host}/$login"

        override fun equals(other: Any?): Boolean = other is Person && forge == other.forge && login.equals(other.login, ignoreCase = true)

        override fun hashCode(): Int = 31 * forge.hashCode() + login.lowercase().hashCode()
    }

    companion object {
        fun fromKey(key: String): FeedSource? {
            val kind = key.substringBefore(':', "")
            val rest = key.substringAfter(':', "")
            return when (kind) {
                "repo" -> RepoId.fromKey(rest)?.let(::Repo)
                "person" -> {
                    val host = rest.substringBefore('/', "")
                    val login = rest.substringAfter('/', "")
                    if (host.isEmpty() || login.isEmpty()) null else Person(ForgeInstance.of(host), login)
                }
                else -> null
            }
        }
    }
}

fun FeedEvent.isHiddenBy(hidden: Set<FeedSource>): Boolean =
    hidden.isNotEmpty() && (FeedSource.Repo(repo) in hidden || FeedSource.Person(repo.forge, actor.login) in hidden)
