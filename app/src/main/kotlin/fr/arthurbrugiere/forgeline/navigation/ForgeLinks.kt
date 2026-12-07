package fr.arthurbrugiere.forgeline.navigation

import androidx.navigation3.runtime.NavKey
import fr.arthurbrugiere.forgeline.core.model.ForgeInstance
import fr.arthurbrugiere.forgeline.core.model.ForgeType
import fr.arthurbrugiere.forgeline.core.model.KnownForges
import fr.arthurbrugiere.forgeline.core.model.RepoId
import fr.arthurbrugiere.forgeline.core.model.wikiBaseUrl
import fr.arthurbrugiere.forgeline.core.model.wikiPageOf
import java.net.URI

object ForgeLinks {
    private val forges = listOf(ForgeInstance.GitHub, ForgeInstance.Codeberg, ForgeInstance.GitLab, ForgeInstance.Gitea, ForgeInstance.Tangled, ForgeInstance.SourceHut)

    private val FORGEJO_RESERVED = setOf(
        "-", "admin", "api", "assets", "attachments", "avatars", "captcha", "explore", "issues", "login", "milestones",
        "notifications", "org", "pulls", "repo", "user", "users", ".well-known",
    )

    private val reserved: Map<ForgeType, Set<String>> = mapOf(
        ForgeType.GITHUB to setOf(
            "about", "apps", "codespaces", "collections", "contact", "customer-stories", "enterprise", "events", "explore",
            "features", "issues", "login", "marketplace", "new", "notifications", "orgs", "organizations", "pricing", "pulls",
            "readme", "search", "security", "settings", "site", "sponsors", "topics", "trending", "user-attachments",
        ),
        ForgeType.FORGEJO to FORGEJO_RESERVED,
        ForgeType.GITEA to FORGEJO_RESERVED,
        ForgeType.GITLAB to setOf(
            "-", "admin", "api", "assets", "dashboard", "explore", "groups", "help", "jwt", "organizations", "profile",
            "search", "settings", "snippets", "users", "v2",
        ),
        ForgeType.TANGLED to setOf(
            "api", "docs", "explore", "goodfirstissues", "knots", "login", "logout", "notifications", "oauth", "search",
            "settings", "signup", "spindles", "static", "strings", "timeline", "xrpc",
        ),
        ForgeType.SOURCEHUT to emptySet(),
    )

    fun forgeOf(host: String?): ForgeInstance? {
        val lower = host?.lowercase()?.removePrefix("www.") ?: return null
        return forges.firstOrNull { it.host == lower } ?: KnownForges.all().firstOrNull { it.host == lower }
    }

    private fun forgeAt(uri: URI): Pair<ForgeInstance, String>? = (forges + KnownForges.all())
        .mapNotNull { forge -> forge.pathOf(uri.host, uri.rawPath.orEmpty())?.let { forge to it } }
        .maxByOrNull { (forge, _) -> forge.host.length }

    fun addressIn(text: String?): String? =
        text?.let { ADDRESS.find(it) }?.value?.trimEnd('.', ',', ';', ':', '!', '?', ')', ']', '>', '"', '\'')

    private const val GIST_HOST = "gist.github.com"

    private val GIST_ID = Regex("[0-9a-fA-F]{5,}")

    private fun gistRoute(uri: URI): NavKey? {
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val github = ForgeInstance.GitHub.host
        return when {
            segments.size == 2 && GIST_ID.matches(segments[1]) -> GistRoute(github, segments[1].lowercase())
            segments.size == 1 && GIST_ID.matches(segments[0]) -> GistRoute(github, segments[0].lowercase())
            segments.size == 1 && segments[0] !in setOf("discover", "starred", "search", "auth", "login", "logout", "mine") -> GistsRoute(github, segments[0])
            else -> null
        }
    }

    private val ADDRESS = Regex("""https?://[^\s<>"]+""", RegexOption.IGNORE_CASE)

    private fun topicRoute(forge: ForgeInstance, segments: List<String>, uri: URI): TopicRoute? {
        val topic = when (forge.type) {
            ForgeType.GITHUB -> segments.getOrNull(1).takeIf { segments.size == 2 && segments[0] == "topics" }
            ForgeType.GITLAB -> segments.getOrNull(3).takeIf { segments.size == 4 && segments.take(3) == listOf("explore", "projects", "topics") }
            ForgeType.FORGEJO, ForgeType.GITEA -> {
                val query = uri.rawQuery.orEmpty().split('&').mapNotNull { part -> part.split('=', limit = 2).takeIf { it.size == 2 }?.let { it[0] to it[1] } }.toMap()
                query["q"].takeIf { segments == listOf("explore", "repos") && query["topic"] in setOf("1", "true") }
            }
            ForgeType.TANGLED, ForgeType.SOURCEHUT -> null
        }
        return topic?.let { java.net.URLDecoder.decode(it, "UTF-8") }?.takeIf { it.isNotBlank() }?.let(::TopicRoute)
    }

    fun routeFor(url: String): NavKey? {
        val asked = runCatching { URI(url) }.getOrNull() ?: return null
        if (asked.scheme !in setOf("http", "https")) return null
        if (asked.path.orEmpty().split('/').any { it == "." || it == ".." }) return null
        if (asked.host?.lowercase() == GIST_HOST) return gistRoute(asked)
        ticketRoute(asked)?.let { return it }
        val (forge, path) = forgeAt(asked) ?: return null
        val uri = if (path == asked.rawPath.orEmpty()) asked else asked.underRoot(path)
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        topicRoute(forge, segments, uri)?.let { return it }
        if (segments.isEmpty() || segments[0].lowercase() in reserved.getValue(forge.type)) return null
        if (forge.type == ForgeType.TANGLED) return tangledRoute(forge, segments, uri)
        if (forge.type == ForgeType.SOURCEHUT) return sourceHutRoute(forge, segments, uri)
        if (segments.size == 1) return UserRoute(forge.host, segments[0])

        if (forge.type == ForgeType.GITLAB) {
            val dashIndex = segments.indexOf("-")
            val (owner, name) = if (dashIndex > 1) {
                segments.subList(0, dashIndex - 1).joinToString("/") to segments[dashIndex - 1].removeSuffix(".git")
            } else if (dashIndex == -1 && segments.size >= 2) {
                segments.dropLast(1).joinToString("/") to segments.last().removeSuffix(".git")
            } else {
                return null
            }

            if (dashIndex != -1 && dashIndex + 1 < segments.size) {
                val subSegments = segments.subList(dashIndex + 1, segments.size)
                val number = subSegments.getOrNull(1)?.toIntOrNull()
                when (subSegments[0]) {
                    "issues", "work_items" -> if (number != null) return IssueRoute(forge.host, owner, name, number, isPullRequest = false)
                    "merge_requests" -> if (number != null) return IssueRoute(forge.host, owner, name, number, isPullRequest = true)
                    "pipelines" -> {
                        val runId = subSegments.getOrNull(1)?.toLongOrNull()
                        if (runId != null) return RunRoute(forge.host, owner, name, runId)
                    }
                    "wikis" -> return wikiRoute(forge, owner, name, uri, after = dashIndex + 2)
                    "commit" -> subSegments.getOrNull(1)?.takeIf(::isSha)?.let { return ChangesRoute(forge.host, owner, name, sha = it) }
                    "blob" -> fileRoute(forge.host, owner, name, uri, subSegments.drop(1))?.let { return it }
                    "releases" -> {
                        val tag = if (subSegments.size > 2 && subSegments[1] == "tag") {
                            subSegments.drop(2).joinToString("/")
                        } else if (subSegments.size > 1) {
                            subSegments.drop(1).joinToString("/")
                        } else null
                        if (tag != null) return ReleaseRoute(forge.host, owner, name, tag)
                    }
                }
            }
            return RepoRoute(forge.host, owner, name)
        }

        val owner = segments[0]
        val name = segments[1].removeSuffix(".git")
        val number = segments.getOrNull(3)?.toIntOrNull()
        if (number != null && segments[2] in setOf("issues", "pull", "pulls")) return IssueRoute(forge.host, owner, name, number)
        if (segments.getOrNull(2) == "wiki") return wikiRoute(forge, owner, name, uri, after = 3)
        if (segments.getOrNull(2) == "commit") segments.getOrNull(3)?.takeIf(::isSha)?.let { return ChangesRoute(forge.host, owner, name, sha = it) }
        when {
            forge.type == ForgeType.GITHUB && segments.getOrNull(2) == "blob" -> fileRoute(forge.host, owner, name, uri, segments.drop(3))
            forge.type.speaksForgejo && segments.getOrNull(2) == "src" && segments.getOrNull(3) in setOf("branch", "tag", "commit") ->
                fileRoute(forge.host, owner, name, uri, segments.drop(4))
            else -> null
        }?.let { return it }
        if (number != null && segments[2] == "discussions" && forge.type == ForgeType.GITHUB) return DiscussionRoute(forge.host, owner, name, number)
        if (segments.size > 4 && segments[2] == "releases" && segments[3] == "tag") {
            return ReleaseRoute(forge.host, owner, name, segments.drop(4).joinToString("/"))
        }
        val runId = segments.getOrNull(4)?.toLongOrNull()
        if (runId != null && segments[2] == "actions" && segments[3] == "runs") {
            return if (forge.type == ForgeType.GITHUB) RunRoute(forge.host, owner, name, runId) else null
        }
        return RepoRoute(forge.host, owner, name)
    }

    private fun tangledRoute(forge: ForgeInstance, segments: List<String>, uri: URI): NavKey? {
        val owner = segments[0].removePrefix("@")
        if (segments.size == 1) return UserRoute(forge.host, owner)
        val name = segments[1].removeSuffix(".git")
        return when (segments.getOrNull(2)) {
            null, "tree", "branches", "tags" -> RepoRoute(forge.host, owner, name)
            "blob" -> fileRoute(forge.host, owner, name, uri, segments.drop(3)) ?: RepoRoute(forge.host, owner, name)
            "issues", "pulls" -> when (val number = segments.getOrNull(3)?.toIntOrNull()) {
                null -> RepoRoute(forge.host, owner, name).takeIf { segments.size == 3 }
                else -> IssueRoute(forge.host, owner, name, number, isPullRequest = segments[2] == "pulls")
            }
            else -> null
        }
    }

    private fun ticketRoute(uri: URI): NavKey? {
        if (uri.host?.lowercase() != "todo.sr.ht") return null
        val segments = uri.path.orEmpty().split('/').filter { it.isNotEmpty() }
        val owner = segments.getOrNull(0)?.takeIf { it.startsWith("~") && it.length > 1 } ?: return null
        val name = segments.getOrNull(1) ?: return null
        val host = ForgeInstance.SourceHut.host
        return when (val number = segments.getOrNull(2)?.toIntOrNull()) {
            null -> RepoRoute(host, owner, name).takeIf { segments.size == 2 }
            else -> IssueRoute(host, owner, name, number, isPullRequest = false).takeIf { segments.size == 3 }
        }
    }

    private fun sourceHutRoute(forge: ForgeInstance, segments: List<String>, uri: URI): NavKey? {
        val owner = segments[0].takeIf { it.startsWith("~") && it.length > 1 } ?: return null
        if (segments.size == 1) return UserRoute(forge.host, owner)
        val name = segments[1]
        return when (segments.getOrNull(2)) {
            null -> RepoRoute(forge.host, owner, name)
            "tree" -> if (segments.getOrNull(4) == "item") {
                fileRoute(forge.host, owner, name, uri, listOf(segments[3]) + segments.drop(5)) ?: RepoRoute(forge.host, owner, name)
            } else {
                RepoRoute(forge.host, owner, name)
            }
            "refs" -> segments.drop(3).takeIf { it.isNotEmpty() && it[0] != "download" }?.joinToString("/")?.let { ReleaseRoute(forge.host, owner, name, it) }
                ?: RepoRoute(forge.host, owner, name)
            "commit" -> segments.getOrNull(3)?.takeIf(::isSha)?.let { ChangesRoute(forge.host, owner, name, sha = it) } ?: RepoRoute(forge.host, owner, name)
            "log" -> CommitsRoute(forge.host, owner, name, ref = segments.getOrNull(3)?.takeIf { segments.size == 4 })
            else -> null
        }
    }

    private fun fileRoute(host: String, owner: String, name: String, uri: URI, rest: List<String>): FileRoute? {
        if (rest.size < 2 || uri.path.orEmpty().endsWith("/")) return null
        val lines = linesOf(uri.rawFragment)
        return FileRoute(host, owner, name, path = rest.drop(1).joinToString("/"), ref = rest[0], firstLine = lines?.first, lastLine = lines?.last)
    }

    internal fun linesOf(fragment: String?): IntRange? {
        val match = LINES.matchEntire(fragment ?: return null) ?: return null
        val first = match.groupValues[1].toIntOrNull()?.takeIf { it > 0 } ?: return null
        val last = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull()?.takeIf { it > 0 } ?: first
        return minOf(first, last)..maxOf(first, last)
    }

    private val LINES = Regex("L(\\d{1,7})(?:C\\d+)?(?:-L?(\\d{1,7})(?:C\\d+)?)?")

    private fun URI.underRoot(path: String): URI =
        URI("$scheme://$rawAuthority$path" + (rawQuery?.let { "?$it" } ?: "") + (rawFragment?.let { "#$it" } ?: ""))

    private fun isSha(text: String) = text.length in 7..64 && text.all { it in '0'..'9' || it in 'a'..'f' }

    private fun wikiRoute(forge: ForgeInstance, owner: String, name: String, uri: URI, after: Int): WikiRoute {
        val repo = RepoId(owner, name, forge)
        val rest = uri.rawPath.split('/').filter { it.isNotEmpty() }.drop(after).joinToString("/")
        return WikiRoute(forge.host, owner, name, repo.wikiPageOf(repo.wikiBaseUrl + rest))
    }
}

fun linkRoute(url: String, unread: Boolean = false, lastReadAtMillis: Long? = null): NavKey? {
    val route = ForgeLinks.routeFor(url)
    return when {
        !unread -> route
        route is IssueRoute -> route.copy(unread = true, lastReadAtMillis = lastReadAtMillis)
        route is DiscussionRoute -> route.copy(unread = true, lastReadAtMillis = lastReadAtMillis)
        else -> route
    }
}
